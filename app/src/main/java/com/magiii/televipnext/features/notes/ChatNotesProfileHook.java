package com.magiii.televipnext.features.notes;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.ImageView;
import android.widget.Toast;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.application.AndroidUtilities;
import com.magiii.televipnext.base.BaseMethodHook;
import com.magiii.televipnext.features.ui.ShowProfileIdDc;
import com.magiii.televipnext.hooks.HMethod;
import com.magiii.televipnext.language.Keys;
import com.magiii.televipnext.language.Translator;
import com.magiii.televipnext.logging.Logger;
import com.magiii.televipnext.obfuscate.Obfuscate;
import com.magiii.televipnext.settings.ui.ChatNoteEditorSheet;
import com.magiii.televipnext.utils.Utils;
import com.magiii.televipnext.vault.VaultDatabase;
import com.magiii.televipnext.vault.VaultModels.ChatNote;
import com.magiii.televipnext.virtuals.actionbar.Theme;
import com.magiii.televipnext.virtuals.messenger.LocalDialogCatalog;
import com.magiii.televipnext.virtuals.messenger.UserConfig;
import com.magiii.televipnext.virtuals.ui.ProfileActivity;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Injects an inline Private Note row into {@code ProfileActivity}'s Info Card when a note exists
 * for that user/group/channel. Reuses the 21/21 {@code ProfileActivity} mappings and coordinates
 * row insertions/removals symmetrically with {@link ShowProfileIdDc} and {@code HidePhone}.
 */
public final class ChatNotesProfileHook {

    private static final int VIEW_TYPE_TEXT_DETAIL = 2;
    private static final int VIEW_TYPE_ABOUT_LINK = 3;
    private static final int VIEW_TYPE_SHADOW = 7;
    private static final int VIEW_TYPE_VERSION = 14;
    private static final int VIEW_TYPE_TEXT_DETAIL_MULTILINE = 19;
    private static final int VIEW_TYPE_SHADOW_TEXT = 26;
    private static final int VIEW_TYPE_TEXT_DETAIL_MULTILINE_2 = 30;

    private static final int TAG_CHAT_NOTE_BOUND = 0x54564E50;
    private static final int TAG_ORIGINAL_BG = 0x54564E51;

    private static volatile boolean initialized = false;
    private static final Map<Object, Integer> NOTE_ROWS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Object, Boolean> ACTIVE_PROFILES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final ThreadLocal<Boolean> IN_SCAN = new ThreadLocal<>();

    private static Class<?> profileClass;
    private static Class<?> listAdapterClass;
    private static Class<?> textDetailCellClass;

    private static Field rowCountField;
    private static Field listAdapterField;
    private static Field[] rowFields;
    private static Field[] outerThisFields;
    private static volatile Field cachedViewHolderItemViewField;

    private static Method updateRowsMethod;
    private static Method getItemViewTypeMethod;
    private static Method setTextAndValueMethod;
    private static Method setImageMethod;
    private static boolean setImageTakesDesc;
    private static Method setImageClickListenerMethod;
    private static Field textDetailImageViewField;

    private ChatNotesProfileHook() {}

