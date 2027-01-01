package com.magiii.televipnext.telegram.obfuscate.auto.core;

import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.obfuscate.auto.MappingContext;

import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.telegram.obfuscate.MappingKeys;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetCoreResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetConstructorResolver;
import com.magiii.televipnext.telegram.obfuscate.auto.tgnet.TgnetStorageResolver;

/**
 * Resolves BaseController subclasses: UserConfig, MessagesStorage, MessagesController, ContactsController,
 * FileLoader, NotificationsController, DownloadController, SendMessagesHelper, VoIPHelper, and TranslateController.
 */
public final class ControllersResolver {

    private ControllersResolver() {}

    public static final class ControllerTargets {
        public final String userConfigDesc;
        public final String msgStorageDesc;
        public final String msgCtrlDesc;
        public final String tlObjectDesc;
        public final String sponsoredReqDescHint;
        final boolean tgnetObfuscated;
        public final String[] deleteMessagesParamDescs;

        public ControllerTargets(
                String userConfigDesc,
                String msgStorageDesc,
                String msgCtrlDesc,
                String tlObjectDesc,
                String sponsoredReqDescHint,
                boolean tgnetObfuscated,
                String[] deleteMessagesParamDescs) {
            this.userConfigDesc = userConfigDesc;
            this.msgStorageDesc = msgStorageDesc;
            this.msgCtrlDesc = msgCtrlDesc;
            this.tlObjectDesc = tlObjectDesc;
            this.sponsoredReqDescHint = sponsoredReqDescHint;
            this.tgnetObfuscated = tgnetObfuscated;
            this.deleteMessagesParamDescs = deleteMessagesParamDescs;
        }
    }

