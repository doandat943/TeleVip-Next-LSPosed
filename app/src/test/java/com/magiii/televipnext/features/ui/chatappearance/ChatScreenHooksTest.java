package com.magiii.televipnext.features.ui.chatappearance;

import android.view.View;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class ChatScreenHooksTest {

    @SuppressWarnings("unused")
    private static class UnobfuscatedListener {
        boolean hasDoubleTap(View view, int position) { return true; }
        void onDoubleTap(View view, int position, float x, float y) {}
        void onItemClick(View view, int position, float x, float y) {}
    }

    @SuppressWarnings("unused")
    private static class R8StrippedListener {
        boolean w(View view) { return true; }
        void u(View view, float x, float y) {}
        void e(float x, float y, int position, View view) {}
    }

    @SuppressWarnings("unused")
    private static class AmbiguousMergedListener {
        boolean r(View view) { return true; }
        boolean q(View view) { return false; }
        void j(View view, float x, float y) {}
        void f(float x, float y, int position, View view) {}
    }

    @SuppressWarnings("unused")
    private static class UnrelatedListener {
        boolean a(View view) { return false; }
        void b(View view) {}
    }

    @Test
    public void findDoubleTapMethodsSupportsUnobfuscatedAndR8StrippedListeners() {
        ChatScreenHooks.DoubleTapMethods unobf = ChatScreenHooks.findDoubleTapMethods(UnobfuscatedListener.class);
        assertNotNull(unobf);
        assertEquals("hasDoubleTap", unobf.hasDoubleTap.getName());
        assertNotNull(unobf.onDoubleTap);
        assertEquals("onDoubleTap", unobf.onDoubleTap.getName());

        ChatScreenHooks.DoubleTapMethods r8 = ChatScreenHooks.findDoubleTapMethods(R8StrippedListener.class);
        assertNotNull(r8);
        assertEquals("w", r8.hasDoubleTap.getName());
        assertNotNull(r8.onDoubleTap);
        assertEquals("u", r8.onDoubleTap.getName());

        assertNull(ChatScreenHooks.findDoubleTapMethods(AmbiguousMergedListener.class));
        assertNull(ChatScreenHooks.findDoubleTapMethods(UnrelatedListener.class));
    }
}
