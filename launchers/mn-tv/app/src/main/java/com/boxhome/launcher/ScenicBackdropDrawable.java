package com.boxhome.launcher;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Pure Canvas-drawn 1080p scenic backdrops matching the two reference styles:
 * - NORDIC: misty alpine fjord & mountains at golden dusk (HomeOS style)
 * - ZEN_ART: woodblock cerulean sky, drifting clouds, terracotta Red Fuji & dark pines (Zen style)
 * Zero large bitmap RAM usage — ideal for 1.9 GB RAM TV boxes.
 */
final class ScenicBackdropDrawable extends Drawable {

    static final int MODE_NORDIC = 1;
    static final int MODE_ZEN_ART = 2;
    static final int MODE_OLED = 3;

    private final int mode;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

    ScenicBackdropDrawable(int mode) {
        this.mode = mode;
    }

    @Override
    public void draw(Canvas canvas) {
        Rect r = getBounds();
        int w = r.width();
        int h = r.height();
        if (w <= 0 || h <= 0) return;

        if (mode == MODE_OLED) {
            p.setShader(null);
            p.setColor(0xFF07090F);
            canvas.drawRect(r, p);
            return;
        }
        if (mode == MODE_NORDIC) {
            drawNordic(canvas, w, h);
        } else {
            drawZenArt(canvas, w, h);
        }
    }

