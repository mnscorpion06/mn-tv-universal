package com.boxhome.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Build;
import android.util.Log;
import android.view.View;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * Real Apple tvOS Liquid Glass surface & shader renderer:
 * - Android 13+ (API 33+): Real GPU AGSL RuntimeShader (sdRoundedBox4 bevel normal,
 *   RGB chromatic dispersion refraction, Beer-Lambert tint absorption/scattering,
 *   and dual-lobe directional specular highlight) chained over RenderEffect blur.
 * - Android 12 (API 31-32): Hardware RenderEffect.createBlurEffect + specular glass rim.
 * - Android 8-11 (API 26-30): Multi-layer refractive dark glass fill, top-left specular
 *   bevel edge, subtle bottom-right chromatic dispersion rim, and inner glass sheen.
 */
final class LiquidGlassView extends View {

    private static final String TAG = "MNTV.LiquidGlass";

    // Exact AGSL refractive Liquid Glass RuntimeShader (API 33+)
    static final String LIQUID_GLASS_AGSL =
            "uniform shader content;\n"
            + "uniform float2 viewSize;\n"
            + "uniform float4 radii;\n"
            + "uniform float bevel;\n"
            + "uniform float refractPx;\n"
            + "uniform float falloff;\n"
            + "uniform float dispersion;\n"
            + "uniform float2 lightDir;\n"
            + "uniform float specStrength;\n"
            + "uniform float4 glassTint;\n"
            + "uniform float satFactor;\n"
            + "\n"
            + "float sdRoundedBox4(float2 p, float2 b, float4 r) {\n"
            + "    float rx = (p.x > 0.0) ? ((p.y > 0.0) ? r.z : r.y) : ((p.y > 0.0) ? r.w : r.x);\n"
            + "    float2 q = abs(p) - b + rx;\n"
            + "    return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - rx;\n"
            + "}\n"
            + "\n"
            + "half4 main(float2 coord) {\n"
            + "    float2 p = coord;\n"
            + "    if (p.x < 0.0 || p.y < 0.0 || p.x > viewSize.x || p.y > viewSize.y) {\n"
            + "        return half4(0.0);\n"
            + "    }\n"
            + "    float2 halfSize = viewSize * 0.5;\n"
            + "    float2 localP = p - halfSize;\n"
            + "    float d = sdRoundedBox4(localP, halfSize, radii);\n"
            + "    float cov = clamp(0.5 - d / 1.5, 0.0, 1.0);\n"
            + "    if (cov <= 0.004) return half4(0.0);\n"
            + "    float2 n = float2(\n"
            + "        sdRoundedBox4(localP + float2(1.0, 0.0), halfSize, radii) - sdRoundedBox4(localP - float2(1.0, 0.0), halfSize, radii),\n"
            + "        sdRoundedBox4(localP + float2(0.0, 1.0), halfSize, radii) - sdRoundedBox4(localP - float2(0.0, 1.0), halfSize, radii)\n"
            + "    );\n"
            + "    float nLen = length(n);\n"
            + "    n = (nLen > 0.0001) ? (n / nLen) : float2(0.0, -1.0);\n"
            + "    float t = clamp(-d / max(bevel, 1.0), 0.0, 1.0);\n"
            + "    float slope;\n"
            + "    if (falloff > 0.001) {\n"
            + "        float gB = pow(5.0, -falloff);\n"
            + "        slope = (pow(1.0 + 4.0 * t, -falloff) - gB) / (1.0 - gB);\n"
            + "    } else {\n"
            + "        float edge = 1.0 - t;\n"
            + "        slope = edge * edge;\n"
            + "    }\n"
            + "    float2 offset = n * (-slope * refractPx);\n"
            + "    float2 cR = clamp(coord + offset * (1.0 - dispersion * slope), float2(0.0), viewSize);\n"
            + "    float2 cG = clamp(coord + offset, float2(0.0), viewSize);\n"
            + "    float2 cB = clamp(coord + offset * (1.0 + dispersion * slope), float2(0.0), viewSize);\n"
            + "    float3 col = float3(content.eval(cR).r, content.eval(cG).g, content.eval(cB).b);\n"
            + "    float lum = dot(col, float3(0.2126, 0.7152, 0.0722));\n"
            + "    col = clamp(mix(float3(lum), col, satFactor), float3(0.0), float3(1.0));\n"
            + "    if (glassTint.a > 0.002) {\n"
            + "        float lumTint = dot(col, float3(0.2126, 0.7152, 0.0722));\n"
            + "        float3 absorbed = col * mix(float3(1.0), glassTint.rgb, 0.85);\n"
            + "        float3 scattered = glassTint.rgb * (0.38 * (1.0 - lumTint));\n"
            + "        col = mix(col, clamp(absorbed + scattered, float3(0.0), float3(1.0)), glassTint.a);\n"
            + "    }\n"
            + "    float facing = dot(n, -lightDir);\n"
            + "    float lobeF = pow(max(facing, 0.0), 4.5);\n"
            + "    float lobeB = pow(max(-facing, 0.0), 4.5);\n"
            + "    float bandW = clamp(bevel * 0.3, 2.0, 6.0);\n"
            + "    float glowIn = clamp((-d - 1.0) / 2.0, 0.0, 1.0);\n"
            + "    float glow = glowIn * pow(clamp(1.0 - (-d - 3.0) / bandW, 0.0, 1.0), 1.5) * cov;\n"
            + "    float hair = clamp(1.0 - abs(d + 1.0) / 2.0, 0.0, 1.0) * cov;\n"
            + "    float spec = (hair * 0.70 * (lobeF + lobeB) + glow * 0.10 * lobeF) * specStrength;\n"
            + "    col = clamp(col + float3(spec), float3(0.0), float3(1.0));\n"
            + "    return half4(half3(col * cov), half(cov));\n"
            + "}";

