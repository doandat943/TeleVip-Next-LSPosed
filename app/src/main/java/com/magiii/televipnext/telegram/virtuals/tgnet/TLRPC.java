package com.magiii.televipnext.telegram.virtuals.tgnet;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.core.utils.Utils;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;

public class TLRPC {

    /** Allocates a synthetic {@code TLRPC$TL_error} with {@code code} and {@code text}. */
    public static Object buildTlError(int code, String text) {
        Object err = ClassLoad.newTlInstance(ClassNames.TL_ERROR);
        if (err == null) {
            Class<?> errCls = ClassLoad.getClass(ClassNames.TL_ERROR, Utils.classLoader, false);
            if (errCls != null) err = ReflectHelper.allocateInstance(errCls);
        }
        if (err == null) return null;
        MappedReflect.setInt(err, "TL_error", "code", code);
        MappedReflect.setObject(err, "TL_error", "text", text != null ? text : "ERROR");
        return err;
    }

    public static class Peer {
        final Object peer;

        public Peer(Object peer) {
            this.peer = peer;
        }

        public long getUser_id() {
            return MappedReflect.getLong(peer, "TLRPC$Peer", "user_id");
        }

        public long getChat_id() {
            return MappedReflect.getLong(peer, "TLRPC$Peer", "chat_id");
        }

        public long getChannel_id() {
            return MappedReflect.getLong(peer, "TLRPC$Peer", "channel_id");
        }

        public long toDialogId() {
            return toDialogId(peer);
        }

        public static long toDialogId(Object peer) {
            if (peer == null) return 0L;
            long uid = MappedReflect.getLong(peer, "TLRPC$Peer", "user_id");
            if (uid != 0L) return uid;
            long cid = MappedReflect.getLong(peer, "TLRPC$Peer", "channel_id");
            if (cid != 0L) return -cid;
            long gid = MappedReflect.getLong(peer, "TLRPC$Peer", "chat_id");
            if (gid != 0L) return -gid;
            return 0L;
        }
    }

    public static class User {
        Object user;

        public User(Object user) {
            this.user = user;
        }

        public String getPhone() {
            return MappedReflect.getString(user, "TLRPC$User", "phone");
        }

        public Object getUser(){
            return user;
        }

        public static String formatDisplayName(Object user) {
            if (user == null) return null;
            String first = MappedReflect.getString(user, "TLRPC$User", "first_name");
            String last = MappedReflect.getString(user, "TLRPC$User", "last_name");
            String a = first != null ? first.trim() : "";
            String b = last != null ? last.trim() : "";
            String joined = a.isEmpty() ? b : (b.isEmpty() ? a : (a + " " + b));
            if (!joined.isEmpty()) return joined;
            String username = MappedReflect.getString(user, "TLRPC$User", "username");
            return username != null && !username.trim().isEmpty() ? "@" + username.trim() : null;
        }
    }

    public static class Message {
        private final Object message;
        private int id;
        public Message(Object message) {
            this.message = message;
        }

        public int getId() {
            if (id == 0) {
                id = MappedReflect.getInt(message, "TLRPC$Message", "id", 0);
            }
            return id;
        }

        public String getMessage() {
            return MappedReflect.getString(message, "TLRPC$Message", "message");
        }

        public Peer getFrom_id() {
            Object raw = MappedReflect.getObject(message, "TLRPC$Message", "from_id");
            return raw != null ? new TLRPC.Peer(raw) : null;
        }

        public MessageFwdHeader getFwd_from() {
            Object raw = MappedReflect.getObject(message, "TLRPC$Message", "fwd_from");
            return raw != null ? new MessageFwdHeader(raw) : null;
        }

        public int getFlags() {
            return MappedReflect.getInt(message, "TLRPC$Message", "flags", 0);
        }

        public int getDate() {
            return MappedReflect.getInt(message, "TLRPC$Message", "date", 0);
        }

        public Object get_Message() {
            return message;
        }

        public void setFlags(int flags) {
            MappedReflect.setInt(message, "TLRPC$Message", "flags", flags);
        }

