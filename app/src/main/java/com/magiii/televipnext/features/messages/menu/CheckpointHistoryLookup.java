package com.magiii.televipnext.features.messages.menu;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.features.messages.menu.MessageBookmarksStore.ReadingCheckpoint;
import com.magiii.televipnext.telegram.obfuscate.auto.DexScanner;
import com.magiii.televipnext.telegram.virtuals.messenger.MessagesController;
import com.magiii.televipnext.telegram.virtuals.tgnet.ConnectionsManager;
import com.magiii.televipnext.telegram.virtuals.tgnet.RequestDelegate;
import com.magiii.televipnext.telegram.virtuals.tgnet.TLRPC;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Resolves a missing checkpoint through the host's read-only history APIs. */
final class CheckpointHistoryLookup {
    interface Callback { void complete(CheckpointBoundary boundary); }
    private interface PageCallback { void complete(boolean success, CheckpointBoundary boundary); }
    private static volatile RequestBinding history, replies;

    private static final class RequestBinding {
        final String className, peer;
        final List<String> ints;
        RequestBinding(String className, String peer, List<String> ints) {
            this.className = className;
            this.peer = peer;
            this.ints = ints;
        }
    }

    private static synchronized RequestBinding resolve(boolean topic) throws Exception {
        RequestBinding cached = topic ? replies : history;
        if (cached != null) return cached;
        if (Utils.sourceDir == null) return null;
        DexScanner scanner = new DexScanner(Utils.sourceDir);
        int constructor = topic ? 0x22ddd30c : 0x4423e6c5;
        Class<?> tlObject = ClassLoad.getClass(ClassNames.TL_OBJECT);
        if (tlObject == null) return null;
        String base = DexScanner.javaToDesc(tlObject.getName());
        RequestBinding[] result = new RequestBinding[1];
        scanner.findClassByPredicate(null, (desc, fields, methods) -> {
            if (!scanner.isSubclassOf(desc, base)) return false;
            for (DexScanner.MethodInfo method : methods) {
                if (method.isStatic || !"V".equals(method.returnDesc) || method.paramDescs.length != 1
                        || !method.containsConstInt(constructor) || method.countDistinctTlConstructors() != 1) continue;
                List<String> ints = new ArrayList<>();
                String peer = null;
                for (DexScanner.FieldInfo field : scanner.getReadInstanceFieldsInMethod(
                        desc, method.name, method.paramDescs, desc)) {
                    if ("I".equals(field.typeDesc) && !ints.contains(field.name)) ints.add(field.name);
                    else if (field.typeDesc.startsWith("L") && peer == null) peer = field.name;
                }
                if (peer != null && ints.size() >= (topic ? 5 : 4)) {
                    result[0] = new RequestBinding(DexScanner.descToJava(desc), peer, ints);
                    return true;
                }
            }
            return false;
        });
        if (topic) replies = result[0]; else history = result[0];
        return result[0];
    }

    static void find(ReadingCheckpoint cp, Callback callback) {
        new Thread(() -> {
            try {
                RequestBinding binding = resolve(cp.topicId > 0);
                if (binding == null) { MainThread.post(() -> callback.complete(null)); return; }
                MainThread.post(() -> request(cp, binding, false, (success, older) -> {
                    if (!success) { callback.complete(null); return; }
                    if (older == null || (cp.groupedId != 0 && older.group != cp.groupedId)) {
                        request(cp, binding, true, (newerSuccess, newer) -> {
                            if (newerSuccess && newer != null && cp.matchesMessage(newer.id, newer.group)) {
                                callback.complete(new CheckpointBoundary(newer.id, newer.group, false));
                            } else if (older != null) callback.complete(older);
                            else callback.complete(newerSuccess ? newer : null);
                        });
                    } else callback.complete(older);
                }));
            } catch (Throwable ignored) {
                MainThread.post(() -> callback.complete(null));
            }
        }, "CheckpointHistory").start();
    }

    private static void request(ReadingCheckpoint cp, RequestBinding binding, boolean newer, PageCallback callback) {
        try {
            boolean topic = cp.topicId > 0;
            if (topic && cp.topicId > Integer.MAX_VALUE) { callback.complete(false, null); return; }
            Object peer = MessagesController.getInstance(cp.account).getInputPeer(cp.dialogId);
            if (peer == null) { callback.complete(false, null); return; }
            Class<?> type = Class.forName(binding.className, false, Utils.classLoader);
            Object request = ClassLoad.instantiateTlClass(type, null);
            if (request == null) { callback.complete(false, null); return; }
            Field peerField = type.getDeclaredField(binding.peer);
            if (!peerField.getType().isInstance(peer)) { callback.complete(false, null); return; }
            peerField.setAccessible(true);
            peerField.set(request, peer);
            // History and replies share an offset layout; replies also starts with the topic ID.
            int start = topic ? 1 : 0;
            if (topic) setInt(type, request, binding.ints.get(0), (int) cp.topicId);
            setInt(type, request, binding.ints.get(start), newer ? cp.messageId
                    : cp.messageId == Integer.MAX_VALUE ? cp.messageId : cp.messageId + 1);
            setInt(type, request, binding.ints.get(start + 1), 0);
            setInt(type, request, binding.ints.get(start + 2), newer ? -1 : 0);
            setInt(type, request, binding.ints.get(start + 3), 1);
            Object delegate = RequestDelegate.run((response, error) -> {
                CheckpointBoundary result = null;
                boolean valid = false;
                if (response != null && error == null) {
                    try {
                        List<Object> messages = new TLRPC.messages_Messages(response).getMessages();
                        if (messages != null) {
                            valid = true;
                            for (Object raw : messages) {
                                int id = MappedReflect.getInt(raw, "TLRPC$Message", "id", 0);
                                long group = MappedReflect.getLong(raw, "TLRPC$Message", "grouped_id", 0L);
                                if (id <= 0 || (newer ? id < cp.messageId : id > cp.messageId)) continue;
                                result = new CheckpointBoundary(id, group, newer && !cp.matchesMessage(id, group));
                                break;
                            }
                        }
                    } catch (Throwable ignored) { valid = false; }
                }
                CheckpointBoundary found = result;
                boolean success = valid;
                MainThread.post(() -> callback.complete(success, found));
            });
            if (delegate == null || ConnectionsManager.getInstance(cp.account).sendRequestWithId(request, delegate) < 0) {
                callback.complete(false, null);
            }
        } catch (Throwable ignored) {
            callback.complete(false, null);
        }
    }

    private static void setInt(Class<?> type, Object instance, String name, int value) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.setInt(instance, value);
    }
}