    public static ControllerTargets resolveControllers(
            MappingContext ctx,
            DexScanner scanner,
            String baseControllerDesc,
            String baseFragmentDesc,
            String msgObjDesc,
            String chatActDesc) {
        String tlMsgRawDesc = DexScanner.javaToDesc(ClassNames.MESSAGE);
        boolean tgnetObfuscated = !MappingContext.hasClass(scanner, tlMsgRawDesc)
                || !MappingContext.hasFieldNamed(scanner, tlMsgRawDesc, "id")
                || !MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_OBJECT))
                || !MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_UPDATE_DELETE_MESSAGES));
        boolean tlMethodsMoved = !MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_ACCOUNT_UPDATE_STATUS))
                || !MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_MESSAGES_READ_HISTORY))
                || !MappingContext.hasClass(scanner, DexScanner.javaToDesc(ClassNames.TL_MESSAGES_GET_DIALOGS));
        String tlObjectDescEarly = TgnetCoreResolver.extractConnectionsManagerTypes(ctx, scanner);
        if (tgnetObfuscated) {
            TgnetCoreResolver.resolveObfuscatedTgnetBase(ctx, scanner, msgObjDesc, chatActDesc);
            NoForwardsResolver.resolveObfuscatedNoForwardsMethods(ctx, scanner, msgObjDesc, chatActDesc);
        }
        String tlObjectDesc = ctx.resolvedDescOrRaw(ClassNames.TL_OBJECT);
        if (tlObjectDescEarly != null && DexScanner.javaToDesc(ClassNames.TL_OBJECT).equals(tlObjectDesc)) {
            tlObjectDesc = tlObjectDescEarly;
        }
        String sponsoredReqDescHint = null;
        if (tgnetObfuscated || tlMethodsMoved) {
            sponsoredReqDescHint = TgnetConstructorResolver.resolveObfuscatedTgnetConstructors(ctx, scanner, tlObjectDesc);
        }
        if (!ctx.fieldMap.containsKey("TLRPC$TL_updateDialogFilterOrder#order")) {
            String updOrdDesc = ctx.resolvedDescOrRaw(ClassNames.TL_UPDATE_DIALOG_FILTER_ORDER);
            if (updOrdDesc != null && MappingContext.hasClass(scanner, updOrdDesc)) {
                if (!ctx.classMap.containsKey(ClassNames.TL_UPDATE_DIALOG_FILTER_ORDER)) {
                    ctx.addClass(ClassNames.TL_UPDATE_DIALOG_FILTER_ORDER, updOrdDesc);
                }
                String ordField = MappingContext.hasFieldNamed(scanner, updOrdDesc, "order")
                        ? "order"
                        : scanner.findSingleField(updOrdDesc, false, "Ljava/util/ArrayList;");
                if (ordField != null) {
                    ctx.addField("TLRPC$TL_updateDialogFilterOrder", "order", ordField);
                }
            }
        }

        resolveNagramExtendedAccounts(ctx, scanner);

        String userConfigDesc = null;
        String msgStorageDesc = null;
        String msgCtrlDesc = null;

        if (baseControllerDesc != null) {
            String bcAcc = MappingContext.hasFieldNamed(scanner, baseControllerDesc, MappingKeys.FIELD_CURRENT_ACCOUNT)
                    ? MappingKeys.FIELD_CURRENT_ACCOUNT
                    : scanner.findSingleField(baseControllerDesc, false, "I");
            if (bcAcc != null) {
                ctx.addField(MappingKeys.OWNER_BASE_CONTROLLER, MappingKeys.FIELD_CURRENT_ACCOUNT, bcAcc);
            }
            String tlEncChatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_ENCRYPTED_CHAT);
            String tlMessageDesc = ctx.resolvedDescOrRaw(ClassNames.MESSAGE);

            userConfigDesc = resolveUserConfig(ctx, scanner, baseControllerDesc, baseFragmentDesc, tlObjectDesc, tgnetObfuscated);
            msgStorageDesc = resolveMessagesStorage(ctx, scanner, baseControllerDesc, tlObjectDesc);
            String[][] deleteParamsHolder = new String[1][];
            msgCtrlDesc = resolveMessagesController(
                    ctx, scanner, baseControllerDesc, msgStorageDesc, chatActDesc,
                    tlObjectDesc, tlEncChatDesc, tgnetObfuscated, deleteParamsHolder);
            resolveMarkMessageContentAsRead(ctx, scanner, msgCtrlDesc, msgObjDesc);
            resolveMarkSubCountersAsRead(ctx, scanner, msgCtrlDesc);
            resolveBulkMarkReadMethods(ctx, scanner, msgCtrlDesc);
            resolveFileLoader(ctx, scanner, baseControllerDesc, tlMessageDesc, tlObjectDesc);

            MediaResolver.resolveSendMessagesHelper(ctx, scanner, baseControllerDesc);
            SystemHooksResolver.resolveVoIPHelper(ctx, scanner);

            resolveNotificationsController(ctx, scanner, baseControllerDesc);
            resolveDownloadController(ctx, scanner, baseControllerDesc, msgObjDesc, tlMessageDesc);
            TranslateResolver.resolveTranslateController(
                    ctx, scanner, baseControllerDesc, msgObjDesc, userConfigDesc);
            return new ControllerTargets(
                    userConfigDesc, msgStorageDesc, msgCtrlDesc, tlObjectDesc,
                    sponsoredReqDescHint, tgnetObfuscated, deleteParamsHolder[0]);
        }

        return new ControllerTargets(
                userConfigDesc, msgStorageDesc, msgCtrlDesc, tlObjectDesc, sponsoredReqDescHint, tgnetObfuscated, null);
    }

    private static String resolveUserConfig(
            MappingContext ctx,
            DexScanner scanner,
            String baseControllerDesc,
            String baseFragmentDesc,
            String tlObjectDesc,
            boolean tgnetObfuscated) {
        String userConfigDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", baseControllerDesc, "userconfing");
        if (userConfigDesc == null) {
            userConfigDesc = MappingContext.findClassByStringsWithFallback(
                    scanner, "Lorg/telegram/messenger/", baseControllerDesc, "userconfig");
        }
        if (userConfigDesc == null) return null;

        ctx.addClass(ClassNames.USER_CONFIG, userConfigDesc);
        if (baseFragmentDesc != null) {
            String bfGetUc = scanner.findSingleMethod(baseFragmentDesc, false, userConfigDesc);
            ctx.addMethod("BaseFragment", "getUserConfig", bfGetUc);
            if (MappingContext.hasFieldNamed(scanner, baseFragmentDesc, "currentAccount")) {
                ctx.addField("BaseFragment", "currentAccount", "currentAccount");
            } else if (bfGetUc != null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        baseFragmentDesc, bfGetUc, new String[0], baseFragmentDesc)) {
                    if ("I".equals(rf.typeDesc)) {
                        ctx.addField("BaseFragment", "currentAccount", rf.name);
                        break;
                    }
                }
            }
        }
        String getInstName = scanner.findSingleMethod(userConfigDesc, true, userConfigDesc, "I");
        ctx.addMethod(MappingKeys.OWNER_USER_CONFIG, MappingKeys.METHOD_GET_INSTANCE, getInstName);
        String instField = resolveUserConfigInstanceField(scanner, userConfigDesc, getInstName);
        if (instField == null) {
            instField = resolveCustomUserConfigInstanceField(ctx, scanner, userConfigDesc, getInstName);
        }
        ctx.addField(MappingKeys.OWNER_USER_CONFIG, MappingKeys.FIELD_INSTANCE, instField);
        String selectedAccField = resolveSelectedAccountField(
                scanner, userConfigDesc, getInstName);
        ctx.addField("UserConfig", "selectedAccount", selectedAccField);
        if (tgnetObfuscated && tlObjectDesc != null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
                if (!m.isStatic && m.paramDescs.length == 0
                        && scanner.isSubclassOf(m.returnDesc, tlObjectDesc)
                        && scanner.getFields(m.returnDesc).size() >= 40) {
                    ctx.addClass(ClassNames.TLRPC_USER, m.returnDesc);
                    ctx.addMethod("UserConfig", "getCurrentUser", m.name);
                    break;
                }
            }
        } else {
            ctx.addMethod("UserConfig", "getCurrentUser",
                    scanner.findSingleMethod(userConfigDesc, false, DexScanner.javaToDesc(ClassNames.TLRPC_USER)));
        }
        if (tgnetObfuscated && ctx.classMap.containsKey(ClassNames.TLRPC_USER)
                && ctx.classMap.containsKey(ClassNames.TLRPC_USER_STATUS)) {
            String resolvedUserDesc = DexScanner.javaToDesc(ctx.classMap.get(ClassNames.TLRPC_USER));
            String resolvedStatusDesc = DexScanner.javaToDesc(ctx.classMap.get(ClassNames.TLRPC_USER_STATUS));
            if (!MappingContext.hasFieldNamed(scanner, resolvedUserDesc, "status")) {
                String stFld = scanner.findSingleField(resolvedUserDesc, false, resolvedStatusDesc);
                if (stFld != null) {
                    ctx.addField("TLRPC$User", "status", stFld);
                }
            }
        }
        ctx.addMethod("UserConfig", "getClientUserId", scanner.findSingleMethod(userConfigDesc, false, "J"));
        for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
            if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0 && m.readsFieldNamed("premium")) {
                ctx.addMethod("UserConfig", "isPremium", m.name);
                break;
            }
        }
        if (!ctx.methodMap.containsKey("UserConfig#isPremium")) {
            String tlUserDescForPrem = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
            for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 0) {
                    boolean readsUserField = false;
                    boolean readsLockObj = false;
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            userConfigDesc, m.name, new String[0], null)) {
                        if (tlUserDescForPrem.equals(rf.typeDesc)) readsUserField = true;
                        else if ("Ljava/lang/Object;".equals(rf.typeDesc)) readsLockObj = true;
                    }
                    if (readsUserField && !readsLockObj) {
                        ctx.addMethod("UserConfig", "isPremium", m.name);
                        break;
                    }
                }
            }
        }
        String isPremResolved = ctx.methodMap.getOrDefault("UserConfig#isPremium", "isPremium");
        String hasPremOnAccounts = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
            if (!m.isStatic || !"Z".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            if ("hasPremiumOnAccounts".equals(m.name)) {
                hasPremOnAccounts = m.name;
                break;
            }
            if (hasPremOnAccounts == null) {
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        userConfigDesc, m.name, m.paramDescs, userConfigDesc)) {
                    if (isPremResolved.equals(mr.name) && mr.paramDescs.length == 0 && "Z".equals(mr.returnDesc)) {
                        hasPremOnAccounts = m.name;
                        break;
                    }
                }
            }
        }
        if (hasPremOnAccounts != null) {
            ctx.addMethod("UserConfig", "hasPremiumOnAccounts", hasPremOnAccounts);
        }
        String resolvedUserDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
        if (!MappingContext.hasFieldNamed(scanner, resolvedUserDesc, "phone")) {
            TgnetCoreResolver.resolveUserStringFields(ctx, scanner, resolvedUserDesc);
        }
        TgnetCoreResolver.resolveUserContactFields(ctx, scanner, resolvedUserDesc);
        return userConfigDesc;
    }

    private static String resolveMessagesStorage(
            MappingContext ctx, DexScanner scanner, String baseControllerDesc, String tlObjectDesc) {
        String msgStorageDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", baseControllerDesc, "DELETE FROM media_counts_v2");
        if (msgStorageDesc == null) return null;

        ctx.addClass(ClassNames.MESSAGES_STORAGE, msgStorageDesc);
        ctx.addMethod("MessagesStorage", "getInstance",
                MappingContext.hasMethodNamed(scanner, msgStorageDesc, "getInstance")
                        ? "getInstance"
                        : scanner.findSingleMethod(msgStorageDesc, true, msgStorageDesc, "I"));
        String dbField = MessagesStorageResolver.resolveMessagesStorageDatabaseField(scanner, msgStorageDesc);
        if (dbField != null) {
            ctx.addField("MessagesStorage", "database", dbField);
        }
        String getDbMethod = MappingContext.hasMethodNamed(scanner, msgStorageDesc, "getDatabase")
                ? "getDatabase"
                : scanner.findSingleMethod(msgStorageDesc, false, "Lorg/telegram/SQLite/SQLiteDatabase;");
        if (getDbMethod != null || dbField == null) {
            ctx.addMethod("MessagesStorage", "getDatabase", getDbMethod);
        }
        String markDel = MappingContext.hasMethodNamed(scanner, msgStorageDesc, "markMessagesAsDeleted")
                ? "markMessagesAsDeleted"
                : scanner.findSingleMethod(msgStorageDesc, false, "Ljava/util/ArrayList;",
                        "J", "Ljava/util/ArrayList;", "Z", "Z", "I", "I");
        if (markDel == null) {
            markDel = scanner.findSingleMethod(msgStorageDesc, false, "Ljava/util/ArrayList;",
                    "J", "Ljava/util/ArrayList;", "Z", "Z", "I", "I", "Ljava/util/ArrayList;");
        }
        ctx.addMethod("MessagesStorage", "markMessagesAsDeleted", markDel);
        String updDialogs = resolveUpdateDialogsWithDeletedMessages(scanner, msgStorageDesc);
        if (updDialogs != null) {
            ctx.addMethod("MessagesStorage", "updateDialogsWithDeletedMessages", updDialogs);
        }
        String markMaxId = resolveMarkMessagesAsDeletedMaxId(scanner, msgStorageDesc);
        if (markMaxId != null) {
            ctx.addMethod("MessagesStorage", "markMessagesAsDeletedMaxId", markMaxId);
        }
        MessagesStorageResolver.resolveMessagesStorageSecretMediaCleanup(ctx, scanner, msgStorageDesc);

        String tlMsgsDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_MESSAGES);
        DexScanner.MethodInfo bestPutMsgs = null;
        boolean rawPutMsgs = false;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            if (!m.isStatic && "V".equals(m.returnDesc) && !m.name.startsWith("lambda$")) {
                for (String p : m.paramDescs) {
                    if (tlMsgsDesc.equals(p)) {
                        if ("putMessages".equals(m.name)) {
                            bestPutMsgs = m;
                            rawPutMsgs = true;
                            break;
                        }
                        if (!rawPutMsgs && (bestPutMsgs == null || m.getInsnsSize() > bestPutMsgs.getInsnsSize())) {
                            bestPutMsgs = m;
                        }
                        break;
                    }
                }
            }
        }
        if (bestPutMsgs != null) {
            ctx.addMethod("MessagesStorage", "putMessages", bestPutMsgs.name);
            String resolvedTlMsgsDesc = tlMsgsDesc;
            if (!MappingContext.hasClass(scanner, tlMsgsDesc) && bestPutMsgs.paramDescs.length > 0
                    && bestPutMsgs.paramDescs[0].startsWith("L")) {
                resolvedTlMsgsDesc = bestPutMsgs.paramDescs[0];
                ctx.addClass(ClassNames.TL_MESSAGES_MESSAGES, resolvedTlMsgsDesc);
            }
            if (!MappingContext.hasFieldNamed(scanner, resolvedTlMsgsDesc, "messages")) {
                final String baseMsgsDesc = resolvedTlMsgsDesc;
                String[] foundMsgsFld = new String[1];
                scanner.findClassByPredicate(null, (d, fs, ms) -> {
                    if (!baseMsgsDesc.equals(scanner.getSuperClass(d)) && !baseMsgsDesc.equals(d)) return false;
                    for (DexScanner.MethodInfo sm : ms) {
                        if (!sm.isStatic && "V".equals(sm.returnDesc) && sm.paramDescs.length == 1 && sm.getInsnsSize() > 20) {
                            List<String> arrReads = new ArrayList<>();
                            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                                    d, sm.name, sm.paramDescs, baseMsgsDesc)) {
                                if ("Ljava/util/ArrayList;".equals(rf.typeDesc) && !arrReads.contains(rf.name)) {
                                    arrReads.add(rf.name);
                                }
                            }
                            if (arrReads.size() >= 2) {
                                foundMsgsFld[0] = arrReads.get(0);
                                return true;
                            }
                        }
                    }
                    return false;
                });
                if (foundMsgsFld[0] == null) {
                    for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                            msgStorageDesc, bestPutMsgs.name, bestPutMsgs.paramDescs, baseMsgsDesc)) {
                        if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                            foundMsgsFld[0] = rf.name;
                            break;
                        }
                    }
                }
                if (foundMsgsFld[0] != null) {
                    ctx.addField("TLRPC$messages_Messages", "messages", foundMsgsFld[0]);
                }
            }
        }
        MessagesStorageResolver.resolveDispatchQueueAndStorageQueue(ctx, scanner, msgStorageDesc);
        return msgStorageDesc;
    }

    private static String resolveUpdateDialogsWithDeletedMessages(DexScanner scanner, String msgStorageDesc) {
        if (msgStorageDesc == null) return null;
        String internalName = null;
        String smallWrapper = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 4) continue;
            if (!"J".equals(m.paramDescs[0]) || !"J".equals(m.paramDescs[1])
                    || !"Ljava/util/ArrayList;".equals(m.paramDescs[2])
                    || !"Ljava/util/ArrayList;".equals(m.paramDescs[3])) {
                continue;
            }
            if ("updateDialogsWithDeletedMessages".equals(m.name)) {
                return m.name;
            }
            if (m.codeOff == 0 || m.name.startsWith("lambda$")) continue;
            if (m.usesStringContaining("UPDATE dialogs SET (last_mid, last_mid_group)")) {
                internalName = m.name;
            } else if (m.getInsnsSize() <= 40 && smallWrapper == null) {
                smallWrapper = m.name;
            }
        }
        if (smallWrapper != null) return smallWrapper;
        if (internalName != null) return internalName;
        // Telegraph 13.4.6.3 reorders parameters to (long dialogId, ArrayList ids, ArrayList affectedDialogs, long channelId).
        for (DexScanner.MethodInfo m : scanner.getMethods(msgStorageDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 4) continue;
            if (!"J".equals(m.paramDescs[0])
                    || !"Ljava/util/ArrayList;".equals(m.paramDescs[1])
                    || !"Ljava/util/ArrayList;".equals(m.paramDescs[2])
                    || !"J".equals(m.paramDescs[3])) {
                continue;
            }
            if (m.codeOff != 0 && !m.name.startsWith("lambda$")
                    && m.usesStringContaining("UPDATE dialogs SET (last_mid, last_mid_group)")) {
                return m.name;
            }
        }
        return null;
    }

    private static String resolveMessagesController(
            MappingContext ctx,
            DexScanner scanner,
            String baseControllerDesc,
            String msgStorageDesc,
            String chatActDesc,
            String tlObjectDesc,
            String tlEncChatDesc,
            boolean tgnetObfuscated,
            String[][] deleteParamsOut) {
        String msgCtrlDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", baseControllerDesc, "telegramAntispamUserId");
        if (msgCtrlDesc == null) return null;

        ctx.addClass(ClassNames.MESSAGES_CONTROLLER, msgCtrlDesc);
        ctx.addMethod("MessagesController", "getInstance",
                MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getInstance")
                        ? "getInstance"
                        : scanner.findSingleMethod(msgCtrlDesc, true, msgCtrlDesc, "I"));
        if (msgStorageDesc != null) {
            String getMs = MappingContext.hasMethodNamed(scanner, baseControllerDesc, "getMessagesStorage")
                    || MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getMessagesStorage")
                    ? "getMessagesStorage"
                    : scanner.findSingleMethod(baseControllerDesc, false, msgStorageDesc);
            if (getMs == null) {
                getMs = scanner.findSingleMethod(msgCtrlDesc, false, msgStorageDesc);
            }
            if (getMs != null) {
                ctx.addMethod("MessagesController", "getMessagesStorage", getMs);
            }
        }

        String tlUserDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER);
        if (tgnetObfuscated && tlObjectDesc != null) {
            String bestChatMeth = null;
            String bestChatDesc = null;
            int bestChatFields = 0;
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if (!m.isStatic && m.paramDescs.length == 1
                        && "Ljava/lang/Long;".equals(m.paramDescs[0])
                        && !m.returnDesc.equals(tlUserDesc)
                        && scanner.isSubclassOf(m.returnDesc, tlObjectDesc)) {
                    int fCnt = scanner.getFields(m.returnDesc).size();
                    if (fCnt >= 40 && fCnt > bestChatFields) {
                        bestChatFields = fCnt;
                        bestChatMeth = m.name;
                        bestChatDesc = m.returnDesc;
                    }
                }
            }
            if (bestChatDesc != null) {
                ctx.addClass(ClassNames.TLRPC_CHAT, bestChatDesc);
                ctx.addMethod("MessagesController", "getChat", bestChatMeth);
            }
        }
        String tlChatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT);
        if (tgnetObfuscated) {
            TgnetStorageResolver.resolveObfuscatedChatFlags(ctx, scanner);
        }

        String isChatNoForwardsM = scanner.findSingleMethod(msgCtrlDesc, false, "Z", tlChatDesc);
        if (isChatNoForwardsM == null) {
            isChatNoForwardsM = NoForwardsResolver.resolveIsChatNoForwards(
                    ctx, scanner, msgCtrlDesc, tlChatDesc);
        }
        ctx.addMethod("MessagesController", "isChatNoForwards", isChatNoForwardsM);

        if (!ctx.methodMap.containsKey("MessagesController#getChat")) {
            String getChatBoxed = scanner.findSingleMethod(msgCtrlDesc, false, tlChatDesc, "Ljava/lang/Long;");
            if (getChatBoxed != null) {
                ctx.addMethod("MessagesController", "getChat", getChatBoxed);
            }
        }
        String getUserBoxed = scanner.findSingleMethod(msgCtrlDesc, false, tlUserDesc, "Ljava/lang/Long;");
        if (getUserBoxed != null) {
            ctx.addMethod("MessagesController", "getUser", getUserBoxed);
        }

        String inputUserDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_INPUT_USER);
        if (MappingContext.hasClass(scanner, inputUserDesc) && MappingContext.hasClass(scanner, tlUserDesc)) {
            String getInputUserM = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if (!m.isStatic && inputUserDesc.equals(m.returnDesc)
                        && m.paramDescs.length == 1 && tlUserDesc.equals(m.paramDescs[0])) {
                    if ("getInputUser".equals(m.name)) {
                        getInputUserM = m.name;
                        break;
                    }
                    if (getInputUserM == null) {
                        getInputUserM = m.name;
                    }
                }
            }
            if (getInputUserM != null) {
                ctx.addMethod("MessagesController", "getInputUser", getInputUserM);
            }
        }

        String userFullDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_USER_FULL);
        String getUserFullM = ctx.methodMap.get("MessagesController#getUserFull");
        String isUserNoForwardsM = null;
        if (MappingContext.hasClass(scanner, userFullDesc)) {
            if (getUserFullM == null) {
                getUserFullM = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getUserFull")
                        ? "getUserFull"
                        : scanner.findSingleMethod(msgCtrlDesc, false, userFullDesc, "J");
                if (getUserFullM != null) {
                    ctx.addMethod("MessagesController", "getUserFull", getUserFullM);
                }
            }
            isUserNoForwardsM = NoForwardsResolver.resolveIsUserNoForwards(
                    ctx, scanner, msgCtrlDesc, userFullDesc);
            if (isUserNoForwardsM != null) {
                ctx.addMethod("MessagesController", "isUserNoForwards", isUserNoForwardsM);
            }
        }

        // MessagesController#getPeerSettings(J) -> TLRPC$PeerSettings
        String psDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_PEER_SETTINGS);
        if (MappingContext.hasClass(scanner, psDesc)) {
            String getPeerSettingsM = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getPeerSettings")
                    ? "getPeerSettings"
                    : scanner.findSingleMethod(msgCtrlDesc, false, psDesc, "J");
            if (getPeerSettingsM != null) {
                ctx.addMethod("MessagesController", "getPeerSettings", getPeerSettingsM);
            }
        }

        // MessagesController$DialogPhotos + photos + MessagesController#getDialogPhotos(J)
        String dialogPhotosDesc = resolveDialogPhotosClass(scanner, msgCtrlDesc);
        if (dialogPhotosDesc != null) {
            ctx.addClass(ClassNames.MESSAGES_CONTROLLER_DIALOG_PHOTOS, dialogPhotosDesc);
            String photosField = MappingContext.hasFieldNamed(scanner, dialogPhotosDesc, "photos")
                    ? "photos"
                    : scanner.findSingleField(dialogPhotosDesc, false, "Ljava/util/ArrayList;");
            if (photosField != null) {
                ctx.addField("MessagesController$DialogPhotos", "photos", photosField);
            }
            String getDialogPhotosM = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getDialogPhotos")
                    ? "getDialogPhotos"
                    : scanner.findSingleMethod(msgCtrlDesc, false, dialogPhotosDesc, "J");
            if (getDialogPhotosM != null) {
                ctx.addMethod("MessagesController", "getDialogPhotos", getDialogPhotosM);
            }
        }

        resolveContactsController(ctx, scanner, msgCtrlDesc);
        TgnetCoreResolver.resolveGroupAdminMetadata(
                ctx, scanner, msgCtrlDesc, chatActDesc, ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT));

        String isPeerNoForwardsM = NoForwardsResolver.resolveIsPeerNoForwards(
                scanner, msgCtrlDesc, isChatNoForwardsM, isUserNoForwardsM, getUserFullM);
        if (isPeerNoForwardsM != null) {
            ctx.addMethod("MessagesController", "isPeerNoForwards", isPeerNoForwardsM);
        }
        String getChatM = ctx.methodMap.getOrDefault("MessagesController#getChat", "getChat");
        String isChatNoForwardsByIdM = NoForwardsResolver.resolveIsChatNoForwardsById(
                scanner, msgCtrlDesc, isChatNoForwardsM, getChatM, isUserNoForwardsM);
        if (isChatNoForwardsByIdM != null) {
            ctx.addMethod("MessagesController", "isChatNoForwardsById", isChatNoForwardsByIdM);
        }
        String isUserNoForwardsByIdM = NoForwardsResolver.resolveIsUserNoForwardsById(
                scanner, msgCtrlDesc, isUserNoForwardsM, getUserFullM, isChatNoForwardsM);
        if (isUserNoForwardsByIdM != null) {
            ctx.addMethod("MessagesController", "isUserNoForwardsById", isUserNoForwardsByIdM);
        }

        // MessagesController#getDialog(J) -> TLRPC$Dialog
        String tlDialogDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_DIALOG);
        String getDialogM = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getDialog")
                ? "getDialog"
                : scanner.findSingleMethod(msgCtrlDesc, false, tlDialogDesc, "J");
        if (getDialogM != null) {
            ctx.addMethod("MessagesController", "getDialog", getDialogM);
        }

        // MessagesController#getRestrictionReason(ArrayList) -> String (uses "all")
        String getRestrictM = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getRestrictionReason")
                ? "getRestrictionReason" : null;
        if (getRestrictM == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if ("Ljava/lang/String;".equals(m.returnDesc) && m.paramDescs.length == 1
                        && "Ljava/util/ArrayList;".equals(m.paramDescs[0])
                        && m.usesString("all") && m.getInsnsSize() >= 40 && m.getInsnsSize() <= 200) {
                    getRestrictM = m.name;
                    break;
                }
            }
        }
        if (getRestrictM != null) {
            ctx.addMethod("MessagesController", "getRestrictionReason", getRestrictM);
        }

        // MessagesController#isDialogMuted(J, J, TLRPC$Chat) -> Z (uses "notify2_")
        String isMutedM = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "isDialogMuted")
                ? "isDialogMuted" : null;
        if (isMutedM == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length >= 2 && m.paramDescs.length <= 3
                        && "J".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1])
                        && m.usesString("notify2_")) {
                    isMutedM = m.name;
                    break;
                }
            }
        }
        if (isMutedM != null) {
            ctx.addMethod("MessagesController", "isDialogMuted", isMutedM);
        }

        ctx.addMethod("MessagesController", "processUpdateArray",
                MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "processUpdateArray")
                        ? "processUpdateArray"
                        : scanner.findSingleMethod(msgCtrlDesc, false, "Z",
                        "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Ljava/util/ArrayList;", "Z", "I"));

        DexScanner.MethodInfo deleteMethInfo = null;
        if (MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "deleteMessages")) {
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && "deleteMessages".equals(m.name)
                        && (deleteMethInfo == null || m.paramDescs.length > deleteMethInfo.paramDescs.length)) {
                    deleteMethInfo = m;
                }
            }
        }
        String deleteMeth = deleteMethInfo != null ? deleteMethInfo.name : null;
        String[] deleteParamDescs = deleteMethInfo != null ? deleteMethInfo.paramDescs : null;
        if (deleteMeth == null) {
            String[] exactDeleteParams = new String[]{
                    "Ljava/util/ArrayList;", "Ljava/util/ArrayList;",
                    tlEncChatDesc,
                    "J", "Z", "I", "Z", "J", tlObjectDesc, "I", "Z", "I"
            };
            String exactDel = scanner.findSingleMethod(msgCtrlDesc, false, "V", exactDeleteParams);
            if (exactDel != null) {
                deleteMeth = exactDel;
                deleteParamDescs = exactDeleteParams;
            }
        }
        if (deleteMeth == null) {
            DexScanner.MethodInfo bestDel = null;
            for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
                if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length >= 12 && m.paramDescs.length <= 15
                        && "Ljava/util/ArrayList;".equals(m.paramDescs[0])
                        && "Ljava/util/ArrayList;".equals(m.paramDescs[1])
                        && "J".equals(m.paramDescs[3]) && "Z".equals(m.paramDescs[4])
                        && "I".equals(m.paramDescs[5]) && "Z".equals(m.paramDescs[6])
                        && "J".equals(m.paramDescs[7])
                        && (tlObjectDesc.equals(m.paramDescs[8])
                                || scanner.isSubclassOf(m.paramDescs[8], tlObjectDesc)
                                || tgnetObfuscated)
                        && "I".equals(m.paramDescs[9]) && "Z".equals(m.paramDescs[10])
                        && "I".equals(m.paramDescs[11])) {
                    if (bestDel == null || m.getInsnsSize() > bestDel.getInsnsSize()) {
                        bestDel = m;
                    }
                }
            }
            if (bestDel != null) {
                deleteMeth = bestDel.name;
                deleteParamDescs = bestDel.paramDescs;
                if (tgnetObfuscated && !ctx.classMap.containsKey(ClassNames.TLRPC_ENCRYPTED_CHAT)) {
                    ctx.addClass(ClassNames.TLRPC_ENCRYPTED_CHAT, bestDel.paramDescs[2]);
                }
            }
        }
        ctx.addMethod("MessagesController", "deleteMessages", deleteMeth);
        if (deleteParamsOut != null && deleteParamsOut.length > 0) {
            deleteParamsOut[0] = deleteParamDescs;
        }

        String inputPeerDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
        String deleteDialog7 = scanner.findSingleMethod(msgCtrlDesc, false, "V",
                "J", "I", "I", "I", "Z", inputPeerDesc, "J");
        if (deleteDialog7 != null) {
            ctx.addMethod("MessagesController", "deleteDialog7", deleteDialog7);
        }
        String procDiff = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "processNewDifferenceParams")
                ? "processNewDifferenceParams"
                : scanner.findMethodByString(msgCtrlDesc, "APPLY PTS", false, "V", "I", "I", "I");
        if (procDiff == null) {
            procDiff = scanner.findMethodByString(msgCtrlDesc, "APPLY PTS", false, "V", "I", "I", "I", "I");
        }
        if (procDiff != null) {
            ctx.addMethod("MessagesController", "processNewDifferenceParams", procDiff);
        }

        String inputChanDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputChannel");
        String chatDescResolved = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT);
        String inputChanChat = scanner.findSingleMethod(msgCtrlDesc, true, inputChanDesc, chatDescResolved);
        if (inputChanChat != null) {
            ctx.addMethod("MessagesController", "getInputChannel", inputChanChat);
        }
        if (inputPeerDesc != null) {
            String inputChanPeer = scanner.findSingleMethod(msgCtrlDesc, true, inputChanDesc, inputPeerDesc);
            if (inputChanPeer != null) {
                ctx.addMethod("MessagesController", "getInputChannelFromPeer", inputChanPeer);
            }
        }

        String resolvedIpDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$InputPeer");
        String getIpMeth = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getInputPeer")
                ? "getInputPeer"
                : scanner.findSingleMethod(msgCtrlDesc, false, resolvedIpDesc, "J");
        if (getIpMeth != null) {
            ctx.addMethod("MessagesController", "getInputPeer", getIpMeth);
        }

        String resolvedEncChatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_ENCRYPTED_CHAT);
        String getEncChatMeth = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getEncryptedChat")
                ? "getEncryptedChat"
                : scanner.findSingleMethod(msgCtrlDesc, false, resolvedEncChatDesc, "Ljava/lang/Integer;");
        if (getEncChatMeth != null) {
            ctx.addMethod("MessagesController", "getEncryptedChat", getEncChatMeth);
        }

        String dialogMsgsByIds = MappingContext.hasFieldNamed(scanner, msgCtrlDesc, "dialogMessagesByIds")
                ? "dialogMessagesByIds"
                : scanner.findSingleField(msgCtrlDesc, false, "Landroid/util/SparseArray;");
        if (dialogMsgsByIds == null && deleteMeth != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(msgCtrlDesc, deleteMeth, deleteParamDescs, msgCtrlDesc)) {
                if ("Landroid/util/SparseArray;".equals(rf.typeDesc)) {
                    dialogMsgsByIds = rf.name;
                    break;
                }
            }
        }
        ctx.addField("MessagesController", "dialogMessagesByIds", dialogMsgsByIds);

        TgnetStorageResolver.resolveDialogMessageField(ctx, scanner, msgCtrlDesc, deleteMeth, deleteParamDescs);
        TgnetStorageResolver.resolveMessagesControllerExtras(ctx, scanner, msgCtrlDesc);
        TgnetStorageResolver.resolvePinnedDialogsMappings(ctx, scanner, msgCtrlDesc, msgStorageDesc);
        resolveBlockedPeersField(ctx, scanner, msgCtrlDesc);

        if (tlObjectDesc != null) {
            String getUserOrChat = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getUserOrChat")
                    ? "getUserOrChat"
                    : scanner.findSingleMethod(msgCtrlDesc, false, tlObjectDesc, "Ljava/lang/String;");
            if (getUserOrChat != null) {
                ctx.addMethod("MessagesController", "getUserOrChat", getUserOrChat);
            }
        }
        if (chatActDesc != null) {
            String jumpToDate = ChatActivityResolver.resolveJumpToDateMethod(scanner, chatActDesc, msgCtrlDesc);
            if (jumpToDate != null) {
                ctx.addMethod("ChatActivity", "jumpToDate", jumpToDate);
            }
        }
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 3) continue;
            boolean sigOk = ("J".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1]) && "I".equals(m.paramDescs[2]))
                    || ("J".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1]) && "J".equals(m.paramDescs[2]))
                    || ("I".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1]) && "J".equals(m.paramDescs[2]));
            if (sigOk && m.containsConstInt(Integer.MIN_VALUE)) {
                ctx.addMethod("MessagesController", "markMessageAsRead", m.name);
                break;
            }
        }
        return msgCtrlDesc;
    }

    private static void resolveMarkMessageContentAsRead(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc, String msgObjDesc) {
        if (msgCtrlDesc == null || msgObjDesc == null) return;
        String readContentsDesc = ctx.resolvedDescOrRaw(ClassNames.TL_MESSAGES_READ_MESSAGE_CONTENTS);
        String markReadName = ctx.methodMap.get("MessagesController#markMessageAsRead");
        DexScanner.MethodInfo bestBoth = null;
        DexScanner.MethodInfo bestReadContents = null;
        DexScanner.MethodInfo bestMarkRead = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !msgObjDesc.equals(m.paramDescs[0])) {
                continue;
            }
            if ("markMessageContentAsRead".equals(m.name)) {
                ctx.addMethod("MessagesController", "markMessageContentAsRead", m.name);
                return;
            }
            boolean callsReadContents = readContentsDesc != null
                    && !scanner.getCalledMethodsInMethod(msgCtrlDesc, m.name, m.paramDescs, readContentsDesc).isEmpty();
            boolean hasMinInt = m.containsConstInt(Integer.MIN_VALUE);
            boolean callsMarkRead = false;
            if (!callsReadContents && hasMinInt && markReadName != null) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc)) {
                    if (markReadName.equals(ref.name)) {
                        callsMarkRead = true;
                        break;
                    }
                }
            }
            if (callsReadContents && hasMinInt) {
                if (bestBoth == null || m.getInsnsSize() < bestBoth.getInsnsSize()) {
                    bestBoth = m;
                }
            } else if (callsReadContents) {
                if (bestReadContents == null || m.getInsnsSize() < bestReadContents.getInsnsSize()) {
                    bestReadContents = m;
                }
            } else if (hasMinInt && callsMarkRead) {
                if (bestMarkRead == null || m.getInsnsSize() < bestMarkRead.getInsnsSize()) {
                    bestMarkRead = m;
                }
            }
        }
        DexScanner.MethodInfo chosen = bestBoth != null ? bestBoth
                : (bestReadContents != null ? bestReadContents : bestMarkRead);
        if (chosen != null) {
            ctx.addMethod("MessagesController", "markMessageContentAsRead", chosen.name);
        }
    }

    private static void resolveMarkSubCountersAsRead(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        if (msgCtrlDesc == null) return;
        ctx.addMethod("MessagesController", "markReactionsAsRead",
                resolveMarkSubCounterMethod(ctx, scanner, msgCtrlDesc,
                        "markReactionsAsRead",
                        ClassNames.TL_MESSAGES_READ_REACTIONS,
                        "unread_reactions_count"));
        ctx.addMethod("MessagesController", "markMentionsAsRead",
                resolveMarkSubCounterMethod(ctx, scanner, msgCtrlDesc,
                        "markMentionsAsRead",
                        ClassNames.TL_MESSAGES_READ_MENTIONS,
                        "unread_mentions_count"));
        String pollMeth = resolveMarkSubCounterMethod(ctx, scanner, msgCtrlDesc,
                "markPollVotesAsRead",
                ClassNames.TL_MESSAGES_READ_POLL_VOTES,
                "unread_poll_votes_count");
        if (pollMeth != null) {
            ctx.addMethod("MessagesController", "markPollVotesAsRead", pollMeth);
        }
    }

    private static void resolveBulkMarkReadMethods(
            MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        if (msgCtrlDesc == null) return;
        List<DexScanner.MethodInfo> methods = scanner.getMethods(msgCtrlDesc);

        String mdarExact = null;
        List<DexScanner.MethodInfo> mdarCandidates = new ArrayList<>();
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 9) continue;
            if (!"J".equals(m.paramDescs[0])
                    || !"I".equals(m.paramDescs[1])
                    || !"I".equals(m.paramDescs[2])
                    || !"I".equals(m.paramDescs[3])
                    || !"Z".equals(m.paramDescs[4])
                    || !"J".equals(m.paramDescs[5])
                    || !"I".equals(m.paramDescs[6])
                    || !"Z".equals(m.paramDescs[7])
                    || !"I".equals(m.paramDescs[8])) {
                continue;
            }
            if ("markDialogAsRead".equals(m.name)) {
                mdarExact = m.name;
                break;
            }
            mdarCandidates.add(m);
        }
        if (mdarExact != null) {
            ctx.addMethod("MessagesController", "markDialogAsRead", mdarExact);
        } else if (mdarCandidates.size() == 1) {
            ctx.addMethod("MessagesController", "markDialogAsRead", mdarCandidates.get(0).name);
        }

        String chatDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_CHAT);
        String forumFld = ctx.fieldMap.getOrDefault("TLRPC$Chat#forum", "forum");
        String isForum = null;
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"Z".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                continue;
            }
            if ("isForum".equals(m.name)) {
                isForum = m.name;
                break;
            }
            if (isForum == null && chatDesc != null && m.getInsnsSize() <= 40) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        msgCtrlDesc, m.name, m.paramDescs, chatDesc)) {
                    if (forumFld.equals(rf.name)) {
                        isForum = m.name;
                        break;
                    }
                }
            }
        }
        if (isForum != null) {
            ctx.addMethod("MessagesController", "isForum", isForum);
        }

        String markAllTopics = null;
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || !"V".equals(m.returnDesc)
                    || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                continue;
            }
            if ("markAllTopicsAsRead".equals(m.name)) {
                markAllTopics = m.name;
                break;
            }
            int sz = m.getInsnsSize();
            if (markAllTopics == null && sz >= 20 && sz <= 100) {
                boolean callsGetTopics = false;
                boolean postsRunnable = false;
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        msgCtrlDesc, m.name, m.paramDescs, null)) {
                    if (!callsGetTopics && "Ljava/util/ArrayList;".equals(mr.returnDesc)
                            && mr.paramDescs.length == 1 && "J".equals(mr.paramDescs[0])) {
                        callsGetTopics = true;
                    }
                    if (!postsRunnable && mr.paramDescs.length == 1
                            && "Ljava/lang/Runnable;".equals(mr.paramDescs[0])) {
                        postsRunnable = true;
                    }
                    if (callsGetTopics && postsRunnable) {
                        markAllTopics = m.name;
                        break;
                    }
                }
            }
        }
        if (markAllTopics != null) {
            ctx.addMethod("MessagesController", "markAllTopicsAsRead", markAllTopics);
        }
    }

    private static String resolveMarkSubCounterMethod(
            MappingContext ctx,
            DexScanner scanner,
            String msgCtrlDesc,
            String exactName,
            String tlReqClassName,
            String dialogFieldKey) {
        List<DexScanner.MethodInfo> methods = scanner.getMethods(msgCtrlDesc);
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && "V".equals(m.returnDesc) && exactName.equals(m.name)
                    && ((m.paramDescs.length == 2 && "J".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1]))
                            || (m.paramDescs.length == 1 && "J".equals(m.paramDescs[0])))) {
                return exactName;
            }
        }
        String reqDesc = ctx.resolvedDescOrRaw(tlReqClassName);
        if (reqDesc == null || !MappingContext.hasClass(scanner, reqDesc)) {
            return null;
        }
        String dlgDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_DIALOG);
        String dlgField = ctx.fieldMap.getOrDefault("TLRPC$Dialog#" + dialogFieldKey, dialogFieldKey);
        List<DexScanner.MethodInfo> twoLongs = new ArrayList<>();
        List<DexScanner.MethodInfo> oneLong = new ArrayList<>();
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || m.codeOff == 0 || !"V".equals(m.returnDesc)) continue;
            if (!m.instantiatesClass(reqDesc)) continue;
            if (m.paramDescs.length == 2 && "J".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1])) {
                twoLongs.add(m);
            } else if (m.paramDescs.length == 1 && "J".equals(m.paramDescs[0])) {
                oneLong.add(m);
            }
        }
        List<DexScanner.MethodInfo> candidates = !twoLongs.isEmpty() ? twoLongs : oneLong;
        if (candidates.isEmpty()) return null;
        if (candidates.size() == 1) return candidates.get(0).name;

        DexScanner.MethodInfo best = null;
        boolean bestWrites = false;
        for (DexScanner.MethodInfo m : candidates) {
            boolean writesField = false;
            if (dlgDesc != null && dlgField != null) {
                for (DexScanner.FieldInfo fi : scanner.getWrittenFieldsInMethod(
                        msgCtrlDesc, m.name, m.paramDescs, dlgDesc)) {
                    if (dlgField.equals(fi.name)) {
                        writesField = true;
                        break;
                    }
                }
            }
            if (best == null
                    || (writesField && !bestWrites)
                    || (writesField == bestWrites && m.getInsnsSize() < best.getInsnsSize())) {
                best = m;
                bestWrites = writesField;
            }
        }
        return best != null ? best.name : null;
    }

    private static void resolveFileLoader(
            MappingContext ctx,
            DexScanner scanner,
            String baseControllerDesc,
            String tlMessageDesc,
            String tlObjectDesc) {
        String fileLoaderDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", baseControllerDesc, "create load operation fileName=");
        if (fileLoaderDesc == null) return;

        ctx.addClass(ClassNames.FILE_LOADER, fileLoaderDesc);
        ctx.addMethod("FileLoader", "getInstance",
                scanner.findSingleMethod(fileLoaderDesc, true, fileLoaderDesc, "I"));
        DexScanner.MethodInfo bestGetDir = null;
        String fileLoaderDocDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$Document");
        String imgLocDesc = null;
        String userConfigDesc = ctx.resolvedDescOrRaw(ClassNames.USER_CONFIG);
        String isPremiumMethod = ctx.methodMap.get("UserConfig#isPremium");
        String exactCheckUpload = null;
        String premiumCheckUpload = null;
        List<String> staticIJZMethods = new ArrayList<>();
        for (DexScanner.MethodInfo m : scanner.getMethods(fileLoaderDesc)) {
            if ("Ljava/io/File;".equals(m.returnDesc) && m.paramDescs.length == 1
                    && tlMessageDesc.equals(m.paramDescs[0])) {
                ctx.addMethod("FileLoader", "getPathToMessage", m.name);
            } else if ("Ljava/io/File;".equals(m.returnDesc) && m.paramDescs.length == 1
                    && tlObjectDesc.equals(m.paramDescs[0])) {
                ctx.addMethod("FileLoader", "getPathToAttach", m.name);
            } else if (m.isStatic && "Ljava/io/File;".equals(m.returnDesc) && m.paramDescs.length == 1
                    && "I".equals(m.paramDescs[0])) {
                if (bestGetDir == null || m.getInsnsSize() > bestGetDir.getInsnsSize()) {
                    bestGetDir = m;
                }
            } else if (m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 2
                    && "I".equals(m.paramDescs[0]) && "J".equals(m.paramDescs[1])) {
                if ("checkUploadFileSize".equals(m.name)) {
                    exactCheckUpload = m.name;
                } else {
                    staticIJZMethods.add(m.name);
                    if (premiumCheckUpload == null && userConfigDesc != null) {
                        for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                                fileLoaderDesc, m.name, m.paramDescs, userConfigDesc)) {
                            if ("Z".equals(ref.returnDesc) && ref.paramDescs.length == 0
                                    && (ref.name.equals(isPremiumMethod) || "isPremium".equals(ref.name))) {
                                premiumCheckUpload = m.name;
                                break;
                            }
                        }
                    }
                }
            } else if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 4
                    && fileLoaderDocDesc.equals(m.paramDescs[0])
                    && "Ljava/lang/Object;".equals(m.paramDescs[1])
                    && "I".equals(m.paramDescs[2]) && "I".equals(m.paramDescs[3])) {
                ctx.addMethod("FileLoader", "loadFileDocument", m.name);
            } else if (!m.isStatic && "V".equals(m.returnDesc) && m.paramDescs.length == 5
                    && m.paramDescs[0].startsWith("L")
                    && !m.paramDescs[0].startsWith("Ljava/")
                    && !m.paramDescs[0].startsWith("Landroid/")
                    && "Ljava/lang/Object;".equals(m.paramDescs[1])
                    && "Ljava/lang/String;".equals(m.paramDescs[2])
                    && "I".equals(m.paramDescs[3]) && "I".equals(m.paramDescs[4])) {
                ctx.addMethod("FileLoader", "loadFileImage", m.name);
                imgLocDesc = m.paramDescs[0];
            }
        }
        String checkUpload = exactCheckUpload != null ? exactCheckUpload
                : (premiumCheckUpload != null ? premiumCheckUpload
                : (staticIJZMethods.size() == 1 ? staticIJZMethods.get(0) : null));
        if (checkUpload != null) {
            ctx.addMethod("FileLoader", "checkUploadFileSize", checkUpload);
        }
        resolveFileLoaderVideoNameHelpers(ctx, scanner, fileLoaderDesc, fileLoaderDocDesc, tlMessageDesc, tlObjectDesc);
        if (bestGetDir != null) {
            ctx.addMethod("FileLoader", "getDirectory", bestGetDir.name);
            String mediaDirsField = null;
            for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                    fileLoaderDesc, bestGetDir.name, bestGetDir.paramDescs, fileLoaderDesc)) {
                if ("Landroid/util/SparseArray;".equals(rf.typeDesc)) {
                    mediaDirsField = rf.name;
                    break;
                }
            }
            if (mediaDirsField == null) {
                mediaDirsField = scanner.findSingleField(fileLoaderDesc, true, "Landroid/util/SparseArray;");
            }
            if (mediaDirsField != null) {
                ctx.addField("FileLoader", "mediaDirs", mediaDirsField);
            }
        }
        MediaResolver.resolveImageLoaderAndMediaController(ctx, scanner);
        if (imgLocDesc != null) {
            ctx.addClass(ClassNames.IMAGE_LOCATION, imgLocDesc);
            String getLocalFile = scanner.findSingleMethod(fileLoaderDesc, false, "Ljava/io/File;", imgLocDesc);
            if (getLocalFile != null) {
                ctx.addMethod("FileLoader", "getLocalFile", getLocalFile);
            }
            String photoSizeDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_PHOTO_SIZE);
            String photoDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_PHOTO);
            String getForPhoto = scanner.findSingleMethod(imgLocDesc, true, imgLocDesc, photoSizeDesc, photoDesc);
            if (getForPhoto == null) {
                for (DexScanner.MethodInfo im : scanner.getMethods(imgLocDesc)) {
                    if (im.isStatic && imgLocDesc.equals(im.returnDesc) && im.paramDescs.length == 2
                            && im.paramDescs[0].startsWith("L") && im.paramDescs[1].startsWith("L")
                            && scanner.getFields(im.paramDescs[0]).size() >= 3
                            && scanner.getFields(im.paramDescs[1]).size() >= 6) {
                        getForPhoto = im.name;
                        break;
                    }
                }
            }
            if (getForPhoto != null) {
                ctx.addMethod("ImageLocation", "getForPhoto", getForPhoto);
            }
        }
    }

    private static void resolveFileLoaderVideoNameHelpers(
            MappingContext ctx,
            DexScanner scanner,
            String fileLoaderDesc,
            String docDesc,
            String tlMessageDesc,
            String tlObjectDesc) {
        if (fileLoaderDesc == null) return;
        String attrFnDesc = ctx.resolvedDescOrRaw(ClassNames.TLRPC_TL_DOCUMENT_ATTRIBUTE_FILENAME);
        List<DexScanner.MethodInfo> methods = scanner.getMethods(fileLoaderDesc);

        String getDocFileName = null;
        DexScanner.MethodInfo bestDocFileNameFallback = null;
        DexScanner.MethodInfo bestPathAttachCore = null;
        DexScanner.MethodInfo bestPathMsgCore = null;

        for (DexScanner.MethodInfo m : methods) {
            if (m.codeOff == 0) continue;
            if (docDesc != null && m.isStatic && "Ljava/lang/String;".equals(m.returnDesc)
                    && m.paramDescs.length == 1 && docDesc.equals(m.paramDescs[0])) {
                if ("getDocumentFileName".equals(m.name)) {
                    getDocFileName = m.name;
                } else if (getDocFileName == null
                        && (m.readsFieldNamed("file_name_fixed")
                                || (attrFnDesc != null && m.checksInstanceOf(attrFnDesc)))) {
                    getDocFileName = m.name;
                } else if (getDocFileName == null) {
                    boolean callsFix = false;
                    for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                            fileLoaderDesc, m.name, m.paramDescs, fileLoaderDesc)) {
                        if ("Ljava/lang/String;".equals(ref.returnDesc)
                                && ref.paramDescs.length == 1
                                && "Ljava/lang/String;".equals(ref.paramDescs[0])) {
                            callsFix = true;
                            break;
                        }
                    }
                    if (callsFix && (bestDocFileNameFallback == null
                            || m.getInsnsSize() > bestDocFileNameFallback.getInsnsSize())) {
                        bestDocFileNameFallback = m;
                    }
                }
            }
            if (tlObjectDesc != null && "Ljava/io/File;".equals(m.returnDesc)
                    && m.paramDescs.length == 4
                    && tlObjectDesc.equals(m.paramDescs[0])
                    && "Ljava/lang/String;".equals(m.paramDescs[1])
                    && "Z".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3])) {
                if ("getPathToAttach".equals(m.name)) {
                    bestPathAttachCore = m;
                } else if (bestPathAttachCore == null
                        || (!"getPathToAttach".equals(bestPathAttachCore.name)
                                && m.getInsnsSize() > bestPathAttachCore.getInsnsSize())) {
                    bestPathAttachCore = m;
                }
            }
            if (tlMessageDesc != null && "Ljava/io/File;".equals(m.returnDesc)
                    && m.paramDescs.length == 3
                    && tlMessageDesc.equals(m.paramDescs[0])
                    && "Z".equals(m.paramDescs[1]) && "Z".equals(m.paramDescs[2])) {
                if ("getPathToMessage".equals(m.name)) {
                    bestPathMsgCore = m;
                } else if (bestPathMsgCore == null
                        || (!"getPathToMessage".equals(bestPathMsgCore.name)
                                && m.getInsnsSize() > bestPathMsgCore.getInsnsSize())) {
                    bestPathMsgCore = m;
                }
            }
        }
        if (getDocFileName == null && bestDocFileNameFallback != null) {
            getDocFileName = bestDocFileNameFallback.name;
        }
        if (getDocFileName != null) {
            ctx.addMethod("FileLoader", "getDocumentFileName", getDocFileName);
        }
        if (bestPathAttachCore != null) {
            ctx.addMethod("FileLoader", "getPathToAttachCore", bestPathAttachCore.name);
        }
        if (bestPathMsgCore != null) {
            ctx.addMethod("FileLoader", "getPathToMessageCore", bestPathMsgCore.name);
        }
    }

    private static void resolveNotificationsController(
            MappingContext ctx, DexScanner scanner, String baseControllerDesc) {
        String notifCtrlDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", baseControllerDesc, "show extra notifications chatId ");
        if (notifCtrlDesc == null) return;

        ctx.addClass(ClassNames.NOTIFICATIONS_CONTROLLER, notifCtrlDesc);
        String ncGetInst = MappingContext.hasMethodNamed(scanner, notifCtrlDesc, MappingKeys.METHOD_GET_INSTANCE)
                ? MappingKeys.METHOD_GET_INSTANCE
                : scanner.findSingleMethod(notifCtrlDesc, true, notifCtrlDesc, "I");
        if (ncGetInst != null) {
            ctx.addMethod(MappingKeys.OWNER_NOTIFICATIONS_CONTROLLER, MappingKeys.METHOD_GET_INSTANCE, ncGetInst);
        }
        String lsaDesc = ctx.classMap.get(ClassNames.LONG_SPARES_ARRAY) != null
                ? DexScanner.javaToDesc(ctx.classMap.get(ClassNames.LONG_SPARES_ARRAY))
                : null;
        if (lsaDesc != null) {
            ctx.addMethod("NotificationsController", "removeDeletedMessagesFromNotifications",
                    scanner.findSingleMethod(notifCtrlDesc, false, "V", lsaDesc, "Z"));
        }
        String processNewMsgs = MappingContext.hasMethodNamed(scanner, notifCtrlDesc, "processNewMessages")
                ? "processNewMessages"
                : scanner.findSingleMethod(notifCtrlDesc, false, "V",
                "Ljava/util/ArrayList;", "Z", "Z", "Ljava/util/concurrent/CountDownLatch;");
        if (processNewMsgs == null) {
            for (DexScanner.MethodInfo nm : scanner.getMethods(notifCtrlDesc)) {
                if (!nm.isStatic && "V".equals(nm.returnDesc) && nm.paramDescs.length == 5
                        && "Ljava/util/ArrayList;".equals(nm.paramDescs[0])
                        && "Z".equals(nm.paramDescs[1])
                        && "Z".equals(nm.paramDescs[2])
                        && "Ljava/util/concurrent/CountDownLatch;".equals(nm.paramDescs[3])) {
                    processNewMsgs = nm.name;
                    break;
                }
            }
        }
        if (processNewMsgs != null) {
            ctx.addMethod("NotificationsController", "processNewMessages", processNewMsgs);
        }

        // showOrUpdateNotification: (Z)V or (Z,Z)V (XPlus) with largest insns >= 2000
        DexScanner.MethodInfo showOrUpd = null;
        for (DexScanner.MethodInfo nm : scanner.getMethods(notifCtrlDesc)) {
            if (nm.isStatic || !"V".equals(nm.returnDesc) || nm.getInsnsSize() < 2000) continue;
            boolean sig1 = nm.paramDescs.length == 1 && "Z".equals(nm.paramDescs[0]);
            boolean sig2 = nm.paramDescs.length == 2 && "Z".equals(nm.paramDescs[0]) && "Z".equals(nm.paramDescs[1]);
            if ((sig1 || sig2) && (showOrUpd == null || nm.getInsnsSize() > showOrUpd.getInsnsSize())) {
                showOrUpd = nm;
            }
        }
        if (showOrUpd != null) {
            ctx.addMethod("NotificationsController", "showOrUpdateNotification", showOrUpd.name);
            String pushMsgsField = MappingContext.hasFieldNamed(scanner, notifCtrlDesc, "pushMessages")
                    ? "pushMessages" : null;
            if (pushMsgsField == null) {
                for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(
                        notifCtrlDesc, showOrUpd.name, showOrUpd.paramDescs, notifCtrlDesc)) {
                    if ("Ljava/util/ArrayList;".equals(rf.typeDesc)) {
                        pushMsgsField = rf.name;
                        break;
                    }
                }
            }
            if (pushMsgsField != null) {
                ctx.addField("NotificationsController", "pushMessages", pushMsgsField);
            }
        }

        // removeNotificationsForDialog: (J)V with 10..80 insns
        String rmForDialog = MappingContext.hasMethodNamed(scanner, notifCtrlDesc, "removeNotificationsForDialog")
                ? "removeNotificationsForDialog" : null;
        if (rmForDialog == null) {
            for (DexScanner.MethodInfo nm : scanner.getMethods(notifCtrlDesc)) {
                if (!nm.isStatic && "V".equals(nm.returnDesc)
                        && nm.paramDescs.length == 1 && "J".equals(nm.paramDescs[0])
                        && nm.getInsnsSize() >= 10 && nm.getInsnsSize() <= 80) {
                    rmForDialog = nm.name;
                    break;
                }
            }
        }
        if (rmForDialog != null) {
            ctx.addMethod("NotificationsController", "removeNotificationsForDialog", rmForDialog);
        }

        resolveNotificationsMuteMethods(ctx, scanner, notifCtrlDesc);
    }

    private static boolean hasMuteParamCounts(String[] paramDescs, int expectedLongs, String flagDesc) {
        if (paramDescs == null || paramDescs.length != expectedLongs + 1) return false;
        int longs = 0;
        int flags = 0;
        for (String p : paramDescs) {
            if ("J".equals(p)) longs++;
            else if (flagDesc.equals(p)) flags++;
            else return false;
        }
        return longs == expectedLongs && flags == 1;
    }

    private static void resolveNotificationsMuteMethods(
            MappingContext ctx, DexScanner scanner, String notifCtrlDesc) {
        DexScanner.MethodInfo muteDialogM = null;
        List<DexScanner.MethodInfo> muteIntCands = new ArrayList<>();
        String exactMuteUntil = null;
        String exactSetDlgNotif = null;

        for (DexScanner.MethodInfo nm : scanner.getMethods(notifCtrlDesc)) {
            if (nm.isStatic || !"V".equals(nm.returnDesc)) continue;
            boolean isMuteDialogSig3 = hasMuteParamCounts(nm.paramDescs, 2, "Z");
            boolean isMuteDialogSig2 = hasMuteParamCounts(nm.paramDescs, 1, "Z");
            if ("muteDialog".equals(nm.name) && (isMuteDialogSig3 || isMuteDialogSig2)) {
                muteDialogM = nm;
            } else if (muteDialogM == null
                    && isMuteDialogSig3
                    && nm.usesString("notify2_")
                    && !nm.usesString("sound_")
                    && !nm.usesString("NoSound")) {
                muteDialogM = nm;
            }

            if (!hasMuteParamCounts(nm.paramDescs, 2, "I")) continue;
            if ("muteUntil".equals(nm.name)) {
                exactMuteUntil = nm.name;
            } else if ("setDialogNotificationsSettings".equals(nm.name)) {
                exactSetDlgNotif = nm.name;
            }
            if (nm.usesString("notify2_") && nm.usesString("notifyuntil_") && !nm.usesString("sound_")) {
                muteIntCands.add(nm);
            }
        }

        if (muteDialogM != null) {
            ctx.addMethod("NotificationsController", "muteDialog", muteDialogM.name);
        }

        String muteUntilName = exactMuteUntil;
        if (muteUntilName == null && !muteIntCands.isEmpty()) {
            if (muteDialogM != null) {
                Set<String> mdCalls = new HashSet<>();
                for (DexScanner.MethodRef mr : scanner.getCalledMethodsInMethod(
                        notifCtrlDesc, muteDialogM.name, muteDialogM.paramDescs, notifCtrlDesc)) {
                    if ("V".equals(mr.returnDesc) && mr.paramDescs.length == 3) {
                        mdCalls.add(mr.name);
                    }
                }
                for (DexScanner.MethodInfo c : muteIntCands) {
                    if (mdCalls.contains(c.name)) {
                        muteUntilName = c.name;
                        break;
                    }
                }
            }
            if (muteUntilName == null) {
                DexScanner.MethodInfo smallest = null;
                for (DexScanner.MethodInfo c : muteIntCands) {
                    if (smallest == null || c.getInsnsSize() < smallest.getInsnsSize()) {
                        smallest = c;
                    }
                }
                if (smallest != null) {
                    muteUntilName = smallest.name;
                }
            }
        }
        if (muteUntilName != null) {
            ctx.addMethod("NotificationsController", "muteUntil", muteUntilName);
        }

        String setDlgNotifName = exactSetDlgNotif;
        if (setDlgNotifName == null) {
            for (DexScanner.MethodInfo c : muteIntCands) {
                if (!c.name.equals(muteUntilName)) {
                    setDlgNotifName = c.name;
                    break;
                }
            }
        }
        if (setDlgNotifName != null) {
            ctx.addMethod("NotificationsController", "setDialogNotificationsSettings", setDlgNotifName);
        }
    }

    private static void resolveDownloadController(
            MappingContext ctx,
            DexScanner scanner,
            String baseControllerDesc,
            String msgObjDesc,
            String tlMessageDesc) {
        String downloadCtrlDesc = MappingContext.findClassByStringsWithFallback(
                scanner, "Lorg/telegram/messenger/", baseControllerDesc, "mobilePreset");
        if (downloadCtrlDesc == null) return;

        ctx.addClass(ClassNames.DOWNLOAD_CONTROLLER, downloadCtrlDesc);
        if (msgObjDesc != null) {
            String canDlObj = MappingContext.hasMethodNamed(scanner, downloadCtrlDesc, "canDownloadMedia")
                    ? "canDownloadMedia"
                    : scanner.findSingleMethod(downloadCtrlDesc, false, "Z", msgObjDesc);
            if (canDlObj != null) {
                ctx.addMethod("DownloadController", "canDownloadMediaObj", canDlObj);
            }
        }
        if (tlMessageDesc != null) {
            String canDlMsg = MappingContext.hasMethodNamed(scanner, downloadCtrlDesc, "canDownloadMedia")
                    ? "canDownloadMedia"
                    : scanner.findSingleMethod(downloadCtrlDesc, false, "I", tlMessageDesc);
            if (canDlMsg != null) {
                ctx.addMethod("DownloadController", "canDownloadMediaMsg", canDlMsg);
            }
        }
    }

    private static void resolveContactsController(MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        String rawDesc = DexScanner.javaToDesc(ClassNames.CONTACTS_CONTROLLER);
        String resolvedDesc = null;
        if (MappingContext.hasClass(scanner, rawDesc)
                && MappingContext.hasFieldNamed(scanner, rawDesc, "contactsDict")
                && MappingContext.hasMethodNamed(scanner, rawDesc, "getInstance")) {
            ctx.addClass(ClassNames.CONTACTS_CONTROLLER, rawDesc);
            ctx.addMethod("ContactsController", "getInstance", "getInstance");
            ctx.addField("ContactsController", "contactsDict", "contactsDict");
            resolvedDesc = rawDesc;
        } else {
            String baseCtrlDesc = msgCtrlDesc != null ? scanner.getSuperClass(msgCtrlDesc) : null;
            if ("Ljava/lang/Object;".equals(baseCtrlDesc)) baseCtrlDesc = null;
            final String[] found = new String[3];
            final int[] hits = new int[1];
            scanner.findClassByPredicate(null, baseCtrlDesc, (desc, fields, methods) -> {
                if (desc.equals(msgCtrlDesc)) return false;
                int hmCount = 0;
                int chmCount = 0;
                for (DexScanner.FieldInfo f : fields) {
                    if (f.isStatic) continue;
                    if ("Ljava/util/HashMap;".equals(f.typeDesc)) hmCount++;
                    else if (f.typeDesc.endsWith("/ConcurrentHashMap;")) chmCount++;
                }
                if (hmCount < 4 || chmCount < 1) return false;

                String instM = null;
                for (DexScanner.MethodInfo m : methods) {
                    if (m.isStatic && m.paramDescs.length == 1
                            && "I".equals(m.paramDescs[0]) && desc.equals(m.returnDesc)) {
                        instM = m.name;
                        break;
                    }
                }
                if (instM == null) return false;

                String dictF = null;
                for (DexScanner.MethodInfo m : methods) {
                    if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                            && "J".equals(m.paramDescs[0]) && m.getInsnsSize() >= 5 && m.getInsnsSize() <= 35) {
                        for (DexScanner.FieldInfo rf : scanner.getReadInstanceFieldsInMethod(desc, m.name, m.paramDescs, desc)) {
                            if (rf.typeDesc.endsWith("/ConcurrentHashMap;")) {
                                dictF = rf.name;
                                break;
                            }
                        }
                        if (dictF != null) break;
                    }
                }
                if (dictF != null) {
                    hits[0]++;
                    found[0] = desc;
                    found[1] = instM;
                    found[2] = dictF;
                }
                return false;
            });
            if (hits[0] == 1 && found[0] != null) {
                ctx.addClass(ClassNames.CONTACTS_CONTROLLER, found[0]);
                ctx.addMethod("ContactsController", "getInstance", found[1]);
                ctx.addField("ContactsController", "contactsDict", found[2]);
                resolvedDesc = found[0];
            }
        }
        if (resolvedDesc != null) {
            resolveFormatNameMethods(ctx, scanner, resolvedDesc);
            resolveReadContactsFromPhoneBook(ctx, scanner, resolvedDesc);
        }
    }

    private static void resolveReadContactsFromPhoneBook(
            MappingContext ctx, DexScanner scanner, String ccDesc) {
        String readPb = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(ccDesc)) {
            if (m.isStatic || m.paramDescs.length != 0 || !"Ljava/util/HashMap;".equals(m.returnDesc)) {
                continue;
            }
            if ("readContactsFromPhoneBook".equals(m.name)) {
                readPb = m.name;
                break;
            }
            if (readPb == null && m.usesString("contacts sync disabled")) {
                readPb = m.name;
            }
        }
        if (readPb != null) {
            ctx.addMethod("ContactsController", "readContactsFromPhoneBook", readPb);
        }
    }

    private static void resolveFormatNameMethods(MappingContext ctx, DexScanner scanner, String ccDesc) {
        DexScanner.MethodInfo m2 = null;
        for (DexScanner.MethodInfo m : scanner.getMethods(ccDesc)) {
            if (m.isStatic && "Ljava/lang/String;".equals(m.returnDesc)
                    && m.paramDescs.length == 2
                    && "Ljava/lang/String;".equals(m.paramDescs[0])
                    && "Ljava/lang/String;".equals(m.paramDescs[1])) {
                if ("formatName".equals(m.name)) {
                    m2 = m;
                    break;
                }
                if (m2 == null) {
                    m2 = m;
                }
            }
        }
        if (m2 == null) return;
        ctx.addMethod("ContactsController", "formatName", m2.name);
        List<DexScanner.MethodRef> selfCalls = scanner.getCalledMethodsInMethod(ccDesc, m2.name, m2.paramDescs, ccDesc);
        for (DexScanner.MethodRef ref : selfCalls) {
            if ("Ljava/lang/String;".equals(ref.returnDesc) && ref.paramDescs.length == 3) {
                ctx.addMethod("ContactsController", "formatNameCore", ref.name);
                return;
            }
        }
        ctx.addMethod("ContactsController", "formatNameCore", m2.name);
    }

    public static String resolveMarkMessagesAsDeletedMaxId(DexScanner scanner, String msgStorageDesc) {
        if (scanner == null || msgStorageDesc == null) return null;
        List<DexScanner.MethodInfo> methods = scanner.getMethods(msgStorageDesc);
        for (DexScanner.MethodInfo m : methods) {
            if (!m.isStatic && m.codeOff != 0
                    && "markMessagesAsDeleted".equals(m.name)
                    && m.paramDescs.length == 4
                    && "J".equals(m.paramDescs[0]) && "I".equals(m.paramDescs[1])
                    && "Z".equals(m.paramDescs[2]) && "Z".equals(m.paramDescs[3])) {
                return "markMessagesAsDeleted";
            }
        }
        String matched = null;
        int matchCount = 0;
        for (DexScanner.MethodInfo m : methods) {
            if (m.isStatic || m.codeOff == 0 || m.paramDescs.length != 4
                    || !"J".equals(m.paramDescs[0]) || !"I".equals(m.paramDescs[1])
                    || !"Z".equals(m.paramDescs[2]) || !"Z".equals(m.paramDescs[3])
                    || m.getInsnsSize() > 60) {
                continue;
            }
            if (m.usesStringContaining("unread_reactions") || m.usesStringContaining("unread_poll_votes")) {
                continue;
            }
            boolean hasDeleteEvidence = m.usesStringContaining("DELETE FROM messages_v2");
            if (!hasDeleteEvidence) {
                for (DexScanner.MethodRef ref : scanner.getCalledMethodsInMethod(
                        msgStorageDesc, m.name, m.paramDescs, msgStorageDesc)) {
                    for (DexScanner.MethodInfo callee : methods) {
                        if (callee.codeOff != 0 && callee.name.equals(ref.name)
                                && java.util.Arrays.equals(callee.paramDescs, ref.paramDescs)
                                && callee.usesStringContaining("DELETE FROM messages_v2")) {
                            hasDeleteEvidence = true;
                            break;
                        }
                    }
                    if (hasDeleteEvidence) break;
                }
            }
            if (hasDeleteEvidence) {
                matched = m.name;
                matchCount++;
            }
        }
        return matchCount == 1 ? matched : null;
    }

    private static boolean isLongSparseIntArrayDesc(DexScanner scanner, String typeDesc) {
        if ("Lorg/telegram/messenger/support/LongSparseIntArray;".equals(typeDesc)) return true;
        if (typeDesc == null || !typeDesc.startsWith("L")
                || typeDesc.startsWith("Ljava/") || typeDesc.startsWith("Landroid/")) {
            return false;
        }
        int longArr = 0, intArr = 0, intFld = 0, other = 0;
        for (DexScanner.FieldInfo f : scanner.getFields(typeDesc)) {
            if (f.isStatic) continue;
            if ("[J".equals(f.typeDesc)) longArr++;
            else if ("[I".equals(f.typeDesc)) intArr++;
            else if ("I".equals(f.typeDesc)) intFld++;
            else other++;
        }
        return longArr == 1 && intArr == 1 && intFld == 1 && other == 0;
    }

    private static void resolveBlockedPeersField(MappingContext ctx, DexScanner scanner, String msgCtrlDesc) {
        if (msgCtrlDesc == null) return;
        if (MappingContext.hasFieldNamed(scanner, msgCtrlDesc, "blockePeers")) {
            ctx.addField("MessagesController", "blockePeers", "blockePeers");
            return;
        }
        String blockReqDesc = ctx.resolvedDescOrRaw("org.telegram.tgnet.TLRPC$TL_contacts_block");
        for (DexScanner.MethodInfo m : scanner.getMethods(msgCtrlDesc)) {
            if (m.isStatic || !"V".equals(m.returnDesc) || m.paramDescs.length != 1 || !"J".equals(m.paramDescs[0])) {
                continue;
            }
            List<DexScanner.FieldInfo> reads = scanner.getReadInstanceFieldsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, msgCtrlDesc);
            String lsiaField = null;
            int lsiaCount = 0;
            for (DexScanner.FieldInfo rf : reads) {
                if (isLongSparseIntArrayDesc(scanner, rf.typeDesc)) {
                    if (!rf.name.equals(lsiaField)) {
                        lsiaField = rf.name;
                        lsiaCount++;
                    }
                }
            }
            if (lsiaCount != 1 || lsiaField == null) continue;
            List<DexScanner.MethodRef> blockCalls = scanner.getCalledMethodsInMethod(
                    msgCtrlDesc, m.name, m.paramDescs, blockReqDesc);
            if (m.instantiatesClass(blockReqDesc) || !blockCalls.isEmpty()) {
                ctx.addField("MessagesController", "blockePeers", lsiaField);
                return;
            }
        }
    }


    private static String resolveSelectedAccountField(
            DexScanner scanner, String userConfigDesc, String getInstName) {
        if (scanner == null || userConfigDesc == null) return null;

        for (DexScanner.FieldInfo f : scanner.getFields(userConfigDesc)) {
            if (f.isStatic && "I".equals(f.typeDesc) && "selectedAccount".equals(f.name)) {
                return f.name;
            }
        }

        for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
            if (m.codeOff != 0 && m.usesString("selectedAccount")) {
                for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(
                        userConfigDesc, m.name, m.paramDescs, userConfigDesc)) {
                    if ("I".equals(wf.typeDesc)) {
                        return wf.name;
                    }
                }
            }
        }

        String single = scanner.findSingleField(userConfigDesc, true, "I");
        if (single != null) {
            return single;
        }

        Set<String> excludedMaxFields = new HashSet<>();
        if (getInstName != null) {
            for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                    userConfigDesc, getInstName, new String[]{"I"}, userConfigDesc)) {
                if ("I".equals(rf.typeDesc)) {
                    excludedMaxFields.add(rf.name);
                }
            }
        }

        String launchActDesc = DexScanner.javaToDesc(ClassNames.LAUNCH_ACTIVITY);
        for (DexScanner.MethodInfo m : scanner.getMethods(launchActDesc)) {
            if (m.codeOff == 0) continue;
            for (DexScanner.FieldInfo wf : scanner.getWrittenStaticFieldsInMethod(
                    launchActDesc, m.name, m.paramDescs, userConfigDesc)) {
                if ("I".equals(wf.typeDesc) && !excludedMaxFields.contains(wf.name)) {
                    return wf.name;
                }
            }
        }

        for (DexScanner.MethodInfo m : scanner.getMethods(userConfigDesc)) {
            if (!m.isStatic || !"I".equals(m.returnDesc) || m.paramDescs.length != 0) continue;
            String candidate = null;
            boolean valid = true;
            for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                    userConfigDesc, m.name, new String[0], userConfigDesc)) {
                if ("I".equals(rf.typeDesc) && !excludedMaxFields.contains(rf.name)) {
                    if (candidate == null) {
                        candidate = rf.name;
                    } else if (!candidate.equals(rf.name)) {
                        valid = false;
                        break;
                    }
                }
            }
            if (valid && candidate != null) {
                return candidate;
            }
        }

        return null;
    }

    private static String resolveUserConfigInstanceField(
            DexScanner scanner, String userConfigDesc, String getInstName) {
        if (scanner == null || userConfigDesc == null) return null;
        String arrayTypeDesc = "[" + userConfigDesc;
        String matchedArray = null;
        int arrayCount = 0;
        boolean hasLiteralInstance = false;
        for (DexScanner.FieldInfo f : scanner.getFields(userConfigDesc)) {
            if (!f.isStatic) continue;
            if (arrayTypeDesc.equals(f.typeDesc)) {
                if (MappingKeys.FIELD_INSTANCE.equals(f.name)) {
                    return f.name;
                }
                matchedArray = f.name;
                arrayCount++;
            } else if (MappingKeys.FIELD_INSTANCE.equals(f.name)) {
                hasLiteralInstance = true;
            }
        }
        if (arrayCount == 1 && matchedArray != null) {
            return matchedArray;
        }
        if (getInstName != null) {
            String firstSparse = null;
            for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                    userConfigDesc, getInstName, new String[]{"I"}, userConfigDesc)) {
                if (arrayTypeDesc.equals(rf.typeDesc)) {
                    return rf.name;
                }
                if ("Landroid/util/SparseArray;".equals(rf.typeDesc) && firstSparse == null) {
                    firstSparse = rf.name;
                }
            }
            if (firstSparse != null) {
                return firstSparse;
            }
        }
        return hasLiteralInstance ? MappingKeys.FIELD_INSTANCE : null;
    }

    private static String resolveCustomUserConfigInstanceField(
            MappingContext ctx, DexScanner scanner, String userConfigDesc, String getInstName) {
        if (scanner == null || userConfigDesc == null || getInstName == null) return null;
        String[] getParams = new String[]{"I"};
        List<DexScanner.MethodRef> calls = scanner.getCalledMethodsInMethod(
                userConfigDesc, getInstName, getParams, null);
        java.util.Map<String, String> ownerToGet = new java.util.LinkedHashMap<>();
        java.util.Set<String> ownersWithPut = new java.util.HashSet<>();
        for (DexScanner.MethodRef ref : calls) {
            String owner = ref.ownerDesc;
            if (owner == null || !owner.startsWith("L") || owner.startsWith("[")
                    || owner.startsWith("Ljava/") || owner.startsWith("Landroid/")
                    || owner.startsWith("Landroidx/") || owner.equals(userConfigDesc)) {
                continue;
            }
            if ("Ljava/lang/Object;".equals(ref.returnDesc)
                    && ref.paramDescs.length == 1 && "I".equals(ref.paramDescs[0])) {
                ownerToGet.putIfAbsent(owner, ref.name);
            } else if ("V".equals(ref.returnDesc)
                    && ref.paramDescs.length == 2 && "I".equals(ref.paramDescs[0])
                    && "Ljava/lang/Object;".equals(ref.paramDescs[1])) {
                ownersWithPut.add(owner);
            }
        }
        String matchedMapDesc = null;
        String matchedGetMethod = null;
        for (java.util.Map.Entry<String, String> e : ownerToGet.entrySet()) {
            if (ownersWithPut.contains(e.getKey())) {
                matchedMapDesc = e.getKey();
                matchedGetMethod = e.getValue();
                break;
            }
        }
        if (matchedMapDesc == null || matchedGetMethod == null) return null;
        for (DexScanner.FieldInfo rf : scanner.getReadStaticFieldsInMethod(
                userConfigDesc, getInstName, getParams, userConfigDesc)) {
            if (matchedMapDesc.equals(rf.typeDesc)) {
                ctx.addMethod("UserConfigInstanceMap", "get", matchedGetMethod);
                return rf.name;
            }
        }
        return null;
    }

    /**
     * Resolves Nagram's {@code extended} account-limit validator class (e.g. {@code ak4.i(Z)Z}).
     * Skips non-Nagram APKs in O(log S) time when {@code "[a-fA-F0-9]{64}"} is absent.
     */
    private static void resolveNagramExtendedAccounts(MappingContext ctx, DexScanner scanner) {
        if (ctx == null || scanner == null) return;
        String extDesc = scanner.findClassByStrings(null, null, "[a-fA-F0-9]{64}", "extended");
        if (extDesc == null) return;

        String superDesc = scanner.getSuperClass(extDesc);
        if (!classUsesString(scanner, extDesc, "nekoremoteconfig")
                && !classUsesString(scanner, superDesc, "nekoremoteconfig")) {
            return;
        }

        String checkMethod = scanner.findSingleMethod(extDesc, false, "Z", "Z");
        if (checkMethod == null) {
            for (DexScanner.MethodInfo m : scanner.getMethods(extDesc)) {
                if (!m.isStatic && "Z".equals(m.returnDesc) && m.paramDescs.length == 1
                        && "Z".equals(m.paramDescs[0]) && m.usesString("clipboard")) {
                    checkMethod = m.name;
                    break;
                }
            }
        }
        if (checkMethod != null) {
            ctx.addClass(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, extDesc);
            ctx.addMethod(MappingKeys.OWNER_NAGRAM_EXTENDED_ACCOUNTS, MappingKeys.METHOD_CHECK, checkMethod);
        }
    }

    private static String resolveDialogPhotosClass(DexScanner scanner, String msgCtrlDesc) {
        if (MappingContext.hasClass(scanner, "Lorg/telegram/messenger/MessagesController$DialogPhotos;")) {
            return "Lorg/telegram/messenger/MessagesController$DialogPhotos;";
        }
        String anchorDesc = scanner.findClassByStrings(
                null, null, "REPLACE INTO dialog_photos VALUES(?, ?, ?, ?)");
        if (anchorDesc == null) return null;
        if (isDialogPhotosCandidate(scanner, msgCtrlDesc, anchorDesc)) {
            return anchorDesc;
        }
        for (DexScanner.FieldInfo f : scanner.getFields(anchorDesc)) {
            if (!f.isStatic && f.typeDesc.startsWith("L")
                    && isDialogPhotosCandidate(scanner, msgCtrlDesc, f.typeDesc)) {
                return f.typeDesc;
            }
        }
        return null;
    }

    private static boolean isDialogPhotosCandidate(DexScanner scanner, String msgCtrlDesc, String candDesc) {
        if (candDesc == null || msgCtrlDesc == null) return false;
        String photosField = MappingContext.hasFieldNamed(scanner, candDesc, "photos")
                ? "photos"
                : scanner.findSingleField(candDesc, false, "Ljava/util/ArrayList;");
        if (photosField == null) return false;
        String getter = MappingContext.hasMethodNamed(scanner, msgCtrlDesc, "getDialogPhotos")
                ? "getDialogPhotos"
                : scanner.findSingleMethod(msgCtrlDesc, false, candDesc, "J");
        return getter != null;
    }

    private static boolean classUsesString(DexScanner scanner, String classDesc, String target) {
        if (scanner == null || classDesc == null || target == null) return false;
        for (DexScanner.MethodInfo m : scanner.getMethods(classDesc)) {
            if (m.codeOff != 0 && m.usesString(target)) {
                return true;
            }
        }
        return false;
    }

}