    private final float density;
    private float cornerRadius;
    private int tintColor = 0xAA10192A;
    private float specStrength = 0.75f;
    private boolean agslApplied = false;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheenPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimOuterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimInnerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final RectF strokeBounds = new RectF();
    private final RectF innerStrokeBounds = new RectF();
    private final Path clipPath = new Path();
    private int lastW = -1;
    private int lastH = -1;

    LiquidGlassView(Context ctx, float cornerRadius, int tintColor) {
        super(ctx);
        this.density = ctx.getResources().getDisplayMetrics().density;
        this.cornerRadius = cornerRadius;
        this.tintColor = tintColor;

        rimOuterPaint.setStyle(Paint.Style.STROKE);
        rimOuterPaint.setStrokeWidth(Math.max(1.2f, 1.25f * density));

        rimInnerPaint.setStyle(Paint.Style.STROKE);
        rimInnerPaint.setStrokeWidth(Math.max(1.8f, 2.4f * density));

        setClickable(false);
        setFocusable(false);
    }

    void setCornerRadius(float radiusPx) {
        if (Math.abs(this.cornerRadius - radiusPx) > 0.5f) {
            this.cornerRadius = radiusPx;
            lastW = -1;
            invalidate();
        }
    }

    void setTintColor(int color) {
        if (this.tintColor != color) {
            this.tintColor = color;
            lastW = -1;
            invalidate();
        }
    }

    void setSpecStrength(float s) {
        this.specStrength = s;
        lastW = -1;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int wMode = MeasureSpec.getMode(widthMeasureSpec);
        int hMode = MeasureSpec.getMode(heightMeasureSpec);
        int w = (wMode == MeasureSpec.EXACTLY) ? MeasureSpec.getSize(widthMeasureSpec) : 0;
        int h = (hMode == MeasureSpec.EXACTLY) ? MeasureSpec.getSize(heightMeasureSpec) : 0;
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        lastW = -1;
        if (w > 0 && h > 0) {
            applyLiquidGlassRenderEffect(this, w, h, cornerRadius, tintColor, specStrength);
        }
    }

