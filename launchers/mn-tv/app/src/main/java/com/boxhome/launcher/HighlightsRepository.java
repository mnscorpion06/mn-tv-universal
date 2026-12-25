package com.boxhome.launcher;

import android.content.Context;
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
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fetches live movie and TV series highlights from Stremio (Cinemeta) and Nuvio TV (catalog.nuvio.tv),
 * plus HD-enriched Continue Watching items, and automatically adapts sources & discovery rows
 * whenever Stremio or Nuvio TV is installed or uninstalled so the launcher stays 100% consistent.
 */
final class HighlightsRepository {

    static final String PKG_STREMIO = "com.stremio.one";
    static final String PKG_NUVIO = "com.nuvio.tv";

    static final String SRC_STREMIO_MOVIES = "stremio_movies";
    static final String SRC_STREMIO_SERIES = "stremio_series";
    static final String SRC_NUVIO_MOVIES = "nuvio_movies";
    static final String SRC_NUVIO_SERIES = "nuvio_series";
    static final String SRC_NUVIO_LIBRARY = "nuvio_library";
    static final String SRC_COMING_SOON = "coming_soon";
    static final String SRC_CONTINUE_WATCHING = "continue_watching";

    private static final String PREFS = "mntv_prefs";
    private static final String KEY_SOURCE = "highlight_source";
    private static final String KEY_AUTO_ROTATE = "highlight_auto_rotate";
    private static final String KEY_LAST_SYNC_DATE = "hl_last_sync_date";
    private static final String KEY_LAST_SYNC_MS = "hl_last_sync_ms";
    private static final long REALTIME_REFRESH_INTERVAL_MS = 6 * 60 * 60_000L; // 6 hours + daily rollover

    private static final String URL_STREMIO_MOVIES = "https://cinemeta-catalogs.strem.io/top/catalog/movie/top.json";
    private static final String URL_STREMIO_SERIES = "https://cinemeta-catalogs.strem.io/top/catalog/series/top.json";

    private static final String URL_NUVIO_MOVIES = "https://catalog.nuvio.tv/catalog/movie/trending-movies.json";
    private static final String URL_NUVIO_SERIES = "https://catalog.nuvio.tv/catalog/series/trending-series.json";
    private static final String URL_NUVIO_NEW_SERIES = "https://catalog.nuvio.tv/catalog/series/new-and-returning-series.json";
    private static final String URL_NUVIO_POPULAR_SERIES = "https://catalog.nuvio.tv/catalog/series/popular-series.json";
    private static final String URL_NUVIO_COMING = "https://catalog.nuvio.tv/catalog/movie/new-and-upcoming-movies.json";

    private static final ExecutorService EXEC = Executors.newFixedThreadPool(3);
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
        final String type; // movie, series, continue, fallback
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

    static boolean hasStremio(Context ctx) {
        return hasPackage(ctx, PKG_STREMIO);
    }

    static boolean hasNuvio(Context ctx) {
        return hasPackage(ctx, PKG_NUVIO);
    }

    static String resolvePreferredMediaPkg(Context ctx, String preferredPkg) {
        if (preferredPkg != null && !preferredPkg.isEmpty() && hasPackage(ctx, preferredPkg)) {
            return preferredPkg;
        }
        if (hasNuvio(ctx)) return PKG_NUVIO;
        if (hasStremio(ctx)) return PKG_STREMIO;
        return "";
    }

    /**
     * Automatically keeps the active highlight source valid & consistent when Stremio or Nuvio TV
     * is uninstalled or installed.
     */
    static String getSelectedSource(Context ctx) {
        boolean stremio = hasStremio(ctx);
        boolean nuvio = hasNuvio(ctx);
        String saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_SOURCE, stremio ? SRC_STREMIO_MOVIES : (nuvio ? SRC_NUVIO_MOVIES : SRC_STREMIO_MOVIES));

