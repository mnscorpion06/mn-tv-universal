package com.boxhome.launcher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Discovers installed Android TV & regular Android apps, matches every app card's gradient
 * to the real application's true brand colors (with automatic icon color extraction for future apps),
 * and supports user-pinned favorites.
 */
final class AppCatalog {

    static final String SPECIAL_ALL_APPS = "__box_all_apps__";

    private static final String PREFS = "mntv_apps";
    private static final String KEY_RECENTS = "recent_pkgs";
    private static final String KEY_PINNED = "pinned_pkgs";
    private static final String KEY_APP_ORDER = "app_order_pkgs";

    // Neutral system tile gradient (All apps)
    static final int[] GRAD_ALL_APPS = {0xFF455066, 0xFF2C3445};

    // Rich cinema fallback gradients for Continue Watching & Featured cards
    static final int[][] CONTINUE_GRADIENTS = {
            {0xFF6B4AE6, 0xFF34207A},
            {0xFF1A78D6, 0xFF0E3E7A},
            {0xFFC92424, 0xFF6E1014},
            {0xFF1E8C5B, 0xFF0E4B32},
            {0xFF3A4456, 0xFF1E2430},
            {0xFFD18E0E, 0xFF7D4E04},
    };

    // Official Prototype C true-to-brand full-bleed card gradients (matching user reference image!)
    private static final Map<String, int[]> BRAND_GRADIENTS = new HashMap<>();
    private static final Set<String> HORIZONTAL_BRAND_PKGS = new HashSet<>(Arrays.asList(
            "com.nuvio.tv",
            "com.google.android.youtube.tv",
            "com.google.android.youtube",
            "org.videolan.vlc"
    ));
    private static final Map<String, Integer> CUSTOM_BRAND_ICONS = new HashMap<>();
    static {
        // Exact crisp vector icons for core TV brand cards
        CUSTOM_BRAND_ICONS.put("com.google.android.youtube.tv", R.drawable.ic_brand_youtube);
        CUSTOM_BRAND_ICONS.put("com.google.android.youtube", R.drawable.ic_brand_youtube);
        CUSTOM_BRAND_ICONS.put("org.smarttube.stable", R.drawable.ic_brand_smarttube);
        CUSTOM_BRAND_ICONS.put("org.smarttube.beta", R.drawable.ic_brand_smarttube);
        CUSTOM_BRAND_ICONS.put("com.rockchips.mediacenter", R.drawable.ic_brand_mediacenter);
        CUSTOM_BRAND_ICONS.put("com.rockchips.dlna", R.drawable.ic_brand_dlna);
        CUSTOM_BRAND_ICONS.put("com.android.vending", R.drawable.ic_brand_playstore);

        // SmartTube -> Vivid Crimson; YouTube -> Pure White Card with Red Play + Dark Wordmark!
        BRAND_GRADIENTS.put("org.smarttube.stable", new int[]{0xFFC22224, 0xFFA6181B});
        BRAND_GRADIENTS.put("org.smarttube.beta", new int[]{0xFFC22224, 0xFFA6181B});
        BRAND_GRADIENTS.put("com.google.android.youtube.tv", new int[]{0xFFFFFFFF, 0xFFFFFFFF});
        BRAND_GRADIENTS.put("com.google.android.youtube", new int[]{0xFFFFFFFF, 0xFFFFFFFF});

        // Stremio -> Official Royal Indigo / Purple
        BRAND_GRADIENTS.put("com.stremio.one", new int[]{0xFF6B4AE6, 0xFF43289E});

        // Nuvio TV -> Deep Navy-Indigo matching reference card ([▷ Nuvio])
        BRAND_GRADIENTS.put("com.nuvio.tv", new int[]{0xFF23224A, 0xFF1A193A});

        // Plex -> Official Warm Plex Gold / Amber
        BRAND_GRADIENTS.put("com.plexapp.android", new int[]{0xFFE09D12, 0xFFB37608});

        // VLC -> Vivid Cone Orange ([cone VLC])
        BRAND_GRADIENTS.put("org.videolan.vlc", new int[]{0xFFFF8212, 0xFFE86900});

        // Kodi -> Official Kodi Cyan-Blue
        BRAND_GRADIENTS.put("org.xbmc.kodi", new int[]{0xFF19A5DF, 0xFF0E74AE});

        // Aurora Store -> Official Aurora Cobalt Blue
        BRAND_GRADIENTS.put("com.aurora.store", new int[]{0xFF2C80EB, 0xFF1A58B5});

        // F-Droid -> Vivid Emerald Green
        BRAND_GRADIENTS.put("org.fdroid.fdroid", new int[]{0xFF2EA45D, 0xFF218248});

        // Chrome & Play Store -> Pure seamless solid white Brand Cards!
        BRAND_GRADIENTS.put("com.android.chrome", new int[]{0xFFFFFFFF, 0xFFFFFFFF});
        BRAND_GRADIENTS.put("com.android.vending", new int[]{0xFFFFFFFF, 0xFFFFFFFF});

        // Secondary tvOS Launcher -> Sleek Apple midnight-indigo glass gradient (never pitch-black!)
        BRAND_GRADIENTS.put("com.sid.tvos", new int[]{0xFF2B3B5E, 0xFF1A243C});

        // Downloader -> Bright Orange
        BRAND_GRADIENTS.put("com.esaba.downloader", new int[]{0xFFF26F18, 0xFFD4520B});

        // M3U IPTV -> Clean Deep Emerald-Teal
        BRAND_GRADIENTS.put("com.m3u.smartphone", new int[]{0xFF1E947A, 0xFF116B5A});

        // Media Center / DLNA / WifiDisplay -> Exact reference Ocean Blue / Deep Royal Blue / Teal
        BRAND_GRADIENTS.put("com.rockchips.mediacenter", new int[]{0xFF1E7EC4, 0xFF1667A8});
        BRAND_GRADIENTS.put("com.rockchips.dlna", new int[]{0xFF1A4E96, 0xFF133C78});
        BRAND_GRADIENTS.put("com.rockchip.wfd", new int[]{0xFF0E94A0, 0xFF09707A});

        // Popular future streaming apps (automatically matched if installed later!)
        BRAND_GRADIENTS.put("com.netflix.ninja", new int[]{0xFFD91921, 0xFFA20D14});
        BRAND_GRADIENTS.put("com.netflix.mediaclient", new int[]{0xFFD91921, 0xFFA20D14});
        BRAND_GRADIENTS.put("com.parsifal.starz", new int[]{0xFF00A8B5, 0xFF007280});
        BRAND_GRADIENTS.put("com.starzplay.android", new int[]{0xFF00A8B5, 0xFF007280});
        BRAND_GRADIENTS.put("com.starz.starzplay.android", new int[]{0xFF00A8B5, 0xFF007280});
        BRAND_GRADIENTS.put("com.amazon.amazonvideo.livingroom", new int[]{0xFF009CDE, 0xFF006DA6});
        BRAND_GRADIENTS.put("com.disney.disneyplus", new int[]{0xFF184AD6, 0xFF0D2E96});
        BRAND_GRADIENTS.put("com.wbd.stream", new int[]{0xFF1A3BE8, 0xFF0F24A6});
        BRAND_GRADIENTS.put("org.jellyfin.androidtv", new int[]{0xFF7B4CE0, 0xFF2C6BC8});
        BRAND_GRADIENTS.put("tv.twitch.android.app", new int[]{0xFF8C46F0, 0xFF6326C4});
        BRAND_GRADIENTS.put("com.spotify.tv.android", new int[]{0xFF1DB954, 0xFF128A3C});
        BRAND_GRADIENTS.put("com.dazn", new int[]{0xFF2B313B, 0xFF181C24});
        BRAND_GRADIENTS.put("com.tubitv", new int[]{0xFFFA4B2A, 0xFFC72B14});
        BRAND_GRADIENTS.put("tv.pluto.android", new int[]{0xFFD4AC0D, 0xFFA68106});
    }

