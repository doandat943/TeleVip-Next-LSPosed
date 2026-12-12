package com.magiii.televipnext.features.ui;

import android.app.Activity;
import android.content.Context;

import com.magiii.televipnext.application.AndroidUtilities;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.features.menus.PopupMenuStyler;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.UiDialog;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.virtuals.SettingsIconResolver;
import com.magiii.televipnext.virtuals.actionbar.ActionBarMenuItem;
import com.magiii.televipnext.virtuals.messenger.MessagesController;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Manual One-Way Contact Check (FR-099) accessible from {@code ProfileActivity}'s 3-dot overflow
 * menu ({@code ID_PROFILE_CHECK_ONEWAY = -111}) for non-self, non-bot user profiles.
 * <p>
 * Performs an instant 0-RPC check when the user is already in contacts, or offers an explicit
 * user-confirmed silent add-then-remove contact probe when they are not yet saved.
 */
public final class OneWayContactChecker {

    public static final int ID_PROFILE_CHECK_ONEWAY = -111;

    public enum ContactStatus {
        NOT_APPLICABLE,
        MUTUAL_CONTACT,
        ONE_WAY_YOU_SAVED,
        NOT_IN_CONTACTS
    }

    private static volatile boolean loaded = false;
    private static final Set<Class<?>> HOOKED_CLICK_CLASSES =
            Collections.synchronizedSet(new HashSet<>());
    private static final Map<Object, WeakReference<Object>> MENU_CLICK_TO_PROFILE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private OneWayContactChecker() {}

