package com.boxhome.launcher;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Apple tvOS Liquid Glass Top Navigation Bar:
 * - Real AGSL RuntimeShader Liquid Glass capsule (API 33+) / RenderEffect blur (API 31-32)
 *   / multi-layer specular refractive glass surface (API 26-30) via LiquidGlassView.
 * - Solid pure-white Morphing Sliding Pill Indicator driven by damped spring physics
 *   (stiffness = 350, damping = 30, mass = 0.8) with zero layout shift at 60fps.
 * - 3D Boundary Nudge Bounce when pushing past the first/last tab.
 */
final class MorphingTabBar extends FrameLayout {

    interface OnTabSelectListener {
        void onTabFocused(int index);
        void onTabClicked(int index);
        default void onBoundaryHit(View tabView, int direction) {}
    }

    private static final float STIFFNESS = 350f;
    private static final float DAMPING = 30f;
    private static final float MASS = 0.8f;

    private final LiquidGlassView glassSurface;
    private final View pillIndicator;
    private final LinearLayout labelRow;
    private final TextView[] tabs;
    private final int containerPad;
    private final float pillRadius;

    private int activeIndex = 0;
    private boolean initialized = false;

    private float curX, velX, targetX;
    private float curW, velW, targetW;
    private long lastFrameNs = 0L;
    private boolean animating = false;

    private final Runnable springStep = new Runnable() {
        @Override
        public void run() {
            if (!animating) return;
            long nowNs = SystemClock.elapsedRealtimeNanos();
            float dtTotal = (lastFrameNs > 0L) ? ((nowNs - lastFrameNs) / 1_000_000_000f) : (1f / 60f);
            lastFrameNs = nowNs;
            if (dtTotal > 0.05f) dtTotal = 0.05f;

            int steps = Math.max(1, (int) Math.ceil(dtTotal / 0.004f));
            float dt = dtTotal / steps;
            for (int i = 0; i < steps; i++) {
                float ax = (-STIFFNESS * (curX - targetX) - DAMPING * velX) / MASS;
                velX += ax * dt;
                curX += velX * dt;

                float aw = (-STIFFNESS * (curW - targetW) - DAMPING * velW) / MASS;
                velW += aw * dt;
                curW += velW * dt;
            }

            applyIndicatorGeometry(curX, curW);

            boolean xDone = Math.abs(curX - targetX) < 0.35f && Math.abs(velX) < 1.5f;
            boolean wDone = Math.abs(curW - targetW) < 0.35f && Math.abs(velW) < 1.5f;
            if (xDone && wDone) {
                curX = targetX;
                curW = targetW;
                velX = 0f;
                velW = 0f;
                applyIndicatorGeometry(curX, curW);
                animating = false;
            } else {
                postOnAnimation(this);
            }
        }
    };

