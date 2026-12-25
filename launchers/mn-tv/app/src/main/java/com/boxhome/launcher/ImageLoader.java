package com.boxhome.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Full-color ARGB_8888 disk-cached + resolution-aware memory-LRU image loader
 * so hero backdrops stay razor-sharp 1080p and transparent movie logo PNGs render cleanly.
 */
final class ImageLoader {

    interface Callback {
        void onLoaded(Bitmap bitmap);
    }

    private static final ExecutorService EXEC = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    // Byte-capped 24 MB memory cache (keeps disk cache intact while preventing 200+ MB RAM bloat on 2 GB TV boxes!)
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return (value != null && !value.isRecycled()) ? value.getAllocationByteCount() : 0;
        }
    };
    private static File diskCacheDir;

    static void clearMemoryCache() {
        CACHE.evictAll();
    }

    static void init(Context ctx) {
        if (ctx != null && diskCacheDir == null) {
            diskCacheDir = new File(ctx.getApplicationContext().getCacheDir(), "img_cache");
            if (!diskCacheDir.exists()) diskCacheDir.mkdirs();
        }
    }

    static String upgradeImageUrl(String url, boolean hd) {
        if (url == null || url.isEmpty()) return url;
        if (url.contains("image.tmdb.org/t/p/")) {
            String target = hd ? "/w1280/" : "/w780/";
            return url.replace("/w185/", target)
                    .replace("/w300/", target)
                    .replace("/w342/", target)
                    .replace("/w500/", target);
        }
        return url;
    }

    /**
     * Prefers full-HD remote backdrop URLs over small local MediaSession thumbnails so
     * Continue Watching hero banners and cards always render crisp high-resolution art.
     */
    static void loadPreferUrlThenFile(String primaryUrl, String fallbackUrl, String localPath,
                                      int maxW, int maxH, Callback cb) {
        boolean hd = maxW >= 1000;
        String upPrimary = upgradeImageUrl(primaryUrl, hd);
        String upFallback = upgradeImageUrl(fallbackUrl, hd);

        boolean hasUrl = (upPrimary != null && !upPrimary.isEmpty())
                || (upFallback != null && !upFallback.isEmpty());
        if (!hasUrl) {
            loadFileOrUrl(localPath, null, null, maxW, maxH, cb);
            return;
        }
        String baseKey = (upPrimary != null && !upPrimary.isEmpty())
                ? ("hdurl:" + upPrimary)
                : ("hdurl:" + upFallback);
        String sizeTag = hd ? "@hd" : "@sm";
        String key = baseKey + sizeTag;
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            cb.onLoaded(cached);
            return;
        }
        EXEC.execute(() -> {
            Bitmap bmp = null;
            if (upPrimary != null && !upPrimary.isEmpty()) {
                bmp = loadWithDiskCache(upPrimary, maxW, maxH);
                if (bmp == null && primaryUrl != null && !primaryUrl.equals(upPrimary)) {
                    bmp = loadWithDiskCache(primaryUrl, maxW, maxH);
                }
            }
            if (bmp == null && upFallback != null && !upFallback.isEmpty()
                    && !upFallback.equals(upPrimary)) {
                bmp = loadWithDiskCache(upFallback, maxW, maxH);
                if (bmp == null && fallbackUrl != null && !fallbackUrl.equals(upFallback)) {
                    bmp = loadWithDiskCache(fallbackUrl, maxW, maxH);
                }
            }
            if (bmp == null && localPath != null && !localPath.isEmpty() && new File(localPath).exists()) {
                bmp = decodeFileSampled(localPath, maxW, maxH);
            }
            if (bmp != null) {
                CACHE.put(key, bmp);
            }
            final Bitmap result = bmp;
            MAIN.post(() -> cb.onLoaded(result));
        });
    }

    static void loadFileOrUrl(String localPath, String primaryUrl, int maxW, int maxH, Callback cb) {
        loadFileOrUrl(localPath, primaryUrl, null, maxW, maxH, cb);
    }

    static void loadFileOrUrl(String localPath, String primaryUrl, String fallbackUrl,
                              int maxW, int maxH, Callback cb) {
        boolean hd = maxW >= 1000;
        String upPrimary = upgradeImageUrl(primaryUrl, hd);
        String upFallback = upgradeImageUrl(fallbackUrl, hd);

        String baseKey = (localPath != null && !localPath.isEmpty())
                ? ("file:" + localPath)
                : ("url:" + (upPrimary != null ? upPrimary : ""));
        if (baseKey.equals("url:") && (upFallback == null || upFallback.isEmpty())) {
            cb.onLoaded(null);
            return;
        }
        // Include requested size bucket so crisp 1920px hero images never collide with 360px card thumbs
        String sizeTag = hd ? "@hd" : "@sm";
        String key = baseKey + sizeTag;
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            cb.onLoaded(cached);
            return;
        }
        EXEC.execute(() -> {
            Bitmap bmp = null;
            if (localPath != null && !localPath.isEmpty() && new File(localPath).exists()) {
                bmp = decodeFileSampled(localPath, maxW, maxH);
            }
            if (bmp == null && upPrimary != null && !upPrimary.isEmpty()) {
                bmp = loadWithDiskCache(upPrimary, maxW, maxH);
                if (bmp == null && primaryUrl != null && !primaryUrl.equals(upPrimary)) {
                    bmp = loadWithDiskCache(primaryUrl, maxW, maxH);
                }
            }
            if (bmp == null && upFallback != null && !upFallback.isEmpty()
                    && !upFallback.equals(upPrimary)) {
                bmp = loadWithDiskCache(upFallback, maxW, maxH);
                if (bmp == null && fallbackUrl != null && !fallbackUrl.equals(upFallback)) {
                    bmp = loadWithDiskCache(fallbackUrl, maxW, maxH);
                }
            }
            if (bmp != null) {
                CACHE.put(key, bmp);
            }
            final Bitmap result = bmp;
            MAIN.post(() -> cb.onLoaded(result));
        });
    }

    private static Bitmap loadWithDiskCache(String urlStr, int reqW, int reqH) {
        File diskFile = cacheFileFor(urlStr);
        if (diskFile != null && diskFile.exists() && diskFile.length() > 512) {
            Bitmap fromDisk = decodeFileSampled(diskFile.getAbsolutePath(), reqW, reqH);
            if (fromDisk != null) return fromDisk;
            diskFile.delete();
        }
        byte[] bytes = downloadBytesWithRedirects(urlStr, 0);
        if (bytes == null) {
            bytes = downloadBytesWithRedirects(urlStr, 0);
        }
        if (bytes == null || bytes.length < 256) return null;

        if (diskFile != null) {
            try (FileOutputStream fos = new FileOutputStream(diskFile)) {
                fos.write(bytes);
            } catch (Throwable ignored) {
            }
        }
        return decodeBytesSampled(bytes, reqW, reqH);
    }

    private static File cacheFileFor(String urlStr) {
        if (diskCacheDir == null) return null;
        if (!diskCacheDir.exists()) diskCacheDir.mkdirs();
        String name = Integer.toHexString(urlStr.hashCode()) + "_" + Math.abs(urlStr.length()) + ".img";
        return new File(diskCacheDir, name);
    }

    private static byte[] downloadBytesWithRedirects(String urlStr, int depth) {
        if (depth > 4 || urlStr == null || !(urlStr.startsWith("http://") || urlStr.startsWith("https://"))) {
            return null;
        }
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(12000);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 11; TV) AppleWebKit/537.36");
            conn.setRequestProperty("Accept", "image/webp,image/jpeg,image/png,image/*,*/*;q=0.8");
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc != null && !loc.isEmpty()) {
                    URL resolved = new URL(new URL(urlStr), loc);
                    return downloadBytesWithRedirects(resolved.toString(), depth + 1);
                }
                return null;
            }
            if (code != 200) {
                Log.w("MNTV_IMG", "HTTP " + code + " for " + urlStr);
                return null;
            }

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (InputStream is = conn.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                int total = 0;
                while ((n = is.read(buf)) != -1) {
                    total += n;
                    if (total > 6_000_000) return null;
                    baos.write(buf, 0, n);
                }
            }
            return baos.toByteArray();
        } catch (Throwable t) {
            Log.w("MNTV_IMG", "Failed " + urlStr + ": " + t.getClass().getSimpleName() + " " + t.getMessage());
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static Bitmap decodeFileSampled(String path, int reqW, int reqH) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, opts);
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null;
            opts.inSampleSize = calcSampleSize(opts.outWidth, opts.outHeight, reqW, reqH);
            opts.inJustDecodeBounds = false;
            opts.inScaled = false;
            opts.inDither = false;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeFile(path, opts);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Bitmap decodeBytesSampled(byte[] data, int reqW, int reqH) {
        try {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, opts);
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null;
            opts.inSampleSize = calcSampleSize(opts.outWidth, opts.outHeight, reqW, reqH);
            opts.inJustDecodeBounds = false;
            opts.inScaled = false;
            opts.inDither = false;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        } catch (Throwable t) {
            return null;
        }
    }

    private static int calcSampleSize(int w, int h, int reqW, int reqH) {
        int s = 1;
        while ((w / s) > reqW * 2 && (h / s) > reqH * 2) s *= 2;
        return Math.max(1, s);
    }
}
