package com.magiii.televipnext.telegram.virtuals.messenger;

import com.magiii.televipnext.core.logging.Logger;
import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Field;

public class FileLoadOperation {

    private final Object fileOperation;

    public FileLoadOperation(Object fileOperation){ this.fileOperation = fileOperation; }

    private Field findField(String mappedKey) {
        if (fileOperation == null) return null;
        String fieldName = Obfuscate.getFieldName("FileLoadOperation", mappedKey);
        Field field = ReflectHelper.findFieldIfExists(fileOperation.getClass(), fieldName);
        if (field != null) field.setAccessible(true);
        return field;
    }

    private void setIntFieldIfPresent(String mappedKey, int v) {
        Field field = findField(mappedKey);
        if (field == null) return;
        try {
            Class<?> type = field.getType();
            if (type == byte.class) {
                field.setByte(fileOperation, (byte) Math.max(Byte.MIN_VALUE, Math.min(Byte.MAX_VALUE, v)));
            } else if (type == short.class) {
                field.setShort(fileOperation, (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, v)));
            } else if (type == int.class) {
                field.setInt(fileOperation, v);
            }
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    private int getIntFieldIfPresent(String mappedKey, int defValue) {
        Field field = findField(mappedKey);
        if (field == null) return defValue;
        try {
            Class<?> type = field.getType();
            if (type == byte.class) return field.getByte(fileOperation);
            if (type == short.class) return field.getShort(fileOperation);
            if (type == int.class) return field.getInt(fileOperation);
        } catch (Throwable t) {
            Logger.e(t);
        }
        return defValue;
    }

    private boolean getBooleanFieldIfPresent(String mappedKey) {
        Field field = findField(mappedKey);
        if (field == null || field.getType() != boolean.class) return false;
        try {
            return field.getBoolean(fileOperation);
        } catch (Throwable t) {
            Logger.e(t);
            return false;
        }
    }

    private void setBooleanFieldIfPresent(String mappedKey, boolean v) {
        Field field = findField(mappedKey);
        if (field == null || field.getType() != boolean.class) return;
        try {
            field.setBoolean(fileOperation, v);
        } catch (Throwable t) {
            Logger.e(t);
        }
    }

    public void setDownloadChunkSizeBig(int v) {
        setIntFieldIfPresent("downloadChunkSizeBig", v);
    }

    public void setMaxDownloadRequests(int v) {
        setIntFieldIfPresent("maxDownloadRequests", v);
    }

    public void setMaxDownloadRequestsBig(int v) {
        setIntFieldIfPresent("maxDownloadRequestsBig", v);
    }

    public void setMaxCdnParts(int v) {
        setIntFieldIfPresent("maxCdnParts", v);
    }

    public void setDownloadConnectionsCount(int v) {
        setIntFieldIfPresent("downloadConnectionsCount", v);
    }

    public void setCurrentMaxDownloadRequests(int v) {
        setIntFieldIfPresent("currentMaxDownloadRequests", v);
    }

    public int getCurrentDownloadChunkSize() {
        return getIntFieldIfPresent("currentDownloadChunkSize", 0);
    }

    public int getCurrentMaxDownloadRequests() {
        return getIntFieldIfPresent("currentMaxDownloadRequests", 0);
    }

    public void setUseDownloadByteBudget(boolean v) {
        setBooleanFieldIfPresent("useDownloadByteBudget", v);
    }

    public boolean isStory() {
        return getBooleanFieldIfPresent("isStory");
    }

    public boolean isForceSmallChunk() {
        return getBooleanFieldIfPresent("forceSmallChunk");
    }

}