    private static final Set<String> KNOWN_STREAMING = new HashSet<>(Arrays.asList(
            "com.nuvio.tv",
            "com.stremio.one",
            "org.smarttube.stable",
            "com.plexapp.android",
            "org.xbmc.kodi",
            "org.videolan.vlc",
            "com.m3u.smartphone",
            "com.google.android.youtube.tv",
            "com.rockchips.mediacenter",
            "com.netflix.ninja",
            "com.netflix.mediaclient",
            "com.parsifal.starz",
            "com.starzplay.android",
            "com.starz.starzplay.android",
            "com.amazon.amazonvideo.livingroom",
            "com.disney.disneyplus",
            "com.wbd.stream",
            "com.apple.atve.androidtv.appletv",
            "org.jellyfin.androidtv",
            "tv.twitch.android.app",
            "com.dazn",
            "com.tubitv",
            "tv.pluto.android",
            "com.fifa.fifaapp.android",
            "com.redbull.rbtv",
            "com.shahid.android",
            "com.novavideoplayer.video"
    ));

    private static final Set<String> EXCLUDED = new HashSet<>(Arrays.asList(
            "com.boxhome.launcher",
            "com.droidlogic.yxtlauncher3",
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tvlauncher",
            "com.amazon.tv.launcher",
            "com.xiaomi.mitv.tvhome",
            "com.tcl.tvlauncher",
            "com.hisense.vidaa.launcher",
            "com.sony.dtv.homelauncher",
            "com.rockchip.launcher",
            "com.softwinner.launcher",
            "com.abupdate.fota_demo_iot",
            "com.softwinner.update",
            "com.google.android.googlequicksearchbox",
            "com.android.tv.settings"
    ));

