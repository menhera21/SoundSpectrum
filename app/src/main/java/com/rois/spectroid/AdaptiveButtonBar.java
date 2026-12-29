package com.rois.spectroid;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

/**
 * Bottom toolbar that fits all buttons on one row when their natural widths fit the available
 * width, and otherwise wraps them into evenly distributed rows. Button text keeps its normal
 * size; if a wrapped row is still too narrow for a label, the label is ellipsized.
 */
public final class AdaptiveButtonBar extends ViewGroup {
    private final int hGap;
    private final int vGap;
    private int[] rowStart = new int[0];
    private int[] rowCount = new int[0];
    private int[] rowHeight = new int[0];
    private int[] childWidth = new int[0];

    public AdaptiveButtonBar(Context c, int hGap, int vGap) {
        super(c);
        this.hGap = hGap;
        this.vGap = vGap;
    }

    @Override
    protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }

    @Override
    public LayoutParams generateLayoutParams(AttributeSet attrs) {
        return new LayoutParams(getContext(), attrs);
    }

    @Override
    protected LayoutParams generateLayoutParams(LayoutParams p) {
        return new LayoutParams(p);
    }

    @Override
    protected boolean checkLayoutParams(LayoutParams p) {
        return p != null;
    }

    private int visibleCount() {
        int n = 0;
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i).getVisibility() != GONE) n++;
        }
        return n;
    }

    private View visibleChild(int index) {
        int seen = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View ch = getChildAt(i);
            if (ch.getVisibility() == GONE) continue;
            if (seen == index) return ch;
            seen++;
        }
        return null;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthSize = MeasureSpec.getSize(widthMeasureSpec);
        int n = visibleCount();
        int padH = getPaddingLeft() + getPaddingRight();
        int padV = getPaddingTop() + getPaddingBottom();
        if (n == 0) {
            setMeasuredDimension(resolveSize(padH, widthMeasureSpec), resolveSize(padV, heightMeasureSpec));
            return;
        }
        int avail = Math.max(0, widthSize - padH);

        // natural widths at the normal text size
        int[] natural = new int[n];
        int naturalTotal = 0;
        for (int i = 0; i < n; i++) {
            View ch = visibleChild(i);
            ch.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            natural[i] = ch.getMeasuredWidth();
            naturalTotal += natural[i];
            if (i > 0) naturalTotal += hGap;
        }

        // one row if they fit, otherwise the fewest rows split evenly by button count
        int rows = 1;
        if (avail > 0 && naturalTotal > avail) {
            rows = (naturalTotal + avail - 1) / avail;
        }
        if (rows > n) rows = n;
        if (rows < 1) rows = 1;
        rowStart = new int[rows];
        rowCount = new int[rows];
        rowHeight = new int[rows];
        childWidth = new int[n];
        int baseCount = n / rows;
        int extraCount = n % rows;
        for (int r = 0; r < rows; r++) {
            rowCount[r] = baseCount + (r < extraCount ? 1 : 0);
        }

        int totalHeight = padV;
        int idx = 0;
        for (int r = 0; r < rows; r++) {
            int k = rowCount[r];
            rowStart[r] = idx;
            int rowNatural = 0;
            for (int j = 0; j < k; j++) rowNatural += natural[idx + j];
            int extra = avail - rowNatural - hGap * (k - 1);
            int each = extra / k;
            int rem = extra - each * k;
            int rh = 0;
            for (int j = 0; j < k; j++) {
                int cw = Math.max(0, natural[idx] + each + (j < Math.abs(rem) ? (rem > 0 ? 1 : -1) : 0));
                View ch = visibleChild(idx);
                ch.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                childWidth[idx] = cw;
                rh = Math.max(rh, ch.getMeasuredHeight());
                idx++;
            }
            rowHeight[r] = rh;
            totalHeight += rh + (r > 0 ? vGap : 0);
        }
        setMeasuredDimension(resolveSize(widthSize, widthMeasureSpec), resolveSize(totalHeight, heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (visibleCount() == 0) return;
        int y = getPaddingTop();
        int idx = 0;
        for (int row = 0; row < rowCount.length; row++) {
            int k = rowCount[row];
            int x = getPaddingLeft();
            for (int j = 0; j < k; j++) {
                View ch = visibleChild(idx);
                int cw = childWidth[idx];
                int chH = ch.getMeasuredHeight();
                int top = y + (rowHeight[row] - chH) / 2;
                ch.layout(x, top, x + cw, top + chH);
                x += cw + hGap;
                idx++;
            }
            y += rowHeight[row] + vGap;
        }
    }
}
