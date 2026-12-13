package com.magiii.televipnext.telegram.virtuals.tgnet;

import com.magiii.televipnext.core.classes.ClassLoad;
import com.magiii.televipnext.core.classes.ClassNames;
import com.magiii.televipnext.core.reflect.MappedReflect;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;

import java.util.ArrayList;

import com.magiii.televipnext.xposed.ReflectHelper;

public class TLRPC {
    public static class Peer {
        final Object peer;

        public Peer(Object peer) {
            this.peer = peer;
        }

        public long getUser_id(){
            return ReflectHelper.getLongField(peer, Obfuscate.getFieldName("TLRPC$Peer", "user_id"));
        }
        public long getChat_id(){
            return ReflectHelper.getLongField(peer, Obfuscate.getFieldName("TLRPC$Peer", "chat_id"));
        }
        public long getChannel_id(){
            return ReflectHelper.getLongField(peer, Obfuscate.getFieldName("TLRPC$Peer", "channel_id"));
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
            return (String) ReflectHelper.getObjectField(user, Obfuscate.getFieldName("TLRPC$User", "phone"));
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

        public Message() {
            this.message = ReflectHelper.newInstance(ClassLoad.getClass(ClassNames.MESSAGE));
        }

        //get
        public int getId(){
            if (id == 0){
                id = ReflectHelper.getIntField(message, Obfuscate.getFieldName("TLRPC$Message", "id"));
            }
            return id;
        }

        public String getMessage(){
            return (String) ReflectHelper.getObjectField(message, Obfuscate.getFieldName("TLRPC$Message", "message"));
        }

        public Peer getFrom_id(){
            return new TLRPC.Peer(ReflectHelper.getObjectField(message, Obfuscate.getFieldName("TLRPC$Message", "from_id")));
        }

        public MessageFwdHeader getFwd_from() {
            Object raw = MappedReflect.getObject(message, "TLRPC$Message", "fwd_from");
            return raw != null ? new MessageFwdHeader(raw) : null;
        }

        public int getFlags(){
            return ReflectHelper.getIntField(message, Obfuscate.getFieldName("TLRPC$Message", "flags"));
        }

        public int getDate() {
            return MappedReflect.getInt(message, "TLRPC$Message", "date", 0);
        }

        public Object get_Message(){
            return message;
        }

        //set
        public void setFlags(int flags){
            ReflectHelper.setIntField(message, Obfuscate.getFieldName("TLRPC$Message", "flags"), flags);
        }

        public static Message TLdeserialize(NativeByteBuffer stream, int constructor, boolean exception){
            return new Message(ReflectHelper.callStaticMethod(ClassLoad.getClass(ClassNames.MESSAGE), Obfuscate.getMethodName("TLRPC$Message", "TLdeserialize"), stream.nativeByteBuffer, constructor, exception));
        }
    }

    public static class InputPeer {

        private final Object inputPeer;

        public InputPeer(Object message) {
            this.inputPeer = message;
        }
        public long getUser_id(){
            return ReflectHelper.getLongField(inputPeer, Obfuscate.getFieldName("TLRPC$InputPeer", "user_id"));
        }
        public long getChat_id(){
            return ReflectHelper.getLongField(inputPeer, Obfuscate.getFieldName("TLRPC$InputPeer", "chat_id"));
        }
        public long getChannel_id(){
            return ReflectHelper.getLongField(inputPeer, Obfuscate.getFieldName("TLRPC$InputPeer", "channel_id"));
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
        public ArrayList<Object> getMessages(){
            return (ArrayList<Object>) ReflectHelper.getObjectField(messages_Messages, Obfuscate.getFieldName("TLRPC$messages_Messages", "messages"));
        }
    }

    public static class TL_updateDeleteChannelMessages {
        private final Object tl_updateDeleteChannelMessages;

        public TL_updateDeleteChannelMessages(Object instance)
        {
            this.tl_updateDeleteChannelMessages = instance;
        }

        public long getChannelID()
        {
            return ReflectHelper.getLongField(tl_updateDeleteChannelMessages,  Obfuscate.getFieldName("TL_update$TL_updateDeleteChannelMessages", "channel_id"));
        }

        public ArrayList<Integer> getMessages() {
            return (ArrayList<Integer>) ReflectHelper.getObjectField(tl_updateDeleteChannelMessages, Obfuscate.getFieldName("TL_update$TL_updateDeleteChannelMessages", "messages"));
        }
    }

    public static class TL_updateDeleteMessages {
        private final Object tl_updateDeleteMessages;

        public TL_updateDeleteMessages(Object instance) {
            this.tl_updateDeleteMessages = instance;
        }

        public ArrayList<Integer> getMessages() {
            return (ArrayList<Integer>) ReflectHelper.getObjectField(tl_updateDeleteMessages, Obfuscate.getFieldName("TL_update$TL_updateDeleteMessages", "messages"));
        }
    }

    public static class TL_messages_affectedMessages {
        final Object instance;

        public TL_messages_affectedMessages() {
            Object created = null;
            try {
                Class<?> cls = ClassLoad.getClass(ClassNames.TL_MESSAGES_AFFECTED);
                if (cls != null) created = ReflectHelper.newInstance(cls);
            } catch (Throwable ignored) {}
            this.instance = created;
        }
        public TL_messages_affectedMessages(Object instance) {
            this.instance = instance;
        }

        public int getPts(){
            if (instance == null) return 0;
            return ReflectHelper.getIntField(instance, Obfuscate.getFieldName("TLRPC$TL_messages_affectedMessages", "pts"));
        }

        public int getPtsCount(){
            if (instance == null) return 0;
            return ReflectHelper.getIntField(instance, Obfuscate.getFieldName("TLRPC$TL_messages_affectedMessages", "pts_count"));
        }
        public void setPts(int pts){
            if (instance == null) return;
            ReflectHelper.setIntField(instance, Obfuscate.getFieldName("TLRPC$TL_messages_affectedMessages", "pts"), pts);
        }

        public void setPtsCount(int pts_count){
            if (instance == null) return;
            ReflectHelper.setIntField(instance, Obfuscate.getFieldName("TLRPC$TL_messages_affectedMessages", "pts_count"), pts_count);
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
