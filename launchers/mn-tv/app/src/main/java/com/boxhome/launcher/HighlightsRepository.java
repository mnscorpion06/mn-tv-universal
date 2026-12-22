package com.boxhome.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fetches live movie, series, trailer, and upcoming highlights from Stremio's public Cinemeta catalog
 * (including HD backdrops, transparent title logos, year, runtime, IMDb score & genres)
 * or builds highlights from the user's live Continue Watching items.
 */
final class HighlightsRepository {

    static final String SRC_STREMIO_MOVIES = "stremio_movies";
    static final String SRC_STREMIO_SERIES = "stremio_series";
    static final String SRC_COMING_SOON = "coming_soon";
    static final String SRC_SMARTTUBE_TRAILERS = "smarttube_trailers";
    static final String SRC_CONTINUE_WATCHING = "continue_watching";

    private static final String PREFS = "mntv_prefs";
    private static final String KEY_SOURCE = "highlight_source";
    private static final String KEY_AUTO_ROTATE = "highlight_auto_rotate";

    private static final String URL_MOVIES = "https://cinemeta-catalogs.strem.io/top/catalog/movie/top.json";
    private static final String URL_SERIES = "https://cinemeta-catalogs.strem.io/top/catalog/series/top.json";

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface Listener {
        void onHighlightsLoaded(List<Highlight> items, String sourceLabel);
    }

    static final class SourceOption {
        final String key;
        final String label;
        final String description;

        SourceOption(String key, String label, String description) {
            this.key = key;
            this.label = label;
            this.description = description;
        }
    }

    static final class Highlight {
        final String id;
        final String type; // movie, series, continue
        final String badge;
        final String title;
        final String description;
        final String year;
        final String runtime;
        final String imdbRating;
        final String genresLine;
        final String metaLine;
        final String castLine;
        final String backgroundUrl;
        final String posterUrl;
        final String logoUrl;
        final String thumbPath;
        final String stremioUri;
        final String trailerYtId;
        final String targetPackage;

        Highlight(String id, String type, String badge, String title, String description,
                  String year, String runtime, String imdbRating, String genresLine,
                  String metaLine, String castLine, String backgroundUrl, String posterUrl,
                  String logoUrl, String thumbPath, String stremioUri, String trailerYtId,
                  String targetPackage) {
            this.id = id;
            this.type = type;
            this.badge = badge;
            this.title = title;
            this.description = description;
            this.year = year;
            this.runtime = runtime;
            this.imdbRating = imdbRating;
            this.genresLine = genresLine;
            this.metaLine = metaLine;
            this.castLine = castLine;
            this.backgroundUrl = backgroundUrl;
            this.posterUrl = posterUrl;
            this.logoUrl = logoUrl;
            this.thumbPath = thumbPath;
            this.stremioUri = stremioUri;
            this.trailerYtId = trailerYtId;
            this.targetPackage = targetPackage;
        }
    }

