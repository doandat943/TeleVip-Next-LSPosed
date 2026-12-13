package com.magiii.televipnext.telegram.virtuals.sqlite;

import com.magiii.televipnext.telegram.obfuscate.Obfuscate;

import com.magiii.televipnext.xposed.ReflectHelper;

import java.lang.reflect.Method;

public class SQLiteDatabase {

    Object sqLiteDatabase;

    public SQLiteDatabase(Object obj){ sqLiteDatabase = obj; }

    public SQLiteCursor queryFinalized(String s, Object[] objects){
        return new SQLiteCursor(ReflectHelper.callMethod(sqLiteDatabase, Obfuscate.getMethodName("SQLiteDatabase", "queryFinalized"), s, objects));
    }

    public SQLitePreparedStatement executeFast(String s){
        return new SQLitePreparedStatement(ReflectHelper.callMethod(sqLiteDatabase, Obfuscate.getMethodName("SQLiteDatabase", "executeFast"), s));
    }

    public boolean beginTransaction() {
        return invokeZeroArgTransactionMethod("beginTransaction");
    }

    public void commitTransaction() {
        invokeZeroArgTransactionMethod("commitTransaction");
    }

    private boolean invokeZeroArgTransactionMethod(String rawName) {
        if (sqLiteDatabase == null) return false;
        try {
            Class<?> cls = sqLiteDatabase.getClass();
            String mapped = Obfuscate.getMethodName("SQLiteDatabase", rawName);
            Method m = (mapped != null && !mapped.isEmpty())
                    ? ReflectHelper.findMethodExactIfExists(cls, mapped)
                    : null;
            if (m == null && !rawName.equals(mapped)) {
                m = ReflectHelper.findMethodExactIfExists(cls, rawName);
            }
            if (m == null) return false;
            m.setAccessible(true);
            m.invoke(sqLiteDatabase);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

}