    private static String cachedAppSignature = null;
    private static List<Entry> cachedAppList = null;

    static void invalidateCache() {
        cachedAppSignature = null;
        cachedAppList = null;
    }

    static boolean isLightCard(int[] grad) {
        if (grad == null || grad.length == 0) return false;
        int c = grad[0];
        double lum = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c));
        return lum > 195.0;
    }

    static final class Entry {
        final String packageName;
        final String label;
        final Intent launchIntent;
        final Drawable icon;
        final Drawable rawIcon;
        final int[] gradient;
        final int specialIconRes;
        final int brandIconRes;
        final boolean horizontalBrand;

        Entry(String packageName, String label, Intent launchIntent,
              Drawable icon, Drawable rawIcon, int[] gradient, int specialIconRes,
              int brandIconRes, boolean horizontalBrand) {
            this.packageName = packageName;
            this.label = label;
            this.launchIntent = launchIntent;
            this.icon = icon;
            this.rawIcon = rawIcon;
            this.gradient = gradient;
            this.specialIconRes = specialIconRes;
            this.brandIconRes = brandIconRes;
            this.horizontalBrand = horizontalBrand;
        }
    }

    /**
     * Extracts a clean, borderless foreground emblem & seamlessly matched full-bleed card gradient
     * for EVERY Android / Android TV app (Prototype C Brand Cards — ZERO inner square boxes!).
     */
    private static final class SeamlessVisual {
        final Drawable emblem;
        final int[] cardGrad;
        SeamlessVisual(Drawable emblem, int[] cardGrad) {
            this.emblem = emblem;
            this.cardGrad = cardGrad;
        }
    }

    private static SeamlessVisual buildSeamlessBrandVisual(Context ctx, String pkg, Drawable raw) {
        int[] knownGrad = (pkg != null) ? BRAND_GRADIENTS.get(pkg) : null;
        if (raw == null) {
            return new SeamlessVisual(null, knownGrad != null ? knownGrad : new int[]{0xFF2A3448, 0xFF1B2332});
        }
        final int size = 192;
        try {
            // 1. Android 8+ AdaptiveIconDrawable: extract pure foreground glyph + match adaptive background color!
            if (Build.VERSION.SDK_INT >= 26 && raw instanceof AdaptiveIconDrawable) {
                AdaptiveIconDrawable aid = (AdaptiveIconDrawable) raw;
                Drawable bg = aid.getBackground();
                Drawable fg = aid.getForeground();
                int[] grad = knownGrad;

                if (bg != null) {
                    int sampledBg = sampleSolidColor(bg);
                    if (Color.alpha(sampledBg) > 220) {
                        int r = Color.red(sampledBg), g = Color.green(sampledBg), b = Color.blue(sampledBg);
                        boolean isPureWhite = (r > 236 && g > 236 && b > 236);
                        if (isPureWhite) {
                            grad = new int[]{0xFFFFFFFF, 0xFFFFFFFF};
                        } else if (grad == null) {
                            grad = new int[]{sampledBg, darkenColor(sampledBg, 0.84f)};
                        }
                    }
                }
                if (grad == null) grad = extractBrandGradient(raw);

                if (fg != null) {
                    Bitmap fgBmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                    Canvas c = new Canvas(fgBmp);
                    int pad = Math.round(size * 0.14f);
                    fg.setBounds(-pad, -pad, size + pad, size + pad);
                    fg.draw(c);
                    Bitmap trimmed = trimTransparentBounds(fgBmp, size);
                    if (trimmed != null) {
                        fgBmp.recycle();
                        return new SeamlessVisual(new BitmapDrawable(ctx.getResources(), trimmed), grad);
                    }
                    fgBmp.recycle();
                }
            }

            // 2. Legacy / Bitmap / Vector drawable: inspect real opaque pixels & border color!
            Bitmap src = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas sc = new Canvas(src);
            raw.setBounds(0, 0, size, size);
            raw.draw(sc);

            int minX = size, minY = size, maxX = -1, maxY = -1;
            int opaquePixels = 0;
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    if (Color.alpha(src.getPixel(x, y)) > 24) {
                        opaquePixels++;
                        if (x < minX) minX = x;
                        if (x > maxX) maxX = x;
                        if (y < minY) minY = y;
                        if (y > maxY) maxY = y;
                    }
                }
            }
            if (maxX <= minX || maxY <= minY) {
                src.recycle();
                return new SeamlessVisual(raw, knownGrad != null ? knownGrad : extractBrandGradient(raw));
            }

            int bw = maxX - minX + 1;
            int bh = maxY - minY + 1;
            float fillRatio = (float) opaquePixels / (float) (bw * bh);

            // Sample 4 inset corners of the opaque box (deep enough to bypass rounded corners on DLNA/Media Center)
            int insetX = Math.max(4, bw / 8);
            int insetY = Math.max(4, bh / 8);
            int[] cPx = {
                    src.getPixel(Math.min(maxX, minX + insetX), Math.min(maxY, minY + insetY)),
                    src.getPixel(Math.max(minX, maxX - insetX), Math.min(maxY, minY + insetY)),
                    src.getPixel(Math.min(maxX, minX + insetX), Math.max(minY, maxY - insetY)),
                    src.getPixel(Math.max(minX, maxX - insetX), Math.max(minY, maxY - insetY))
            };
            boolean cornersOpaque = true;
            for (int px : cPx) if (Color.alpha(px) < 200) cornersOpaque = false;
            boolean uniformSolidBg = cornersOpaque && fillRatio > 0.68f
                    && colorsClose(cPx[0], cPx[1]) && colorsClose(cPx[2], cPx[3]);

            int[] grad = knownGrad;
            if (uniformSolidBg) {
                int bgCol = averageColors(cPx);
                int r = Color.red(bgCol), g = Color.green(bgCol), b = Color.blue(bgCol);
                if (r > 234 && g > 234 && b > 234) {
                    grad = new int[]{0xFFFFFFFF, 0xFFFFFFFF};
                } else if (grad == null) {
                    grad = new int[]{bgCol, darkenColor(bgCol, 0.88f)};
                }
                // Strip the icon's solid/gradient outer box so only the crisp white/colored foreground emblem remains!
                Bitmap stripped = stripUniformBackground(src, minX, minY, maxX, maxY, cPx[0], cPx[2], size);
                src.recycle();
                if (stripped != null) {
                    return new SeamlessVisual(new BitmapDrawable(ctx.getResources(), stripped), grad);
                }
            }

            // Transparent shaped glyph (YouTube, SmartTube, Chrome, DLNA, WifiDisplay, etc.):
            // NEVER draw an ugly dark square box behind it — keep its clean alpha transparency directly on the brand card!
            if (grad == null) grad = extractBrandGradient(raw);
            Bitmap trimmed = trimTransparentBounds(src, size);
            src.recycle();
            if (trimmed != null) {
                return new SeamlessVisual(new BitmapDrawable(ctx.getResources(), trimmed), grad);
            }
            return new SeamlessVisual(raw, grad);
        } catch (Throwable ignored) {
            return new SeamlessVisual(raw, knownGrad != null ? knownGrad : extractBrandGradient(raw));
        }
    }

    private static Bitmap trimTransparentBounds(Bitmap src, int outSize) {
        int w = src.getWidth(), h = src.getHeight();
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                if (Color.alpha(src.getPixel(x, y)) > 20) {
                    if (x < minX) minX = x;
                    if (x > maxX) maxX = x;
                    if (y < minY) minY = y;
                    if (y > maxY) maxY = y;
                }
            }
        }
        if (maxX <= minX || maxY <= minY) return null;
        int bw = maxX - minX + 1;
        int bh = maxY - minY + 1;
        Bitmap out = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        float target = outSize * 0.88f;
        float sc = Math.min(target / bw, target / bh);
        float dw = bw * sc, dh = bh * sc;
        float left = (outSize - dw) * 0.5f, top = (outSize - dh) * 0.5f;
        c.drawBitmap(src, new Rect(minX, minY, maxX + 1, maxY + 1),
                new RectF(left, top, left + dw, top + dh), p);
        return out;
    }

    private static Bitmap stripUniformBackground(Bitmap src, int minX, int minY, int maxX, int maxY,
                                                 int topBgCol, int botBgCol, int outSize) {
        int bw = maxX - minX + 1;
        int bh = maxY - minY + 1;
        Bitmap work = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        int fgCount = 0;
        for (int y = 0; y < bh; y++) {
            float fy = (bh > 1) ? ((float) y / (bh - 1)) : 0f;
            int bgR = Math.round(Color.red(topBgCol) * (1f - fy) + Color.red(botBgCol) * fy);
            int bgG = Math.round(Color.green(topBgCol) * (1f - fy) + Color.green(botBgCol) * fy);
            int bgB = Math.round(Color.blue(topBgCol) * (1f - fy) + Color.blue(botBgCol) * fy);
            for (int x = 0; x < bw; x++) {
                int px = src.getPixel(minX + x, minY + y);
                int a = Color.alpha(px);
                if (a < 20) continue;
                int dist = Math.abs(Color.red(px) - bgR)
                        + Math.abs(Color.green(px) - bgG)
                        + Math.abs(Color.blue(px) - bgB);
                if (dist <= 48) {
                    work.setPixel(x, y, 0);
                } else if (dist < 88) {
                    int na = Math.round(a * ((dist - 48f) / 40f));
                    work.setPixel(x, y, Color.argb(na, Color.red(px), Color.green(px), Color.blue(px)));
                    fgCount++;
                } else {
                    work.setPixel(x, y, px);
                    fgCount++;
                }
            }
        }
        if (fgCount < (bw * bh) * 0.03f) {
            work.recycle();
            return null;
        }
        Bitmap trimmed = trimTransparentBounds(work, outSize);
        work.recycle();
        return trimmed;
    }

    private static int sampleSolidColor(Drawable d) {
        Bitmap b = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        d.setBounds(0, 0, 24, 24);
        d.draw(c);
        int[] pts = {b.getPixel(3, 3), b.getPixel(20, 3), b.getPixel(3, 20), b.getPixel(20, 20), b.getPixel(12, 12)};
        b.recycle();
        return averageColors(pts);
    }

    private static boolean colorsClose(int c1, int c2) {
        return Math.abs(Color.red(c1) - Color.red(c2)) < 36
                && Math.abs(Color.green(c1) - Color.green(c2)) < 36
                && Math.abs(Color.blue(c1) - Color.blue(c2)) < 36;
    }

    private static int averageColors(int[] cols) {
        int r = 0, g = 0, b = 0, a = 0;
        for (int c : cols) {
            a += Color.alpha(c); r += Color.red(c); g += Color.green(c); b += Color.blue(c);
        }
        int n = Math.max(1, cols.length);
        return Color.argb(a / n, r / n, g / n, b / n);
    }

    private static int darkenColor(int col, float factor) {
        return Color.argb(255,
                Math.max(0, Math.min(255, Math.round(Color.red(col) * factor))),
                Math.max(0, Math.min(255, Math.round(Color.green(col) * factor))),
                Math.max(0, Math.min(255, Math.round(Color.blue(col) * factor))));
    }

    static int[] brandGradientFor(String pkg, Drawable icon) {
        if (pkg != null) {
            int[] known = BRAND_GRADIENTS.get(pkg);
            if (known != null) return known;
        }
        return extractBrandGradient(icon);
    }

    /**
     * Automatically samples the real dominant brand hue from any app's icon so future apps
     * always match their real identity instead of getting random mismatched colors.
     */
    private static int[] extractBrandGradient(Drawable icon) {
        if (icon == null) return new int[]{0xFF3E4B66, 0xFF232B3E};
        try {
            int size = 24;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            icon.setBounds(0, 0, size, size);
            icon.draw(c);

            float bestScore = -1f;
            int bestColor = 0xFF3E5278;
            float[] hsv = new float[3];
            for (int y = 2; y < size - 2; y += 2) {
                for (int x = 2; x < size - 2; x += 2) {
                    int px = bmp.getPixel(x, y);
                    if (Color.alpha(px) < 180) continue;
                    Color.colorToHSV(px, hsv);
                    float sat = hsv[1];
                    float val = hsv[2];
                    // Prefer vivid, mid-bright brand colors (skip pure white/black/grey backgrounds)
                    if (sat < 0.22f || val < 0.20f) continue;
                    float score = sat * 1.4f + (1f - Math.abs(val - 0.68f));
                    if (score > bestScore) {
                        bestScore = score;
                        bestColor = px;
                    }
                }
            }
            bmp.recycle();

            Color.colorToHSV(bestColor, hsv);
            float[] topHsv = {hsv[0], Math.min(0.82f, Math.max(0.45f, hsv[1])), Math.min(0.84f, Math.max(0.55f, hsv[2]))};
            float[] botHsv = {hsv[0], Math.min(0.88f, topHsv[1] * 1.05f), Math.max(0.28f, topHsv[2] * 0.52f)};
            return new int[]{Color.HSVToColor(topHsv), Color.HSVToColor(botHsv)};
        } catch (Throwable ignored) {
            return new int[]{0xFF3E4B66, 0xFF232B3E};
        }
    }

    static String resolveAppName(Context ctx, String pkg) {
        try {
            PackageManager pm = ctx.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence label = pm.getApplicationLabel(ai);
            if (label != null && label.length() > 0) return label.toString().trim();
        } catch (Exception ignored) {
        }
        return pkg;
    }

    static boolean isStreamingOrMediaApp(String pkg) {
        if (pkg == null) return false;
        if (KNOWN_STREAMING.contains(pkg)) return true;
        String lower = pkg.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("video") || lower.contains("tv") || lower.contains("stream")
                || lower.contains("iptv") || lower.contains("player") || lower.contains("movie")
                || lower.contains("cinema") || lower.contains("tube") || lower.contains("netflix")
                || lower.contains("hulu") || lower.contains("prime") || lower.contains("disney");
    }

    static List<Entry> loadAllApps(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        Map<String, ResolveInfo> byPkg = new LinkedHashMap<>();

        Intent leanback = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(leanback, 0)) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (!EXCLUDED.contains(pkg)) byPkg.put(pkg, ri);
        }

        Intent regular = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo ri : pm.queryIntentActivities(regular, 0)) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (!EXCLUDED.contains(pkg) && !byPkg.containsKey(pkg)) byPkg.put(pkg, ri);
        }

        // Instant signature check avoids re-decoding all app bitmaps on every onResume()!
        List<String> sigKeys = new ArrayList<>(byPkg.keySet());
        Collections.sort(sigKeys);
        String sig = sigKeys.toString();
        if (sig.equals(cachedAppSignature) && cachedAppList != null) {
            return new ArrayList<>(cachedAppList);
        }

        List<Entry> list = new ArrayList<>();
        for (Map.Entry<String, ResolveInfo> e : byPkg.entrySet()) {
            String pkg = e.getKey();
            ResolveInfo ri = e.getValue();
            CharSequence rawLabel = ri.loadLabel(pm);
            String label = rawLabel != null ? rawLabel.toString().trim() : pkg;

            Intent launch = new Intent(Intent.ACTION_MAIN);
            launch.addCategory(Intent.CATEGORY_LAUNCHER);
            launch.setComponent(new ComponentName(pkg, ri.activityInfo.name));
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);

            Drawable rawIcon = null;
            try {
                rawIcon = ri.activityInfo.loadIcon(pm);
            } catch (RuntimeException ignored) {
            }
            Integer customVec = CUSTOM_BRAND_ICONS.get(pkg);
            int brandIconRes = (customVec != null) ? customVec : 0;
            boolean horiz = HORIZONTAL_BRAND_PKGS.contains(pkg);

            int[] knownGrad = BRAND_GRADIENTS.get(pkg);
            Drawable normEmblem;
            int[] grad;
            if (brandIconRes != 0 && knownGrad != null) {
                normEmblem = rawIcon;
                grad = knownGrad;
            } else {
                SeamlessVisual vis = buildSeamlessBrandVisual(ctx, pkg, rawIcon);
                normEmblem = vis.emblem != null ? vis.emblem : rawIcon;
                grad = vis.cardGrad;
            }
            list.add(new Entry(pkg, label, launch, normEmblem, rawIcon, grad, 0, brandIconRes, horiz));
        }

        Collections.sort(list, Comparator.comparing(a -> a.label.toLowerCase(java.util.Locale.ROOT)));
        cachedAppSignature = sig;
        cachedAppList = new ArrayList<>(list);
        return list;
    }

    static List<Entry> getOrderedApps(Context ctx, List<Entry> allApps) {
        Map<String, Entry> map = new HashMap<>();
        for (Entry e : allApps) map.put(e.packageName, e);

        String rawOrder = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_APP_ORDER, null);
        List<Entry> ordered = new ArrayList<>();
        if (rawOrder != null && !rawOrder.isEmpty()) {
            for (String p : rawOrder.split(",")) {
                String pkg = p.trim();
                Entry e = map.get(pkg);
                if (e != null && !containsPkg(ordered, pkg)) ordered.add(e);
            }
        } else {
            // Universal default: surface whatever streaming/media apps already exist on the user's TV first
            for (Entry e : allApps) {
                if (isStreamingOrMediaApp(e.packageName) && !containsPkg(ordered, e.packageName)) {
                    ordered.add(e);
                }
            }
        }
        for (Entry e : allApps) {
            if (!containsPkg(ordered, e.packageName)) ordered.add(e);
        }
        return ordered;
    }

    static List<Entry> buildYourAppsRow(Context ctx, List<Entry> allApps) {
        return new ArrayList<>(getOrderedApps(ctx, allApps));
    }

    static List<String> getOrderSnapshot(Context ctx, List<Entry> allApps) {
        List<Entry> ordered = getOrderedApps(ctx, allApps);
        List<String> pkgs = new ArrayList<>(ordered.size());
        for (Entry e : ordered) pkgs.add(e.packageName);
        return pkgs;
    }

    static void saveOrderSnapshot(Context ctx, List<String> pkgs) {
        saveList(ctx, KEY_APP_ORDER, pkgs);
    }

    static int moveAppInOrder(Context ctx, List<Entry> allApps, String pkg, int delta) {
        if (pkg == null || pkg.startsWith("__box_")) return -1;
        List<String> order = getOrderSnapshot(ctx, allApps);
        int idx = order.indexOf(pkg);
        if (idx < 0) return -1;
        int target = idx + delta;
        if (target < 0 || target >= order.size()) return -1;
        Collections.swap(order, idx, target);
        saveList(ctx, KEY_APP_ORDER, order);
        return target;
    }

    static void moveAppToFirst(Context ctx, List<Entry> allApps, String pkg) {
        if (pkg == null || pkg.startsWith("__box_")) return;
        List<String> order = getOrderSnapshot(ctx, allApps);
        if (order.remove(pkg)) {
            order.add(0, pkg);
            saveList(ctx, KEY_APP_ORDER, order);
        }
    }

    static void sortAlphabetical(Context ctx, List<Entry> allApps) {
        List<Entry> sorted = new ArrayList<>(allApps);
        Collections.sort(sorted, Comparator.comparing(a -> a.label.toLowerCase(java.util.Locale.ROOT)));
        List<String> pkgs = new ArrayList<>(sorted.size());
        for (Entry e : sorted) pkgs.add(e.packageName);
        saveList(ctx, KEY_APP_ORDER, pkgs);
    }

    static void sortByRecentlyUsed(Context ctx, List<Entry> allApps) {
        Map<String, Entry> map = new HashMap<>();
        for (Entry e : allApps) map.put(e.packageName, e);
        List<String> pkgs = new ArrayList<>();
        for (String pkg : getRecentPackages(ctx)) {
            if (map.containsKey(pkg) && !pkgs.contains(pkg)) pkgs.add(pkg);
        }
        for (Entry e : allApps) {
            if (!pkgs.contains(e.packageName)) pkgs.add(e.packageName);
        }
        saveList(ctx, KEY_APP_ORDER, pkgs);
    }

    static void resetPins(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY_PINNED).remove(KEY_APP_ORDER).apply();
    }

    static void recordLaunch(Context ctx, String pkg) {
        if (pkg == null || pkg.startsWith("__box_")) return;
        List<String> recents = new ArrayList<>(getRecentPackages(ctx));
        recents.remove(pkg);
        recents.add(0, pkg);
        while (recents.size() > 12) recents.remove(recents.size() - 1);
        saveList(ctx, KEY_RECENTS, recents);
    }

    static List<String> getRecentPackages(Context ctx) {
        String raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_RECENTS, "");
        if (raw == null || raw.isEmpty()) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (String p : raw.split(",")) {
            String t = p.trim();
            if (!t.isEmpty()) out.add(t);
        }
        return out;
    }

    private static void saveList(Context ctx, String key, List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i));
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(key, sb.toString()).apply();
    }

    private static boolean containsPkg(List<Entry> list, String pkg) {
        for (Entry e : list) if (e.packageName.equals(pkg)) return true;
        return false;
    }
}