    static String getSelectedSource(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_SOURCE, SRC_STREMIO_MOVIES);
    }

    static void setSelectedSource(Context ctx, String key) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_SOURCE, key).apply();
    }

    static boolean isAutoRotate(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_ROTATE, true);
    }

    static void setAutoRotate(Context ctx, boolean enabled) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_AUTO_ROTATE, enabled).apply();
    }

    static List<SourceOption> getAvailableSources(Context ctx, List<AppCatalog.Entry> installedApps) {
        List<SourceOption> list = new ArrayList<>();
        list.add(new SourceOption(SRC_STREMIO_MOVIES, "Trending · Movies",
                "Popular movies with info, trailers & installed player launch"));
        list.add(new SourceOption(SRC_STREMIO_SERIES, "Trending · TV Series",
                "Popular TV shows with details & trailers"));
        list.add(new SourceOption(SRC_COMING_SOON, "What's Coming · Latest",
                "Newest & upcoming releases with trailers"));
        list.add(new SourceOption(SRC_SMARTTUBE_TRAILERS, "Movie Trailers",
                "Watch official movie trailers in your installed video player"));
        list.add(new SourceOption(SRC_CONTINUE_WATCHING, "Continue Watching",
                "Highlight your own unfinished movies & videos"));

        for (AppCatalog.Entry e : installedApps) {
            if (AppCatalog.isStreamingOrMediaApp(e.packageName)) {
                list.add(new SourceOption("app:" + e.packageName, e.label + " · Highlights",
                        "Featured picks & Continue Watching for " + e.label));
            }
        }
        return list;
    }

    static String getSourceDisplayName(Context ctx, String key) {
        if (SRC_STREMIO_MOVIES.equals(key)) return "Trending Movies";
        if (SRC_STREMIO_SERIES.equals(key)) return "Trending Series";
        if (SRC_COMING_SOON.equals(key)) return "What's Coming";
        if (SRC_SMARTTUBE_TRAILERS.equals(key)) return "Movie Trailers";
        if (SRC_CONTINUE_WATCHING.equals(key)) return "Continue Watching";
        if (key != null && key.startsWith("app:")) {
            return AppCatalog.resolveAppName(ctx, key.substring(4));
        }
        return "Trending Movies";
    }

    private static boolean hasPackage(Context ctx, String pkg) {
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static void load(Context ctx, boolean forceNetwork, Listener listener) {
        final String source = getSelectedSource(ctx);
        final String sourceName = getSourceDisplayName(ctx, source);
        final String defaultMediaPkg = hasPackage(ctx, "com.stremio.one") ? "com.stremio.one" : "";

        EXEC.execute(() -> {
            List<Highlight> items = new ArrayList<>();
            if (SRC_CONTINUE_WATCHING.equals(source)) {
                items = buildFromContinueWatching(ctx, null);
            } else if (source.startsWith("app:")) {
                String pkg = source.substring(4);
                items.addAll(buildFromContinueWatching(ctx, pkg));
                List<Highlight> catalog = fetchCatalogHighlights(ctx, URL_MOVIES, "movies",
                        sourceName + " · Featured", pkg, forceNetwork, false, false);
                items.addAll(catalog);
            } else if (SRC_STREMIO_SERIES.equals(source)) {
                items = fetchCatalogHighlights(ctx, URL_SERIES, "series",
                        "Trending · Series", defaultMediaPkg, forceNetwork, false, false);
            } else if (SRC_COMING_SOON.equals(source)) {
                items = fetchCatalogHighlights(ctx, URL_MOVIES, "movies",
                        "What's Coming", defaultMediaPkg, forceNetwork, true, false);
            } else if (SRC_SMARTTUBE_TRAILERS.equals(source)) {
                items = fetchCatalogHighlights(ctx, URL_MOVIES, "movies",
                        "Movie Trailer", "", forceNetwork, false, true);
            } else {
                items = fetchCatalogHighlights(ctx, URL_MOVIES, "movies",
                        "Trending · Movies", defaultMediaPkg, forceNetwork, false, false);
            }

            if (items.isEmpty()) {
                items.add(new Highlight(
                        "fallback", "fallback", "Featured tonight · " + sourceName,
                        "Evening Highlights",
                        "Pick up where you left off, switch your suggestion source, or open any app on your TV.",
                        "", "", "", "MN TV  •  Interactive Highlights",
                        "MN TV  •  Interactive Highlights", "",
                        "", "", "", "", "", "", ""));
            }

            final List<Highlight> result = items;
            MAIN.post(() -> listener.onHighlightsLoaded(result, sourceName));
        });
    }

    private static List<Highlight> buildFromContinueWatching(Context ctx, String filterPkg) {
        List<ContinueWatchingStore.Item> cw = ContinueWatchingStore.getForPackage(ctx, filterPkg);
        List<Highlight> out = new ArrayList<>();
        for (ContinueWatchingStore.Item it : cw) {
            String desc = !it.subtitle.isEmpty()
                    ? (it.subtitle + " — " + it.formatRemaining() + " in " + it.appName + ".")
                    : ("Pick up where you left off (" + it.formatRemaining() + ") in " + it.appName + ".");
            out.add(new Highlight(
                    it.id, "continue", "Continue · " + it.appName,
                    it.title, desc,
                    "", it.formatRemaining(), "", it.appName,
                    it.appName + "  •  " + it.formatRemaining(), "",
                    it.posterUrl, it.posterUrl, "", it.thumbPath, it.deepLinkUri, "", it.packageName));
            if (out.size() >= 10) break;
        }
        return out;
    }

    private static List<Highlight> fetchCatalogHighlights(Context ctx, String url, String cacheKey,
                                                          String badgeLabel, String targetPkg,
                                                          boolean forceNetwork, boolean comingSoonMode,
                                                          boolean trailersOnly) {
        File cacheFile = new File(ctx.getCacheDir(), "mntv_hl_" + cacheKey + ".json");
        String json = null;

        boolean cacheFresh = cacheFile.exists()
                && (System.currentTimeMillis() - cacheFile.lastModified() < 30 * 60_000L);
        if (!forceNetwork && cacheFresh) {
            json = readTextFile(cacheFile);
        }
        if (json == null) {
            json = downloadJson(url);
            if (json != null) {
                writeTextFile(cacheFile, json);
            } else if (cacheFile.exists()) {
                json = readTextFile(cacheFile);
            }
        }
        if (json == null) return new ArrayList<>();

        List<Highlight> parsed = new ArrayList<>();
        try {
            JSONObject root = new JSONObject(json);
            JSONArray metas = root.optJSONArray("metas");
            if (metas == null) return parsed;

            List<JSONObject> objects = new ArrayList<>();
            for (int i = 0; i < Math.min(metas.length(), 45); i++) {
                JSONObject m = metas.optJSONObject(i);
                if (m != null) objects.add(m);
            }

            if (comingSoonMode) {
                Collections.sort(objects, (a, b) -> {
                    String ra = a.optString("released", a.optString("year", ""));
                    String rb = b.optString("released", b.optString("year", ""));
                    return rb.compareTo(ra);
                });
            }

            for (JSONObject m : objects) {
                String id = m.optString("id", m.optString("imdb_id", ""));
                String type = m.optString("type", "movie");
                String name = m.optString("name", "");
                if (name.isEmpty()) continue;

                String desc = m.optString("description", "");
                String year = m.optString("releaseInfo", m.optString("year", ""));
                String rating = m.optString("imdbRating", "");
                String runtime = m.optString("runtime", "");
                String poster = m.optString("poster", "");
                String bg = m.optString("background", "");
                if (bg.isEmpty()) bg = poster;

                String logo = m.optString("logo", "");
                if (logo.isEmpty() && id.startsWith("tt")) {
                    logo = "https://images.metahub.space/logo/medium/" + id + "/img";
                }

                String trailerId = "";
                JSONArray trailers = m.optJSONArray("trailers");
                if (trailers != null && trailers.length() > 0) {
                    JSONObject t0 = trailers.optJSONObject(0);
                    if (t0 != null) trailerId = t0.optString("source", "");
                }
                if (trailersOnly && trailerId.isEmpty()) continue;

                StringBuilder genresSb = new StringBuilder();
                JSONArray genres = m.optJSONArray("genres");
                if (genres != null && genres.length() > 0) {
                    for (int g = 0; g < Math.min(3, genres.length()); g++) {
                        if (g > 0) genresSb.append(", ");
                        genresSb.append(genres.optString(g));
                    }
                }
                String genresLine = genresSb.toString();

                StringBuilder metaLine = new StringBuilder();
                if (!year.isEmpty()) metaLine.append(year);
                if (!rating.isEmpty()) {
                    if (metaLine.length() > 0) metaLine.append("  •  ");
                    metaLine.append("IMDb ").append(rating);
                }
                if (!runtime.isEmpty()) {
                    if (metaLine.length() > 0) metaLine.append("  •  ");
                    metaLine.append(runtime);
                }
                if (!genresLine.isEmpty()) {
                    if (metaLine.length() > 0) metaLine.append("  •  ");
                    metaLine.append(genresLine);
                }

                StringBuilder cast = new StringBuilder();
                JSONArray castArr = m.optJSONArray("cast");
                if (castArr != null && castArr.length() > 0) {
                    for (int c = 0; c < Math.min(3, castArr.length()); c++) {
                        if (c > 0) cast.append(", ");
                        cast.append(castArr.optString(c));
                    }
                }

                String stremioUri = id.isEmpty() ? "" : ("stremio:///detail/" + type + "/" + id);
                String badge = badgeLabel;
                if (comingSoonMode && !year.isEmpty()) {
                    badge = "What's Coming · " + year;
                }

                parsed.add(new Highlight(
                        id, type, badge, name,
                        desc.isEmpty() ? "Open to watch details, cast, and playback options." : desc,
                        year, runtime, rating, genresLine,
                        metaLine.toString(), cast.toString(),
                        bg, poster, logo, "", stremioUri, trailerId, targetPkg));
                if (parsed.size() >= 10) break;
            }
        } catch (Throwable ignored) {
        }
        return parsed;
    }

    private static String downloadJson(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(9000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "MN-TV/3.5");
            if (conn.getResponseCode() != 200) return null;
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (InputStream is = conn.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
            }
            return baos.toString(StandardCharsets.UTF_8.name());
        } catch (Throwable t) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readTextFile(File f) {
        try (FileInputStream fis = new FileInputStream(f)) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) baos.write(buf, 0, n);
            return baos.toString(StandardCharsets.UTF_8.name());
        } catch (Throwable t) {
            return null;
        }
    }

    private static void writeTextFile(File f, String content) {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
        }
    }
}