    public static void init() {
        if (initialized) return;
        try {
            profileClass = ClassLoad.getClass(ClassNames.PROFILE_ACTIVITY);
            listAdapterClass = ClassLoad.getClass(ClassNames.PROFILE_LIST_ADAPTER);
            textDetailCellClass = ClassLoad.getClass(ClassNames.TEXT_DETAIL_CELL);
            if (profileClass == null || listAdapterClass == null || textDetailCellClass == null) {
                return;
            }

            String updRowsName = Obfuscate.getMethodName("ProfileActivity", "updateRowsIds");
            String rowCountName = Obfuscate.getFieldName("ProfileActivity", "rowCount");
            String listAdapterFieldName = Obfuscate.getFieldName("ProfileActivity", "listAdapter");
            String rowFieldsStr = Obfuscate.getFieldName("ProfileActivity", "rowFields");
            String outerThisStr = Obfuscate.getFieldName("ProfileActivity$ListAdapter", "this$0");

            String getTypeName = Obfuscate.getMethodName("ProfileActivity$ListAdapter", "getItemViewType");
            String onBindName = Obfuscate.getMethodName("ProfileActivity$ListAdapter", "onBindViewHolder");
            String isEnabledName = Obfuscate.getMethodName("ProfileActivity$ListAdapter", "isEnabled");

            String setTvName = Obfuscate.getMethodName("TextDetailCell", "setTextAndValue");
            String setImg1Name = Obfuscate.getMethodName("TextDetailCell", "setImage1");
            String setImg2Name = Obfuscate.getMethodName("TextDetailCell", "setImage2");
            String setImgClkName = Obfuscate.getMethodName("TextDetailCell", "setImageClickListener");
            String imgFieldName = Obfuscate.getFieldName("TextDetailCell", "imageView");

            rowCountField = ReflectHelper.findFieldIfExists(profileClass, rowCountName);
            listAdapterField = ReflectHelper.findFieldIfExists(profileClass, listAdapterFieldName);
            updateRowsMethod = ReflectHelper.findMethodExactIfExists(profileClass, updRowsName);

            getItemViewTypeMethod = ReflectHelper.findMethodExactIfExists(listAdapterClass, getTypeName, int.class);
            setTextAndValueMethod = ReflectHelper.findMethodExactIfExists(
                    textDetailCellClass, setTvName, CharSequence.class, CharSequence.class, boolean.class);
            setImageClickListenerMethod = ReflectHelper.findMethodExactIfExists(
                    textDetailCellClass, setImgClkName, View.OnClickListener.class);
            textDetailImageViewField = ReflectHelper.findFieldIfExists(textDetailCellClass, imgFieldName);
            if (textDetailImageViewField == null) {
                for (Field cf : textDetailCellClass.getDeclaredFields()) {
                    if (cf.getType() == ImageView.class) {
                        textDetailImageViewField = cf;
                        break;
                    }
                }
            }

            if (setImg2Name != null && !"setImage2".equals(setImg2Name)) {
                setImageMethod = ReflectHelper.findMethodExactIfExists(
                        textDetailCellClass, setImg2Name, Drawable.class, CharSequence.class);
                if (setImageMethod == null) {
                    setImageMethod = ReflectHelper.findMethodExactIfExists(
                            textDetailCellClass, setImg2Name, Drawable.class, String.class);
                }
                if (setImageMethod != null) setImageTakesDesc = true;
            }
            if (setImageMethod == null && setImg1Name != null) {
                String name = "setImage1".equals(setImg1Name) ? "setImage" : setImg1Name;
                setImageMethod = ReflectHelper.findMethodExactIfExists(textDetailCellClass, name, Drawable.class);
                setImageTakesDesc = false;
            }
            if (setImageMethod == null) {
                setImageMethod = ReflectHelper.findMethodExactIfExists(
                        textDetailCellClass, "setImage", Drawable.class, CharSequence.class);
                if (setImageMethod != null) {
                    setImageTakesDesc = true;
                } else {
                    setImageMethod = ReflectHelper.findMethodExactIfExists(
                            textDetailCellClass, "setImage", Drawable.class);
                    setImageTakesDesc = false;
                }
            }

            rowFields = resolveRowFields(profileClass, rowFieldsStr);
            outerThisFields = resolveFieldsByCsv(listAdapterClass, outerThisStr);

            Method onBindMethod = findMethodByNameAndSuffixParam(listAdapterClass, onBindName, int.class);
            Method isEnabledMethod = findSingleRefParamMethod(listAdapterClass, isEnabledName, boolean.class);

            if (updateRowsMethod == null || rowCountField == null || listAdapterField == null
                    || rowFields.length == 0 || outerThisFields.length == 0
                    || getItemViewTypeMethod == null || onBindMethod == null
                    || setTextAndValueMethod == null) {
                return;
            }

            updateRowsMethod.setAccessible(true);
            rowCountField.setAccessible(true);
            listAdapterField.setAccessible(true);
            getItemViewTypeMethod.setAccessible(true);
            setTextAndValueMethod.setAccessible(true);
            if (setImageMethod != null) setImageMethod.setAccessible(true);
            if (setImageClickListenerMethod != null) setImageClickListenerMethod.setAccessible(true);
            if (textDetailImageViewField != null) textDetailImageViewField.setAccessible(true);

            initialized = true;

            HMethod.hookMethod(updateRowsMethod, new BaseMethodHook() {
                @Override
                protected void afterMethod(MethodHookParam param) {
                    onAfterUpdateRowsIds(param.thisObject);
                }
            });

            HMethod.hookMethod(getItemViewTypeMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    if (Boolean.TRUE.equals(IN_SCAN.get())) return;
                    Object profileObj = resolveProfileObj(param.thisObject);
                    Integer noteRow = getNoteRow(profileObj);
                    if (noteRow != null && param.args != null && param.args.length > 0
                            && param.args[0] instanceof Integer && ((Integer) param.args[0]) == noteRow.intValue()) {
                        param.setResult(VIEW_TYPE_TEXT_DETAIL);
                    }
                }
            });

