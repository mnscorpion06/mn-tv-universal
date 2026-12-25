package com.cleanframe.tv;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.LruCache;
import android.view.KeyEvent;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * CleanFrame for Android TV — Standalone Backup Home Launcher
 * Hosts the official CleanFrame UI & 30-artwork gallery inside a hardware-accelerated fullscreen
 * Android TV WebView bridged directly to real Android TV PackageManager, apps, icons, and Settings.
 */
public class MainActivity extends Activity {

    private static final String HOST = "cleanframe.local";
    private static final String BASE_URL = "https://" + HOST + "/";

    private static final Set<String> EXCLUDED = new HashSet<>(Arrays.asList(
            "com.cleanframe.tv",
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

    private static boolean isMediaApp(String pkg) {
        if (pkg == null) return false;
        if (BRAND_MAP.containsKey(pkg)) return true;
        String l = pkg.toLowerCase(Locale.US);
        return l.contains("video") || l.contains("tv") || l.contains("stream")
                || l.contains("player") || l.contains("plex") || l.contains("kodi")
                || l.contains("jellyfin") || l.contains("iptv") || l.contains("tube")
                || l.contains("movie") || l.contains("cinema");
    }

    // Use crisp normalized rounded-square Android app icons across ALL installed apps so
    // YouTube, SmartTube, Nuvio, VLC, Chrome, etc. share 100% uniform shape, size, and style.
    private static final Map<String, String> BRAND_MAP = new HashMap<>();

    private static int mediaPriorityRank(String pkg) {
        if ("com.netflix.ninja".equals(pkg) || "com.netflix.mediaclient".equals(pkg)) return 1;
        if ("com.nuvio.tv".equals(pkg)) return 2;
        if ("com.stremio.one".equals(pkg)) return 3;
        if ("org.smarttube.stable".equals(pkg) || "org.smarttube.beta".equals(pkg)) return 4;
        if ("com.google.android.youtube.tv".equals(pkg)) return 5;
        if ("com.amazon.amazonvideo.livingroom".equals(pkg)) return 6;
        if ("com.disney.disneyplus".equals(pkg)) return 7;
        if ("com.wbd.stream".equals(pkg)) return 8;
        if ("com.plexapp.android".equals(pkg)) return 9;
        if ("org.jellyfin.androidtv".equals(pkg)) return 10;
        if ("org.xbmc.kodi".equals(pkg)) return 11;
        if ("org.videolan.vlc".equals(pkg)) return 12;
        if ("com.spotify.tv.android".equals(pkg)) return 13;
        if ("com.rockchips.mediacenter".equals(pkg)) return 14;
        if ("com.boxhome.launcher".equals(pkg)) return 90;
        return isMediaApp(pkg) ? 20 : 50;
    }

    private WebView webView;
    private boolean pageReady = false;
    private BroadcastReceiver pkgReceiver;
    private final LruCache<String, byte[]> iconPngCache = new LruCache<>(48);

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        applyFullscreen();

        webView = new WebView(this);
        webView.setBackgroundColor(Color.BLACK);
        webView.setFocusable(true);
        webView.setFocusableInTouchMode(true);
        webView.setHorizontalScrollBarEnabled(false);
        webView.setVerticalScrollBarEnabled(false);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setUseWideViewPort(false);
        s.setLoadWithOverviewMode(false);
        s.setTextZoom(100);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);

        webView.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if (uri == null || !HOST.equals(uri.getHost())) {
                    return super.shouldInterceptRequest(view, request);
                }
                String path = uri.getPath();
                if (path == null || path.isEmpty() || "/".equals(path)) {
                    path = "/index.html";
                }
                if (path.startsWith("/appicons/") && path.endsWith(".png")) {
                    String pkg = path.substring("/appicons/".length(), path.length() - 4);
                    byte[] png = renderAppIconPng(pkg);
                    if (png != null) {
                        return makeResponse("image/png", new ByteArrayInputStream(png));
                    }
                    return new WebResourceResponse("image/png", null, 404, "Not Found", null,
                            new ByteArrayInputStream(new byte[0]));
                }

                String assetPath = "cleanframe" + path;
                try {
                    InputStream is = getAssets().open(assetPath);
                    return makeResponse(mimeFor(path), is);
                } catch (Exception e) {
                    // Graceful empty response for optional private-fonts.css
                    if (path.endsWith(".css")) {
                        return makeResponse("text/css", new ByteArrayInputStream(new byte[0]));
                    }
                    return new WebResourceResponse("text/plain", "utf-8", 404, "Not Found", null,
                            new ByteArrayInputStream(new byte[0]));
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                pageReady = true;
                view.requestFocus();
                view.postDelayed(() -> {
                    if (webView != null) {
                        webView.evaluateJavascript("window.dispatchEvent(new Event('resize'));", null);
                    }
                }, 120);
            }
        });

        setContentView(webView);
        webView.loadUrl(BASE_URL + "index.html");
        registerPackageReceiver();
    }

    private WebResourceResponse makeResponse(String mime, InputStream is) {
        Map<String, String> headers = new HashMap<>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "max-age=3600");
        String enc = (mime.startsWith("text/") || mime.contains("javascript")
                || mime.contains("json") || mime.contains("svg")) ? "utf-8" : null;
        return new WebResourceResponse(mime, enc, 200, "OK", headers, is);
    }

    private String mimeFor(String path) {
        String lower = path.toLowerCase(Locale.US);
        if (lower.endsWith(".html")) return "text/html";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".js")) return "application/javascript";
        if (lower.endsWith(".json")) return "application/json";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".woff2")) return "font/woff2";
        if (lower.endsWith(".woff")) return "font/woff";
        if (lower.endsWith(".ttf")) return "font/ttf";
        return "application/octet-stream";
    }

    /**
     * Universal edge-to-edge rounded-square icon normalizer for CleanFrame's dock & All Apps grid:
     * crops AdaptiveIconDrawable safe-zone borders, backs transparent glyphs on a clean dark-glass tile,
     * and clips every icon to an identical 22% rounded square for total visual consistency.
     */
    private byte[] renderAppIconPng(String pkg) {
        if (pkg == null || pkg.isEmpty()) return null;
        byte[] cached = iconPngCache.get(pkg);
        if (cached != null) return cached;
        try {
            PackageManager pm = getPackageManager();
            Drawable icon = pm.getApplicationIcon(pkg);
            int size = 160;
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);

            float radius = size * 0.22f;
            Path clip = new Path();
            clip.addRoundRect(new RectF(0f, 0f, size, size), radius, radius, Path.Direction.CW);
            c.save();
            c.clipPath(clip);

            if (Build.VERSION.SDK_INT >= 26 && icon instanceof AdaptiveIconDrawable) {
                AdaptiveIconDrawable aid = (AdaptiveIconDrawable) icon;
                int inset = -Math.round(size * 0.24f);
                Drawable bg = aid.getBackground();
                if (bg != null) {
                    bg.setBounds(inset, inset, size - inset, size - inset);
                    bg.draw(c);
                } else {
                    c.drawColor(0xFF1A2233);
                }
                Drawable fg = aid.getForeground();
                if (fg != null) {
                    fg.setBounds(inset, inset, size - inset, size - inset);
                    fg.draw(c);
                }
            } else {
                Bitmap raw = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas rc = new Canvas(raw);
                icon.setBounds(0, 0, size, size);
                icon.draw(rc);

                // Find tight visible bounds of non-transparent pixels
                int minX = size, minY = size, maxX = -1, maxY = -1;
                int[] px = new int[size * size];
                raw.getPixels(px, 0, size, 0, 0, size, size);
                int opaqueCount = 0;
                for (int y = 0; y < size; y++) {
                    int row = y * size;
                    for (int x = 0; x < size; x++) {
                        int a = (px[row + x] >>> 24) & 0xFF;
                        if (a > 24) {
                            opaqueCount++;
                            if (x < minX) minX = x;
                            if (x > maxX) maxX = x;
                            if (y < minY) minY = y;
                            if (y > maxY) maxY = y;
                        }
                    }
                }
                if (maxX >= minX && maxY >= minY) {
                    int cw = maxX - minX + 1;
                    int ch = maxY - minY + 1;
                    float fillRatio = opaqueCount / (float) Math.max(1, cw * ch);
                    if (fillRatio > 0.72f) {
                        // Solid square icon (Nuvio, VLC, Downloader, etc.) -> fill edge-to-edge!
                        c.drawBitmap(raw,
                                new android.graphics.Rect(minX, minY, maxX + 1, maxY + 1),
                                new RectF(0f, 0f, size, size),
                                new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
                    } else {
                        // Transparent glyph (Chrome, Play Store, WifiDisplay) -> crisp centered dark-glass plate!
                        c.drawColor(0xFF182132);
                        int pad = Math.round(size * 0.14f);
                        float scale = Math.min((size - 2f * pad) / cw, (size - 2f * pad) / ch);
                        float dw = cw * scale;
                        float dh = ch * scale;
                        float left = (size - dw) * 0.5f;
                        float top = (size - dh) * 0.5f;
                        c.drawBitmap(raw,
                                new android.graphics.Rect(minX, minY, maxX + 1, maxY + 1),
                                new RectF(left, top, left + dw, top + dh),
                                new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG));
                    }
                }
                raw.recycle();
            }
            c.restore();

            // Subtle crisp hairline rim for gallery polish
            Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(2f);
            rim.setColor(0x28FFFFFF);
            c.drawRoundRect(new RectF(1f, 1f, size - 1f, size - 1f), radius, radius, rim);

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            out.compress(Bitmap.CompressFormat.PNG, 95, baos);
            out.recycle();
            byte[] bytes = baos.toByteArray();
            iconPngCache.put(pkg, bytes);
            return bytes;
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyFullscreen();
        if (webView != null) {
            webView.onResume();
            webView.requestFocus();
            if (pageReady) {
                webView.evaluateJavascript(
                        "window.dispatchEvent(new Event('focus'));", null);
            }
        }
    }

    @Override
    protected void onPause() {
        if (webView != null) webView.onPause();
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (webView != null && pageReady) {
            webView.evaluateJavascript(
                    "window.ShoreQA && window.ShoreQA.scene && window.ShoreQA.scene('home');", null);
        }
    }

    @Override
    protected void onDestroy() {
        if (pkgReceiver != null) {
            try {
                unregisterReceiver(pkgReceiver);
            } catch (RuntimeException ignored) {
            }
        }
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private void applyFullscreen() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        String nav = null;
        boolean allowRepeat = false;

        if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
            nav = "left";
            allowRepeat = true;
        } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            nav = "right";
            allowRepeat = true;
        } else if (code == KeyEvent.KEYCODE_DPAD_UP) {
            nav = "up";
            allowRepeat = true;
        } else if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
            nav = "down";
            allowRepeat = true;
        } else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
            nav = "ok";
        } else if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
            nav = "back";
        }

        if (nav != null && webView != null && pageReady) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (allowRepeat || event.getRepeatCount() == 0) {
                    webView.evaluateJavascript(
                            "window.ShoreQA && window.ShoreQA.nav('" + nav + "');", null);
                }
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    @SuppressWarnings("UnspecifiedRegisterReceiverFlag")
    private void registerPackageReceiver() {
        pkgReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                iconPngCache.evictAll();
                if (webView != null && pageReady) {
                    webView.evaluateJavascript(
                            "window.CleanFrameRefreshApps && window.CleanFrameRefreshApps();", null);
                }
            }
        };
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(pkgReceiver, f, Context.RECEIVER_EXPORTED);
        } else {
            registerReceiver(pkgReceiver, f);
        }
    }

    private List<AppEntry> queryInstalledApps() {
        PackageManager pm = getPackageManager();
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

        List<AppEntry> list = new ArrayList<>();
        for (Map.Entry<String, ResolveInfo> e : byPkg.entrySet()) {
            String pkg = e.getKey();
            ResolveInfo ri = e.getValue();
            CharSequence raw = ri.loadLabel(pm);
            String name = raw != null ? raw.toString().trim() : pkg;
            if ("com.boxhome.launcher".equals(pkg)) name = "MN TV";
            String brand = BRAND_MAP.get(pkg);
            int rank = mediaPriorityRank(pkg);
            list.add(new AppEntry(pkg, ri.activityInfo.name, name, brand != null ? brand : "", rank));
        }

        Collections.sort(list, (a, b) -> {
            if (a.rank != b.rank) return Integer.compare(a.rank, b.rank);
            return a.name.toLowerCase(Locale.US).compareTo(b.name.toLowerCase(Locale.US));
        });
        return list;
    }

    private static final class AppEntry {
        final String pkg;
        final String activityName;
        final String name;
        final String brand;
        final int rank;

        AppEntry(String pkg, String activityName, String name, String brand, int rank) {
            this.pkg = pkg;
            this.activityName = activityName;
            this.name = name;
            this.brand = brand;
            this.rank = rank;
        }
    }

    final class AndroidBridge {

        @JavascriptInterface
        public float getCssWidth() {
            float d = getResources().getDisplayMetrics().density;
            int w = (webView != null && webView.getWidth() > 0)
                    ? webView.getWidth()
                    : Math.max(getResources().getDisplayMetrics().widthPixels,
                               getResources().getDisplayMetrics().heightPixels);
            return w / Math.max(0.5f, d);
        }

        @JavascriptInterface
        public float getCssHeight() {
            float d = getResources().getDisplayMetrics().density;
            int h = (webView != null && webView.getHeight() > 0)
                    ? webView.getHeight()
                    : Math.min(getResources().getDisplayMetrics().widthPixels,
                               getResources().getDisplayMetrics().heightPixels);
            return h / Math.max(0.5f, d);
        }

        @JavascriptInterface
        public String getInstalledAppsJson() {
            JSONArray arr = new JSONArray();
            try {
                for (AppEntry e : queryInstalledApps()) {
                    JSONObject o = new JSONObject();
                    o.put("appId", e.pkg);
                    o.put("name", e.name);
                    o.put("brand", e.brand);
                    o.put("icon", "/appicons/" + e.pkg + ".png");
                    o.put("rank", e.rank);
                    arr.put(o);
                }
            } catch (Throwable ignored) {
            }
            return arr.toString();
        }

        @JavascriptInterface
        public String launchApp(String pkg) {
            if (pkg == null || pkg.isEmpty()) return "No app package provided.";
            try {
                PackageManager pm = getPackageManager();
                Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
                if (i == null) i = pm.getLaunchIntentForPackage(pkg);
                if (i == null) {
                    for (AppEntry e : queryInstalledApps()) {
                        if (pkg.equals(e.pkg)) {
                            i = new Intent(Intent.ACTION_MAIN);
                            i.addCategory(Intent.CATEGORY_LAUNCHER);
                            i.setComponent(new ComponentName(e.pkg, e.activityName));
                            break;
                        }
                    }
                }
                if (i == null) return "App is not installed.";
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(i);
                return "";
            } catch (Throwable t) {
                return "Could not launch app.";
            }
        }

        @JavascriptInterface
        public String openSystemSettings() {
            try {
                startActivity(new Intent(Settings.ACTION_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return "";
            } catch (Throwable t) {
                return "Could not open Android TV Settings.";
            }
        }

        @JavascriptInterface
        public String openWifiSettings() {
            try {
                startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return "";
            } catch (Throwable t) {
                return openSystemSettings();
            }
        }

        @JavascriptInterface
        public String openPrimaryHome() {
            try {
                Intent i = new Intent(Intent.ACTION_MAIN);
                i.setClassName("com.boxhome.launcher", "com.boxhome.launcher.MainActivity");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                startActivity(i);
                return "";
            } catch (Throwable t) {
                return "MN TV launcher is not installed.";
            }
        }
    }
}