        // Auto-migrate away from an uninstalled app cleanly
        if ((SRC_STREMIO_MOVIES.equals(saved) || SRC_STREMIO_SERIES.equals(saved)) && !stremio && nuvio) {
            String migrated = SRC_STREMIO_SERIES.equals(saved) ? SRC_NUVIO_SERIES : SRC_NUVIO_MOVIES;
            setSelectedSource(ctx, migrated);
            return migrated;
        }
        if ((SRC_NUVIO_MOVIES.equals(saved) || SRC_NUVIO_SERIES.equals(saved) || SRC_NUVIO_LIBRARY.equals(saved))
                && !nuvio) {
            String migrated = SRC_NUVIO_SERIES.equals(saved) ? SRC_STREMIO_SERIES : SRC_STREMIO_MOVIES;
            setSelectedSource(ctx, migrated);
            return migrated;
        }

        if (SRC_STREMIO_MOVIES.equals(saved)
                || SRC_STREMIO_SERIES.equals(saved)
                || SRC_NUVIO_MOVIES.equals(saved)
                || SRC_NUVIO_SERIES.equals(saved)
                || SRC_NUVIO_LIBRARY.equals(saved)
                || SRC_COMING_SOON.equals(saved)
                || SRC_CONTINUE_WATCHING.equals(saved)) {
            return saved;
        }
        return nuvio && !stremio ? SRC_NUVIO_MOVIES : SRC_STREMIO_MOVIES;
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

    /**
     * Returns true whenever a new calendar day has started OR more than 6 hours have passed
     * since the last live catalog sync, ensuring new cinema & platform releases appear daily in real time.
     */
    static boolean needsDailyOrRealtimeRefresh(Context ctx) {
        android.content.SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        String lastDate = prefs.getString(KEY_LAST_SYNC_DATE, "");
        long lastMs = prefs.getLong(KEY_LAST_SYNC_MS, 0L);
        if (!today.equals(lastDate)) return true;
        return (System.currentTimeMillis() - lastMs) >= REALTIME_REFRESH_INTERVAL_MS;
    }

