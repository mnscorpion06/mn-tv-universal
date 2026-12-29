package com.boxhome.launcher;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * High-performance 60fps full-bleed cinema Hero stage renderer:
 * - Zero per-frame LinearGradient allocations (cached shaders per stage geometry).
 * - Frames every aspect ratio cleanly into the right-anchored upper cinema stage.
 * - Enhanced top-edge legibility scrim keeps the floating Liquid Glass Top Bar razor-crisp
 *   even over bright movie skies or warm highlights.
 */
final class HeroStageView extends View {

    private static final int CANVAS_NAVY = 0xFF0A0F1A;
    private static final long DISSOLVE_MS = 300L;

    private final Paint bgPaint = new Paint();
    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint featherPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ArgbEvaluator argbEval = new ArgbEvaluator();
    private final DecelerateInterpolator colorEase = new DecelerateInterpolator(1.6f);

    private int baseColor = CANVAS_NAVY;
    private ValueAnimator colorAnim;

    private Bitmap curBitmap;
    private Bitmap prevBitmap;
    private long dissolveStartMs;

    private final RectF curRect = new RectF();
    private final RectF prevRect = new RectF();
    private final RectF featherRect = new RectF();

    // Cached screen-level shaders (allocated once on size or color change, never per-frame!)
    private int cachedVw = -1;
    private int cachedVh = -1;
    private int cachedScreenColor = 0;
    private LinearGradient topScrimShader;
    private LinearGradient leftCorridorShader;

    // Cached bitmap-edge shaders (recomputed only when dst rect or baseColor changes!)
    private final RectF lastDst = new RectF();
    private int cachedEdgeColor = 0;
    private LinearGradient leftEdgeShader;
    private LinearGradient rightEdgeShader;
    private LinearGradient botEdgeShader;

    HeroStageView(Context context) {
        super(context);
        bgPaint.setColor(baseColor);
    }

    void animateBaseColor(int targetBaseColor) {
        int opaque = (targetBaseColor & 0x00FFFFFF) | 0xFF000000;
        if (opaque == baseColor && colorAnim == null) return;
        if (colorAnim != null) colorAnim.cancel();
        final int start = baseColor;
        colorAnim = ValueAnimator.ofFloat(0f, 1f);
        colorAnim.setDuration(460);
        colorAnim.setInterpolator(colorEase);
        colorAnim.addUpdateListener(a -> {
            baseColor = (int) argbEval.evaluate((float) a.getAnimatedValue(), start, opaque);
            bgPaint.setColor(baseColor);
            invalidate();
        });
        colorAnim.start();
    }

