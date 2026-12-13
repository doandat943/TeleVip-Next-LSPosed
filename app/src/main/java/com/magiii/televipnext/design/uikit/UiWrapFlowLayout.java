package com.magiii.televipnext.design.uikit;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

import com.magiii.televipnext.core.utils.AndroidHelpers;

import java.util.ArrayList;
import java.util.List;

/**
 * Multi-row wrapping flow layout for chips, option pills, and color swatches with LTR &amp; RTL support.
 */
public final class UiWrapFlowLayout extends ViewGroup {

    private final int hGapPx;
    private final int vGapPx;
    private final boolean rtl;

    public UiWrapFlowLayout(Context ctx, float hGapDp, float vGapDp, boolean rtl) {
        super(ctx);
        this.hGapPx = AndroidHelpers.dp(ctx, hGapDp);
        this.vGapPx = AndroidHelpers.dp(ctx, vGapDp);
        this.rtl = rtl;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxW = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED
                ? Integer.MAX_VALUE
                : MeasureSpec.getSize(widthMeasureSpec);
        int availW = Math.max(0, maxW - getPaddingLeft() - getPaddingRight());

        int rowW = 0;
        int rowH = 0;
        int totalH = getPaddingTop() + getPaddingBottom();
        int usedMaxW = 0;
        int childWSpec = availW == Integer.MAX_VALUE
                ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
                : MeasureSpec.makeMeasureSpec(availW, MeasureSpec.AT_MOST);
        int childHSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);

        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            child.measure(childWSpec, childHSpec);
            int cw = child.getMeasuredWidth();
            int ch = child.getMeasuredHeight();
            if (rowW > 0 && rowW + hGapPx + cw > availW) {
                totalH += rowH + vGapPx;
                usedMaxW = Math.max(usedMaxW, rowW);
                rowW = cw;
                rowH = ch;
            } else {
                if (rowW > 0) rowW += hGapPx;
                rowW += cw;
                rowH = Math.max(rowH, ch);
            }
        }
        if (rowH > 0) {
            totalH += rowH;
            usedMaxW = Math.max(usedMaxW, rowW);
        }
        int finalW = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY
                ? maxW
                : Math.min(maxW, usedMaxW + getPaddingLeft() + getPaddingRight());
        setMeasuredDimension(finalW, resolveSize(totalH, heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int padL = getPaddingLeft();
        int padR = getPaddingRight();
        int availW = Math.max(0, width - padL - padR);
        int y = getPaddingTop();

        List<View> rowViews = new ArrayList<>();
        int rowW = 0;
        int rowH = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            int cw = child.getMeasuredWidth();
            int ch = child.getMeasuredHeight();
            if (rowW > 0 && rowW + hGapPx + cw > availW) {
                layoutRow(rowViews, y, rowH, padL, width - padR);
                y += rowH + vGapPx;
                rowViews.clear();
                rowW = cw;
                rowH = ch;
                rowViews.add(child);
            } else {
                if (rowW > 0) rowW += hGapPx;
                rowW += cw;
                rowH = Math.max(rowH, ch);
                rowViews.add(child);
            }
        }
        if (!rowViews.isEmpty()) {
            layoutRow(rowViews, y, rowH, padL, width - padR);
        }
    }

    private void layoutRow(List<View> row, int y, int rowH, int leftEdge, int rightEdge) {
        if (rtl) {
            int x = rightEdge;
            for (View child : row) {
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                int top = y + (rowH - ch) / 2;
                child.layout(x - cw, top, x, top + ch);
                x -= cw + hGapPx;
            }
        } else {
            int x = leftEdge;
            for (View child : row) {
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                int top = y + (rowH - ch) / 2;
                child.layout(x, top, x + cw, top + ch);
                x += cw + hGapPx;
            }
        }
    }
}
