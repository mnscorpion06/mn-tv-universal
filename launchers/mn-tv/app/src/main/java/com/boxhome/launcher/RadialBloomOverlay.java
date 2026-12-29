package com.boxhome.launcher;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Apple tvOS Liquid Glass Card Focus Overlay (combines RimView + Radial Bloom + 18-deg Specular Sheen):
 * - Animated crisp directional Liquid Glass specular rim (260ms in / 380ms out, exact tvOS RimView timing).
 * - Internal soft radial white light bloom (~15% opacity) illuminating the card's interior.
 * - 18-degree rotated diagonal glass sheen sweep across the focused tile on focus arrival.
 */
final class RadialBloomOverlay extends View {

    private final float cornerRadius;
    private final float strokePx;
    private boolean lightCard;

    private final Paint bloomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint contrastRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final RectF strokeBounds = new RectF();
    private final Path clipPath = new Path();

    private int lastW = -1;
    private int lastH = -1;

    private float focusProgress = 0f; // 0..1 animated specular rim + radial bloom
    private float sheenProgress = -1f; // -1 inactive, 0..1 diagonal sweep
    private ValueAnimator rimAnimator;
    private ValueAnimator sheenAnimator;

    RadialBloomOverlay(Context ctx, float cornerRadius, boolean lightCard) {
        super(ctx);
        this.cornerRadius = cornerRadius;
        this.lightCard = lightCard;
        float density = ctx.getResources().getDisplayMetrics().density;
        this.strokePx = Math.max(2.0f, 1.4f * density);

        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeWidth(strokePx);

        contrastRingPaint.setStyle(Paint.Style.STROKE);
        contrastRingPaint.setStrokeWidth(strokePx + 2.0f);
        contrastRingPaint.setColor(0x707CB7FF);

        setAlpha(1f);
        setClickable(false);
        setFocusable(false);
    }

    void setLightCard(boolean light) {
        if (this.lightCard != light) {
            this.lightCard = light;
            invalidate();
        }
    }

    void setFocusedAnimated(boolean focused, android.view.animation.Interpolator ease) {
        if (rimAnimator != null) rimAnimator.cancel();
        rimAnimator = ValueAnimator.ofFloat(focusProgress, focused ? 1f : 0f);
        rimAnimator.setDuration(focused ? 260L : 380L);
        rimAnimator.setInterpolator(focused ? MotionEngine.FOCUS_IN_EASE : new DecelerateInterpolator());
        rimAnimator.addUpdateListener(a -> {
            focusProgress = (Float) a.getAnimatedValue();
            invalidate();
        });
        rimAnimator.start();

        if (sheenAnimator != null) sheenAnimator.cancel();
        if (focused) {
            sheenProgress = 0f;
            sheenAnimator = ValueAnimator.ofFloat(0f, 1f);
            sheenAnimator.setDuration(420L);
            sheenAnimator.setInterpolator(MotionEngine.APPLE_GLIDE);
            sheenAnimator.addUpdateListener(a -> {
                sheenProgress = (Float) a.getAnimatedValue();
                invalidate();
            });
            sheenAnimator.start();
        } else {
            sheenProgress = -1f;
        }
    }

    void setFocusedImmediate(boolean focused) {
        if (rimAnimator != null) rimAnimator.cancel();
        if (sheenAnimator != null) sheenAnimator.cancel();
        focusProgress = focused ? 1f : 0f;
        sheenProgress = -1f;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        if (focusProgress <= 0.005f && sheenProgress < 0f) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (w != lastW || h != lastH) {
            lastW = w;
            lastH = h;
            bounds.set(0f, 0f, w, h);
            clipPath.reset();
            clipPath.addRoundRect(bounds, cornerRadius, cornerRadius, Path.Direction.CW);

            float rad = Math.max(1f, Math.max(w, h) * 0.78f);
            // ~15% opacity soft radial white light bloom illuminating card interior
            bloomPaint.setShader(new RadialGradient(
                    w * 0.50f, h * 0.22f, rad,
                    new int[]{0x2BFFFFFF, 0x16FFFFFF, 0x00FFFFFF},
                    new float[]{0.0f, 0.50f, 1.0f},
                    Shader.TileMode.CLAMP));

            // Directional Liquid Glass specular rim (bright pure white top-left -> crisp luminous blue-white bottom-right)
            ringPaint.setShader(new LinearGradient(
                    0f, 0f, w, h,
                    new int[]{0xFFFFFFFF, 0xE6F2F7FF, 0xFFD0E4FF},
                    new float[]{0f, 0.55f, 1f},
                    Shader.TileMode.CLAMP));

            float sheenW = Math.max(36f, w * 0.36f);
            sheenPaint.setShader(new LinearGradient(
                    -sheenW * 0.5f, 0f, sheenW * 0.5f, 0f,
                    new int[]{0x00FFFFFF, 0x3CFFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.5f, 1f},
                    Shader.TileMode.CLAMP));
        }

        int a = Math.max(0, Math.min(255, Math.round(focusProgress * 255f)));

        if (a > 0) {
            bloomPaint.setAlpha(a);
            c.drawRoundRect(bounds, cornerRadius, cornerRadius, bloomPaint);
        }

        // Diagonal 18-degree Apple tvOS specular sheen sweep across tile interior on focus gain!
        if (sheenProgress >= 0f && sheenProgress < 1f) {
            float sweepAlpha = (float) Math.sin(sheenProgress * Math.PI);
            int sa = Math.max(0, Math.min(255, Math.round(sweepAlpha * 235f)));
            if (sa > 2) {
                int save = c.save();
                c.clipPath(clipPath);
                float startX = -w * 0.45f;
                float endX = w * 1.45f;
                float cx = startX + (endX - startX) * sheenProgress;
                c.translate(cx, h * 0.5f);
                c.rotate(18f);
                sheenPaint.setAlpha(sa);
                float sheenW = Math.max(36f, w * 0.36f);
                c.drawRect(-sheenW * 0.5f, -h * 1.4f, sheenW * 0.5f, h * 1.4f, sheenPaint);
                c.restoreToCount(save);
            }
        }

        if (a > 0) {
            float half = strokePx * 0.5f;
            strokeBounds.set(half, half, w - half, h - half);
            if (lightCard) {
                contrastRingPaint.setAlpha(Math.round(a * 0.45f));
                c.drawRoundRect(strokeBounds, cornerRadius, cornerRadius, contrastRingPaint);
            }
            ringPaint.setAlpha(a);
            c.drawRoundRect(strokeBounds, cornerRadius, cornerRadius, ringPaint);
        }
    }
}