    /**
     * Attaches the real AGSL RuntimeShader Liquid Glass RenderEffect on Android 13+ (API 33+),
     * or RenderEffect blur on Android 12 (API 31-32), cleanly falling back on API 26-30.
     */
    static boolean applyLiquidGlassRenderEffect(View target, int w, int h, float radiusPx,
                                                int tintColor, float specStrength) {
        if (target == null || w <= 0 || h <= 0) return false;
        float clampedR = Math.min(radiusPx, Math.min(w, h) * 0.5f);
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                Class<?> rsClass = Class.forName("android.graphics.RuntimeShader");
                Constructor<?> ctor = rsClass.getConstructor(String.class);
                Object shader = ctor.newInstance(LIQUID_GLASS_AGSL);

                Method setFloat1 = rsClass.getMethod("setFloatUniform", String.class, float.class);
                Method setFloat2 = rsClass.getMethod("setFloatUniform", String.class, float.class, float.class);
                Method setFloat4 = rsClass.getMethod("setFloatUniform", String.class, float.class, float.class, float.class, float.class);

                float bevel = Math.max(8f, Math.min(28f, clampedR * 0.85f));
                setFloat2.invoke(shader, "viewSize", (float) w, (float) h);
                setFloat4.invoke(shader, "radii", clampedR, clampedR, clampedR, clampedR);
                setFloat1.invoke(shader, "bevel", bevel);
                setFloat1.invoke(shader, "refractPx", Math.max(4f, bevel * 0.42f));
                setFloat1.invoke(shader, "falloff", 1.35f);
                setFloat1.invoke(shader, "dispersion", 0.22f);
                setFloat2.invoke(shader, "lightDir", -0.62f, -0.78f);
                setFloat1.invoke(shader, "specStrength", specStrength);
                setFloat4.invoke(shader, "glassTint",
                        Color.red(tintColor) / 255f,
                        Color.green(tintColor) / 255f,
                        Color.blue(tintColor) / 255f,
                        Math.min(0.45f, (Color.alpha(tintColor) / 255f) * 0.55f));
                setFloat1.invoke(shader, "satFactor", 1.24f);

                Class<?> reClass = Class.forName("android.graphics.RenderEffect");
                Method createShader = reClass.getMethod("createRuntimeShaderEffect", rsClass, String.class);
                Object glassEffect = createShader.invoke(null, shader, "content");

                Method createBlur = reClass.getMethod("createBlurEffect", float.class, float.class, Shader.TileMode.class);
                Object blurEffect = createBlur.invoke(null, 18f, 18f, Shader.TileMode.CLAMP);

                Method chain = reClass.getMethod("createChainEffect", reClass, reClass);
                Object chained = chain.invoke(null, glassEffect, blurEffect);

                Method setRe = View.class.getMethod("setRenderEffect", reClass);
                setRe.invoke(target, chained);
                return true;
            } catch (Throwable t) {
                Log.w(TAG, "AGSL RuntimeShader fallback: " + t.getMessage());
            }
        }
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                Class<?> reClass = Class.forName("android.graphics.RenderEffect");
                Method createBlur = reClass.getMethod("createBlurEffect", float.class, float.class, Shader.TileMode.class);
                Object blurEffect = createBlur.invoke(null, 14f, 14f, Shader.TileMode.CLAMP);
                Method setRe = View.class.getMethod("setRenderEffect", reClass);
                setRe.invoke(target, blurEffect);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        float r = Math.min(cornerRadius, Math.min(w, h) * 0.5f);
        if (w != lastW || h != lastH) {
            lastW = w;
            lastH = h;
            bounds.set(0f, 0f, w, h);

            int baseA = Color.alpha(tintColor);
            int topCol = Color.argb(Math.min(255, Math.round(baseA * 1.12f)),
                    Math.min(255, Color.red(tintColor) + 18),
                    Math.min(255, Color.green(tintColor) + 22),
                    Math.min(255, Color.blue(tintColor) + 32));
            int botCol = Color.argb(baseA,
                    Math.max(0, Color.red(tintColor) - 6),
                    Math.max(0, Color.green(tintColor) - 6),
                    Math.max(0, Color.blue(tintColor) - 4));
            fillPaint.setShader(new LinearGradient(0f, 0f, w * 0.25f, h,
                    topCol, botCol, Shader.TileMode.CLAMP));

            // Liquid Glass subtle top-to-center refractive internal sheen
            sheenPaint.setShader(new LinearGradient(0f, 0f, 0f, h * 0.65f,
                    new int[]{0x2EFFFFFF, 0x0CFFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.36f, 1f},
                    Shader.TileMode.CLAMP));

            // Directional dual-lobe specular bevel stroke (crisp white top-left -> cool blue-white dispersion bottom-right)
            int sAlphaHigh = Math.min(255, Math.round(135 * specStrength));
            int sAlphaMid = Math.min(255, Math.round(32 * specStrength));
            int sAlphaLow = Math.min(255, Math.round(78 * specStrength));
            rimOuterPaint.setShader(new LinearGradient(0f, 0f, w, h,
                    new int[]{
                            Color.argb(sAlphaHigh, 255, 255, 255),
                            Color.argb(sAlphaMid, 210, 228, 255),
                            Color.argb(sAlphaLow, 165, 205, 255)
                    },
                    new float[]{0f, 0.50f, 1f},
                    Shader.TileMode.CLAMP));

            // Soft inner refractive bevel glow
            rimInnerPaint.setShader(new LinearGradient(0f, 0f, 0f, h,
                    new int[]{0x28FFFFFF, 0x06FFFFFF, 0x1680B8FF},
                    new float[]{0f, 0.45f, 1f},
                    Shader.TileMode.CLAMP));

            clipPath.reset();
            clipPath.addRoundRect(bounds, r, r, Path.Direction.CW);
        }

        canvas.drawRoundRect(bounds, r, r, fillPaint);

        int save = canvas.save();
        canvas.clipPath(clipPath);
        canvas.drawRoundRect(bounds, r, r, sheenPaint);
        float inHalf = rimInnerPaint.getStrokeWidth() * 0.75f;
        innerStrokeBounds.set(inHalf, inHalf, w - inHalf, h - inHalf);
        canvas.drawRoundRect(innerStrokeBounds, Math.max(0f, r - inHalf), Math.max(0f, r - inHalf), rimInnerPaint);
        canvas.restoreToCount(save);

        float half = rimOuterPaint.getStrokeWidth() * 0.5f;
        strokeBounds.set(half, half, w - half, h - half);
        canvas.drawRoundRect(strokeBounds, Math.max(0f, r - half), Math.max(0f, r - half), rimOuterPaint);
    }
}