    static void markSyncedNow(Context ctx) {
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_LAST_SYNC_DATE, today)
                .putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis())
                .apply();
    }

    static String formatLastSyncStatus(Context ctx) {
        long lastMs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY_LAST_SYNC_MS, 0L);
        if (lastMs <= 0L) return "Auto-Sync: Daily Real-Time";
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        String syncDay = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(lastMs));
        String timeStr = new SimpleDateFormat("h:mm a", Locale.US).format(new Date(lastMs));
        if (today.equals(syncDay)) {
            return "Auto-Sync: Daily  •  Updated Today " + timeStr;
        }
        String dayStr = new SimpleDateFormat("MMM d", Locale.US).format(new Date(lastMs));
        return "Auto-Sync: Daily  •  Updated " + dayStr + " " + timeStr;
    }

    static List<SourceOption> getAvailableSources(Context ctx, List<AppCatalog.Entry> installedApps) {
        boolean stremio = hasStremio(ctx);
        boolean nuvio = hasNuvio(ctx);
        List<SourceOption> list = new ArrayList<>();

        if (stremio) {
            list.add(new SourceOption(SRC_STREMIO_MOVIES,
                    nuvio ? "Stremio · Trending Movies" : "Trending · Movies",
                    "Popular Stremio movies with ratings & direct launch"));
            list.add(new SourceOption(SRC_STREMIO_SERIES,
                    nuvio ? "Stremio · Trending TV Series" : "Trending · TV Series",
                    "Popular Stremio TV shows with details & trailers"));
        }
        if (nuvio) {
            list.add(new SourceOption(SRC_NUVIO_MOVIES, "Nuvio TV · Trending Movies",
                    "Live trending movies from Nuvio TV catalog"));
            list.add(new SourceOption(SRC_NUVIO_SERIES, "Nuvio TV · Trending TV Series",
                    "Live trending TV series from Nuvio TV catalog"));
            list.add(new SourceOption(SRC_NUVIO_LIBRARY, "Nuvio TV · My Library",
                    "Your synced Nuvio movies & TV shows in HD"));
        }
        if (!stremio && !nuvio) {
            list.add(new SourceOption(SRC_STREMIO_MOVIES, "Trending · Movies",
                    "Popular movies with info, ratings & trailers"));
            list.add(new SourceOption(SRC_STREMIO_SERIES, "Trending · TV Series",
                    "Popular TV shows with details & trailers"));
        }

        list.add(new SourceOption(SRC_COMING_SOON, "What's Coming · Latest",
                "Newest & upcoming releases"));
        list.add(new SourceOption(SRC_CONTINUE_WATCHING, "Continue Watching",
                "Your unfinished movies & episodes in HD"));
        return list;
    }

    static String getSourceDisplayName(Context ctx, String key) {
        boolean stremio = hasStremio(ctx);
        boolean nuvio = hasNuvio(ctx);
        if (SRC_NUVIO_MOVIES.equals(key)) return "Nuvio TV · Movies";
        if (SRC_NUVIO_SERIES.equals(key)) return "Nuvio TV · Series";
        if (SRC_NUVIO_LIBRARY.equals(key)) return "Nuvio TV · My Library";
        if (SRC_STREMIO_MOVIES.equals(key)) return (stremio && nuvio) ? "Stremio · Movies" : "Trending Movies";
        if (SRC_STREMIO_SERIES.equals(key)) return (stremio && nuvio) ? "Stremio · Series" : "Trending Series";
        if (SRC_COMING_SOON.equals(key)) return "What's Coming";
        if (SRC_CONTINUE_WATCHING.equals(key)) return "Continue Watching";
        return nuvio && !stremio ? "Nuvio TV · Movies" : "Trending Movies";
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
        final boolean stremio = hasStremio(ctx);
        final boolean nuvio = hasNuvio(ctx);
        final String defaultMediaPkg = resolvePreferredMediaPkg(ctx, stremio ? PKG_STREMIO : PKG_NUVIO);

        EXEC.execute(() -> {
            List<Highlight> items = new ArrayList<>();
            if (SRC_CONTINUE_WATCHING.equals(source)) {
                items = buildFromContinueWatching(ctx, null);
            } else if (SRC_NUVIO_LIBRARY.equals(source)) {
                items = buildFromSyncedLibrary(ctx);
            } else if (SRC_NUVIO_MOVIES.equals(source)) {
                items = fetchCatalogHighlights(ctx, URL_NUVIO_MOVIES, "nuvio_movies",
                        "Nuvio TV · Movies", PKG_NUVIO, forceNetwork, false);
                if (items.isEmpty()) {
                    items = fetchCatalogHighlights(ctx, URL_STREMIO_MOVIES, "movies",
                            "Nuvio TV · Movies", PKG_NUVIO, forceNetwork, false);
                }
            } else if (SRC_NUVIO_SERIES.equals(source)) {
                items = fetchCatalogHighlights(ctx, URL_NUVIO_SERIES, "nuvio_series",
                        "Nuvio TV · Series", PKG_NUVIO, forceNetwork, false);
                if (items.isEmpty()) {
                    items = fetchCatalogHighlights(ctx, URL_STREMIO_SERIES, "series",
                            "Nuvio TV · Series", PKG_NUVIO, forceNetwork, false);
                }
            } else if (SRC_STREMIO_SERIES.equals(source)) {
                items = fetchCatalogHighlights(ctx, URL_STREMIO_SERIES, "series",
                        "Trending · Series", stremio ? PKG_STREMIO : defaultMediaPkg, forceNetwork, false);
            } else if (SRC_COMING_SOON.equals(source)) {
                if (nuvio && !stremio) {
                    items = fetchCatalogHighlights(ctx, URL_NUVIO_COMING, "nuvio_coming",
                            "What's Coming", PKG_NUVIO, forceNetwork, true);
                }
                if (items.isEmpty()) {
                    items = fetchCatalogHighlights(ctx, URL_STREMIO_MOVIES, "movies",
                            "What's Coming", defaultMediaPkg, forceNetwork, true);
                }
            } else {
                items = fetchCatalogHighlights(ctx, URL_STREMIO_MOVIES, "movies",
                        "Trending · Movies", stremio ? PKG_STREMIO : defaultMediaPkg, forceNetwork, false);
            }

            if (items.isEmpty()) {
                boolean isCw = SRC_CONTINUE_WATCHING.equals(source);
                boolean isNuvioLib = SRC_NUVIO_LIBRARY.equals(source);
                items.add(new Highlight(
                        "fallback", "fallback",
                        isCw ? "Continue Watching"
                                : (isNuvioLib ? "Nuvio TV · My Library" : ("Featured tonight · " + sourceName)),
                        isCw ? "Nothing In Progress Yet"
                                : (isNuvioLib ? "Connect Nuvio Cloud Sync" : "Evening Highlights"),
                        isCw
                                ? "Play a movie or episode in Nuvio TV — or link Nuvio Cloud Sync in Customize — and it will appear here automatically in HD."
                                : (isNuvioLib
                                        ? "Open Customize → Nuvio Cloud Sync to link your Nuvio account directly on this TV box so your saved movies & TV shows stay synced."
                                        : "Pick up where you left off, customize your highlight source, or open any app on your TV."),
                        "", "", "", "MN TV  •  " + sourceName,
                        "MN TV  •  " + sourceName, "",
                        "", "", "", "", "", "", ""));
            }

            final List<Highlight> result = items;
            MAIN.post(() -> listener.onHighlightsLoaded(result, sourceName));
        });
    }

    /**
     * Discovery Row 1 (Stremio Series / Universal Series):
     * - Both Stremio & Nuvio installed -> "Popular TV Series · Stremio" (launches Stremio)
     * - Only Stremio installed -> "Popular TV Series" (launches Stremio)
     * - Stremio UNINSTALLED & Nuvio installed -> returns empty (automatically hides Stremio row!)
     * - Neither installed -> universal "Popular TV Series"
     */
    static void loadStremioSeriesRow(Context ctx, boolean forceNetwork, Listener listener) {
        final boolean stremio = hasStremio(ctx);
        final boolean nuvio = hasNuvio(ctx);
        if (!stremio && nuvio) {
            MAIN.post(() -> listener.onHighlightsLoaded(Collections.emptyList(), ""));
            return;
        }
        final String rowTitle = (stremio && nuvio) ? "Popular TV Series  •  Stremio" : "Popular TV Series";
        final String targetPkg = stremio ? PKG_STREMIO : "";

        EXEC.execute(() -> {
            List<Highlight> items = fetchCatalogHighlights(ctx, URL_STREMIO_SERIES, "series",
                    "Stremio · Series", targetPkg, forceNetwork, false);
            MAIN.post(() -> listener.onHighlightsLoaded(items, rowTitle));
        });
    }

    /**
     * Discovery Row 2 (Nuvio TV Series):
     * - Nuvio TV installed -> live real-time Trending TV Series (or New & Returning Series when Hero
     *   already displays Nuvio Trending Series, avoiding duplicates and surfacing fresh 2025/2026 shows!)
     * - Nuvio TV NOT installed -> returns empty (automatically hides Nuvio row!)
     */
    static void loadNuvioSeriesRow(Context ctx, boolean forceNetwork, Listener listener) {
        if (!hasNuvio(ctx)) {
            MAIN.post(() -> listener.onHighlightsLoaded(Collections.emptyList(), ""));
            return;
        }
        final boolean heroIsNuvioSeries = SRC_NUVIO_SERIES.equals(getSelectedSource(ctx));
        final String primaryUrl = heroIsNuvioSeries ? URL_NUVIO_NEW_SERIES : URL_NUVIO_SERIES;
        final String primaryCache = heroIsNuvioSeries ? "nuvio_new_series" : "nuvio_series";
        final String rowTitle = heroIsNuvioSeries
                ? "New & Returning Series  •  Nuvio TV"
                : "Trending TV Series  •  Nuvio TV";

        EXEC.execute(() -> {
            List<Highlight> items = fetchCatalogHighlights(ctx, primaryUrl, primaryCache,
                    "Nuvio TV · Series", PKG_NUVIO, forceNetwork, false);
            if (items.isEmpty()) {
                items = fetchCatalogHighlights(ctx, URL_NUVIO_POPULAR_SERIES, "nuvio_pop_series",
                        "Nuvio TV · Series", PKG_NUVIO, forceNetwork, false);
            }
            final List<Highlight> result = items;
            MAIN.post(() -> listener.onHighlightsLoaded(result, rowTitle));
        });
    }

    private static List<Highlight> buildFromSyncedLibrary(Context ctx) {
        SyncedLibraryStore.Snapshot snap = SyncedLibraryStore.getSnapshot(ctx);
        List<Highlight> out = new ArrayList<>();
        if (snap == null || snap.items == null || snap.items.isEmpty()) return out;

        String bestPkg = resolvePreferredMediaPkg(ctx, snap.targetPackage);
        String srcName = (snap.sourceName != null && !snap.sourceName.isEmpty()) ? snap.sourceName : "Nuvio";
        for (SyncedLibraryStore.Item it : snap.items) {
            if (it == null || it.title == null || it.title.trim().isEmpty()) continue;

            // Parse metaLine ("2014  •  IMDb 7.3  •  Action, Thriller") into crisp Hero metadata pills
            String year = "";
            String rating = "";
            String genres = "";
            if (it.metaLine != null && !it.metaLine.trim().isEmpty()) {
                String[] parts = it.metaLine.split("\\u2022");
                for (String raw : parts) {
                    String p = raw.trim();
                    if (p.isEmpty()) continue;
                    if (p.toUpperCase(Locale.US).startsWith("IMDB")) {
                        rating = p.replaceAll("(?i)^IMDB\\s*", "").trim();
                    } else if (year.isEmpty() && p.matches("^\\d{4}.*")) {
                        year = p;
                    } else {
                        genres = genres.isEmpty() ? p : (genres + ", " + p);
                    }
                }
            }

            String bg = (it.backgroundUrl != null && !it.backgroundUrl.isEmpty() && !it.backgroundUrl.contains("/poster/"))
                    ? ImageLoader.upgradeImageUrl(it.backgroundUrl, true) : "";
            if (bg.isEmpty() && it.id != null && it.id.startsWith("tt")) {
                bg = "https://images.metahub.space/background/large/" + it.id + "/img";
            }
            String poster = (it.posterUrl != null && !it.posterUrl.isEmpty())
                    ? ImageLoader.upgradeImageUrl(it.posterUrl, false) : "";
            String logo = (it.logoUrl != null && !it.logoUrl.isEmpty()) ? it.logoUrl : "";
            if (logo.isEmpty() && it.id != null && it.id.startsWith("tt")) {
                logo = "https://images.metahub.space/logo/medium/" + it.id + "/img";
            }
            String typeLabel = "series".equalsIgnoreCase(it.type) ? "TV Series" : "Movie";
            String desc = (it.description != null && !it.description.trim().isEmpty())
                    ? it.description.trim()
                    : ("Saved in your " + srcName + " Library. Open to watch immediately.");
            String deepLink = (it.deepLinkUri != null && !it.deepLinkUri.isEmpty())
                    ? it.deepLinkUri
                    : ((it.id != null && it.id.startsWith("tt"))
                            ? ("stremio:///detail/" + ("series".equalsIgnoreCase(it.type) ? "series" : "movie") + "/" + it.id)
                            : "");

            out.add(new Highlight(
                    it.id,
                    "series".equalsIgnoreCase(it.type) ? "series" : "movie",
                    srcName + " Library · " + typeLabel,
                    it.title,
                    desc,
                    year,
                    typeLabel,
                    rating,
                    genres,
                    it.metaLine != null ? it.metaLine : "",
                    "",
                    bg,
                    poster,
                    logo,
                    "",
                    deepLink,
                    "",
                    bestPkg));
            if (out.size() >= 12) break;
        }
        return out;
    }

    private static List<Highlight> buildFromContinueWatching(Context ctx, String filterPkg) {
        List<ContinueWatchingStore.Item> cw = ContinueWatchingStore.getForPackage(ctx, filterPkg);
        List<Highlight> out = new ArrayList<>();
        for (ContinueWatchingStore.Item it : cw) {
            Highlight enriched = enrichContinueWatchingHero(ctx, it);
            out.add(enriched);
            if (out.size() >= 10) break;
        }
        return out;
    }

    /**
     * Enriches Continue Watching items with full Cinema-grade 16:9 widescreen backdrops,
     * transparent title logos, year, IMDb rating, genres, and synopsis from Cinemeta (disk-cached)
     * so the Continue Watching Hero Banner matches Trending Movies / TV Series in visual quality!
     */
    private static Highlight enrichContinueWatchingHero(Context ctx, ContinueWatchingStore.Item it) {
        String cleanTitle = cleanTitleForLookup(it.title);
        String idSeed = (it.mediaId != null && !it.mediaId.isEmpty())
                ? it.mediaId : cleanTitle.toLowerCase(Locale.US);
        String cacheKey = "mntv_cw_meta_" + Integer.toHexString(idSeed.hashCode()) + ".json";
        File cacheFile = new File(ctx.getCacheDir(), cacheKey);

        JSONObject meta = null;
        if (cacheFile.exists() && (System.currentTimeMillis() - cacheFile.lastModified() < 7L * 24 * 60 * 60_000L)) {
            String cached = readTextFile(cacheFile);
            if (cached != null && !cached.isEmpty()) {
                try {
                    meta = new JSONObject(cached);
                } catch (Throwable ignored) {
                }
            }
        }

        if (meta == null) {
            if (it.mediaId != null && it.mediaId.startsWith("tt")) {
                String mType = (it.mediaType != null && !it.mediaType.isEmpty()) ? it.mediaType : "movie";
                meta = fetchCinemetaMetaById(mType, it.mediaId);
                if (meta == null) {
                    meta = fetchCinemetaMetaById("movie".equals(mType) ? "series" : "movie", it.mediaId);
                }
            }
            if (meta == null && cleanTitle.length() >= 2) {
                meta = fetchBestCinemetaMeta(cleanTitle, it.subtitle);
            }
            if (meta != null) {
                writeTextFile(cacheFile, meta.toString());
            }
        }

        boolean hasEpisodeSub = it.subtitle != null && !it.subtitle.trim().isEmpty();
        String epLine = hasEpisodeSub ? (it.subtitle.trim() + "  •  " + it.appName) : "";

        // Prefer synced TMDB/Nuvio widescreen backdrop (1280px) & official transparent PNG logo so Hero matches Nuvio TV 1:1!
        String syncedBg = (it.posterUrl != null && !it.posterUrl.isEmpty() && !it.posterUrl.contains("/poster/"))
                ? ImageLoader.upgradeImageUrl(it.posterUrl, true) : "";
        String syncedLogo = (it.logoUrl != null && !it.logoUrl.trim().isEmpty()) ? it.logoUrl.trim() : "";

        if (meta != null) {
            String id = meta.optString("id", !it.mediaId.isEmpty() ? it.mediaId : it.id);
            String type = meta.optString("type", !it.mediaType.isEmpty() ? it.mediaType : "movie");
            String year = meta.optString("releaseInfo", meta.optString("year", ""));
            String rating = meta.optString("imdbRating", "");
            String runtime = it.formatRemaining();
            String synopsis = meta.optString("description", "");
            String desc;
            if (!epLine.isEmpty() && !synopsis.isEmpty()) desc = epLine + "\n" + synopsis;
            else if (!synopsis.isEmpty()) desc = synopsis;
            else desc = !epLine.isEmpty() ? epLine : (it.formatRemaining() + " in " + it.appName);

            String metaBg = meta.optString("background", "");
            if ((metaBg == null || metaBg.isEmpty()) && id.startsWith("tt")) {
                metaBg = "https://images.metahub.space/background/large/" + id + "/img";
            } else if (metaBg.contains("images.metahub.space/background/medium/")) {
                metaBg = metaBg.replace("/background/medium/", "/background/large/");
            }
            metaBg = ImageLoader.upgradeImageUrl(metaBg, true);

            String logo = !syncedLogo.isEmpty() ? syncedLogo : meta.optString("logo", "");
            if ((logo == null || logo.isEmpty()) && id.startsWith("tt")) {
                logo = "https://images.metahub.space/logo/medium/" + id + "/img";
            }

            StringBuilder genresSb = new StringBuilder();
            JSONArray genres = meta.optJSONArray("genres");
            if (genres != null && genres.length() > 0) {
                for (int g = 0; g < Math.min(3, genres.length()); g++) {
                    if (g > 0) genresSb.append(", ");
                    genresSb.append(genres.optString(g));
                }
            }
            String genresLine = genresSb.toString();

            StringBuilder castSb = new StringBuilder();
            JSONArray castArr = meta.optJSONArray("cast");
            if (castArr != null && castArr.length() > 0) {
                for (int c = 0; c < Math.min(3, castArr.length()); c++) {
                    if (c > 0) castSb.append(", ");
                    castSb.append(castArr.optString(c));
                }
            }

            String trailerId = "";
            JSONArray trailers = meta.optJSONArray("trailers");
            if (trailers != null && trailers.length() > 0) {
                JSONObject t0 = trailers.optJSONObject(0);
                if (t0 != null) trailerId = t0.optString("source", "");
            }

            String deepLink = (it.deepLinkUri != null && !it.deepLinkUri.isEmpty())
                    ? it.deepLinkUri
                    : (id.startsWith("tt") ? ("stremio:///detail/" + type + "/" + id) : "");

            // Prefer Nuvio's exact 1280px TMDB backdrop when available, falling back to Cinemeta Full-HD backdrop
            String finalBg = !syncedBg.isEmpty() ? syncedBg : metaBg;
            String finalFallback = !syncedBg.isEmpty() ? metaBg : "";

            return new Highlight(
                    it.id, "continue", "Continue · " + it.appName,
                    it.title, desc,
                    year, runtime, rating, genresLine,
                    it.appName + "  •  " + it.formatRemaining(), castSb.toString(),
                    finalBg, finalFallback, logo, it.thumbPath, deepLink, trailerId, it.packageName);
        }

        String hdBackdrop = !syncedBg.isEmpty() ? syncedBg : ImageLoader.upgradeImageUrl(it.posterUrl, true);
        String fallbackDesc = !epLine.isEmpty() ? epLine : (it.formatRemaining() + " in " + it.appName);
        return new Highlight(
                it.id, "continue", "Continue · " + it.appName,
                it.title, fallbackDesc,
                "", it.formatRemaining(), "", it.appName,
                it.appName + "  •  " + it.formatRemaining(), "",
                hdBackdrop, hdBackdrop, syncedLogo, it.thumbPath, it.deepLinkUri, "", it.packageName);
    }

    private static JSONObject fetchCinemetaMetaById(String type, String imdbId) {
        try {
            String json = downloadJson("https://v3-cinemeta.strem.io/meta/" + type + "/" + imdbId + ".json");
            if (json == null) return null;
            JSONObject root = new JSONObject(json);
            return root.optJSONObject("meta");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static JSONObject fetchBestCinemetaMeta(String cleanTitle, String subtitle) {
        try {
            String enc = java.net.URLEncoder.encode(cleanTitle, "UTF-8").replace("+", "%20");
            boolean looksLikeSeries = subtitle != null && (subtitle.matches("(?i).*S\\d+\\s*[:xE].*")
                    || subtitle.toLowerCase(Locale.US).contains("episode"));
            String[] order = looksLikeSeries ? new String[]{"series", "movie"} : new String[]{"movie", "series"};

            String bestId = null;
            String bestType = null;
            JSONObject fallbackPreview = null;

            for (String type : order) {
                String json = downloadJson("https://v3-cinemeta.strem.io/catalog/" + type + "/top/search=" + enc + ".json");
                if (json == null) continue;
                JSONObject root = new JSONObject(json);
                JSONArray metas = root.optJSONArray("metas");
                if (metas == null) continue;
                for (int i = 0; i < Math.min(metas.length(), 8); i++) {
                    JSONObject m = metas.optJSONObject(i);
                    if (m == null) continue;
                    String name = m.optString("name", "").trim();
                    String id = m.optString("id", m.optString("imdb_id", ""));
                    if (id.isEmpty() || name.isEmpty()) continue;
                    if (fallbackPreview == null) fallbackPreview = m;
                    if (name.equalsIgnoreCase(cleanTitle)) {
                        bestId = id;
                        bestType = type;
                        break;
                    }
                }
                if (bestId != null) break;
            }

            if (bestId == null && fallbackPreview != null) {
                bestId = fallbackPreview.optString("id", fallbackPreview.optString("imdb_id", ""));
                bestType = fallbackPreview.optString("type", order[0]);
            }
            if (bestId != null && !bestId.isEmpty() && bestType != null) {
                String fullJson = downloadJson("https://v3-cinemeta.strem.io/meta/" + bestType + "/" + bestId + ".json");
                if (fullJson != null) {
                    JSONObject fullRoot = new JSONObject(fullJson);
                    JSONObject fullMeta = fullRoot.optJSONObject("meta");
                    if (fullMeta != null) return fullMeta;
                }
            }
            return fallbackPreview;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String cleanTitleForLookup(String raw) {
        if (raw == null) return "";
        String s = raw.replaceAll("(?i)\\bS\\d{1,2}\\s*[:\\-]?\\s*E\\d{1,2}.*$", "")
                .replaceAll("(?i)\\b\\d{1,2}x\\d{1,2}.*$", "")
                .replaceAll("(?i)\\s*[-–:]\\s*Episode.*$", "")
                .replaceAll("\\(\\d{4}\\)", "")
                .trim();
        return s.isEmpty() ? raw.trim() : s;
    }

    private static List<Highlight> fetchCatalogHighlights(Context ctx, String url, String cacheKey,
                                                          String badgeLabel, String targetPkg,
                                                          boolean forceNetwork, boolean comingSoonMode) {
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
                markSyncedNow(ctx);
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
                    String ra = a.optString("released", a.optString("releaseInfo", a.optString("year", "")));
                    String rb = b.optString("released", b.optString("releaseInfo", b.optString("year", "")));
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
                String poster = ImageLoader.upgradeImageUrl(m.optString("poster", ""), false);
                String bg = ImageLoader.upgradeImageUrl(m.optString("background", ""), true);
                if (bg == null || bg.isEmpty()) bg = ImageLoader.upgradeImageUrl(poster, true);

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
            conn.setRequestProperty("User-Agent", "MN-TV/3.6");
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
