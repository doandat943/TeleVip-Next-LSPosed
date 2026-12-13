package com.magiii.televipnext.telegram.virtuals.ui.components;

import com.magiii.televipnext.telegram.obfuscate.Obfuscate;
import com.magiii.televipnext.xposed.ReflectHelper;

public class UItem {

    Object uItem;

    public UItem(Object uItem){
        this.uItem = uItem;
    }

    public int getID(){
        return ReflectHelper.getIntField(uItem, Obfuscate.getFieldName("UItem", "id"));
    }

    public String getText(){
        return getFieldAsString(ReflectHelper.getObjectField(uItem, Obfuscate.getFieldName("UItem", "text")));
    }

    public String getSubtext(){
        return getFieldAsString(ReflectHelper.getObjectField(uItem, Obfuscate.getFieldName("UItem", "subtext")));
    }

    private static String getFieldAsString(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof CharSequence) {
            return value.toString();
        }
        return String.valueOf(value);
    }
}