            if (isEnabledMethod != null) {
                HMethod.hookMethod(isEnabledMethod, new BaseMethodHook() {
                    @Override
                    protected void beforeMethod(MethodHookParam param) {
                        Object profileObj = resolveProfileObj(param.thisObject);
                        Integer noteRow = getNoteRow(profileObj);
                        if (noteRow == null || param.args == null || param.args.length == 0) return;
                        View itemView = extractHolderItemView(param.args[0]);
                        if (itemView != null && Boolean.TRUE.equals(itemView.getTag(TAG_CHAT_NOTE_BOUND))
                                && itemView.getTag() instanceof Integer
                                && ((Integer) itemView.getTag()) == noteRow.intValue()) {
                            param.setResult(Boolean.TRUE);
                        }
                    }
                });
            }

            HMethod.hookMethod(onBindMethod, new BaseMethodHook() {
                @Override
                protected void beforeMethod(MethodHookParam param) {
                    Object profileObj = resolveProfileObj(param.thisObject);
                    if (profileObj == null || param.args == null || param.args.length < 2) return;

                    View itemView = extractHolderItemView(param.args[0]);
                    int pos = (int) param.args[1];
                    Integer noteRow = getNoteRow(profileObj);

                    if (noteRow == null || pos != noteRow) {
                        cleanupRecycledCell(itemView);
                        return;
                    }
                    if (itemView == null || !textDetailCellClass.isInstance(itemView)) {
                        return;
                    }

                    bindNoteCell(profileObj, itemView, pos);
                    param.setResult(null);
                }
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public static void onRowRemoved(Object profileObj, int removedPos) {
        if (profileObj == null || removedPos < 0) return;
        synchronized (NOTE_ROWS) {
            Integer noteRow = NOTE_ROWS.get(profileObj);
            if (noteRow != null && noteRow > removedPos) {
                NOTE_ROWS.put(profileObj, noteRow - 1);
            }
        }
    }

    public static void onRowInserted(Object profileObj, int insertPos) {
        if (profileObj == null || insertPos < 0) return;
        synchronized (NOTE_ROWS) {
            Integer noteRow = NOTE_ROWS.get(profileObj);
            if (noteRow != null && noteRow >= insertPos) {
                NOTE_ROWS.put(profileObj, noteRow + 1);
            }
        }
    }

    public static void refreshVisibleProfiles() {
        if (!initialized || updateRowsMethod == null) return;
        AndroidUtilities.runOnUIThread(() -> {
            List<Object> profiles;
            synchronized (ACTIVE_PROFILES) {
                profiles = new ArrayList<>(ACTIVE_PROFILES.keySet());
            }
            for (Object profileObj : profiles) {
                if (profileObj == null) continue;
                try {
                    updateRowsMethod.invoke(profileObj);
                    Object adapter = listAdapterField.get(profileObj);
                    if (adapter != null) {
                        Method notify = ReflectHelper.findMethodInHierarchy(adapter.getClass(), "notifyDataSetChanged");
                        if (notify != null) {
                            notify.setAccessible(true);
                            notify.invoke(adapter);
                        }
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    private static void onAfterUpdateRowsIds(Object profileObj) {
        if (profileObj == null) return;
        ACTIVE_PROFILES.put(profileObj, Boolean.TRUE);
        setNoteRow(profileObj, null);
        try {
            long dialogId = resolveProfileDialogId(profileObj);
            if (dialogId == 0L) return;
            int account = resolveProfileAccount(profileObj);
            if (com.magiii.televipnext.core.privacy.PrivacyContext.isConcealedDialog(account, dialogId)) {
                return;
            }
            ChatNote note = VaultDatabase.getNoteFast(account, dialogId);
            if (note == null || note.noteText.trim().isEmpty()) {
                return;
            }

            Object adapter = listAdapterField.get(profileObj);
            int rc = rowCountField.getInt(profileObj);
            if (adapter == null || rc <= 0) return;

            int infoSectionPos = -1;
            int lastInfoPos = -1;
            int firstShadowAfterInfo = -1;

            IN_SCAN.set(Boolean.TRUE);
            try {
                for (int i = 0; i < rc; i++) {
                    int vt = (int) getItemViewTypeMethod.invoke(adapter, i);
                    if (vt == VIEW_TYPE_VERSION) {
                        // Never inject into Settings screen
                        return;
                    }
                    if (infoSectionPos < 0) {
                        if (vt == VIEW_TYPE_SHADOW_TEXT) {
                            infoSectionPos = i;
                        } else if (vt == VIEW_TYPE_TEXT_DETAIL
                                || vt == VIEW_TYPE_ABOUT_LINK
                                || vt == VIEW_TYPE_TEXT_DETAIL_MULTILINE
                                || vt == VIEW_TYPE_TEXT_DETAIL_MULTILINE_2) {
                            lastInfoPos = i;
                        } else if (vt == VIEW_TYPE_SHADOW && lastInfoPos >= 0 && firstShadowAfterInfo < 0) {
                            firstShadowAfterInfo = i;
                        }
                    }
                }
                if (infoSectionPos < 0) {
                    infoSectionPos = firstShadowAfterInfo;
                }
                if (infoSectionPos < 0) return;
            } finally {
                IN_SCAN.remove();
            }

            int insertPos = lastInfoPos >= 0 ? (lastInfoPos + 1) : infoSectionPos;
            for (Field f : rowFields) {
                int val = f.getInt(profileObj);
                if (val >= insertPos) {
                    f.setInt(profileObj, val + 1);
                }
            }
            rowCountField.setInt(profileObj, rc + 1);
            setNoteRow(profileObj, insertPos);
            ShowProfileIdDc.onRowInserted(profileObj, insertPos);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void bindNoteCell(Object profileObj, View itemView, int pos) {
        try {
            final long dialogId = resolveProfileDialogId(profileObj);
            final int account = resolveProfileAccount(profileObj);
            final ChatNote note = VaultDatabase.getNoteFast(account, dialogId);
            if (note == null) return;

            String preview = formatSingleLinePreview(note.noteText, 120);
            String label = note.pinned
                    ? ("\uD83D\uDCCC " + Translator.get(Keys.PrivateChatNote))
                    : Translator.get(Keys.PrivateChatNote);

            setTextAndValueMethod.invoke(itemView, preview, label, false);

            if (setImageMethod != null) {
                int accent = Theme.isLight() ? Color.rgb(0, 122, 255) : Color.rgb(100, 181, 246);
                Drawable icon = new NoteIconDrawable(itemView.getContext(), accent);
                if (setImageTakesDesc) {
                    setImageMethod.invoke(itemView, icon, Translator.get(Keys.PrivateChatNote));
                } else {
                    setImageMethod.invoke(itemView, icon);
                }
                if (setImageClickListenerMethod != null) {
                    setImageClickListenerMethod.invoke(itemView, (View.OnClickListener) v ->
                            openEditorFromProfile(v.getContext(), account, dialogId, note.dialogTitle));
                }
            }

            itemView.setTag(pos);
            itemView.setTag(TAG_CHAT_NOTE_BOUND, Boolean.TRUE);
            applySelectableBackground(itemView);

            itemView.setOnClickListener(v ->
                    openEditorFromProfile(v.getContext(), account, dialogId, note.dialogTitle));
            itemView.setOnLongClickListener(v -> {
                copyNoteWithFeedback(v, note.noteText);
                return true;
            });
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private static void openEditorFromProfile(Context ctx, int account, long dialogId, String savedTitle) {
        Activity act = ctx instanceof Activity ? (Activity) ctx : Utils.getCurrentActivity();
        if (act == null || act.isFinishing()) return;
        String title = (savedTitle != null && !savedTitle.trim().isEmpty())
                ? savedTitle : LocalDialogCatalog.resolvePeerTitle(dialogId);
        ChatNoteEditorSheet.show(act, account, dialogId, title, () -> {
            refreshVisibleProfiles();
            ChatNotesHooks.refreshAllBanners();
        });
    }

    private static void copyNoteWithFeedback(View view, String text) {
        try {
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            ClipboardManager cm = (ClipboardManager) view.getContext().getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("private_note", text));
                Toast.makeText(view.getContext(), Translator.get(Keys.ChatNoteCopied), Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable ignored) {}
    }

    private static void cleanupRecycledCell(View itemView) {
        if (itemView == null || !Boolean.TRUE.equals(itemView.getTag(TAG_CHAT_NOTE_BOUND))) return;
        itemView.setTag(TAG_CHAT_NOTE_BOUND, null);
        itemView.setOnClickListener(null);
        itemView.setOnLongClickListener(null);
        itemView.setClickable(false);
        itemView.setLongClickable(false);
        Object origBg = itemView.getTag(TAG_ORIGINAL_BG);
        if (origBg instanceof Drawable) {
            itemView.setBackground((Drawable) origBg);
        }
        itemView.setTag(TAG_ORIGINAL_BG, null);
    }

    private static void applySelectableBackground(View view) {
        try {
            if (view.getTag(TAG_ORIGINAL_BG) == null && view.getBackground() != null) {
                view.setTag(TAG_ORIGINAL_BG, view.getBackground());
            }
            TypedArray ta = view.getContext().obtainStyledAttributes(
                    new int[]{android.R.attr.selectableItemBackground});
            Drawable bg = ta.getDrawable(0);
            ta.recycle();
            if (bg != null) view.setBackground(bg);
        } catch (Throwable ignored) {}
    }

    public static String formatSingleLinePreview(String text, int maxChars) {
        if (text == null) return "";
        String single = text.replace('\r', ' ').replace('\n', ' ').replaceAll("\\s+", " ").trim();
        if (single.length() <= maxChars) return single;
        return single.substring(0, Math.max(1, maxChars - 1)).trim() + "\u2026";
    }

    private static long resolveProfileDialogId(Object profileObj) {
        ProfileActivity pa = new ProfileActivity(profileObj);
        long userId = pa.getUserId();
        if (userId != 0L) return userId;
        long chatId = pa.getChatId();
        if (chatId != 0L) return -Math.abs(chatId);
        return 0L;
    }

    private static int resolveProfileAccount(Object profileObj) {
        try {
            String fld = Obfuscate.getFieldName("BaseFragment", "currentAccount");
            if (ReflectHelper.findFieldIfExists(profileObj.getClass(), fld) != null) {
                return ReflectHelper.getIntField(profileObj, fld);
            }
            if (ReflectHelper.findFieldIfExists(profileObj.getClass(), "currentAccount") != null) {
                return ReflectHelper.getIntField(profileObj, "currentAccount");
            }
        } catch (Throwable ignored) {}
        return UserConfig.getSelectedAccount();
    }

    private static Integer getNoteRow(Object profileObj) {
        return profileObj != null ? NOTE_ROWS.get(profileObj) : null;
    }

    private static void setNoteRow(Object profileObj, Integer row) {
        if (profileObj == null) return;
        if (row == null) NOTE_ROWS.remove(profileObj);
        else NOTE_ROWS.put(profileObj, row);
    }

    private static Object resolveProfileObj(Object adapterObj) {
        if (adapterObj == null || outerThisFields == null) return null;
        for (Field f : outerThisFields) {
            try {
                Object val = f.get(adapterObj);
                if (val != null && profileClass.isInstance(val)) return val;
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static View extractHolderItemView(Object holder) {
        if (holder == null) return null;
        try {
            Field f = cachedViewHolderItemViewField;
            if (f != null && f.getDeclaringClass().isInstance(holder)) {
                Object v = f.get(holder);
                return v instanceof View ? (View) v : null;
            }
            for (Class<?> c = holder.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field df : c.getDeclaredFields()) {
                    if (!Modifier.isStatic(df.getModifiers()) && df.getType() == View.class) {
                        df.setAccessible(true);
                        cachedViewHolderItemViewField = df;
                        Object v = df.get(holder);
                        return v instanceof View ? (View) v : null;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static Field[] resolveRowFields(Class<?> profileCls, String csv) {
        List<Field> out = new ArrayList<>();
        if (csv != null && !csv.isEmpty() && !"rowFields".equals(csv)) {
            for (String n : csv.split(",")) {
                String t = n.trim();
                if (t.isEmpty()) continue;
                Field f = ReflectHelper.findFieldIfExists(profileCls, t);
                if (f != null && f.getType() == int.class) {
                    f.setAccessible(true);
                    out.add(f);
                }
            }
        }
        if (out.isEmpty()) {
            Field[] fallback = ShowProfileIdDc.resolveUnobfuscatedProfileRowFields(profileCls);
            if (fallback != null) {
                for (Field f : fallback) {
                    f.setAccessible(true);
                    out.add(f);
                }
            }
        }
        return out.toArray(new Field[0]);
    }

    private static Field[] resolveFieldsByCsv(Class<?> cls, String csv) {
        List<Field> out = new ArrayList<>();
        if (csv != null && !csv.isEmpty()) {
            for (String n : csv.split(",")) {
                String t = n.trim();
                if (t.isEmpty()) continue;
                Field f = ReflectHelper.findFieldIfExists(cls, t);
                if (f != null) {
                    f.setAccessible(true);
                    out.add(f);
                }
            }
        }
        if (out.isEmpty()) {
            for (Field f : cls.getDeclaredFields()) {
                if (!Modifier.isStatic(f.getModifiers()) && profileClass.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    out.add(f);
                }
            }
        }
        return out.toArray(new Field[0]);
    }

    private static Method findMethodByNameAndSuffixParam(Class<?> cls, String name, Class<?> lastParam) {
        if (cls == null || name == null) return null;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getName().equals(name) && p.length == 2 && p[1] == lastParam) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    private static Method findSingleRefParamMethod(Class<?> cls, String name, Class<?> retType) {
        if (cls == null || name == null) return null;
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                Class<?>[] p = m.getParameterTypes();
                if (m.getName().equals(name) && p.length == 1 && !p[0].isPrimitive() && m.getReturnType() == retType) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }

    private static final class NoteIconDrawable extends Drawable {
        private final int sizePx;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        NoteIconDrawable(Context ctx, int color) {
            float d = ctx.getResources().getDisplayMetrics().density;
            this.sizePx = Math.round(24f * d);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f * d);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
        }

        @Override
        public void draw(Canvas canvas) {
            float w = getBounds().width() > 0 ? getBounds().width() : sizePx;
            float h = getBounds().height() > 0 ? getBounds().height() : sizePx;
            float s = Math.min(w, h);
            float ox = getBounds().left + (w - s) * 0.5f;
            float oy = getBounds().top + (h - s) * 0.5f;
            rect.set(ox + s * 0.18f, oy + s * 0.14f, ox + s * 0.82f, oy + s * 0.86f);
            canvas.drawRoundRect(rect, s * 0.12f, s * 0.12f, paint);
            canvas.drawLine(ox + s * 0.32f, oy + s * 0.38f, ox + s * 0.68f, oy + s * 0.38f, paint);
            canvas.drawLine(ox + s * 0.32f, oy + s * 0.54f, ox + s * 0.68f, oy + s * 0.54f, paint);
            canvas.drawLine(ox + s * 0.32f, oy + s * 0.70f, ox + s * 0.54f, oy + s * 0.70f, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter colorFilter) { paint.setColorFilter(colorFilter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public int getIntrinsicWidth() { return sizePx; }
        @Override public int getIntrinsicHeight() { return sizePx; }
    }
}
