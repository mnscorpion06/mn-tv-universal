package com.boxhome.launcher;

import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Stores real-time unfinished movies/TV shows captured per app from MediaSessionManager,
 * merges readable Android TV Watch Next entries, and automatically enriches missing HD backdrops
 * & Stremio deep-links via Cinemeta.
 */
final class ContinueWatchingStore {

    static final String ACTION_UPDATED = "com.boxhome.launcher.ACTION_CW_UPDATED";
    private static final String TAG = "MNTV.CW";
    private static final String FILE_NAME = "continue_watching.json";
    private static final int MAX_ITEMS = 40;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface SearchCallback {
        void onResults(List<SearchHit> hits);
    }

    static final class SearchHit {
        final String id;
        final String type; // movie or series
        final String name;
        final String year;
        final String backgroundUrl;
        final String stremioUri;

        SearchHit(String id, String type, String name, String year, String backgroundUrl, String stremioUri) {
            this.id = id;
            this.type = type;
            this.name = name;
            this.year = year;
            this.backgroundUrl = backgroundUrl;
            this.stremioUri = stremioUri;
        }
    }

    static final class Item {
        final String id;
        final String packageName;
        final String appName;
        final String title;
        final String subtitle;
        final long positionMs;
        final long durationMs;
        final float progress;
        final String thumbPath;
        final String posterUrl;
        final String deepLinkUri;
        final long updatedAt;

        Item(String id, String packageName, String appName, String title, String subtitle,
             long positionMs, long durationMs, float progress,
             String thumbPath, String posterUrl, String deepLinkUri, long updatedAt) {
            this.id = id;
            this.packageName = packageName;
            this.appName = appName;
            this.title = title;
            this.subtitle = subtitle;
            this.positionMs = positionMs;
            this.durationMs = durationMs;
            this.progress = progress;
            this.thumbPath = thumbPath;
            this.posterUrl = posterUrl;
            this.deepLinkUri = deepLinkUri;
            this.updatedAt = updatedAt;
        }

        String formatRemaining() {
            if (durationMs > 0 && positionMs >= 0 && durationMs > positionMs) {
                long remMin = Math.max(1L, (durationMs - positionMs) / 60_000L);
                int pct = Math.round(progress * 100f);
                if (remMin >= 60) {
                    return (remMin / 60) + "h " + (remMin % 60) + "m left  •  " + pct + "%";
                }
                return remMin + "m left  •  " + pct + "%";
            }
            if (progress > 0.01f) {
                return Math.round(progress * 100f) + "% watched";
            }
            return "In progress";
        }
    }

    static synchronized List<Item> getAll(Context ctx) {
        Map<String, Item> merged = new LinkedHashMap<>();
        for (Item it : readLocal(ctx)) merged.put(it.id, it);
        for (Item it : querySystemWatchNext(ctx)) {
            if (!merged.containsKey(it.id)) merged.put(it.id, it);
        }
        List<Item> out = new ArrayList<>(merged.values());
        Collections.sort(out, (a, b) -> Long.compare(b.updatedAt, a.updatedAt));
        return out;
    }

    static List<Item> getForPackage(Context ctx, String pkg) {
        if (pkg == null || pkg.isEmpty() || "all".equals(pkg)) return getAll(ctx);
        List<Item> filtered = new ArrayList<>();
        for (Item it : getAll(ctx)) {
            if (pkg.equals(it.packageName)) filtered.add(it);
        }
        return filtered;
    }

    static synchronized void upsert(Context ctx, Item item) {
        if (item == null || item.title == null || item.title.trim().isEmpty()) return;
        List<Item> list = readLocal(ctx);

        boolean finished = item.durationMs >= 45_000L && item.progress >= 0.94f;
        List<Item> next = new ArrayList<>();
        Item existing = null;
        for (Item old : list) {
            if (old.id.equals(item.id)) existing = old;
            else next.add(old);
        }
        boolean needsEnrich = false;
        Item savedItem = null;
        if (!finished) {
            String thumb = !isEmpty(item.thumbPath) ? item.thumbPath : (existing != null ? existing.thumbPath : "");
            String poster = !isEmpty(item.posterUrl) ? item.posterUrl : (existing != null ? existing.posterUrl : "");
            String link = !isEmpty(item.deepLinkUri) ? item.deepLinkUri : (existing != null ? existing.deepLinkUri : "");
            savedItem = new Item(
                    item.id, item.packageName, item.appName, item.title.trim(),
                    item.subtitle != null ? item.subtitle.trim() : "",
                    item.positionMs, item.durationMs,
                    Math.max(0.02f, Math.min(0.99f, item.progress)),
                    thumb, poster, link, item.updatedAt);
            next.add(0, savedItem);
            needsEnrich = isEmpty(poster) && isEmpty(thumb);
        }
        while (next.size() > MAX_ITEMS) next.remove(next.size() - 1);
        writeLocal(ctx, next);
        notifyChanged(ctx);

        if (needsEnrich && savedItem != null) {
            enrichFromCinemetaAsync(ctx.getApplicationContext(), savedItem);
        }
    }