    private void drawNordic(Canvas c, int w, int h) {
        // Dusk sky gradient with warm horizon amber glow
        p.setAlpha(255);
        p.setShader(new LinearGradient(0, 0, 0, h * 0.62f,
                new int[]{0xFF0D1829, 0xFF1F3248, 0xFF475361, 0xFF7D6357},
                new float[]{0f, 0.42f, 0.78f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);

        // Soft warm sunset glow center-right behind peaks
        p.setShader(new RadialGradient(w * 0.64f, h * 0.36f, w * 0.38f,
                new int[]{0x66E89F6B, 0x229C6A5B, 0x00000000},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.68f, p);

        // Distant mountain range
        p.setShader(null);
        p.setColor(0xFF1C293B);
        Path m1 = new Path();
        m1.moveTo(0, h * 0.52f);
        m1.lineTo(w * 0.16f, h * 0.40f);
        m1.lineTo(w * 0.30f, h * 0.46f);
        m1.lineTo(w * 0.48f, h * 0.34f);
        m1.lineTo(w * 0.60f, h * 0.42f);
        m1.lineTo(w * 0.78f, h * 0.24f);
        m1.lineTo(w * 0.88f, h * 0.14f);
        m1.lineTo(w, h * 0.28f);
        m1.lineTo(w, h * 0.62f);
        m1.lineTo(0, h * 0.62f);
        m1.close();
        c.drawPath(m1, p);

        // Near steep fjord peaks (right & left silhouettes)
        p.setColor(0xFF101B29);
        Path m2 = new Path();
        m2.moveTo(w * 0.52f, h * 0.58f);
        m2.lineTo(w * 0.68f, h * 0.30f);
        m2.lineTo(w * 0.75f, h * 0.37f);
        m2.lineTo(w * 0.87f, h * 0.12f);
        m2.lineTo(w * 0.94f, h * 0.24f);
        m2.lineTo(w, h * 0.16f);
        m2.lineTo(w, h * 0.62f);
        m2.lineTo(w * 0.52f, h * 0.62f);
        m2.close();
        c.drawPath(m2, p);

        // Valley mist band
        p.setShader(new LinearGradient(0, h * 0.45f, 0, h * 0.64f,
                new int[]{0x00809AB5, 0x40A6B8CC, 0x15101824},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.45f, w, h * 0.64f, p);

        // Dark reflective fjord water transitioning smoothly to deep dark dock area
        p.setShader(new LinearGradient(0, h * 0.56f, 0, h,
                new int[]{0xFF172738, 0xFF0E1722, 0xFF070A10, 0xFF05070C},
                new float[]{0f, 0.34f, 0.68f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.56f, w, h, p);

        // Subtle left-side scrim for crisp white editorial greeting
        p.setShader(new LinearGradient(0, 0, w * 0.56f, 0,
                new int[]{0xAA070B12, 0x45070B12, 0x00070B12},
                new float[]{0f, 0.65f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w * 0.56f, h, p);
    }

    private void drawZenArt(Canvas c, int w, int h) {
        // Woodblock cerulean sky gradient
        p.setAlpha(255);
        p.setShader(new LinearGradient(0, 0, 0, h * 0.72f,
                new int[]{0xFF1A4E6E, 0xFF2B6F91, 0xFF4F90AE, 0xFF83B1BF},
                new float[]{0f, 0.35f, 0.72f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);

        // Layered drifting cream woodblock cloud clusters
        p.setShader(null);
        p.setColor(0xDCEBE4D0);
        float[][] clouds = {
                {0.04f, 0.14f, 0.24f, 0.020f}, {0.19f, 0.128f, 0.18f, 0.022f},
                {0.14f, 0.21f, 0.28f, 0.022f}, {0.34f, 0.198f, 0.20f, 0.020f},
                {0.02f, 0.30f, 0.26f, 0.024f}, {0.20f, 0.288f, 0.22f, 0.022f},
                {0.25f, 0.38f, 0.28f, 0.022f}, {0.06f, 0.45f, 0.25f, 0.023f},
                {0.56f, 0.18f, 0.24f, 0.019f}, {0.84f, 0.22f, 0.15f, 0.018f},
        };
        for (float[] cl : clouds) {
            float x = w * cl[0];
            float y = h * cl[1];
            float cw = w * cl[2];
            float ch = h * cl[3];
            c.drawRoundRect(x, y, x + cw, y + ch, ch, ch, p);
        }

        // Iconic Red Fuji sweeping silhouette (fully opaque!)
        p.setAlpha(255);
        p.setShader(new LinearGradient(w * 0.76f, h * 0.16f, w * 0.50f, h * 0.92f,
                new int[]{0xFFD9714E, 0xFFC8593A, 0xFF9F422E, 0xFF2F3E33},
                new float[]{0f, 0.42f, 0.70f, 1f}, Shader.TileMode.CLAMP));
        Path fuji = new Path();
        fuji.moveTo(w * 0.04f, h);
        fuji.quadTo(w * 0.50f, h * 0.66f, w * 0.75f, h * 0.15f);
        fuji.lineTo(w * 0.80f, h * 0.15f);
        fuji.quadTo(w * 0.91f, h * 0.44f, w * 1.06f, h * 0.64f);
        fuji.lineTo(w * 1.06f, h);
        fuji.close();
        c.drawPath(fuji, p);

        // Snow ridges near peak
        p.setShader(null);
        p.setColor(0xD8EFEAD9);
        Path snow = new Path();
        snow.moveTo(w * 0.75f, h * 0.15f);
        snow.lineTo(w * 0.80f, h * 0.15f);
        snow.lineTo(w * 0.84f, h * 0.25f);
        snow.lineTo(w * 0.79f, h * 0.22f);
        snow.lineTo(w * 0.76f, h * 0.27f);
        snow.lineTo(w * 0.72f, h * 0.23f);
        snow.close();
        c.drawPath(snow, p);

        // Dark pine treeline ridge across bottom left
        p.setShader(null);
        p.setColor(0xFF17271E);
        p.setAlpha(255);
        Path forest = new Path();
        forest.moveTo(0, h * 0.72f);
        forest.quadTo(w * 0.28f, h * 0.74f, w * 0.62f, h);
        forest.lineTo(0, h);
        forest.close();
        c.drawPath(forest, p);

        // Bottom dark translucent veil so floating dock & labels are always crisp
        p.setShader(new LinearGradient(0, h * 0.54f, 0, h,
                new int[]{0x000A1014, 0x7A090E12, 0xDF070B0F},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, h * 0.54f, w, h, p);

        // Top subtle scrim for crisp clock & top-right icons
        p.setShader(new LinearGradient(0, 0, 0, h * 0.18f,
                new int[]{0x75081018, 0x00081018},
                new float[]{0f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h * 0.18f, p);
    }

    @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
    @Override @SuppressWarnings("deprecation") public int getOpacity() { return PixelFormat.OPAQUE; }
}
