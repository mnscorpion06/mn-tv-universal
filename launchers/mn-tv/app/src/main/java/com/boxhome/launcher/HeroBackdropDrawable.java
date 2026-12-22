package com.boxhome.launcher;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Draws the deep-indigo hero banner with glowing cobalt and coral-peach spheres
 * matching the Box template with zero bitmap memory overhead.
 */
final class HeroBackdropDrawable extends Drawable {

    private final float cornerRadius;
    private final Paint basePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint blueOrbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coralHaloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coralOrbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint leftScrimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final RectF boundsF = new RectF();

    private int lastW = -1;
    private int lastH = -1;

    HeroBackdropDrawable(float cornerRadiusPx) {
        this.cornerRadius = cornerRadiusPx;
        rimPaint.setStyle(Paint.Style.STROKE);
        rimPaint.setStrokeWidth(Math.max(1.5f, cornerRadiusPx * 0.06f));
        rimPaint.setColor(0x1FFFFFFF);
    }

    private void rebuildShaders(int w, int h) {
        lastW = w;
        lastH = h;
        boundsF.set(0, 0, w, h);
        clipPath.reset();
        clipPath.addRoundRect(boundsF, cornerRadius, cornerRadius, Path.Direction.CW);

        basePaint.setShader(new LinearGradient(
                0, 0, w, h * 0.6f,
                new int[]{0xFF0D1426, 0xFF131D3B, 0xFF213166, 0xFF423A72},
                new float[]{0f, 0.36f, 0.70f, 1.0f},
                Shader.TileMode.CLAMP
        ));

        float blueCx = w * 0.655f;
        float blueCy = h * 0.80f;
        float blueR = h * 0.56f;
        blueOrbPaint.setShader(new RadialGradient(
                blueCx - blueR * 0.18f, blueCy - blueR * 0.22f, blueR,
                new int[]{0xC86B97E8, 0x9A4267BA, 0x3A243B7C, 0x00152248},
                new float[]{0f, 0.48f, 0.85f, 1f},
                Shader.TileMode.CLAMP
        ));

        float coralCx = w * 0.835f;
        float coralCy = h * 0.42f;
        float coralR = h * 0.72f;
        coralHaloPaint.setShader(new RadialGradient(
                coralCx, coralCy, coralR * 1.45f,
                new int[]{0x55EE8568, 0x26B84B7D, 0x00000000},
                new float[]{0f, 0.55f, 1f},
                Shader.TileMode.CLAMP
        ));
        coralOrbPaint.setShader(new RadialGradient(
                coralCx - coralR * 0.15f, coralCy - coralR * 0.25f, coralR,
                new int[]{0xF5F6B978, 0xECEA886D, 0xDFBF5882, 0xB8734482},
                new float[]{0f, 0.38f, 0.74f, 1f},
                Shader.TileMode.CLAMP
        ));

        leftScrimPaint.setShader(new LinearGradient(
                0, 0, w * 0.55f, 0,
                new int[]{0xCC0B101E, 0x800D1426, 0x000D1426},
                new float[]{0f, 0.58f, 1f},
                Shader.TileMode.CLAMP
        ));
    }

    @Override
    public void draw(Canvas canvas) {
        Rect r = getBounds();
        int w = r.width();
        int h = r.height();
        if (w <= 0 || h <= 0) return;
        if (w != lastW || h != lastH) {
            rebuildShaders(w, h);
        }

        int save = canvas.save();
        canvas.translate(r.left, r.top);
        canvas.clipPath(clipPath);

        canvas.drawRect(0, 0, w, h, basePaint);
        canvas.drawCircle(w * 0.835f, h * 0.42f, h * 0.72f * 1.45f, coralHaloPaint);
        canvas.drawCircle(w * 0.655f, h * 0.80f, h * 0.56f, blueOrbPaint);
        canvas.drawCircle(w * 0.835f, h * 0.42f, h * 0.72f, coralOrbPaint);
        canvas.drawRect(0, 0, w * 0.55f, h, leftScrimPaint);

        float halfStroke = rimPaint.getStrokeWidth() * 0.5f;
        canvas.drawRoundRect(
                halfStroke, halfStroke, w - halfStroke, h - halfStroke,
                cornerRadius, cornerRadius, rimPaint
        );

        canvas.restoreToCount(save);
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
        return PixelFormat.TRANSLUCENT;
    }
}
