package com.boxhome.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

/**
 * Full-screen 60fps native Welcome Boot Screen (Option 2: Cinema Aperture & Lens Flare — "MN TV • WELCOME").
 * Shown automatically right after upgrading to MN TV v4.0 before launching the interactive guided tour.
 */
final class WelcomeBootOverlay extends View {

    private static final long DURATION_MS = 4600L;

    private final long startMs;
    private final Runnable onFinished;
    private final Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bloomPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint beamPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF beamRect = new RectF();
    private boolean completed;

    WelcomeBootOverlay(Context context, Runnable onFinished) {
        super(context);
        this.startMs = SystemClock.uptimeMillis();
        this.onFinished = onFinished;
        setClickable(true);
        setFocusable(true);
        titlePaint.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        subPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        subPaint.setTextAlign(Paint.Align.CENTER);
    }

    private static float clamp01(float v) { return Math.max(0f, Math.min(1f, v)); }
    private static float easeOut(float t) { t = clamp01(t); float inv = 1f - t; return 1f - inv * inv * inv; }
    private static float easeInOut(float t) {
        t = clamp01(t);
        return t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        long elapsed = SystemClock.uptimeMillis() - startMs;
        float t = elapsed / 1000f;
        float master = (t > 3.85f) ? (1f - easeInOut((t - 3.85f) / 0.75f)) : 1f;

        // 1. Pitch-black OLED background (fades smoothly into Home during final 0.75s)
        bgPaint.setColor(Color.argb(Math.round(255 * master), 3, 4, 8));
        c.drawRect(0, 0, w, h, bgPaint);

        // 2. Anamorphic horizontal sapphire-white light beam + radial spotlight bloom
        float beamIn = easeOut((t - 0.12f) / 0.95f);
        float beamSettle = 1f - 0.36f * easeInOut((t - 1.9f) / 1.1f);
        float breath = 0.92f + 0.08f * (float) Math.sin(t * 2.6);

        if (beamIn > 0.01f) {
            float bloom = easeOut((t - 0.55f) / 1.2f);
            if (bloom > 0.01f) {
                float rad = Math.max(1f, w * 0.42f * bloom);
                bloomPaint.setShader(new RadialGradient(
                        w * 0.5f, h * 0.50f, rad,
                        new int[]{
                                Color.argb(Math.round(76 * bloom * breath * master), 70, 140, 255),
                                Color.argb(Math.round(34 * bloom * breath * master), 18, 42, 92),
                                0x00030408
                        },
                        new float[]{0f, 0.48f, 1f},
                        Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, bloomPaint);
            }

            float halfW = w * 0.48f * beamIn;
            float yLine = h * 0.562f;
            float scaleH = h / 1080f;
            for (int layer = 3; layer >= 1; layer--) {
                float bh = layer * 10f * scaleH * beamSettle;
                int a = Math.max(0, Math.min(255, Math.round(
                        (layer == 1 ? 225 : (layer == 2 ? 105 : 46)) * beamIn * beamSettle * breath * master)));
                beamPaint.setShader(new LinearGradient(
                        w * 0.5f - halfW, yLine, w * 0.5f + halfW, yLine,
                        new int[]{
                                0x003882F6,
                                Color.argb(a / 2, 96, 175, 255),
                                Color.argb(a, 238, 248, 255),
                                Color.argb(a / 2, 96, 175, 255),
                                0x003882F6
                        },
                        new float[]{0f, 0.25f, 0.5f, 0.75f, 1f},
                        Shader.TileMode.CLAMP));
                beamRect.set(w * 0.5f - halfW, yLine - bh * 0.5f, w * 0.5f + halfW, yLine + bh * 0.5f);
                c.drawRoundRect(beamRect, bh, bh, beamPaint);
            }
        }

        // 3. Wide-tracked theatrical "M N   T V" letters emerging cleanly
        float textIn = easeOut((t - 0.85f) / 1.15f);
        if (textIn > 0.01f) {
            float textPx = h * 0.087f;
            titlePaint.setTextSize(textPx);
            String[] chars = {"M", "N", " ", "T", "V"};
            float spacing = (w * 0.024f) - (w * 0.008f * textIn);
            float totalW = 0f;
            for (String ch : chars) totalW += titlePaint.measureText(ch) + spacing;
            totalW -= spacing;

            float x = (w - totalW) * 0.5f;
            float y = h * 0.512f + (h * 0.010f * (1f - textIn));
            int ta = Math.round(255 * textIn * master);
            titlePaint.setShader(new LinearGradient(
                    0, y - textPx * 0.85f, 0, y + textPx * 0.15f,
                    Color.argb(ta, 255, 255, 255),
                    Color.argb(ta, 172, 198, 234),
                    Shader.TileMode.CLAMP));
            for (String ch : chars) {
                c.drawText(ch, x, y, titlePaint);
                x += titlePaint.measureText(ch) + spacing;
            }
        }

        // 4. Clean "W E L C O M E" subtitle below the anamorphic beam
        float subIn = easeOut((t - 1.75f) / 0.85f);
        if (subIn > 0.01f) {
            subPaint.setTextSize(h * 0.024f);
            subPaint.setColor(Color.argb(Math.round(218 * subIn * master), 185, 212, 245));
            float sy = h * 0.638f + (h * 0.008f * (1f - subIn));
            c.drawText("W  E  L  C  O  M  E", w * 0.5f, sy, subPaint);
        }

        if (elapsed < DURATION_MS) {
            postInvalidateOnAnimation();
        } else if (!completed) {
            completed = true;
            if (onFinished != null) post(onFinished);
        }
    }
}
