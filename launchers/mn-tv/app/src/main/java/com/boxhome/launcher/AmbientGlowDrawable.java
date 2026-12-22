package com.boxhome.launcher;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.animation.DecelerateInterpolator;

/**
 * Dynamic ambient background glow that smoothly morphs its subtle radial tint
 * whenever the user moves D-pad focus between apps, highlights, or movies.
 */
final class AmbientGlowDrawable extends Drawable {

    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArgbEvaluator evaluator = new ArgbEvaluator();
    private final DecelerateInterpolator interpolator = new DecelerateInterpolator(1.6f);

    private int currentGlowColor = 0xFF28427D;
    private ValueAnimator animator;
    private int lastW = -1;
    private int lastH = -1;
    private int lastBuiltColor = 0;

    void animateToColor(int targetColor) {
        int opaque = (targetColor & 0x00FFFFFF) | 0xFF000000;
        if (opaque == currentGlowColor && animator == null) return;
        if (animator != null) animator.cancel();
        final int start = currentGlowColor;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(340);
        animator.setInterpolator(interpolator);
        animator.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            currentGlowColor = (int) evaluator.evaluate(f, start, opaque);
            invalidateSelf();
        });
        animator.start();
    }

    private void ensureShaders(int w, int h) {
        if (w != lastW || h != lastH) {
            lastW = w;
            lastH = h;
            basePaint.setShader(new LinearGradient(
                    0, 0, 0, h,
                    new int[]{0xFF090D18, 0xFF0D1322, 0xFF080B14},
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP));
            lastBuiltColor = 0;
        }
        if (lastBuiltColor != currentGlowColor) {
            lastBuiltColor = currentGlowColor;
            int r = Color.red(currentGlowColor);
            int g = Color.green(currentGlowColor);
            int b = Color.blue(currentGlowColor);
            int c1 = Color.argb(64, r, g, b);
            int c2 = Color.argb(26, r, g, b);
            int c3 = Color.argb(0, r, g, b);
            glowPaint.setShader(new RadialGradient(
                    w * 0.48f, h * 0.36f, Math.max(w, h) * 0.68f,
                    new int[]{c1, c2, c3},
                    new float[]{0f, 0.48f, 1f},
                    Shader.TileMode.CLAMP));
        }
    }

    @Override
    public void draw(Canvas canvas) {
        Rect r = getBounds();
        int w = r.width();
        int h = r.height();
        if (w <= 0 || h <= 0) return;
        ensureShaders(w, h);
        canvas.drawRect(r, basePaint);
        canvas.drawRect(r, glowPaint);
    }

    @Override
    public void setAlpha(int alpha) {
        basePaint.setAlpha(alpha);
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        basePaint.setColorFilter(colorFilter);
    }

    @Override
    @SuppressWarnings("deprecation")
    public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