        public static Message TLdeserialize(NativeByteBuffer stream, int constructor, boolean exception) {
            if (stream == null || stream.nativeByteBuffer == null) return null;
            Class<?> msgCls = ClassLoad.getClass(ClassNames.MESSAGE);
            if (msgCls == null) return null;
            Object rawStream = stream.nativeByteBuffer;
            String mapped = Obfuscate.getMethodName("TLRPC$Message", "TLdeserialize");
            for (String candidate : new String[]{mapped, "TLdeserialize"}) {
                if (candidate == null || candidate.isEmpty()) continue;
                for (Method m : msgCls.getDeclaredMethods()) {
                    if (!Modifier.isStatic(m.getModifiers()) || !candidate.equals(m.getName())) continue;
                    Class<?>[] pt = m.getParameterTypes();
                    if (pt.length == 3 && pt[0].isInstance(rawStream)
                            && pt[1] == int.class && pt[2] == boolean.class) {
                        try {
                            m.setAccessible(true);
                            Object raw = m.invoke(null, rawStream, constructor, exception);
                            return raw != null ? new Message(raw) : null;
                        } catch (Throwable ignored) {
                            return null;
                        }
                    }
                }
            }
            return null;
        }
    }

    public static class InputPeer {

        private final Object inputPeer;

        public InputPeer(Object message) {
            this.inputPeer = message;
        }

        public Object getInputPeer() {
            return inputPeer;
        }

    }

    public static class messages_Messages {
        Object messages_Messages;

        public messages_Messages(Object messages) {
            messages_Messages = messages;
        }

        public ArrayList<Object> getMessages() {
            return MappedReflect.getList(messages_Messages, "TLRPC$messages_Messages", "messages");
        }
    }

    public static class TL_updateDeleteChannelMessages {
        private final Object tl_updateDeleteChannelMessages;

        public TL_updateDeleteChannelMessages(Object instance) {
            this.tl_updateDeleteChannelMessages = instance;
        }

        public long getChannelID() {
            return MappedReflect.getLong(tl_updateDeleteChannelMessages, "TL_update$TL_updateDeleteChannelMessages", "channel_id", 0L);
        }

        @SuppressWarnings("unchecked")
        public ArrayList<Integer> getMessages() {
            return (ArrayList<Integer>) (ArrayList<?>) MappedReflect.getList(
                    tl_updateDeleteChannelMessages, "TL_update$TL_updateDeleteChannelMessages", "messages");
        }
    }

    public static class TL_updateDeleteMessages {
        private final Object tl_updateDeleteMessages;

        public TL_updateDeleteMessages(Object instance) {
            this.tl_updateDeleteMessages = instance;
        }

        @SuppressWarnings("unchecked")
        public ArrayList<Integer> getMessages() {
            return (ArrayList<Integer>) (ArrayList<?>) MappedReflect.getList(
                    tl_updateDeleteMessages, "TL_update$TL_updateDeleteMessages", "messages");
        }
    }

    public static class TL_messages_affectedMessages {
        final Object instance;

        public TL_messages_affectedMessages() {
            this.instance = ClassLoad.newTlInstance(ClassNames.TL_MESSAGES_AFFECTED);
        }

        public TL_messages_affectedMessages(Object instance) {
            this.instance = instance;
        }

        public int getPts() {
            return MappedReflect.getInt(instance, "TLRPC$TL_messages_affectedMessages", "pts", 0);
        }

        public int getPtsCount() {
            return MappedReflect.getInt(instance, "TLRPC$TL_messages_affectedMessages", "pts_count", 0);
        }

        public void setPts(int pts) {
            MappedReflect.setInt(instance, "TLRPC$TL_messages_affectedMessages", "pts", pts);
        }

        public void setPtsCount(int pts_count) {
            MappedReflect.setInt(instance, "TLRPC$TL_messages_affectedMessages", "pts_count", pts_count);
        }

        public Object getTL_messages_affectedMessages(){
            return instance;
        }

    }

    public static class MessageFwdHeader {
        private final Object fwdHeader;

        public MessageFwdHeader(Object fwdHeader) {
            this.fwdHeader = fwdHeader;
        }

        public int getDate() {
            return MappedReflect.getInt(fwdHeader, "TLRPC$MessageFwdHeader", "date", 0);
        }
    }
}
