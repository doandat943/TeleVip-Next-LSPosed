package com.magiii.televipnext.xposed.pipelines;

import android.view.View;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class MessageBubblePipelineTest {

    @Test
    public void computeScaledAlphaAndEffectiveOpacityCombineModifiersSafely() {
        assertEquals(255, MessageBubblePipeline.computeScaledAlpha(255, 100));
        assertEquals(204, MessageBubblePipeline.computeScaledAlpha(255, 80));
        assertEquals(0, MessageBubblePipeline.computeScaledAlpha(255, 0));
        assertEquals(128, MessageBubblePipeline.computeScaledAlpha(255, 50));
        assertEquals(255, MessageBubblePipeline.computeScaledAlpha(300, 120));

        List<MessageBubblePipeline.BubblePaintModifier> mods = Arrays.asList(
                () -> 90,
                () -> 65,
                () -> 100
        );
        assertEquals(65, MessageBubblePipeline.resolveEffectiveBubbleOpacity(mods));
        assertEquals(100, MessageBubblePipeline.resolveEffectiveBubbleOpacity(Collections.emptyList()));
    }

    @Test
    public void computeSurfaceStateKeyChangesWhenOpacityOrDecoratorAccentChanges() {
        final int[] opacity = {100};
        final int[] accent = {0};

        List<MessageBubblePipeline.BubblePaintModifier> mods = Collections.singletonList(() -> opacity[0]);
        List<MessageBubblePipeline.BubbleBackgroundDecorator> decors = Collections.singletonList(
                new MessageBubblePipeline.BubbleBackgroundDecorator() {
                    @Override
                    public boolean shouldDecorate(View cell, Object messageObject) {
                        return accent[0] != 0;
                    }

                    @Override
                    public int getDecorationStateKey(View cell, Object messageObject) {
                        return accent[0];
                    }

                    @Override
                    public void onBubbleBackgroundDrawn(MessageBubblePipeline.BubbleSurface surface) {}
                });

        int base = MessageBubblePipeline.computeSurfaceStateKey(mods, decors, null, null);

        accent[0] = 0xFFE53935;
        int deletedRed = MessageBubblePipeline.computeSurfaceStateKey(mods, decors, null, null);
        assertNotEquals("Live deleted highlight must change surface state key", base, deletedRed);

        accent[0] = 0xFF1E88E5;
        int deletedBlue = MessageBubblePipeline.computeSurfaceStateKey(mods, decors, null, null);
        assertNotEquals("Changing deleted accent color must change surface state key", deletedRed, deletedBlue);

        opacity[0] = 75;
        int glassDeletedBlue = MessageBubblePipeline.computeSurfaceStateKey(mods, decors, null, null);
        assertNotEquals("Changing bubble opacity must change surface state key", deletedBlue, glassDeletedBlue);
    }

    @Test
    public void isColorDarkForForegroundHandlesTelegramLightClassicBlueAndNightBubbles() {
        // Light bubbles -> dark foreground text
        assertFalse("Day white incoming bubble", MessageBubblePipeline.isColorDarkForForeground(0xFFFFFFFF));
        assertFalse("Classic pastel green outgoing bubble", MessageBubblePipeline.isColorDarkForForeground(0xFFEEFFDE));
        assertFalse("Mint pastel outgoing bubble", MessageBubblePipeline.isColorDarkForForeground(0xFFE1FFC7));

        // Saturated / dark bubbles -> light foreground text
        assertTrue("Telegram Day Blue gradient top", MessageBubblePipeline.isColorDarkForForeground(0xFF64B5F6));
        assertTrue("Telegram Day Blue outgoing", MessageBubblePipeline.isColorDarkForForeground(0xFF40A7E3));
        assertTrue("Night Dark Blue incoming", MessageBubblePipeline.isColorDarkForForeground(0xFF182533));
        assertTrue("Night Dark Blue outgoing", MessageBubblePipeline.isColorDarkForForeground(0xFF2B5278));
        assertTrue("Custom purple gradient outgoing", MessageBubblePipeline.isColorDarkForForeground(0xFF7048E8));
    }

    @Test
    public void classifyBubblePathAlignmentDetectsDirectOffsetAndStaleNinePatch() {
        float tol = 45f; // ~18dp at 2.5x density

        // Direct match (within tail/shadow tolerance of drawable bounds)
        assertEquals(MessageBubblePipeline.PATH_MODE_DIRECT,
                MessageBubblePipeline.classifyBubblePathAlignment(
                        120f, 40f, 680f, 200f,
                        120, 40, 680, 200, tol));
        assertEquals(MessageBubblePipeline.PATH_MODE_DIRECT,
                MessageBubblePipeline.classifyBubblePathAlignment(
                        130f, 42f, 678f, 198f,
                        120, 40, 680, 200, tol));

        // Same bubble dimensions, but local (0, 0) coordinate origin -> shift via OFFSET
        assertEquals(MessageBubblePipeline.PATH_MODE_OFFSET,
                MessageBubblePipeline.classifyBubblePathAlignment(
                        0f, 0f, 560f, 160f,
                        120, 40, 680, 200, tol));

        // Telegraph stale 9-patch template path (~48dp strip at x=0) vs real wide bubble -> FALLBACK_RECT
        assertEquals(MessageBubblePipeline.PATH_MODE_FALLBACK_RECT,
                MessageBubblePipeline.classifyBubblePathAlignment(
                        0f, 0f, 120f, 160f,
                        140, 40, 850, 200, tol));
    }

    static final class StubTransitionCell extends View {
        Object currentMessageObject;
        Object messageObjectToSet;

        StubTransitionCell() {
            super(null);
        }

        public Object getMessageObject() {
            return messageObjectToSet != null ? messageObjectToSet : currentMessageObject;
        }
    }

    @Test
    public void getCellMessageObjectFallsBackToGetterWhenFieldIsNullDuringTransition() {
        com.magiii.televipnext.telegram.obfuscate.ObfuscationManager.setCurrentForTest(null);
        try {
            StubTransitionCell cell = new StubTransitionCell();
            Object current = new Object();
            Object pending = new Object();

            cell.currentMessageObject = current;
            cell.messageObjectToSet = null;
            assertEquals(current, MessageBubbleReflect.getCellMessageObject(cell));

            // During Telegram's cell-update transition, currentMessageObject can be null while messageObjectToSet is set
            cell.currentMessageObject = null;
            cell.messageObjectToSet = pending;
            assertEquals(pending, MessageBubbleReflect.getCellMessageObject(cell));
        } finally {
            com.magiii.televipnext.telegram.obfuscate.ObfuscationManager.setCurrentForTest(null);
        }
    }
}