    private static void enrichFromCinemetaAsync(Context ctx, Item target) {
        EXEC.execute(() -> {
            String cleaned = cleanTitleForSearch(target.title);
            if (cleaned.length() < 2) return;
            List<SearchHit> hits = searchCinemetaSync(cleaned, 1);
            if (hits.isEmpty()) return;
            SearchHit best = hits.get(0);
            if (isEmpty(best.backgroundUrl)) return;

            synchronized (ContinueWatchingStore.class) {
                List<Item> list = readLocal(ctx);
                boolean changed = false;
                for (int i = 0; i < list.size(); i++) {
                    Item it = list.get(i);
                    if (it.id.equals(target.id)) {
                        String newLink = isEmpty(it.deepLinkUri) && "com.stremio.one".equals(it.packageName)
                                ? best.stremioUri : it.deepLinkUri;
                        list.set(i, new Item(
                                it.id, it.packageName, it.appName, it.title, it.subtitle,
                                it.positionMs, it.durationMs, it.progress,
                                it.thumbPath, best.backgroundUrl, newLink, it.updatedAt));
                        changed = true;
                        break;
                    }
                }
                if (changed) {
                    writeLocal(ctx, list);
                    notifyChanged(ctx);
                }
            }
        });
    }

    static void searchCinemetaAsync(String query, SearchCallback cb) {
        final String q = query != null ? query.trim() : "";
        if (q.length() < 2) {
            MAIN.post(() -> cb.onResults(Collections.emptyList()));
            return;
        }
        EXEC.execute(() -> {
            List<SearchHit> hits = searchCinemetaSync(q, 6);
            MAIN.post(() -> cb.onResults(hits));
        });
    }