    private static int withAlpha(int rgb, int alpha) {
        return (rgb & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    void setBackdrop(Bitmap next, boolean animate) {
        if (next == curBitmap) return;
        if (animate && curBitmap != null && !curBitmap.isRecycled()) {
            prevBitmap = curBitmap;
            dissolveStartMs = SystemClock.uptimeMillis();
        } else {
            prevBitmap = null;
            dissolveStartMs = 0L;
        }
        curBitmap = next;
        invalidate();
    }

    void clearBackdrop() {
        prevBitmap = null;
        curBitmap = null;
        dissolveStartMs = 0L;
        invalidate();
    }

    private static float cubicEase(float t) {
        t = Math.max(0f, Math.min(1f, t));
        return t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }

    private static void computeStageRect(Bitmap bmp, int vw, int vh, RectF out) {
        int bw = bmp.getWidth();
        int bh = bmp.getHeight();
        if (bw <= 0 || bh <= 0 || vw <= 0 || vh <= 0) {
            out.set(0, 0, vw, vh);
            return;
        }

        float aspect = (float) bw / (float) bh;
        float stageW = vw * 0.72f;
        float stageH = vh * 0.74f;
        float scale;
        float dx;
        float dy;

        if (aspect >= 1.30f) {
            // Keep natural 16:9 widescreen framing anchored right & top-safe so heads are NEVER clipped at y=0!
            float scaleW = stageW / bw;
            float scaleH = stageH / bh;
            scale = Math.max(scaleW, scaleH);
            float maxScale = (vh * 0.76f) / bh;
            if (scale > maxScale) scale = maxScale;
            float dw = bw * scale;
            float dh = bh * scale;
            dx = vw - dw;
            dy = 0f;
            out.set(dx, dy, dx + dw, dy + dh);
        } else if (aspect >= 0.95f) {
            scale = (vh * 0.68f) / bh;
            float dw = bw * scale;
            float dh = bh * scale;
            dx = vw - dw - (vw * 0.04f);
            dy = vh * 0.03f;
            out.set(dx, dy, dx + dw, dy + dh);
        } else {
            scale = (vh * 0.66f) / bh;
            float dw = bw * scale;
            float dh = bh * scale;
            dx = vw - dw - (vw * 0.08f);
            dy = vh * 0.04f;
            out.set(dx, dy, dx + dw, dy + dh);
        }
    }

    private void ensureScreenShaders(int vw, int vh) {
        if (vw == cachedVw && vh == cachedVh && cachedScreenColor == baseColor) return;
        cachedVw = vw;
        cachedVh = vh;
        cachedScreenColor = baseColor;
        float topFadeEnd = vh * 0.20f;
        topScrimShader = new LinearGradient(
                0f, 0f, 0f, topFadeEnd,
                new int[]{withAlpha(baseColor, 0xAC), withAlpha(baseColor, 0x46), withAlpha(baseColor, 0x00)},
                new float[]{0.00f, 0.48f, 1.00f},
                Shader.TileMode.CLAMP);
        float leftCorridor = vw * 0.42f;
        leftCorridorShader = new LinearGradient(
                0f, 0f, leftCorridor, 0f,
                new int[]{withAlpha(baseColor, 0xF2), withAlpha(baseColor, 0xC4), withAlpha(baseColor, 0x00)},
                new float[]{0.00f, 0.62f, 1.00f},
                Shader.TileMode.CLAMP);
    }

    private void ensureEdgeShaders(RectF dst, int vw) {
        if (dst.equals(lastDst) && cachedEdgeColor == baseColor) return;
        lastDst.set(dst);
        cachedEdgeColor = baseColor;
        float dw = dst.width();
        float dh = dst.height();
        float leftEdge = Math.max(0f, dst.left);
        float leftFadeEnd = leftEdge + dw * 0.46f;
        leftEdgeShader = new LinearGradient(
                leftEdge - 2f, 0f, leftFadeEnd, 0f,
                new int[]{withAlpha(baseColor, 0xFF), withAlpha(baseColor, 0xE6),
                        withAlpha(baseColor, 0x80), withAlpha(baseColor, 0x24), withAlpha(baseColor, 0x00)},
                new float[]{0.00f, 0.16f, 0.44f, 0.74f, 1.00f},
                Shader.TileMode.CLAMP);

        if (dst.right < vw - 3f) {
            float rfStart = dst.right - dw * 0.22f;
            rightEdgeShader = new LinearGradient(
                    rfStart, 0f, dst.right + 2f, 0f,
                    new int[]{withAlpha(baseColor, 0x00), withAlpha(baseColor, 0x99), withAlpha(baseColor, 0xFF)},
                    new float[]{0.00f, 0.65f, 1.00f},
                    Shader.TileMode.CLAMP);
        } else {
            rightEdgeShader = null;
        }

        float bfStart = dst.bottom - dh * 0.36f;
        botEdgeShader = new LinearGradient(
                0f, bfStart, 0f, dst.bottom + 2f,
                new int[]{withAlpha(baseColor, 0x00), withAlpha(baseColor, 0x66),
                        withAlpha(baseColor, 0xD8), withAlpha(baseColor, 0xFF)},
                new float[]{0.00f, 0.42f, 0.78f, 1.00f},
                Shader.TileMode.CLAMP);
    }

    private void drawFeatheredBitmap(Canvas c, Bitmap bmp, int vw, int vh, int alpha, RectF dst) {
        if (bmp == null || bmp.isRecycled() || alpha <= 0) return;
        computeStageRect(bmp, vw, vh, dst);

        bmpPaint.setAlpha(alpha);
        c.drawBitmap(bmp, null, dst, bmpPaint);

        float dw = dst.width();
        float dh = dst.height();
        if (dw <= 1f || dh <= 1f) return;

        ensureScreenShaders(vw, vh);
        ensureEdgeShaders(dst, vw);

        float leftEdge = Math.max(0f, dst.left);
        float leftFadeEnd = leftEdge + dw * 0.46f;
        featherPaint.setShader(leftEdgeShader);
        featherRect.set(leftEdge - 4f, Math.max(0f, dst.top), leftFadeEnd, Math.min(vh, dst.bottom + 4f));
        c.drawRect(featherRect, featherPaint);

        if (rightEdgeShader != null) {
            float rfStart = dst.right - dw * 0.22f;
            featherPaint.setShader(rightEdgeShader);
            featherRect.set(rfStart, Math.max(0f, dst.top), dst.right + 4f, Math.min(vh, dst.bottom + 4f));
            c.drawRect(featherRect, featherPaint);
        }

        float bfStart = dst.bottom - dh * 0.36f;
        featherPaint.setShader(botEdgeShader);
        featherRect.set(leftEdge - 4f, bfStart, Math.min(vw, dst.right + 4f), dst.bottom + 6f);
        c.drawRect(featherRect, featherPaint);

        featherPaint.setShader(topScrimShader);
        featherRect.set(0f, 0f, vw, vh * 0.20f);
        c.drawRect(featherRect, featherPaint);

        featherPaint.setShader(leftCorridorShader);
        featherRect.set(0f, 0f, vw * 0.42f, vh);
        c.drawRect(featherRect, featherPaint);
    }

    @Override
    protected void onDraw(Canvas c) {
        int vw = getWidth();
        int vh = getHeight();
        if (vw <= 0 || vh <= 0) return;

        c.drawRect(0f, 0f, vw, vh, bgPaint);

        boolean dissolving = false;
        float k = 1f;
        if (prevBitmap != null && !prevBitmap.isRecycled() && dissolveStartMs > 0L) {
            long elapsed = SystemClock.uptimeMillis() - dissolveStartMs;
            if (elapsed < DISSOLVE_MS) {
                k = cubicEase(elapsed / (float) DISSOLVE_MS);
                dissolving = true;
            } else {
                prevBitmap = null;
                dissolveStartMs = 0L;
            }
        }

        if (dissolving) {
            drawFeatheredBitmap(c, prevBitmap, vw, vh, 255, prevRect);
            int save = c.saveLayerAlpha(0f, 0f, vw, vh, Math.round(255 * k));
            c.drawRect(0f, 0f, vw, vh, bgPaint);
            drawFeatheredBitmap(c, curBitmap, vw, vh, 255, curRect);
            c.restoreToCount(save);
            postInvalidateOnAnimation();
        } else if (curBitmap != null && !curBitmap.isRecycled()) {
            drawFeatheredBitmap(c, curBitmap, vw, vh, 255, curRect);
        }
    }
}
