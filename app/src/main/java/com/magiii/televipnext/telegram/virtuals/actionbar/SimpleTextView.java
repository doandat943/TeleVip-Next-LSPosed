package com.magiii.televipnext.telegram.virtuals.actionbar;

import android.text.TextPaint;
import android.view.View;

import com.magiii.televipnext.telegram.obfuscate.Obfuscate;

import com.magiii.televipnext.xposed.ReflectHelper;

public class SimpleTextView {

    Object simpleTextView;

    public SimpleTextView(Object textview){
        simpleTextView = textview;
    }

    public CharSequence getText(){
        return (CharSequence) ReflectHelper.callMethod(simpleTextView, Obfuscate.getMethodName("SimpleTextView", "getText"));
    }

    public void setText(CharSequence text){
        ReflectHelper.callMethod(simpleTextView, Obfuscate.getMethodName("SimpleTextView", "setText"), text);
    }

    public TextPaint getTextPaint(){
        try {
            String m = Obfuscate.getMethodName("SimpleTextView", "getTextPaint");
            Object res = ReflectHelper.callMethod(simpleTextView, m);
            if (res instanceof TextPaint) return (TextPaint) res;
        } catch (Throwable ignored) {
        }
        try {
            String f = Obfuscate.getFieldName("SimpleTextView", "textPaint");
            Object res = ReflectHelper.getObjectField(simpleTextView, f);
            if (res instanceof TextPaint) return (TextPaint) res;
        } catch (Throwable ignored) {
        }
        return null;
    }

    public View getSimpleTextView(){
        return (View) simpleTextView;
    }

}
