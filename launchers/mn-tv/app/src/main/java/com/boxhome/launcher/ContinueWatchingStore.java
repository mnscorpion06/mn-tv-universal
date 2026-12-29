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
        final String posterUrl;
        final String stremioUri;

        SearchHit(String id, String type, String name, String year, String backgroundUrl, String stremioUri) {
            this(id, type, name, year, backgroundUrl, backgroundUrl, stremioUri);
        }

        SearchHit(String id, String type, String name, String year,
                  String backgroundUrl, String posterUrl, String stremioUri) {
            this.id = id;
            this.type = type;
            this.name = name;
            this.year = year;
            this.backgroundUrl = backgroundUrl != null ? backgroundUrl : "";
            this.posterUrl = posterUrl != null ? posterUrl : "";
            this.stremioUri = stremioUri != null ? stremioUri : "";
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
        final boolean syncedFromAccount;
        final String logoUrl;
        final String mediaId;
        final String mediaType;

        Item(String id, String packageName, String appName, String title, String subtitle,
             long positionMs, long durationMs, float progress,
             String thumbPath, String posterUrl, String deepLinkUri, long updatedAt) {
            this(id, packageName, appName, title, subtitle, positionMs, durationMs, progress,
                    thumbPath, posterUrl, deepLinkUri, updatedAt, false, "", "", "");
        }

        Item(String id, String packageName, String appName, String title, String subtitle,
             long positionMs, long durationMs, float progress,
             String thumbPath, String posterUrl, String deepLinkUri, long updatedAt,
             boolean syncedFromAccount) {
            this(id, packageName, appName, title, subtitle, positionMs, durationMs, progress,
                    thumbPath, posterUrl, deepLinkUri, updatedAt, syncedFromAccount, "", "", "");
        }

        Item(String id, String packageName, String appName, String title, String subtitle,
             long positionMs, long durationMs, float progress,
             String thumbPath, String posterUrl, String deepLinkUri, long updatedAt,
             boolean syncedFromAccount, String logoUrl, String mediaId, String mediaType) {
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
            this.syncedFromAccount = syncedFromAccount;
            this.logoUrl = logoUrl != null ? logoUrl : "";
            this.mediaId = mediaId != null ? mediaId : "";
            this.mediaType = mediaType != null ? mediaType : "";
        }

        boolean hasDisplayProgress() {
            if (durationMs < 30_000L) return false;
            return syncedFromAccount ? positionMs >= 1_000L : (positionMs >= 15_000L && progress > 0.005f);
        }

        String formatRemaining() {
            String epPrefix = "";
            if (subtitle != null && !subtitle.trim().isEmpty()) {
                String s = subtitle.trim();
                if (s.matches("(?i)^S\\d+\\s*E\\d+.*")) {
                    int dot = s.indexOf("•");
                    epPrefix = (dot > 0 ? s.substring(0, dot).trim() : (s.length() > 12 ? s.substring(0, 12).trim() : s)) + "  •  ";
                }
            }
            boolean validPos = syncedFromAccount ? positionMs >= 1_000L : positionMs >= 15_000L;
            if (durationMs >= 30_000L && validPos && durationMs > positionMs) {
                long remMin = Math.max(1L, (durationMs - positionMs) / 60_000L);
                int pct = Math.round(progress * 100f);
                String remStr = (remMin >= 60)
                        ? ((remMin / 60) + "h " + (remMin % 60) + "m left")
                        : (remMin + "m left");
                if (pct >= 1) {
                    return epPrefix + remStr + "  •  " + Math.min(99, pct) + "%";
                }
                return epPrefix + remStr;
            }
            if (positionMs >= 15_000L) {
                long mins = Math.max(1L, positionMs / 60_000L);
                return epPrefix + mins + "m watched";
            }
            return epPrefix.isEmpty() ? "Saved to watch" : epPrefix.replace("  •  ", "");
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
            String logo = !isEmpty(item.logoUrl) ? item.logoUrl : (existing != null ? existing.logoUrl : "");
            String mId = !isEmpty(item.mediaId) ? item.mediaId : (existing != null ? existing.mediaId : "");
            String mType = !isEmpty(item.mediaType) ? item.mediaType : (existing != null ? existing.mediaType : "");
            float cleanProgress = (item.durationMs >= 30_000L && item.positionMs >= 15_000L)
                    ? Math.max(0.01f, Math.min(0.99f, item.progress))
                    : 0f;
            savedItem = new Item(
                    item.id, item.packageName, item.appName, item.title.trim(),
                    item.subtitle != null ? item.subtitle.trim() : "",
                    item.positionMs, item.durationMs,
                    cleanProgress,
                    thumb, poster, link, item.updatedAt, false, logo, mId, mType);
            next.add(0, savedItem);
        // Always enrich Full-HD 16:9 widescreen backdrop when posterUrl is missing or is a vertical portrait poster
        needsEnrich = isEmpty(poster) || poster.contains("/poster/");
        }
        while (next.size() > MAX_ITEMS) next.remove(next.size() - 1);
        writeLocal(ctx, next);
        notifyChanged(ctx);

        if (needsEnrich && savedItem != null) {
            enrichFromCinemetaAsync(ctx.getApplicationContext(), savedItem);
        }
    }

    /**
     * Merges a synced account Continue Watching snapshot for a given package (e.g., Nuvio Sync).
     * Deduplicates against locally captured MediaSession items, preserves whichever progress
     * timestamp is newer, upgrades HD backdrops & deep-links, and prunes finished synced items.
     */
    static synchronized void applyExternalSync(Context ctx, String targetPkg, List<Item> incoming) {
        if (targetPkg == null || targetPkg.isEmpty()) return;
        if (!isPackageInstalled(ctx, targetPkg)) return;

        List<Item> existingList = readLocal(ctx);
        Map<String, Item> existingById = new LinkedHashMap<>();
        List<Item> result = new ArrayList<>();

        for (Item old : existingList) {
            if (targetPkg.equals(old.packageName)) {
                existingById.put(old.id, old);
            } else {
                result.add(old);
            }
        }

        java.util.Set<String> handledIds = new java.util.HashSet<>();
        if (incoming != null) {
            for (Item inc : incoming) {
                if (inc == null || isEmpty(inc.title)) continue;
                handledIds.add(inc.id);
                Item prev = existingById.get(inc.id);
                if (prev != null && !prev.syncedFromAccount && prev.updatedAt > inc.updatedAt) {
                    // Local TV box playback is newer than PC sync: keep TV progress, upgrade HD art, logo & deep-link!
                    String bestPoster = !isEmpty(inc.posterUrl) ? inc.posterUrl : prev.posterUrl;
                    String bestLink = !isEmpty(inc.deepLinkUri) ? inc.deepLinkUri : prev.deepLinkUri;
                    String bestSub = !isEmpty(prev.subtitle) ? prev.subtitle : inc.subtitle;
                    String bestLogo = !isEmpty(inc.logoUrl) ? inc.logoUrl : prev.logoUrl;
                    String bestMid = !isEmpty(inc.mediaId) ? inc.mediaId : prev.mediaId;
                    String bestMtype = !isEmpty(inc.mediaType) ? inc.mediaType : prev.mediaType;
                    result.add(new Item(
                            prev.id, prev.packageName, inc.appName, inc.title, bestSub,
                            prev.positionMs, prev.durationMs, prev.progress,
                            prev.thumbPath, bestPoster, bestLink, prev.updatedAt, true,
                            bestLogo, bestMid, bestMtype));
                } else {
                    String thumb = prev != null ? prev.thumbPath : "";
                    String bestPoster = !isEmpty(inc.posterUrl) ? inc.posterUrl : (prev != null ? prev.posterUrl : "");
                    String bestLink = !isEmpty(inc.deepLinkUri) ? inc.deepLinkUri : (prev != null ? prev.deepLinkUri : "");
                    String bestLogo = !isEmpty(inc.logoUrl) ? inc.logoUrl : (prev != null ? prev.logoUrl : "");
                    String bestMid = !isEmpty(inc.mediaId) ? inc.mediaId : (prev != null ? prev.mediaId : "");
                    String bestMtype = !isEmpty(inc.mediaType) ? inc.mediaType : (prev != null ? prev.mediaType : "");
                    result.add(new Item(
                            inc.id, inc.packageName, inc.appName, inc.title, inc.subtitle,
                            inc.positionMs, inc.durationMs, inc.progress,
                            thumb, bestPoster, bestLink, inc.updatedAt, true,
                            bestLogo, bestMid, bestMtype));
                }
            }
        }

        // Preserve locally-watched TV box sessions for targetPkg that haven't synced back to PC yet,
        // while pruning old previously-synced entries that are no longer in the account's Continue Watching.
        for (Item old : existingById.values()) {
            if (!handledIds.contains(old.id) && !old.syncedFromAccount) {
                result.add(old);
            }
        }

        Collections.sort(result, (a, b) -> Long.compare(b.updatedAt, a.updatedAt));
        while (result.size() > MAX_ITEMS) result.remove(result.size() - 1);
        writeLocal(ctx, result);
        notifyChanged(ctx);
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
                        boolean supportsStremioUri = "com.stremio.one".equals(it.packageName)
                                || "com.nuvio.tv".equals(it.packageName);
                        String newLink = (isEmpty(it.deepLinkUri) && supportsStremioUri)
                                ? best.stremioUri : it.deepLinkUri;
                        list.set(i, new Item(
                                it.id, it.packageName, it.appName, it.title, it.subtitle,
                                it.positionMs, it.durationMs, it.progress,
                                it.thumbPath, best.backgroundUrl, newLink, it.updatedAt,
                                it.syncedFromAccount, it.logoUrl,
                                isEmpty(it.mediaId) ? best.id : it.mediaId,
                                isEmpty(it.mediaType) ? best.type : it.mediaType));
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
            List<SearchHit> hits = searchCinemetaSync(q, 8);
            MAIN.post(() -> cb.onResults(hits));
        });
    }

    /**
     * Multi-hypothesis voice search across top recognized accent variants (Movies + TV Series ONLY).
     * Deduplicates by IMDb ID so accented speech matches even when hypothesis #2 or #3 is exact!
     */
    static void searchCinemetaMultiAsync(List<String> queries, SearchCallback cb) {
        if (queries == null || queries.isEmpty()) {
            MAIN.post(() -> cb.onResults(Collections.emptyList()));
            return;
        }
        final List<String> copy = new ArrayList<>(queries);
        EXEC.execute(() -> {
            Map<String, SearchHit> byId = new LinkedHashMap<>();
            int maxTry = Math.min(3, copy.size());
            for (int i = 0; i < maxTry && byId.size() < 16; i++) {
                String q = copy.get(i);
                if (q == null || q.trim().length() < 2) continue;
                int lim = (i == 0) ? 12 : 6;
                for (SearchHit h : searchCinemetaSync(q.trim(), lim)) {
                    if (!byId.containsKey(h.id)) {
                        byId.put(h.id, h);
                    }
                }
                if (i == 0 && byId.size() >= 8) break;
            }
            List<SearchHit> out = new ArrayList<>(byId.values());
            MAIN.post(() -> cb.onResults(out));
        });
    }

    private static List<SearchHit> searchCinemetaSync(String query, int limit) {
        List<SearchHit> out = new ArrayList<>();
        try {
            String enc = URLEncoder.encode(query, "UTF-8").replace("+", "%20");
            int half = Math.max(4, limit / 2);
            List<SearchHit> movies = new ArrayList<>();
            List<SearchHit> series = new ArrayList<>();
            parseCinemetaSearch("https://v3-cinemeta.strem.io/catalog/movie/top/search=" + enc + ".json", "movie", query, movies, half + 2);
            parseCinemetaSearch("https://v3-cinemeta.strem.io/catalog/series/top/search=" + enc + ".json", "series", query, series, half + 2);
            // Interleave movies & TV series so both types always surface prominently!
            int m = 0, s = 0;
            while (out.size() < limit && (m < movies.size() || s < series.size())) {
                if (m < movies.size() && out.size() < limit) out.add(movies.get(m++));
                if (s < series.size() && out.size() < limit) out.add(series.get(s++));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static void parseCinemetaSearch(String urlStr, String fallbackType, String query, List<SearchHit> out, int limit) {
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
            String qLower = query.toLowerCase(Locale.US);
            // Prefer exact title matches first so "House" matches "House" (tt0412142), not "House of the Dragon"!
            List<SearchHit> exact = new ArrayList<>();
            List<SearchHit> partial = new ArrayList<>();
            for (int i = 0; i < metas.length() && (exact.size() + partial.size()) < limit * 2; i++) {
                JSONObject m = metas.optJSONObject(i);
                if (m == null) continue;
                String id = m.optString("id", m.optString("imdb_id", ""));
                String type = m.optString("type", fallbackType);
                String name = m.optString("name", "");
                if (id.isEmpty() || name.isEmpty()) continue;
                String year = m.optString("releaseInfo", m.optString("year", ""));
                String bg = m.optString("background", "");
                String poster = m.optString("poster", "");
                if (bg.isEmpty() && id.startsWith("tt")) {
                    bg = "https://images.metahub.space/background/large/" + id + "/img";
                }
                if (poster.isEmpty() && id.startsWith("tt")) {
                    poster = "https://images.metahub.space/poster/medium/" + id + "/img";
                }
                if (bg.isEmpty()) bg = poster;
                SearchHit hit = new SearchHit(id, type, name, year, bg, poster, "stremio:///detail/" + type + "/" + id);
                if (name.trim().equalsIgnoreCase(qLower)) exact.add(hit);
                else partial.add(hit);
            }
            for (SearchHit h : exact) {
                if (out.size() < limit) out.add(h);
            }
            for (SearchHit h : partial) {
                if (out.size() < limit) out.add(h);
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

    static synchronized void pruneUninstalledPackages(Context ctx) {
        List<Item> list = readLocal(ctx);
        if (list.isEmpty()) return;
        List<Item> next = new ArrayList<>(list.size());
        boolean changed = false;
        for (Item it : list) {
            if (isPackageInstalled(ctx, it.packageName)) {
                next.add(it);
            } else {
                changed = true;
            }
        }
        if (changed) {
            writeLocal(ctx, next);
            notifyChanged(ctx);
        }
    }

    private static boolean isPackageInstalled(Context ctx, String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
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
            int maxDim = 1280;
            if (w > maxDim || h > maxDim) {
                float scale = Math.min((float) maxDim / w, (float) maxDim / h);
                scaled = Bitmap.createScaledBitmap(bmp,
                        Math.max(1, Math.round(w * scale)),
                        Math.max(1, Math.round(h * scale)), true);
            }
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                scaled.compress(Bitmap.CompressFormat.JPEG, 92, fos);
            }
            if (scaled != bmp) scaled.recycle();
            return outFile.getAbsolutePath();
        } catch (Throwable t) {
            return "";
        }
    }

    static String makeId(String pkg, String title) {
        String norm = cleanTitleForSearch(title).toLowerCase(Locale.US);
        return pkg + "|" + norm;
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
            boolean purgedLegacy = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String title = o.optString("title", "");
                String pkg = o.optString("packageName", "");
                if (title.isEmpty() || pkg.isEmpty()) continue;
                long posMs = o.optLong("positionMs", 0L);
                long durMs = o.optLong("durationMs", 0L);
                float prog = (float) o.optDouble("progress", 0.0);
                boolean synced = o.optBoolean("syncedFromAccount", false);
                // Auto-purge legacy bogus buffering/15% entries captured locally before strict playback verification
                if (!synced && posMs < 15_000L && prog > 0.005f) {
                    purgedLegacy = true;
                    continue;
                }
                float cleanProg;
                if (synced && durMs >= 30_000L && posMs >= 1_000L) {
                    cleanProg = Math.max(0.001f, Math.min(0.99f, prog));
                } else if (durMs >= 30_000L && posMs >= 15_000L) {
                    cleanProg = Math.max(0.01f, Math.min(0.99f, prog));
                } else {
                    cleanProg = 0f;
                }
                out.add(new Item(
                        o.optString("id", makeId(pkg, title)),
                        pkg,
                        o.optString("appName", pkg),
                        title,
                        o.optString("subtitle", ""),
                        posMs,
                        durMs,
                        cleanProg,
                        o.optString("thumbPath", ""),
                        o.optString("posterUrl", ""),
                        o.optString("deepLinkUri", ""),
                        o.optLong("updatedAt", 0L),
                        synced,
                        o.optString("logoUrl", ""),
                        o.optString("mediaId", ""),
                        o.optString("mediaType", "")
                ));
            }
            if (purgedLegacy) {
                writeLocal(ctx, out);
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
                o.put("syncedFromAccount", it.syncedFromAccount);
                o.put("logoUrl", it.logoUrl);
                o.put("mediaId", it.mediaId);
                o.put("mediaType", it.mediaType);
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
                if (pos < 15_000L) continue; // Ignore unplayed Watch Next recommendations
                long ts = c.isNull(7) ? System.currentTimeMillis() : c.getLong(7);
                float prog = (dur >= 30_000L) ? Math.min(0.98f, Math.max(0.01f, (float) pos / dur)) : 0f;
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
