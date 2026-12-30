package com.rois.spectroid;

import android.content.Context;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.WeakHashMap;

/**
 * Bottom toolbar that keeps every button on a single row. When the natural widths exceed the
 * available width, all button labels are shrunk together by the same scale factor (one common
 * text size) until the row fits. Never wraps to multiple rows; if even the minimum text size
 * does not fit, labels are ellipsized.
 */
public final class AdaptiveButtonBar extends ViewGroup {
    private static final float MIN_TEXT_SCALE = 0.4f;
    private final int hGap;
    private final int vGap;
    private final WeakHashMap<View, Float> baseTextPx = new WeakHashMap<>();
    private int[] childWidth = new int[0];
    private int rowHeight;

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

    /** Applies one common text scale to all visible TextViews and stores their natural widths. */
    private int measureNatural(float scale, int n, int[] natural) {
        int total = 0;
        for (int i = 0; i < n; i++) {
            View ch = visibleChild(i);
            if (ch instanceof TextView) {
                Float base = baseTextPx.get(ch);
                if (base != null) {
                    TextView tv = (TextView) ch;
                    float target = base * scale;
                    if (Math.abs(tv.getTextSize() - target) > 0.05f) {
                        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, target);
                    }
                }
            }
            ch.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            natural[i] = ch.getMeasuredWidth();
            total += natural[i];
            if (i > 0) total += hGap;
        }
        return total;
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
        for (int i = 0; i < n; i++) {
            View ch = visibleChild(i);
            if (ch instanceof TextView && !baseTextPx.containsKey(ch)) {
                baseTextPx.put(ch, ((TextView) ch).getTextSize());
            }
        }
        int avail = Math.max(0, widthSize - padH);
        int[] natural = new int[n];

        // natural widths at the normal text size
        int naturalTotal = measureNatural(1f, n, natural);

        // one row always: shrink all labels by one common scale factor until they fit
        if (avail > 0 && naturalTotal > avail) {
            float lo = MIN_TEXT_SCALE;
            float hi = 1f;
            if (measureNatural(lo, n, natural) <= avail) {
                for (int it = 0; it < 14; it++) {
                    float mid = (lo + hi) / 2f;
                    if (measureNatural(mid, n, natural) <= avail) lo = mid;
                    else hi = mid;
                }
            }
            // binary search can land 1 px over because of text-size rounding; shrink a bit more
            for (int guard = 0; guard < 60 && lo > MIN_TEXT_SCALE; guard++) {
                naturalTotal = measureNatural(lo, n, natural);
                if (naturalTotal <= avail) break;
                lo = Math.max(MIN_TEXT_SCALE, lo * 0.99f);
            }
            naturalTotal = measureNatural(lo, n, natural);
            if (naturalTotal > avail) lo = MIN_TEXT_SCALE;
            measureNatural(lo, n, natural);
        }

        childWidth = new int[n];
        int rowNatural = 0;
        for (int i = 0; i < n; i++) rowNatural += natural[i];
        int extra = avail - rowNatural - hGap * (n - 1);
        int each = extra / n;
        int rem = extra - each * n;
        int rh = 0;
        for (int i = 0; i < n; i++) {
            int cw;
            if (extra >= 0) {
                cw = natural[i] + each + (i < rem ? 1 : 0);
            } else {
                // even the minimum text size is too wide: shrink proportionally and ellipsize
                cw = Math.max(0, natural[i] + (int) Math.floor((double) extra * natural[i] / rowNatural));
            }
            View ch = visibleChild(i);
            ch.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            childWidth[i] = cw;
            rh = Math.max(rh, ch.getMeasuredHeight());
        }
        rowHeight = rh;
        setMeasuredDimension(resolveSize(widthSize, widthMeasureSpec),
                resolveSize(padV + rh, heightMeasureSpec));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (visibleCount() == 0) return;
        int x = getPaddingLeft();
        int y = getPaddingTop();
        for (int i = 0; i < childWidth.length; i++) {
            View ch = visibleChild(i);
            int cw = childWidth[i];
            int chH = ch.getMeasuredHeight();
            int top = y + (rowHeight - chH) / 2;
            ch.layout(x, top, x + cw, top + chH);
            x += cw + hGap;
        }
    }
}