    private static List<SearchHit> searchCinemetaSync(String query, int limit) {
        List<SearchHit> out = new ArrayList<>();
        try {
            String enc = URLEncoder.encode(query, "UTF-8").replace("+", "%20");
            parseCinemetaSearch("https://v3-cinemeta.strem.io/catalog/series/top/search=" + enc + ".json", "series", out, limit);
            parseCinemetaSearch("https://v3-cinemeta.strem.io/catalog/movie/top/search=" + enc + ".json", "movie", out, limit);
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static void parseCinemetaSearch(String urlStr, String fallbackType, List<SearchHit> out, int limit) {
        if (out.size() >= limit) return;
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(5000);
            conn.setReadTimeout(7000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "MN-TV/2.3");
            if (conn.getResponseCode() != 200) return;

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (InputStream is = conn.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
            }
            JSONObject root = new JSONObject(baos.toString(StandardCharsets.UTF_8.name()));
            JSONArray metas = root.optJSONArray("metas");
            if (metas == null) return;
            for (int i = 0; i < metas.length() && out.size() < limit; i++) {
                JSONObject m = metas.optJSONObject(i);
                if (m == null) continue;
                String id = m.optString("id", m.optString("imdb_id", ""));
                String type = m.optString("type", fallbackType);
                String name = m.optString("name", "");
                if (id.isEmpty() || name.isEmpty()) continue;
                String year = m.optString("releaseInfo", m.optString("year", ""));
                String bg = m.optString("background", m.optString("poster", ""));
                out.add(new SearchHit(id, type, name, year, bg, "stremio:///detail/" + type + "/" + id));
            }
        } catch (Throwable ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String cleanTitleForSearch(String raw) {
        if (raw == null) return "";
        // Strip episode markers like "S01E04", "1x04", "- Episode 4", "(2024)"
        String s = raw.replaceAll("(?i)\\bS\\d{1,2}\\s*E\\d{1,2}.*$", "")
                .replaceAll("(?i)\\b\\d{1,2}x\\d{1,2}.*$", "")
                .replaceAll("(?i)\\s*[-–:]\\s*Episode.*$", "")
                .replaceAll("\\(\\d{4}\\)", "")
                .trim();
        return s.isEmpty() ? raw.trim() : s;
    }

    static synchronized void remove(Context ctx, String id) {
        List<Item> list = readLocal(ctx);
        List<Item> next = new ArrayList<>();
        for (Item it : list) {
            if (!it.id.equals(id)) next.add(it);
        }
        writeLocal(ctx, next);
        notifyChanged(ctx);
    }

    static synchronized void clearAll(Context ctx) {
        writeLocal(ctx, Collections.emptyList());
        File dir = new File(ctx.getFilesDir(), "cw_thumbs");
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) f.delete();
        }
        notifyChanged(ctx);
    }

    static String saveThumbnail(Context ctx, String id, Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return "";
        try {
            File dir = new File(ctx.getFilesDir(), "cw_thumbs");
            if (!dir.exists()) dir.mkdirs();
            String safeName = Integer.toHexString(id.hashCode()) + ".jpg";
            File outFile = new File(dir, safeName);

            int w = bmp.getWidth();
            int h = bmp.getHeight();
            Bitmap scaled = bmp;
            int maxDim = 480;
            if (w > maxDim || h > maxDim) {
                float scale = Math.min((float) maxDim / w, (float) maxDim / h);
                scaled = Bitmap.createScaledBitmap(bmp,
                        Math.max(1, Math.round(w * scale)),
                        Math.max(1, Math.round(h * scale)), true);
            }
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos);
            }
            if (scaled != bmp) scaled.recycle();
            return outFile.getAbsolutePath();
        } catch (Throwable t) {
            return "";
        }
    }

    static String makeId(String pkg, String title) {
        return pkg + "|" + title.trim().toLowerCase(Locale.US);
    }

    private static void notifyChanged(Context ctx) {
        try {
            Intent i = new Intent(ACTION_UPDATED);
            i.setPackage(ctx.getPackageName());
            ctx.sendBroadcast(i);
        } catch (RuntimeException ignored) {
        }
    }

    private static List<Item> readLocal(Context ctx) {
        File file = new File(ctx.getFilesDir(), FILE_NAME);
        if (!file.exists()) return new ArrayList<>();
        try (FileInputStream fis = new FileInputStream(file)) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) baos.write(buf, 0, n);
            JSONArray arr = new JSONArray(baos.toString(StandardCharsets.UTF_8.name()));
            List<Item> out = new ArrayList<>(arr.length());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String title = o.optString("title", "");
                String pkg = o.optString("packageName", "");
                if (title.isEmpty() || pkg.isEmpty()) continue;
                out.add(new Item(
                        o.optString("id", makeId(pkg, title)),
                        pkg,
                        o.optString("appName", pkg),
                        title,
                        o.optString("subtitle", ""),
                        o.optLong("positionMs", 0L),
                        o.optLong("durationMs", 0L),
                        (float) o.optDouble("progress", 0.1),
                        o.optString("thumbPath", ""),
                        o.optString("posterUrl", ""),
                        o.optString("deepLinkUri", ""),
                        o.optLong("updatedAt", 0L)
                ));
            }
            return out;
        } catch (Throwable t) {
            Log.w(TAG, "readLocal failed", t);
            return new ArrayList<>();
        }
    }

    private static void writeLocal(Context ctx, List<Item> items) {
        try {
            JSONArray arr = new JSONArray();
            for (Item it : items) {
                JSONObject o = new JSONObject();
                o.put("id", it.id);
                o.put("packageName", it.packageName);
                o.put("appName", it.appName);
                o.put("title", it.title);
                o.put("subtitle", it.subtitle);
                o.put("positionMs", it.positionMs);
                o.put("durationMs", it.durationMs);
                o.put("progress", it.progress);
                o.put("thumbPath", it.thumbPath);
                o.put("posterUrl", it.posterUrl);
                o.put("deepLinkUri", it.deepLinkUri);
                o.put("updatedAt", it.updatedAt);
                arr.put(o);
            }
            File file = new File(ctx.getFilesDir(), FILE_NAME);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable t) {
            Log.w(TAG, "writeLocal failed", t);
        }
    }

    private static List<Item> querySystemWatchNext(Context ctx) {
        List<Item> out = new ArrayList<>();
        Uri uri = Uri.parse("content://android.media.tv/watch_next_program");
        String[] cols = {
                "package_name", "title", "short_description", "poster_art_uri",
                "intent_uri", "last_playback_position_millis", "duration_millis",
                "last_engagement_time_utc_millis"
        };
        try (Cursor c = ctx.getContentResolver().query(uri, cols, null, null, null)) {
            if (c == null) return out;
            while (c.moveToNext()) {
                String pkg = safeStr(c, 0);
                String title = safeStr(c, 1);
                if (pkg.isEmpty() || title.isEmpty()) continue;
                String sub = safeStr(c, 2);
                String poster = safeStr(c, 3);
                String intentUri = safeStr(c, 4);
                long pos = c.isNull(5) ? 0L : c.getLong(5);
                long dur = c.isNull(6) ? 0L : c.getLong(6);
                long ts = c.isNull(7) ? System.currentTimeMillis() : c.getLong(7);
                float prog = (dur > 0) ? Math.min(0.98f, Math.max(0.03f, (float) pos / dur)) : 0.25f;
                out.add(new Item(
                        makeId(pkg, title), pkg, AppCatalog.resolveAppName(ctx, pkg),
                        title, sub, pos, dur, prog, "", poster, intentUri, ts));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static String safeStr(Cursor c, int idx) {
        return c.isNull(idx) ? "" : (c.getString(idx) != null ? c.getString(idx) : "");
    }

    private static boolean isEmpty(String s) {
        return s == null || s.trim().isEmpty();
    }
}
