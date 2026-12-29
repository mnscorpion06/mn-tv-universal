package com.boxhome.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Aspect-safe 16:9 Movie & TV Series Card Image Renderer:
 * - Widescreen backdrops (aspect >= 1.25): fills edge-to-edge cleanly with head-safe
 *   upper-third framing (0.20f vertical bias) so faces & titles are never chopped off.
 * - Portrait / square posters (aspect < 1.25): NEVER stretches or zooms 2.7x into eyeballs/waists!
 *   Instead paints a darkened ambient backdrop fill using the poster's own blurred/scaled frame
 *   behind the complete, uncropped poster centered cleanly at full height with soft side vignette.
 */
final class SmartPosterView extends View {

    private final Paint bmpPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint ambientPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint dimPaint = new Paint();
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix drawMatrix = new Matrix();
    private final Matrix ambientMatrix = new Matrix();
    private final RectF posterRect = new RectF();

    private Bitmap bitmap;
    private int cachedDomColor = 0;
    private float cachedShLeft = -1f, cachedShRight = -1f, cachedShW = -1f;
    private LinearGradient leftShadowShader;
    private LinearGradient rightShadowShader;

    SmartPosterView(Context context) {
        super(context);
        dimPaint.setColor(0xB8080D18);
    }

    void setPosterBitmap(Bitmap bmp) {
        this.bitmap = bmp;
        this.cachedDomColor = 0;
        invalidate();
    }

    void clearPoster() {
        this.bitmap = null;
        this.cachedDomColor = 0;
        invalidate();
    }

    Bitmap getPosterBitmap() {
        return bitmap;
    }

    int getDominantColor() {
        if (cachedDomColor == 0 && bitmap != null && !bitmap.isRecycled()) {
            cachedDomColor = ImageLoader.extractDominantColor(bitmap);
        }
        return cachedDomColor;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bitmap == null || bitmap.isRecycled()) return;
        int vw = getWidth();
        int vh = getHeight();
        int bw = bitmap.getWidth();
        int bh = bitmap.getHeight();
        if (vw <= 0 || vh <= 0 || bw <= 0 || bh <= 0) return;

        float bmpAspect = (float) bw / (float) bh;

        if (bmpAspect >= 1.25f) {
            // True widescreen backdrop: crisp edge-to-edge fill with head-safe upper-third bias (0.20f)
            float scale = Math.max((float) vw / bw, (float) vh / bh);
            float dx = (vw - bw * scale) * 0.5f;
            float dy = (vh - bh * scale) * 0.20f;
            drawMatrix.reset();
            drawMatrix.setScale(scale, scale);
            drawMatrix.postTranslate(dx, dy);
            canvas.drawBitmap(bitmap, drawMatrix, bmpPaint);
        } else {
            // Portrait or square poster inside a 16:9 card: ambient fill + complete uncropped centered poster!
            // 1. Soft darkened ambient background fill from the poster itself (zero black pillarbox bars!)
            float bgScale = Math.max((float) vw / bw, (float) vh / bh) * 1.15f;
            float bgDx = (vw - bw * bgScale) * 0.5f;
            float bgDy = (vh - bh * bgScale) * 0.30f;
            ambientMatrix.reset();
            ambientMatrix.setScale(bgScale, bgScale);
            ambientMatrix.postTranslate(bgDx, bgDy);
            ambientPaint.setAlpha(140);
            canvas.drawBitmap(bitmap, ambientMatrix, ambientPaint);
            canvas.drawRect(0f, 0f, vw, vh, dimPaint);

            // Subtle colored ambient tint wash from poster dominant hue
            int dom = getDominantColor();
            if (dom != 0) {
                int wash = Color.argb(68, Color.red(dom), Color.green(dom), Color.blue(dom));
                canvas.drawColor(wash);
            }

            // 2. Complete, uncropped crisp portrait poster centered cleanly at full card height
            float fgScale = (float) vh / (float) bh;
            float fgW = bw * fgScale;
            float fgH = vh;
            if (fgW > vw * 0.86f) {
                fgScale = (vw * 0.86f) / bw;
                fgW = bw * fgScale;
                fgH = bh * fgScale;
            }
            float left = (vw - fgW) * 0.5f;
            float top = (vh - fgH) * 0.5f;
            posterRect.set(left, top, left + fgW, top + fgH);

            // Soft side drop shadow framing the centered poster (cached shaders — zero per-frame allocations!)
            float shW = Math.max(12f, vw * 0.055f);
            if (left != cachedShLeft || (left + fgW) != cachedShRight || shW != cachedShW
                    || leftShadowShader == null || rightShadowShader == null) {
                cachedShLeft = left;
                cachedShRight = left + fgW;
                cachedShW = shW;
                leftShadowShader = new LinearGradient(
                        left - shW, 0f, left, 0f,
                        0x00000000, 0xAA000000, Shader.TileMode.CLAMP);
                rightShadowShader = new LinearGradient(
                        left + fgW, 0f, left + fgW + shW, 0f,
                        0xAA000000, 0x00000000, Shader.TileMode.CLAMP);
            }
            shadowPaint.setShader(leftShadowShader);
            canvas.drawRect(left - shW, top, left, top + fgH, shadowPaint);
            shadowPaint.setShader(rightShadowShader);
            canvas.drawRect(left + fgW, top, left + fgW + shW, top + fgH, shadowPaint);

            canvas.drawBitmap(bitmap, null, posterRect, bmpPaint);
        }
    }
}