    public static void init() {
        if (loaded) return;
        loaded = true;
        try {
            Class<?> profileCls = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY, Utils.classLoader, false);
            if (profileCls == null) {
                loaded = false;
                return;
            }
            String createViewName = Obfuscate.getMethodName("ProfileActivity", "createView");
            Method createView = ReflectHelper.findMethodInHierarchy(profileCls, createViewName, Context.class);
            if (createView == null && !"createView".equals(createViewName)) {
                createView = ReflectHelper.findMethodInHierarchy(profileCls, "createView", Context.class);
            }
            if (createView != null) {
                HMethod.hookMethod(createView, new BaseMethodHook() {
                    @Override
                    protected void afterMethod(MethodHookParam param) {
                        injectProfileOverflowItem(param.thisObject);
                    }
                });
            }
        } catch (Throwable t) {
            loaded = false;
            Logger.e(t);
        }
    }

    /**
     * Pure-Java contact relationship classifier for unit tests and runtime UI.
     */
    public static ContactStatus classifyContactStatus(
            boolean isSelf,
            boolean isBot,
            boolean isDeleted,
            boolean isContact,
            boolean isMutualContact) {
        if (isSelf || isBot || isDeleted) {
            return ContactStatus.NOT_APPLICABLE;
        }
        if (isMutualContact) {
            return ContactStatus.MUTUAL_CONTACT;
        }
        if (isContact) {
            return ContactStatus.ONE_WAY_YOU_SAVED;
        }
        return ContactStatus.NOT_IN_CONTACTS;
    }

    private static void injectProfileOverflowItem(Object profileObj) {
        if (profileObj == null) return;
        try {
            ProfileActivity pa = new ProfileActivity(profileObj);
            long userId = pa.getUserId();
            if (userId <= 0L) return;

            int account = UserConfig.getSelectedAccount();
            MessagesController mc = MessagesController.getInstance(account);
            Object user = mc != null ? mc.getUser(userId) : null;
            if (user == null) return;

            ContactStatus initial = inspectUser(user);
            if (initial == ContactStatus.NOT_APPLICABLE) return;

            Object otherItemObj = findProfileOverflowMenuItem(profileObj);
            if (otherItemObj == null) return;

            ActionBarMenuItem menuItem = new ActionBarMenuItem(otherItemObj);
            int iconRes = SettingsIconResolver.resolveDrawableId("msg_contact", "msg_contacts", "msg_info");
            menuItem.addSubItem(ID_PROFILE_CHECK_ONEWAY, iconRes, Translator.get(Keys.CheckOneWayContact));
            PopupMenuStyler.registerActionBarMenu(
                    otherItemObj, Collections.singletonList(ID_PROFILE_CHECK_ONEWAY), 0, null, null);

            hookActionBarItemClick(profileObj);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static Object findProfileOverflowMenuItem(Object profileObj) {
        try {
            Class<?> menuItemCls = ClassLoad.getClass(ClassNames.ACTION_BAR_MENU_ITEM, Utils.classLoader, false);
            if (menuItemCls == null) return null;

            Field direct = ReflectHelper.findFieldIfExists(profileObj.getClass(), "otherItem");
            if (direct != null && menuItemCls.isAssignableFrom(direct.getType())) {
                direct.setAccessible(true);
                Object v = direct.get(profileObj);
                if (v != null) return v;
            }
            for (Field f : profileObj.getClass().getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && menuItemCls.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Object v = f.get(profileObj);
                    if (v != null && hasSubMenuSafe(v)) {
                        return v;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean hasSubMenuSafe(Object menuItemObj) {
        if (menuItemObj == null) return false;
        try {
            String mapped = Obfuscate.getMethodName("ActionBarMenuItem", "hasSubMenu");
            for (String n : new String[]{mapped, "hasSubMenu"}) {
                if (n == null || n.isEmpty()) continue;
                Method m = ReflectHelper.findMethodInHierarchy(menuItemObj.getClass(), n);
                if (m != null && m.getReturnType() == boolean.class) {
                    Object res = m.invoke(menuItemObj);
                    return Boolean.TRUE.equals(res);
                }
            }
            for (Field f : menuItemObj.getClass().getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers())
                        && ArrayList.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    Object val = f.get(menuItemObj);
                    if (val instanceof ArrayList && !((ArrayList<?>) val).isEmpty()) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void hookActionBarItemClick(Object profileObj) {
        try {
            Field abField = ReflectHelper.findFieldIfExists(profileObj.getClass(),
                    Obfuscate.getFieldName("BaseFragment", "actionBar"));
            if (abField == null) {
                abField = ReflectHelper.findFieldIfExists(profileObj.getClass(), "actionBar");
            }
            if (abField == null) return;
            abField.setAccessible(true);
            Object ab = abField.get(profileObj);
            if (ab == null) return;

            Class<?> clickCls = ClassLoad.getClass(ClassNames.ACTION_BAR_MENU_ON_ITEM_CLICK, Utils.classLoader, false);
            if (clickCls == null) return;

            Object listener = null;
            for (Field f : ab.getClass().getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && clickCls.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    listener = f.get(ab);
                    if (listener != null) break;
                }
            }
            if (listener == null) return;
            MENU_CLICK_TO_PROFILE.put(listener, new WeakReference<>(profileObj));

            Class<?> concrete = listener.getClass();
            if (HOOKED_CLICK_CLASSES.add(concrete)) {
                String onItemClickName = Obfuscate.getMethodName("ActionBar$ActionBarMenuOnItemClick", "onItemClick");
                Method m = ReflectHelper.findMethodInHierarchy(concrete, onItemClickName, int.class);
                if (m == null && !"onItemClick".equals(onItemClickName)) {
                    m = ReflectHelper.findMethodInHierarchy(concrete, "onItemClick", int.class);
                }
                if (m != null) {
                    HMethod.hookMethod(m, new BaseMethodHook() {
                        @Override
                        protected void beforeMethod(MethodHookParam param) {
                            if (param.args == null || param.args.length < 1
                                    || !(param.args[0] instanceof Integer)) {
                                return;
                            }
                            if ((Integer) param.args[0] != ID_PROFILE_CHECK_ONEWAY) return;
                            WeakReference<Object> profRef = MENU_CLICK_TO_PROFILE.get(param.thisObject);
                            Object prof = profRef != null ? profRef.get() : null;
                            if (prof == null) return;
                            param.setResult(null);
                            triggerCheckForProfile(prof);
                        }
                    });
                }
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void triggerCheckForProfile(Object profileObj) {
        try {
            ProfileActivity pa = new ProfileActivity(profileObj);
            long userId = pa.getUserId();
            if (userId <= 0L) return;

            int account = UserConfig.getSelectedAccount();
            MessagesController mc = MessagesController.getInstance(account);
            Object user = mc != null ? mc.getUser(userId) : null;
            if (user == null) return;

            ContactStatus status = inspectUser(user);
            Activity activity = Utils.getCurrentActivity();
            if (activity == null || activity.isFinishing()) return;

            if (status == ContactStatus.MUTUAL_CONTACT) {
                showInfoDialog(activity, Translator.get(Keys.OneWayContactMutual));
            } else if (status == ContactStatus.ONE_WAY_YOU_SAVED) {
                showInfoDialog(activity, Translator.get(Keys.OneWayContactOnlyYou));
            } else if (status == ContactStatus.NOT_IN_CONTACTS) {
                new UiDialog.Builder(activity)
                        .setTitle(Translator.get(Keys.OneWayContactNotSavedTitle))
                        .setMessage(Translator.get(Keys.OneWayContactNotSavedPrompt))
                        .setPositiveButton(Translator.get(Keys.OneWayContactProbeAction),
                                () -> runTemporaryContactProbe(activity, account, mc, user, userId))
                        .setNegativeButton(Translator.get(Keys.Cancel), null)
                        .show();
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static ContactStatus inspectUser(Object user) {
        boolean isSelf = MappedReflect.getBoolean(user, "TLRPC$User", "self");
        boolean isBot = MappedReflect.getBoolean(user, "TLRPC$User", "bot");
        boolean isDeleted = MappedReflect.getBoolean(user, "TLRPC$User", "deleted");
        boolean isContact = MappedReflect.getBoolean(user, "TLRPC$User", "contact");
        boolean isMutual = MappedReflect.getBoolean(user, "TLRPC$User", "mutual_contact");
        return classifyContactStatus(isSelf, isBot, isDeleted, isContact, isMutual);
    }

    private static void runTemporaryContactProbe(
            Activity activity, int account, MessagesController mc, Object user, long userId) {
        try {
            Class<?> addReqCls = ReflectHelper.findClassIfExists(
                    "org.telegram.tgnet.TLRPC$TL_contacts_addContact", Utils.classLoader);
            Class<?> delReqCls = ReflectHelper.findClassIfExists(
                    "org.telegram.tgnet.TLRPC$TL_contacts_deleteContacts", Utils.classLoader);
            if (addReqCls == null || delReqCls == null) {
                showInfoDialog(activity, Translator.get(Keys.OneWayContactProbeFailed));
                return;
            }
            Object inputUser = resolveInputUser(mc, user);
            if (inputUser == null) {
                showInfoDialog(activity, Translator.get(Keys.OneWayContactProbeFailed));
                return;
            }

            Object addReq = addReqCls.newInstance();
            String firstName = MappedReflect.getString(user, "TLRPC$User", "first_name");
            String lastName = MappedReflect.getString(user, "TLRPC$User", "last_name");
            setFieldIfPresent(addReq, "id", inputUser);
            setFieldIfPresent(addReq, "first_name", firstName != null ? firstName : ".");
            setFieldIfPresent(addReq, "last_name", lastName != null ? lastName : "");
            setFieldIfPresent(addReq, "phone", "");
            setBoolIfPresent(addReq, "add_phone_privacy_exception", false);

            ConnectionsManager cm = ConnectionsManager.getInstance(account);
            if (cm == null) {
                showInfoDialog(activity, Translator.get(Keys.OneWayContactProbeFailed));
                return;
            }

            cm.sendRequest(addReq, RequestDelegate.run((res, err) -> {
                boolean mutual = false;
                if (err == null && res != null) {
                    mutual = extractMutualFlagFromUpdates(res, userId);
                }
                // Immediately clean up the temporary contact entry
                try {
                    Object delReq = delReqCls.newInstance();
                    ArrayList<Object> ids = new ArrayList<>(1);
                    ids.add(inputUser);
                    setFieldIfPresent(delReq, "id", ids);
                    cm.sendRequest(delReq, RequestDelegate.run((r2, e2) -> {}));
                } catch (Throwable ignored) {}

                final boolean isMutualResult = mutual;
                final boolean failed = (err != null);
                AndroidUtilities.runOnUIThread(() -> {
                    if (activity.isFinishing()) return;
                    String msg = failed
                            ? Translator.get(Keys.OneWayContactProbeFailed)
                            : Translator.get(isMutualResult
                                    ? Keys.OneWayContactProbeMutual
                                    : Keys.OneWayContactProbeNo);
                    showInfoDialog(activity, msg);
                });
            }));
        } catch (Throwable t) {
            Logger.e(t);
            showInfoDialog(activity, Translator.get(Keys.OneWayContactProbeFailed));
        }
    }

    private static Object resolveInputUser(MessagesController mc, Object user) {
        if (mc == null || mc.getMessagesController() == null || user == null) return null;
        try {
            Object rawMc = mc.getMessagesController();
            String mapped = Obfuscate.getMethodName("MessagesController", "getInputUser");
            for (String name : new String[]{mapped, "getInputUser"}) {
                if (name == null || name.isEmpty()) continue;
                for (Method m : rawMc.getClass().getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers()) && name.equals(m.getName())
                            && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(user)) {
                        m.setAccessible(true);
                        return m.invoke(rawMc, user);
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static boolean extractMutualFlagFromUpdates(Object updatesObj, long targetUserId) {
        try {
            Field usersField = ReflectHelper.findFieldIfExists(updatesObj.getClass(), "users");
            if (usersField == null) return false;
            usersField.setAccessible(true);
            Object listObj = usersField.get(updatesObj);
            if (!(listObj instanceof List)) return false;
            for (Object u : (List<?>) listObj) {
                if (u == null) continue;
                long id = MappedReflect.getLong(u, "TLRPC$User", "id");
                if (id == targetUserId) {
                    return MappedReflect.getBoolean(u, "TLRPC$User", "mutual_contact");
                }
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private static void setFieldIfPresent(Object target, String name, Object val) {
        try {
            Field f = ReflectHelper.findFieldIfExists(target.getClass(), name);
            if (f != null) {
                f.setAccessible(true);
                f.set(target, val);
            }
        } catch (Throwable ignored) {}
    }

    private static void setBoolIfPresent(Object target, String name, boolean val) {
        try {
            Field f = ReflectHelper.findFieldIfExists(target.getClass(), name);
            if (f != null && f.getType() == boolean.class) {
                f.setAccessible(true);
                f.setBoolean(target, val);
            }
        } catch (Throwable ignored) {}
    }

    private static void showInfoDialog(Activity activity, String msg) {
        if (activity == null || activity.isFinishing()) return;
        new UiDialog.Builder(activity)
                .setTitle(Translator.get(Keys.CheckOneWayContact))
                .setMessage(msg)
                .setPositiveButton(Translator.get(Keys.Done), null)
                .show();
    }
}