    MorphingTabBar(Context ctx, String[] labels, int screenW, int screenH, OnTabSelectListener listener) {
        super(ctx);
        setClipChildren(false);
        setClipToPadding(false);

        containerPad = Math.max(4, Math.round(screenH * 0.0055f));
        pillRadius = screenH * 0.05f;

        // Layer 0: Real AGSL RuntimeShader / Specular Liquid Glass capsule filling entire nav bar
        glassSurface = new LiquidGlassView(ctx, pillRadius, 0xA8111A2B);
        glassSurface.setSpecStrength(0.85f);
        glassSurface.setElevation(0f);
        addView(glassSurface, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Inner padded host so the LiquidGlassView hugs the outer pill edge while pill + tabs align seamlessly
        FrameLayout inner = new FrameLayout(ctx);
        inner.setClipChildren(false);
        inner.setClipToPadding(false);
        inner.setPadding(containerPad, containerPad, containerPad, containerPad);

        // Layer 1: Solid pure-white morphing sliding pill indicator (Z=2 so labelRow at Z=6 stays crisp on top)
        pillIndicator = new View(ctx);
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(0xFFFFFFFF);
        pillBg.setCornerRadius(pillRadius);
        pillIndicator.setBackground(pillBg);
        pillIndicator.setElevation(2f);
        inner.addView(pillIndicator, new FrameLayout.LayoutParams(10, 10));

        // Layer 2: Horizontal label row (Z=6 guarantees dark active text always draws above the sliding white pill!)
        labelRow = new LinearLayout(ctx);
        labelRow.setOrientation(LinearLayout.HORIZONTAL);
        labelRow.setGravity(Gravity.CENTER_VERTICAL);
        labelRow.setClipChildren(false);
        labelRow.setClipToPadding(false);
        labelRow.setElevation(6f);

        Typeface fixedTf = Typeface.create("sans-serif-medium", Typeface.NORMAL);
        int hPad = Math.round(screenW * 0.0175f);
        int vPad = Math.round(screenH * 0.0095f);
        int gap = Math.round(screenW * 0.003f);

        tabs = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView tv = new TextView(ctx);
            tv.setId(View.generateViewId());
            tv.setText(labels[i]);
            tv.setTypeface(fixedTf);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0205f);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(hPad, vPad, hPad, vPad);
            tv.setFocusable(true);
            tv.setFocusableInTouchMode(true);
            tv.setClickable(true);
            tv.setSoundEffectsEnabled(false);
            tv.setBackground(null);
            tv.setTextColor(i == 0 ? 0xFF0A0F1A : 0xFFB8C6DB);

            tv.setOnClickListener(v -> {
                setActiveTab(idx, true);
                if (listener != null) listener.onTabClicked(idx);
            });
            tv.setOnFocusChangeListener((v, hasFocus) -> {
                if (hasFocus) {
                    setActiveTab(idx, true);
                    if (listener != null) listener.onTabFocused(idx);
                }
                refreshColors();
            });
            tv.setOnHoverListener((v, ev) -> {
                if (ev.getAction() == MotionEvent.ACTION_HOVER_ENTER) {
                    v.requestFocus();
                }
                return false;
            });

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(gap);
            labelRow.addView(tv, lp);
            tabs[i] = tv;
        }
        inner.addView(labelRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        addView(inner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        int w = getMeasuredWidth();
        int h = getMeasuredHeight();
        if (w > 0 && h > 0 && glassSurface != null) {
            glassSurface.measure(
                    MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }

    TextView[] getTabViews() {
        return tabs;
    }

    TextView getTabView(int idx) {
        return (idx >= 0 && idx < tabs.length) ? tabs[idx] : null;
    }

    void setActiveTab(int idx, boolean animate) {
        if (idx < 0 || idx >= tabs.length) return;
        activeIndex = idx;
        refreshColors();
        TextView target = tabs[idx];
        if (target.getWidth() > 0) {
            updateSpringTarget(target.getLeft(), target.getWidth(), animate && initialized);
        }
    }

    private void refreshColors() {
        for (int i = 0; i < tabs.length; i++) {
            boolean active = (i == activeIndex);
            tabs[i].setTextColor(active ? 0xFF0A0F1A : 0xFFB8C6DB);
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (activeIndex >= 0 && activeIndex < tabs.length) {
            TextView t = tabs[activeIndex];
            int tw = t.getWidth();
            int th = t.getHeight();
            if (tw > 0 && th > 0) {
                ViewGroup.LayoutParams lp = pillIndicator.getLayoutParams();
                if (lp.height != th) {
                    lp.height = th;
                    pillIndicator.setLayoutParams(lp);
                }
                if (!initialized) {
                    initialized = true;
                    updateSpringTarget(t.getLeft(), tw, false);
                } else if (!animating) {
                    applyIndicatorGeometry(t.getLeft(), tw);
                }
            }
        }
    }

    private void updateSpringTarget(float tx, float tw, boolean animate) {
        targetX = tx;
        targetW = tw;
        if (!animate) {
            animating = false;
            removeCallbacks(springStep);
            curX = tx;
            curW = tw;
            velX = 0f;
            velW = 0f;
            applyIndicatorGeometry(curX, curW);
            return;
        }
        if (!animating) {
            animating = true;
            lastFrameNs = SystemClock.elapsedRealtimeNanos();
            postOnAnimation(springStep);
        }
    }

    private void applyIndicatorGeometry(float x, float w) {
        int iw = Math.max(8, Math.round(w));
        ViewGroup.LayoutParams lp = pillIndicator.getLayoutParams();
        if (lp.width != iw) {
            lp.width = iw;
            pillIndicator.setLayoutParams(lp);
        }
        pillIndicator.setTranslationX(x);
    }

    @Override
    protected void onDetachedFromWindow() {
        animating = false;
        removeCallbacks(springStep);
        super.onDetachedFromWindow();
    }
}
