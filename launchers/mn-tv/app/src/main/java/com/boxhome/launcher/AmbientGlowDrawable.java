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
    private boolean posterAmbientMode = false;
    private ValueAnimator animator;
    private int lastW = -1;
    private int lastH = -1;
    private int lastBuiltColor = 0;
    private boolean lastBuiltPosterMode = false;

    void setPosterAmbientMode(boolean enabled) {
        if (posterAmbientMode != enabled) {
            posterAmbientMode = enabled;
            lastBuiltColor = 0;
            invalidateSelf();
        }
    }

    void animateToColor(int targetColor) {
        int opaque = (targetColor & 0x00FFFFFF) | 0xFF000000;
        if (opaque == currentGlowColor && animator == null) return;
        if (animator != null) animator.cancel();
        final int start = currentGlowColor;
        animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(posterAmbientMode ? 480 : 340);
        animator.setInterpolator(interpolator);
        animator.addUpdateListener(a -> {
            float f = (float) a.getAnimatedValue();
            currentGlowColor = (int) evaluator.evaluate(f, start, opaque);
            invalidateSelf();
        });
        animator.start();
    }

    private void ensureShaders(int w, int h) {
        if (w != lastW || h != lastH || lastBuiltPosterMode != posterAmbientMode) {
            lastW = w;
            lastH = h;
            lastBuiltPosterMode = posterAmbientMode;
            lastBuiltColor = 0;
        }
        if (lastBuiltColor != currentGlowColor) {
            lastBuiltColor = currentGlowColor;
            int r = Color.red(currentGlowColor);
            int g = Color.green(currentGlowColor);
            int b = Color.blue(currentGlowColor);

            if (posterAmbientMode) {
                // Rich cinema ambient wash directly derived from the active movie/series poster!
                int topTint = Color.rgb(
                        Math.round(7 + r * 0.24f),
                        Math.round(11 + g * 0.24f),
                        Math.round(20 + b * 0.24f));
                int midTint = Color.rgb(
                        Math.round(10 + r * 0.30f),
                        Math.round(15 + g * 0.30f),
                        Math.round(24 + b * 0.30f));
                int botTint = Color.rgb(
                        Math.round(6 + r * 0.14f),
                        Math.round(9 + g * 0.14f),
                        Math.round(16 + b * 0.14f));
                basePaint.setShader(new LinearGradient(
                        0, 0, 0, h,
                        new int[]{topTint, midTint, botTint},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP));

                int c1 = Color.argb(138, r, g, b);
                int c2 = Color.argb(66, r, g, b);
                int c3 = Color.argb(0, r, g, b);
                glowPaint.setShader(new RadialGradient(
                        w * 0.56f, h * 0.28f, Math.max(w, h) * 0.85f,
                        new int[]{c1, c2, c3},
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP));
            } else {
                basePaint.setShader(new LinearGradient(
                        0, 0, 0, h,
                        new int[]{0xFF070B14, 0xFF0C1324, 0xFF060911},
                        new float[]{0f, 0.52f, 1f},
                        Shader.TileMode.CLAMP));

                int c1 = Color.argb(74, r, g, b);
                int c2 = Color.argb(28, r, g, b);
                int c3 = Color.argb(0, r, g, b);
                glowPaint.setShader(new RadialGradient(
                        w * 0.46f, h * 0.32f, Math.max(w, h) * 0.72f,
                        new int[]{c1, c2, c3},
                        new float[]{0f, 0.46f, 1f},
                        Shader.TileMode.CLAMP));
            }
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
