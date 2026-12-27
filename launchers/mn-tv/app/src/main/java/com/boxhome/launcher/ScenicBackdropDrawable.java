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
        float horizonY = h * 0.55f;

        // 1. Seamless full-height Nordic twilight gradient (sky -> fjord water -> midnight obsidian dock)
        p.setAlpha(255);
        p.setShader(new LinearGradient(0, 0, 0, h,
                new int[]{0xFF0A1424, 0xFF17293D, 0xFF2D4054, 0xFF56555E, 0xFF172536, 0xFF0B121D, 0xFF060910, 0xFF05070C},
                new float[]{0f, 0.16f, 0.34f, 0.50f, 0.56f, 0.68f, 0.84f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);

        // Full-canvas soft warm dusk glow behind upper-right peaks (zero clipped rect edge!)
        p.setShader(new RadialGradient(w * 0.63f, h * 0.28f, w * 0.44f,
                new int[]{0x58E8A572, 0x2299705E, 0x00000000},
                new float[]{0f, 0.48f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);

        // 2. Far misty alpine mountain range
        p.setShader(new LinearGradient(0, h * 0.15f, 0, horizonY,
                new int[]{0xFF25374B, 0xFF1A293B, 0xFF132030},
                new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        Path farRange = new Path();
        farRange.moveTo(0, horizonY + h * 0.02f);
        farRange.lineTo(0, h * 0.45f);
        farRange.lineTo(w * 0.12f, h * 0.39f);
        farRange.lineTo(w * 0.24f, h * 0.43f);
        farRange.lineTo(w * 0.41f, h * 0.36f);
        farRange.lineTo(w * 0.53f, h * 0.27f);
        farRange.lineTo(w * 0.60f, h * 0.32f);
        farRange.lineTo(w * 0.66f, h * 0.23f);
        farRange.lineTo(w * 0.75f, h * 0.30f);
        farRange.lineTo(w * 0.87f, h * 0.13f);
        farRange.lineTo(w, h * 0.25f);
        farRange.lineTo(w, horizonY + h * 0.02f);
        farRange.close();
        c.drawPath(farRange, p);

        // 3. Near steep alpine fjord range on the right
        p.setShader(new LinearGradient(w * 0.48f, h * 0.08f, w * 0.90f, horizonY,
                new int[]{0xFF1A2A3D, 0xFF111D2C, 0xFF0C1521},
                new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
        Path midRange = new Path();
        midRange.moveTo(w * 0.36f, horizonY + h * 0.02f);
        midRange.lineTo(w * 0.48f, h * 0.41f);
        midRange.lineTo(w * 0.57f, h * 0.33f);
        midRange.lineTo(w * 0.65f, h * 0.25f);
        midRange.lineTo(w * 0.73f, h * 0.37f);
        midRange.lineTo(w * 0.83f, h * 0.18f);
        midRange.lineTo(w * 0.89f, h * 0.08f);
        midRange.lineTo(w * 0.95f, h * 0.19f);
        midRange.lineTo(w, h * 0.14f);
        midRange.lineTo(w, horizonY + h * 0.02f);
        midRange.close();
        c.drawPath(midRange, p);

        // 4. Full-canvas atmospheric valley mist (never hard-clipped at top or bottom!)
        p.setShader(new RadialGradient(w * 0.66f, horizonY - h * 0.02f, w * 0.34f,
                new int[]{0x2E9EB6CC, 0x10667E96, 0x00000000},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);

        // 5. Calm reflective fjord water melting smoothly into obsidian dock below
        p.setShader(new LinearGradient(0, horizonY - h * 0.03f, 0, h,
                new int[]{0x00132030, 0xD8152333, 0xF50E1826, 0xFF080D16, 0xFF05080E, 0xFF05070C},
                new float[]{0f, 0.08f, 0.24f, 0.48f, 0.74f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, horizonY - h * 0.03f, w, h, p);

        // Soft warm dusk glow reflected gently across fjord water (full-canvas radial, zero hard edge!)
        p.setShader(new RadialGradient(w * 0.64f, horizonY + h * 0.09f, w * 0.28f,
                new int[]{0x24CE966A, 0x0C4E6275, 0x00000000},
                new float[]{0f, 0.52f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, p);

        // 6. Soft left editorial vignette for ultra-crisp white greeting & date typography
        p.setShader(new LinearGradient(0, 0, w * 0.54f, 0,
                new int[]{0x9E060A11, 0x42060A11, 0x00060A11},
                new float[]{0f, 0.64f, 1f}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w * 0.54f, h, p);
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
