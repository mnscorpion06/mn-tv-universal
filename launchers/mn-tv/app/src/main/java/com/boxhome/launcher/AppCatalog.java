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

    // Official true-to-brand gradient pairs for known TV & streaming applications
    private static final Map<String, int[]> BRAND_GRADIENTS = new HashMap<>();
    static {
        // SmartTube & YouTube -> Official Red
        BRAND_GRADIENTS.put("org.smarttube.stable", new int[]{0xFFD12424, 0xFF7A1014});
        BRAND_GRADIENTS.put("org.smarttube.beta", new int[]{0xFFD12424, 0xFF7A1014});
        BRAND_GRADIENTS.put("com.google.android.youtube.tv", new int[]{0xFFDF1F1F, 0xFF820C0C});

        // Stremio -> Official Royal Indigo / Purple
        BRAND_GRADIENTS.put("com.stremio.one", new int[]{0xFF7251ED, 0xFF382285});

        // Nuvio TV -> Official Electric Violet / Cyan-Indigo
        BRAND_GRADIENTS.put("com.nuvio.tv", new int[]{0xFF4B6EF5, 0xFF1F2768});

        // Plex -> Official Warm Plex Gold / Amber
        BRAND_GRADIENTS.put("com.plexapp.android", new int[]{0xFFE09D12, 0xFF8C5A05});

        // VLC -> Official Cone Orange
        BRAND_GRADIENTS.put("org.videolan.vlc", new int[]{0xFFEA6E0F, 0xFF943A04});

        // Kodi -> Official Kodi Cyan-Blue
        BRAND_GRADIENTS.put("org.xbmc.kodi", new int[]{0xFF19A5DF, 0xFF0C5885});

        // Aurora Store -> Official Aurora Cobalt Blue
        BRAND_GRADIENTS.put("com.aurora.store", new int[]{0xFF2C80EB, 0xFF17459C});

        // F-Droid -> Official F-Droid Emerald Green
        BRAND_GRADIENTS.put("org.fdroid.fdroid", new int[]{0xFF28965A, 0xFF135232});

        // Chrome -> Official Chrome Blue
        BRAND_GRADIENTS.put("com.android.chrome", new int[]{0xFF2D76E8, 0xFF184599});

        // Play Store -> Official Play Blue-Teal
        BRAND_GRADIENTS.put("com.android.vending", new int[]{0xFF1C8CD8, 0xFF0E4D85});

        // Downloader -> Official Downloader Orange
        BRAND_GRADIENTS.put("com.esaba.downloader", new int[]{0xFFE65E12, 0xFF8F3105});

        // M3U IPTV -> Clean Deep Emerald-Teal
        BRAND_GRADIENTS.put("com.m3u.smartphone", new int[]{0xFF1E947A, 0xFF0F4E45});

        // Media Center / DLNA / WifiDisplay -> Official Sky / Ocean / Teal
        BRAND_GRADIENTS.put("com.rockchips.mediacenter", new int[]{0xFF1E8CE0, 0xFF0F4C85});
        BRAND_GRADIENTS.put("com.rockchips.dlna", new int[]{0xFF2B6CC4, 0xFF163A73});
        BRAND_GRADIENTS.put("com.rockchip.wfd", new int[]{0xFF0E8F84, 0xFF084C48});

        // CleanFrame -> Red Fuji Terracotta to Cerulean
        BRAND_GRADIENTS.put("com.cleanframe.tv", new int[]{0xFFC9593B, 0xFF1A4E6E});

        // Popular future streaming apps (automatically matched if installed later!)
        BRAND_GRADIENTS.put("com.netflix.ninja", new int[]{0xFFD91921, 0xFF75080D});
        BRAND_GRADIENTS.put("com.netflix.mediaclient", new int[]{0xFFD91921, 0xFF75080D});
        BRAND_GRADIENTS.put("com.parsifal.starz", new int[]{0xFF00A8B5, 0xFF004E5C});
        BRAND_GRADIENTS.put("com.starzplay.android", new int[]{0xFF00A8B5, 0xFF004E5C});
        BRAND_GRADIENTS.put("com.starz.starzplay.android", new int[]{0xFF00A8B5, 0xFF004E5C});
        BRAND_GRADIENTS.put("com.amazon.amazonvideo.livingroom", new int[]{0xFF009CDE, 0xFF004F7D});
        BRAND_GRADIENTS.put("com.disney.disneyplus", new int[]{0xFF184AD6, 0xFF0A206E});
        BRAND_GRADIENTS.put("com.wbd.stream", new int[]{0xFF1A3BE8, 0xFF0C1A75});
        BRAND_GRADIENTS.put("org.jellyfin.androidtv", new int[]{0xFF7B4CE0, 0xFF1E6BB8});
        BRAND_GRADIENTS.put("tv.twitch.android.app", new int[]{0xFF8C46F0, 0xFF4C1D95});
        BRAND_GRADIENTS.put("com.spotify.tv.android", new int[]{0xFF1DB954, 0xFF0E5E2B});
        BRAND_GRADIENTS.put("com.dazn", new int[]{0xFF2B313B, 0xFF14181F});
        BRAND_GRADIENTS.put("com.tubitv", new int[]{0xFFFA4B2A, 0xFF9C1E10});
        BRAND_GRADIENTS.put("tv.pluto.android", new int[]{0xFFD4AC0D, 0xFF7A5F04});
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

    static final class Entry {
        final String packageName;
        final String label;
        final Intent launchIntent;
        final Drawable icon;
        final Drawable rawIcon;
        final int[] gradient;
        final int specialIconRes;

        Entry(String packageName, String label, Intent launchIntent,
              Drawable icon, Drawable rawIcon, int[] gradient, int specialIconRes) {
            this.packageName = packageName;
            this.label = label;
            this.launchIntent = launchIntent;
            this.icon = icon;
            this.rawIcon = rawIcon;
            this.gradient = gradient;
            this.specialIconRes = specialIconRes;
        }
    }

    /**
     * Universally normalizes ANY Android/Android TV app icon into a crisp 192x192 edge-to-edge
     * square bitmap with zero double-box padding and consistent visual weight across all apps:
     * - AdaptiveIconDrawable: renders background + foreground cleanly zoomed to the adaptive safe zone.
     * - Opaque square/squircle legacy icons: trims transparent margins and scales edge-to-edge.
     * - Shaped/circular/wide transparent glyphs (YouTube, SmartTube, Chrome, DLNA): trims margins and
     *   centers proportionally at 76% fill on a sleek unified obsidian-brand tile backdrop.
     */
    private static Drawable normalizeSquareIcon(Context ctx, Drawable raw, int[] brandGrad) {
        if (raw == null) return null;
        final int size = 192;
        try {
            // 1. Android 8+ AdaptiveIconDrawable (Nuvio, VLC, F-Droid, Downloader, Play Store, etc.)
            if (Build.VERSION.SDK_INT >= 26 && raw instanceof AdaptiveIconDrawable) {
                AdaptiveIconDrawable aid = (AdaptiveIconDrawable) raw;
                Drawable bg = aid.getBackground();
                Drawable fg = aid.getForeground();
                if (bg != null || fg != null) {
                    Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                    Canvas c = new Canvas(out);
                    // Standard Android AdaptiveIcon uses 108dp canvas with 72dp visible center (~1.33x).
                    // Drawing at 1.28x fills 100% of the square cleanly without clipping foreground emblems!
                    int pad = Math.round(size * 0.14f);
                    if (bg != null) {
                        bg.setBounds(-pad, -pad, size + pad, size + pad);
                        bg.draw(c);
                    } else {
                        drawUnifiedDarkTileBg(c, size, brandGrad);
                    }
                    if (fg != null) {
                        fg.setBounds(-pad, -pad, size + pad, size + pad);
                        fg.draw(c);
                    }
                    return new BitmapDrawable(ctx.getResources(), out);
                }
            }

            // 2. Render legacy/bitmap/vector drawable to inspect its real opaque content bounds
            Bitmap src = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas sc = new Canvas(src);
            raw.setBounds(0, 0, size, size);
            raw.draw(sc);

            int minX = size, minY = size, maxX = -1, maxY = -1;
            int opaquePixels = 0;
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    int a = Color.alpha(src.getPixel(x, y));
                    if (a > 24) {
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
                return raw;
            }

            int bw = maxX - minX + 1;
            int bh = maxY - minY + 1;
            float aspect = (float) bw / (float) bh;
            float fillRatio = (float) opaquePixels / (float) (bw * bh);

            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

            // Filled square/squircle icon (e.g. Media Center, legacy VLC, CleanFrame, Downloader):
            // Crop transparent margins and fill 100% edge-to-edge cleanly!
            if (fillRatio >= 0.78f && aspect >= 0.84f && aspect <= 1.19f) {
                int trim = Math.max(1, Math.round(Math.min(bw, bh) * 0.02f));
                Rect srcRect = new Rect(
                        Math.min(maxX, minX + trim),
                        Math.min(maxY, minY + trim),
                        Math.max(minX + 1, maxX + 1 - trim),
                        Math.max(minY + 1, maxY + 1 - trim));
                c.drawBitmap(src, srcRect, new Rect(0, 0, size, size), p);
            } else {
                // Shaped emblem / wide logo / circular badge (SmartTube, YouTube, Chrome, DLNA, WifiDisplay):
                // Place proportionally at 76% fill inside a crisp unified dark-obsidian square tile!
                drawUnifiedDarkTileBg(c, size, brandGrad);
                float maxTarget = size * 0.76f;
                float scale = Math.min(maxTarget / bw, maxTarget / bh);
                float dw = bw * scale;
                float dh = bh * scale;
                float left = (size - dw) * 0.5f;
                float top = (size - dh) * 0.5f;
                Rect srcRect = new Rect(minX, minY, maxX + 1, maxY + 1);
                RectF dstRect = new RectF(left, top, left + dw, top + dh);
                c.drawBitmap(src, srcRect, dstRect, p);
            }
            src.recycle();
            return new BitmapDrawable(ctx.getResources(), out);
        } catch (Throwable ignored) {
            return raw;
        }
    }

    private static void drawUnifiedDarkTileBg(Canvas c, int size, int[] brandGrad) {
        int accent = (brandGrad != null && brandGrad.length > 1) ? brandGrad[1] : 0xFF1F2B46;
        int top = blendArgb(0xFF161D2F, accent, 0.28f);
        int bot = blendArgb(0xFF0D121F, accent, 0.18f);
        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setShader(new LinearGradient(0, 0, 0, size, top, bot, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, size, size, bgPaint);
    }

    private static int blendArgb(int base, int tint, float ratio) {
        int r = Math.round(Color.red(base) * (1f - ratio) + Color.red(tint) * ratio);
        int g = Math.round(Color.green(base) * (1f - ratio) + Color.green(tint) * ratio);
        int b = Math.round(Color.blue(base) * (1f - ratio) + Color.blue(tint) * ratio);
        return Color.argb(255, r, g, b);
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
        if ("com.cleanframe.tv".equals(pkg)) return "CleanFrame";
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
        if (pkg == null || "com.cleanframe.tv".equals(pkg)) return false;
        if (KNOWN_STREAMING.contains(pkg)) return true;
        String lower = pkg.toLowerCase();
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

        List<Entry> list = new ArrayList<>();
        for (Map.Entry<String, ResolveInfo> e : byPkg.entrySet()) {
            String pkg = e.getKey();
            ResolveInfo ri = e.getValue();
            CharSequence rawLabel = ri.loadLabel(pm);
            String label = rawLabel != null ? rawLabel.toString().trim() : pkg;
            if (pkg.equals("com.cleanframe.tv")) label = "CleanFrame";

            Intent launch = new Intent(Intent.ACTION_MAIN);
            launch.addCategory(Intent.CATEGORY_LAUNCHER);
            launch.setComponent(new ComponentName(pkg, ri.activityInfo.name));
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);

            Drawable rawIcon = null;
            try {
                rawIcon = ri.activityInfo.loadIcon(pm);
            } catch (RuntimeException ignored) {
            }
            int[] grad = brandGradientFor(pkg, rawIcon);
            Drawable normIcon = normalizeSquareIcon(ctx, rawIcon, grad);
            list.add(new Entry(pkg, label, launch, normIcon != null ? normIcon : rawIcon, rawIcon, grad, 0));
        }

        Collections.sort(list, Comparator.comparing(a -> a.label.toLowerCase()));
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
        Collections.sort(sorted, Comparator.comparing(a -> a.label.toLowerCase()));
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
