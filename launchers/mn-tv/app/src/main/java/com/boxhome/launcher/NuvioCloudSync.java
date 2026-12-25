package com.boxhome.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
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
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pure on-device Nuvio Cloud Sync client running natively inside the Android TV box (zero PC required).
 * Discovers official backend settings from /.well-known/nuvio, supports both TV Code Login and
 * Email/Password sign-in, auto-refreshes JWT sessions, pulls real-time Watch Progress & Library
 * directly into MN TV's Hero Banner, Continue Watching, and Library, and pushes Hero Watch Later
 * saves back to Nuvio Cloud Library.
 */
final class NuvioCloudSync {

    static final String ACTION_AUTH_CHANGED = "com.boxhome.launcher.ACTION_NUVIO_AUTH_CHANGED";
    private static final String TAG = "MNTV.NuvioCloud";
    private static final String DEFAULT_BACKEND = "https://api.nuvio.tv";
    private static final String DEFAULT_TV_LOGIN_WEB = "https://nuvio.tv/tv-login";
    private static final String PREFS = "mntv_nuvio_cloud_auth";

    private static final String K_BACKEND = "backend_url";
    private static final String K_ANON = "publishable_key";
    private static final String K_ACCESS = "access_token";
    private static final String K_REFRESH = "refresh_token";
    private static final String K_EMAIL = "user_email";
    private static final String K_LAST_SYNC = "last_sync_ms";
    private static final String K_LAST_CW_COUNT = "last_cw_count";
    private static final String K_LAST_LIB_COUNT = "last_lib_count";
    private static final String K_CLIENT_ID = "sync_client_id";

    private static final long MIN_AUTO_SYNC_INTERVAL_MS = 10_000L;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean SYNCING = new AtomicBoolean(false);

    interface SyncCallback {
        void onComplete(boolean success, String message);
    }

    interface TvLoginStartCallback {
        void onStarted(TvLoginSession session, String error);
    }

    interface TvLoginPollCallback {
        void onResult(String status, String message);
    }

    static final class TvLoginSession {
        final String deviceCode;
        final String userCode;
        final String deviceNonce;
        final String verificationUri;
        final String verificationUriComplete;
        final int pollIntervalSec;

        TvLoginSession(String deviceCode, String userCode, String deviceNonce,
                       String verificationUri, String verificationUriComplete, int pollIntervalSec) {
            this.deviceCode = deviceCode;
            this.userCode = userCode;
            this.deviceNonce = deviceNonce;
            this.verificationUri = verificationUri;
            this.verificationUriComplete = verificationUriComplete;
            this.pollIntervalSec = Math.max(2, pollIntervalSec);
        }
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isSignedIn(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String rt = p.getString(K_REFRESH, "");
        String at = p.getString(K_ACCESS, "");
        return !rt.isEmpty() || !at.isEmpty();
    }

    static String getSignedInEmail(Context ctx) {
        return prefs(ctx).getString(K_EMAIL, "");
    }

    static long getLastSyncMs(Context ctx) {
        return prefs(ctx).getLong(K_LAST_SYNC, 0L);
    }

    static String formatStatusSummary(Context ctx) {
        if (!isSignedIn(ctx)) {
            return "Not connected  •  Sign in on this TV box for 100% standalone real-time Nuvio sync";
        }
        SharedPreferences p = prefs(ctx);
        String email = p.getString(K_EMAIL, "Nuvio Account");
        long last = p.getLong(K_LAST_SYNC, 0L);
        int cw = p.getInt(K_LAST_CW_COUNT, 0);
        int lib = p.getInt(K_LAST_LIB_COUNT, 0);
        if (last <= 0L) {
            return "Connected (" + email + ")  •  Syncing on-box...";
        }
        String t = new SimpleDateFormat("h:mm a", Locale.US).format(new Date(last));
        return "Live On-Box (" + email + ")  •  " + cw + " progress, " + lib + " library  •  " + t;
    }

    static void signOut(Context ctx) {
        prefs(ctx).edit()
                .remove(K_ACCESS)
                .remove(K_REFRESH)
                .remove(K_EMAIL)
                .remove(K_LAST_SYNC)
                .remove(K_LAST_CW_COUNT)
                .remove(K_LAST_LIB_COUNT)
                .apply();
        notifyAuthChanged(ctx);
    }

    static String formatShortCardStatus(Context ctx) {
        if (!isSignedIn(ctx)) {
            return "Sign in on TV box for live progress & library";
        }
        SharedPreferences p = prefs(ctx);
        int cw = p.getInt(K_LAST_CW_COUNT, 0);
        int lib = p.getInt(K_LAST_LIB_COUNT, 0);
        long last = p.getLong(K_LAST_SYNC, 0L);
        if (last <= 0L) return "Connected  •  Syncing on-box...";
        String t = new SimpleDateFormat("h:mm a", Locale.US).format(new Date(last));
        return "Live On-Box  •  " + cw + " active, " + lib + " library (" + t + ")";
    }

    private static void notifyAuthChanged(Context ctx) {
        try {
            android.content.Intent i = new android.content.Intent(ACTION_AUTH_CHANGED);
            i.setPackage(ctx.getPackageName());
            ctx.sendBroadcast(i);
        } catch (RuntimeException ignored) {
        }
    }

    private static String getOrCreateClientId(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String id = p.getString(K_CLIENT_ID, "");
        if (id.isEmpty()) {
            id = "mntv-box-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
            p.edit().putString(K_CLIENT_ID, id).apply();
        }
        return id;
    }

    // =========================================================================
    // 1. DYNAMIC DISCOVERY (/.well-known/nuvio)
    // =========================================================================
    private static boolean ensureBackendDiscovered(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String base = p.getString(K_BACKEND, "");
        String anon = p.getString(K_ANON, "");
        if (!base.isEmpty() && !anon.isEmpty()) return true;

        HttpResult r = httpRequest("GET", DEFAULT_BACKEND + "/.well-known/nuvio", null, null, null);
        if (r.code == 200 && r.body != null) {
            try {
                JSONObject o = new JSONObject(r.body);
                String b = o.optString("backend_url", DEFAULT_BACKEND).trim();
                String k = o.optString("publishable_key", "").trim();
                if (b.endsWith("/")) b = b.substring(0, b.length() - 1);
                if (!b.isEmpty() && !k.isEmpty()) {
                    p.edit().putString(K_BACKEND, b).putString(K_ANON, k).apply();
                    return true;
                }
            } catch (Throwable t) {
                Log.w(TAG, "Discovery parse failed", t);
            }
        }
        return false;
    }

    // =========================================================================
    // 2. OFFICIAL TV CODE LOGIN (No password typing needed on TV remote!)
    // =========================================================================
    static void startTvLoginAsync(Context ctx, TvLoginStartCallback cb) {
        final Context appCtx = ctx.getApplicationContext();
        EXEC.execute(() -> {
            if (!ensureBackendDiscovered(appCtx)) {
                postStart(cb, null, "Could not reach Nuvio server. Check Wi-Fi connection.");
                return;
            }
            SharedPreferences p = prefs(appCtx);
            String base = p.getString(K_BACKEND, DEFAULT_BACKEND);
            String anon = p.getString(K_ANON, "");
            String nonce = UUID.randomUUID().toString().replace("-", "");
            String deviceName = "MN TV (" + (Build.MODEL != null ? Build.MODEL : "Android TV") + ")";
            String redirectBase = DEFAULT_BACKEND.equalsIgnoreCase(base)
                    ? DEFAULT_TV_LOGIN_WEB : (base + "/tv-login");

            try {
                // Primary: Official Nuvio TV QR Login RPC (start_tv_login_session -> nuvio.tv/tv-login?code=...)
                JSONObject leg = new JSONObject();
                leg.put("p_device_nonce", nonce);
                leg.put("p_redirect_base_url", redirectBase);
                leg.put("p_device_name", deviceName);
                HttpResult r2 = httpRequest("POST", base + "/rest/v1/rpc/start_tv_login_session",
                        anon, null, leg.toString());
                if ((r2.code < 200 || r2.code >= 300) && r2.body != null
                        && r2.body.toLowerCase(Locale.US).contains("p_device_name")) {
                    JSONObject legMin = new JSONObject();
                    legMin.put("p_device_nonce", nonce);
                    legMin.put("p_redirect_base_url", redirectBase);
                    r2 = httpRequest("POST", base + "/rest/v1/rpc/start_tv_login_session",
                            anon, null, legMin.toString());
                }
                if (r2.code >= 200 && r2.code < 300 && r2.body != null) {
                    JSONObject o = parseFirstJsonObject(r2.body);
                    if (o != null) {
                        String code = o.optString("code", "");
                        String webUrl = o.optString("web_url", redirectBase + "?code=" + code);
                        TvLoginSession sess = new TvLoginSession(
                                code, code, nonce, redirectBase, webUrl,
                                o.optInt("poll_interval_seconds", 3));
                        if (!code.isEmpty()) {
                            postStart(cb, sess, null);
                            return;
                        }
                    }
                }

                // Fallback: start_device_login_session (for custom self-hosted backends)
                JSONObject body = new JSONObject();
                body.put("p_device_nonce", nonce);
                body.put("p_redirect_base_url", redirectBase);
                body.put("p_device_type", "tv");
                body.put("p_device_name", deviceName);
                HttpResult r = httpRequest("POST", base + "/rest/v1/rpc/start_device_login_session",
                        anon, null, body.toString());
                if (r.code >= 200 && r.code < 300 && r.body != null) {
                    JSONObject o = parseFirstJsonObject(r.body);
                    if (o != null) {
                        TvLoginSession sess = new TvLoginSession(
                                o.optString("device_code", o.optString("code", "")),
                                o.optString("user_code", o.optString("code", "")),
                                nonce,
                                o.optString("verification_uri", redirectBase),
                                o.optString("verification_uri_complete", o.optString("web_url", redirectBase)),
                                o.optInt("poll_interval_seconds", 3));
                        if (!sess.deviceCode.isEmpty() && !sess.userCode.isEmpty()) {
                            postStart(cb, sess, null);
                            return;
                        }
                    }
                }
                postStart(cb, null, "TV login request failed (HTTP " + r2.code + "). Try Email & Password.");
            } catch (Throwable t) {
                Log.w(TAG, "startTvLogin failed", t);
                postStart(cb, null, "TV login error: " + t.getMessage());
            }
        });
    }

    static void pollTvLoginOnceAsync(Context ctx, TvLoginSession sess, TvLoginPollCallback cb) {
        final Context appCtx = ctx.getApplicationContext();
        EXEC.execute(() -> {
            SharedPreferences p = prefs(appCtx);
            String base = p.getString(K_BACKEND, DEFAULT_BACKEND);
            String anon = p.getString(K_ANON, "");
            try {
                JSONObject pollBody = new JSONObject();
                pollBody.put("p_code", sess.deviceCode);
                pollBody.put("p_device_nonce", sess.deviceNonce);
                HttpResult r = httpRequest("POST", base + "/rest/v1/rpc/poll_tv_login_session",
                        anon, null, pollBody.toString());
                if (r.code < 200 || r.code >= 300 || r.body == null) {
                    postPoll(cb, "pending", "Waiting for approval...");
                    return;
                }
                JSONObject pollObj = parseFirstJsonObject(r.body);
                if (pollObj == null) {
                    postPoll(cb, "pending", "Waiting for approval...");
                    return;
                }
                String status = pollObj.optString("status", "pending").toLowerCase(Locale.US);
                if ("approved".equals(status) || "authorized".equals(status) || "completed".equals(status)) {
                    // Exchange approved code for official Supabase session tokens!
                    JSONObject exBody = new JSONObject();
                    exBody.put("code", sess.deviceCode);
                    exBody.put("device_nonce", sess.deviceNonce);
                    HttpResult ex = httpRequest("POST", base + "/functions/v1/tv-logins-exchange",
                            anon, null, exBody.toString());
                    if (ex.code >= 200 && ex.code < 300 && ex.body != null) {
                        if (saveAuthTokenResponse(appCtx, ex.body, null)) {
                            notifyAuthChanged(appCtx);
                            postPoll(cb, "signed_in", "Connected to Nuvio Cloud!");
                            syncNowInternal(appCtx, true, null);
                            return;
                        }
                    }
                    postPoll(cb, "error", "Approval exchange failed (HTTP " + ex.code + ").");
                } else if ("expired".equals(status) || "denied".equals(status) || "cancelled".equals(status)) {
                    postPoll(cb, "expired", "Code expired. Please start again.");
                } else {
                    postPoll(cb, "pending", "Waiting for approval on phone/browser...");
                }
            } catch (Throwable t) {
                postPoll(cb, "pending", "Checking...");
            }
        });
    }

    // =========================================================================
    // 3. EMAIL & PASSWORD SIGN-IN (Direct Supabase GoTrue Auth)
    // =========================================================================
    static void signInWithPasswordAsync(Context ctx, String email, String password, SyncCallback cb) {
        final Context appCtx = ctx.getApplicationContext();
        EXEC.execute(() -> {
            if (!ensureBackendDiscovered(appCtx)) {
                postSync(cb, false, "Cannot reach Nuvio server. Check Wi-Fi.");
                return;
            }
            SharedPreferences p = prefs(appCtx);
            String base = p.getString(K_BACKEND, DEFAULT_BACKEND);
            String anon = p.getString(K_ANON, "");
            try {
                JSONObject payload = new JSONObject();
                payload.put("email", email.trim());
                payload.put("password", password);
                HttpResult r = httpRequest("POST", base + "/auth/v1/token?grant_type=password",
                        anon, null, payload.toString());
                if (r.code >= 200 && r.code < 300 && r.body != null
                        && saveAuthTokenResponse(appCtx, r.body, email.trim())) {
                    notifyAuthChanged(appCtx);
                    syncNowInternal(appCtx, true, cb);
                    return;
                }
                String errMsg = "Invalid email or password.";
                if (r.body != null) {
                    try {
                        JSONObject eo = new JSONObject(r.body);
                        String d = eo.optString("error_description", eo.optString("msg", ""));
                        if (!d.isEmpty()) errMsg = d;
                    } catch (Throwable ignored) {
                    }
                }
                postSync(cb, false, errMsg);
            } catch (Throwable t) {
                postSync(cb, false, "Sign-in failed: " + t.getMessage());
            }
        });
    }

    private static boolean saveAuthTokenResponse(Context ctx, String jsonBody, String fallbackEmail) {
        try {
            JSONObject root = new JSONObject(jsonBody);
            JSONObject o = root.has("session") && root.optJSONObject("session") != null
                    ? root.optJSONObject("session") : root;
            String access = o.optString("access_token", o.optString("accessToken", "")).trim();
            String refresh = o.optString("refresh_token", o.optString("refreshToken", "")).trim();
            if (access.isEmpty()) return false;
            String email = fallbackEmail != null ? fallbackEmail : "";
            JSONObject user = o.optJSONObject("user");
            if (user == null) user = root.optJSONObject("user");
            if (user != null) {
                String ue = user.optString("email", "").trim();
                if (!ue.isEmpty()) email = ue;
            }
            SharedPreferences.Editor ed = prefs(ctx).edit().putString(K_ACCESS, access);
            if (!refresh.isEmpty()) ed.putString(K_REFRESH, refresh);
            if (!email.isEmpty()) ed.putString(K_EMAIL, email);
            ed.apply();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static JSONObject parseFirstJsonObject(String body) {
        if (body == null) return null;
        String trimmed = body.trim();
        try {
            if (trimmed.startsWith("[")) {
                JSONArray arr = new JSONArray(trimmed);
                return arr.length() > 0 ? arr.optJSONObject(0) : null;
            }
            if (trimmed.startsWith("{")) {
                return new JSONObject(trimmed);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static boolean refreshAccessToken(Context ctx) {
        SharedPreferences p = prefs(ctx);
        String base = p.getString(K_BACKEND, DEFAULT_BACKEND);
        String anon = p.getString(K_ANON, "");
        String refresh = p.getString(K_REFRESH, "");
        if (refresh.isEmpty() || anon.isEmpty()) return false;
        try {
            JSONObject payload = new JSONObject();
            payload.put("refresh_token", refresh);
            HttpResult r = httpRequest("POST", base + "/auth/v1/token?grant_type=refresh_token",
                    anon, null, payload.toString());
            if (r.code >= 200 && r.code < 300 && r.body != null) {
                return saveAuthTokenResponse(ctx, r.body, p.getString(K_EMAIL, ""));
            }
            if (r.code == 400 || r.code == 401) {
                Log.w(TAG, "Refresh token rejected (HTTP " + r.code + ")");
            }
        } catch (Throwable t) {
            Log.w(TAG, "Token refresh error", t);
        }
        return false;
    }

    // =========================================================================
    // 4. REAL-TIME ON-BOX CLOUD PULL (WATCH PROGRESS + LIBRARY)
    // =========================================================================
    static void syncIfSignedIn(Context ctx, boolean force) {
        syncIfSignedIn(ctx, force, null);
    }

    static void syncIfSignedIn(Context ctx, boolean force, SyncCallback cb) {
        if (!isSignedIn(ctx)) {
            if (cb != null) postSync(cb, false, "Sign in to Nuvio Cloud first.");
            return;
        }
        if (!force && (System.currentTimeMillis() - getLastSyncMs(ctx) < MIN_AUTO_SYNC_INTERVAL_MS)) {
            return;
        }
        final Context appCtx = ctx.getApplicationContext();
        EXEC.execute(() -> syncNowInternal(appCtx, force, cb));
    }

    private static void syncNowInternal(Context ctx, boolean force, SyncCallback cb) {
        if (!SYNCING.compareAndSet(false, true)) {
            if (cb != null) postSync(cb, true, "Sync already in progress...");
            return;
        }
        try {
            if (!ensureBackendDiscovered(ctx)) {
                postSync(cb, false, "Offline — Nuvio server unreachable.");
                return;
            }
            SharedPreferences p = prefs(ctx);
            String base = p.getString(K_BACKEND, DEFAULT_BACKEND);
            String anon = p.getString(K_ANON, "");
            String access = p.getString(K_ACCESS, "");
            if (access.isEmpty() && !refreshAccessToken(ctx)) {
                postSync(cb, false, "Session expired — please sign in again.");
                return;
            }

            // 1. Pull live Watch Progress from Nuvio Cloud
            JSONObject wpParams = new JSONObject();
            wpParams.put("p_profile_id", 1);
            HttpResult wpRes = rpcWithRefresh(ctx, base, anon, "/rest/v1/rpc/sync_pull_watch_progress", wpParams.toString());

            // 2. Pull live Nuvio Library from Nuvio Cloud
            JSONObject libParams = new JSONObject();
            libParams.put("p_profile_id", 1);
            libParams.put("p_limit", 120);
            libParams.put("p_offset", 0);
            HttpResult libRes = rpcWithRefresh(ctx, base, anon, "/rest/v1/rpc/sync_pull_library", libParams.toString());

            boolean anySuccess = false;
            int cwCount = 0;
            int libCount = 0;

            // Parse Library first (so we already have rich names, backdrops & metadata for shared titles!)
            Map<String, JSONObject> libraryById = new LinkedHashMap<>();
            if (libRes != null && libRes.code >= 200 && libRes.code < 300 && libRes.body != null) {
                anySuccess = true;
                JSONArray libArr = new JSONArray(libRes.body);
                List<SyncedLibraryStore.Item> libItems = new ArrayList<>(libArr.length());
                String appName = resolveNuvioDisplayName(ctx);
                for (int i = 0; i < libArr.length(); i++) {
                    JSONObject o = libArr.optJSONObject(i);
                    if (o == null) continue;
                    String cid = o.optString("content_id", "").trim();
                    String ctype = o.optString("content_type", "movie").trim();
                    String name = o.optString("name", "").trim();
                    if (cid.isEmpty() || name.isEmpty()) continue;
                    libraryById.put(cid, o);

                    String rel = o.optString("release_info", "").trim();
                    String ratingStr = "";
                    if (!o.isNull("imdb_rating")) {
                        double rVal = o.optDouble("imdb_rating", 0.0);
                        if (rVal > 0.0) ratingStr = String.format(Locale.US, "%.1f", rVal);
                    }
                    StringBuilder genreSb = new StringBuilder();
                    JSONArray gArr = o.optJSONArray("genres");
                    if (gArr != null) {
                        for (int g = 0; g < Math.min(2, gArr.length()); g++) {
                            String gv = gArr.optString(g, "").trim();
                            if (!gv.isEmpty()) {
                                if (genreSb.length() > 0) genreSb.append(", ");
                                genreSb.append(gv);
                            }
                        }
                    }
                    StringBuilder metaSb = new StringBuilder();
                    if (!rel.isEmpty()) metaSb.append(rel);
                    if (!ratingStr.isEmpty()) {
                        if (metaSb.length() > 0) metaSb.append("  \u2022  ");
                        metaSb.append("IMDb ").append(ratingStr);
                    }
                    if (genreSb.length() > 0) {
                        if (metaSb.length() > 0) metaSb.append("  \u2022  ");
                        metaSb.append(genreSb);
                    }

                    String bg = optNonNull(o, "background");
                    String poster = optNonNull(o, "poster");
                    if (bg.isEmpty() && cid.startsWith("tt")) {
                        bg = "https://images.metahub.space/background/large/" + cid + "/img";
                    }
                    String logo = cid.startsWith("tt")
                            ? ("https://images.metahub.space/logo/medium/" + cid + "/img") : "";
                    String desc = optNonNull(o, "description");
                    if (desc.length() > 280) desc = desc.substring(0, 277) + "...";
                    long addedAt = o.optLong("added_at", System.currentTimeMillis() - (i * 1000L));

                    libItems.add(new SyncedLibraryStore.Item(
                            cid, ctype, name, metaSb.toString(), desc,
                            ImageLoader.upgradeImageUrl(bg, true),
                            poster, logo,
                            "stremio:///detail/" + ctype + "/" + cid,
                            HighlightsRepository.PKG_NUVIO, appName, addedAt));
                }
                Collections.sort(libItems, (a, b) -> Long.compare(b.addedAt, a.addedAt));
                libCount = libItems.size();
                SyncedLibraryStore.replaceAll(ctx, appName, HighlightsRepository.PKG_NUVIO,
                        System.currentTimeMillis(), libItems);
            }

            // Parse Watch Progress (Continue Watching) and enrich each title cleanly!
            if (wpRes != null && wpRes.code >= 200 && wpRes.code < 300 && wpRes.body != null) {
                anySuccess = true;
                JSONArray wpArr = new JSONArray(wpRes.body);
                // Deduplicate by content_id keeping the most recently watched episode/entry
                Map<String, JSONObject> latestByContent = new LinkedHashMap<>();
                for (int i = 0; i < wpArr.length(); i++) {
                    JSONObject o = wpArr.optJSONObject(i);
                    if (o == null) continue;
                    String cid = o.optString("content_id", "").trim();
                    if (cid.isEmpty()) continue;
                    long pos = o.optLong("position", 0L);
                    long dur = o.optLong("duration", 0L);
                    if (dur < 30_000L || pos < 15_000L) continue;
                    float prog = (float) pos / (float) dur;
                    if (prog >= 0.94f) continue;

                    long lw = o.optLong("last_watched", 0L);
                    JSONObject prev = latestByContent.get(cid);
                    if (prev == null || lw >= prev.optLong("last_watched", 0L)) {
                        latestByContent.put(cid, o);
                    }
                }

                List<JSONObject> sortedWp = new ArrayList<>(latestByContent.values());
                Collections.sort(sortedWp, (a, b) -> Long.compare(
                        b.optLong("last_watched", 0L), a.optLong("last_watched", 0L)));

                String appName = resolveNuvioDisplayName(ctx);
                List<ContinueWatchingStore.Item> cwItems = new ArrayList<>();
                for (int i = 0; i < Math.min(sortedWp.size(), 15); i++) {
                    JSONObject o = sortedWp.get(i);
                    String cid = o.optString("content_id", "").trim();
                    String ctype = o.optString("content_type", "movie").trim();
                    long pos = o.optLong("position", 0L);
                    long dur = o.optLong("duration", 0L);
                    long lw = o.optLong("last_watched", System.currentTimeMillis());
                    int season = o.isNull("season") ? -1 : o.optInt("season", -1);
                    int episode = o.isNull("episode") ? -1 : o.optInt("episode", -1);
                    float prog = Math.max(0.005f, Math.min(0.99f, (float) pos / (float) dur));

                    // Enrich title, 1280px backdrop, transparent logo, and episode title (7-day disk cache!)
                    JSONObject meta = fetchOrReadCachedMeta(ctx, ctype, cid);
                    JSONObject libFallback = libraryById.get(cid);

                    String title = "";
                    if (meta != null) title = optNonNull(meta, "name");
                    if (title.isEmpty() && libFallback != null) title = optNonNull(libFallback, "name");
                    if (title.isEmpty()) title = cid;

                    String bg = "";
                    if (meta != null) bg = optNonNull(meta, "background");
                    if (bg.isEmpty() && libFallback != null) bg = optNonNull(libFallback, "background");
                    if (bg.isEmpty() && cid.startsWith("tt")) {
                        bg = "https://images.metahub.space/background/large/" + cid + "/img";
                    }
                    bg = ImageLoader.upgradeImageUrl(bg, true);

                    String logo = "";
                    if (meta != null) logo = optNonNull(meta, "logo");
                    if (logo.isEmpty() && cid.startsWith("tt")) {
                        logo = "https://images.metahub.space/logo/medium/" + cid + "/img";
                    }

                    String subtitle = "";
                    if (season > 0 && episode > 0) {
                        String epTitle = findEpisodeTitle(meta, season, episode);
                        subtitle = epTitle.isEmpty()
                                ? ("S" + season + " E" + episode)
                                : ("S" + season + " E" + episode + " \u2022 " + epTitle);
                    }

                    String cwId = ContinueWatchingStore.makeId(HighlightsRepository.PKG_NUVIO, title);
                    cwItems.add(new ContinueWatchingStore.Item(
                            cwId, HighlightsRepository.PKG_NUVIO, appName, title, subtitle,
                            pos, dur, prog, "", bg,
                            "stremio:///detail/" + ctype + "/" + cid,
                            lw, true, logo, cid, ctype));
                }
                cwCount = cwItems.size();
                ContinueWatchingStore.applyExternalSync(ctx, HighlightsRepository.PKG_NUVIO, cwItems);
            }

            if (anySuccess) {
                prefs(ctx).edit()
                        .putLong(K_LAST_SYNC, System.currentTimeMillis())
                        .putInt(K_LAST_CW_COUNT, cwCount)
                        .putInt(K_LAST_LIB_COUNT, libCount)
                        .apply();
                notifyAuthChanged(ctx);
                Log.i(TAG, "On-box Nuvio Cloud Sync complete: cw=" + cwCount + ", lib=" + libCount);
                postSync(cb, true, "Synced " + cwCount + " in-progress & " + libCount + " library items");
            } else {
                int code = wpRes != null ? wpRes.code : -1;
                postSync(cb, false, "Sync failed (HTTP " + code + ")");
            }
        } catch (Throwable t) {
            Log.w(TAG, "syncNowInternal error", t);
            postSync(cb, false, "Sync error: " + t.getMessage());
        } finally {
            SYNCING.set(false);
        }
    }

    // =========================================================================
    // 5. BIDIRECTIONAL PUSH: HERO WATCH LATER -> NUVIO CLOUD LIBRARY
    // =========================================================================
    static void pushHighlightToNuvioLibraryAsync(Context ctx, HighlightsRepository.Highlight h) {
        if (h == null || !isSignedIn(ctx)) return;
        if (h.id == null || !h.id.startsWith("tt")) return;
        final Context appCtx = ctx.getApplicationContext();
        EXEC.execute(() -> {
            try {
                if (!ensureBackendDiscovered(appCtx)) return;
                SharedPreferences p = prefs(appCtx);
                String base = p.getString(K_BACKEND, DEFAULT_BACKEND);
                String anon = p.getString(K_ANON, "");

                JSONObject item = new JSONObject();
                item.put("content_id", h.id);
                item.put("content_type", "series".equalsIgnoreCase(h.type) ? "series" : "movie");
                item.put("name", h.title != null ? h.title : "");
                item.put("poster", h.posterUrl != null && !h.posterUrl.isEmpty() ? h.posterUrl : JSONObject.NULL);
                item.put("poster_shape", "POSTER");
                item.put("background", h.backgroundUrl != null && !h.backgroundUrl.isEmpty() ? h.backgroundUrl : JSONObject.NULL);
                item.put("description", h.description != null && !h.description.isEmpty() ? h.description : JSONObject.NULL);
                item.put("release_info", h.year != null && !h.year.isEmpty() ? h.year : JSONObject.NULL);
                double ratingVal = 0.0;
                try {
                    if (h.imdbRating != null && !h.imdbRating.isEmpty()) ratingVal = Double.parseDouble(h.imdbRating);
                } catch (Throwable ignored) {
                }
                item.put("imdb_rating", ratingVal > 0.0 ? ratingVal : JSONObject.NULL);
                JSONArray genresArr = new JSONArray();
                if (h.genresLine != null && !h.genresLine.isEmpty()) {
                    for (String g : h.genresLine.split(",")) {
                        String gt = g.trim();
                        if (!gt.isEmpty()) genresArr.put(gt);
                    }
                }
                item.put("genres", genresArr);
                item.put("addon_base_url", JSONObject.NULL);
                item.put("added_at", System.currentTimeMillis());

                JSONArray batch = new JSONArray();
                batch.put(item);

                JSONObject params = new JSONObject();
                params.put("p_items", batch);
                params.put("p_profile_id", 1);
                params.put("p_origin_client_id", getOrCreateClientId(appCtx));

                HttpResult r = rpcWithRefresh(appCtx, base, anon, "/rest/v1/rpc/sync_push_library_items", params.toString());
                if (r != null && r.code >= 200 && r.code < 300) {
                    Log.i(TAG, "Pushed \"" + h.title + "\" to Nuvio Cloud Library");
                    // Refresh local synced library right after push so Library reflects it immediately!
                    syncNowInternal(appCtx, true, null);
                }
            } catch (Throwable t) {
                Log.w(TAG, "pushHighlightToNuvioLibraryAsync failed", t);
            }
        });
    }

    // =========================================================================
    // HELPERS: METADATA ENRICHMENT & HTTP
    // =========================================================================
    private static JSONObject fetchOrReadCachedMeta(Context ctx, String type, String id) {
        if (id == null || id.isEmpty()) return null;
        String safeType = "series".equalsIgnoreCase(type) ? "series" : "movie";
        String key = "mntv_nuvio_meta_" + Integer.toHexString((safeType + "_" + id).hashCode()) + ".json";
        File cacheFile = new File(ctx.getCacheDir(), key);
        if (cacheFile.exists() && (System.currentTimeMillis() - cacheFile.lastModified() < 7L * 24 * 60 * 60_000L)) {
            String cached = readFile(cacheFile);
            if (cached != null && !cached.isEmpty()) {
                try {
                    return new JSONObject(cached);
                } catch (Throwable ignored) {
                }
            }
        }
        String[] urls = {
                "https://catalog.nuvio.tv/meta/" + safeType + "/" + id + ".json",
                "https://v3-cinemeta.strem.io/meta/" + safeType + "/" + id + ".json"
        };
        for (String u : urls) {
            HttpResult r = httpRequest("GET", u, null, null, null);
            if (r.code == 200 && r.body != null) {
                try {
                    JSONObject root = new JSONObject(r.body);
                    JSONObject meta = root.optJSONObject("meta");
                    if (meta != null && !meta.optString("name", "").isEmpty()) {
                        writeFile(cacheFile, meta.toString());
                        return meta;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static String findEpisodeTitle(JSONObject meta, int season, int episode) {
        if (meta == null) return "";
        JSONArray videos = meta.optJSONArray("videos");
        if (videos == null) return "";
        for (int i = 0; i < videos.length(); i++) {
            JSONObject v = videos.optJSONObject(i);
            if (v == null) continue;
            if (v.optInt("season", -1) == season && v.optInt("episode", -1) == episode) {
                String t = optNonNull(v, "name");
                if (t.isEmpty()) t = optNonNull(v, "title");
                return t;
            }
        }
        return "";
    }

    private static String resolveNuvioDisplayName(Context ctx) {
        String n = AppCatalog.resolveAppName(ctx, HighlightsRepository.PKG_NUVIO);
        if (n == null || n.isEmpty() || HighlightsRepository.PKG_NUVIO.equals(n)) return "Nuvio";
        return n;
    }

    private static String optNonNull(JSONObject o, String key) {
        if (o == null || o.isNull(key)) return "";
        String v = o.optString(key, "");
        return "null".equalsIgnoreCase(v.trim()) ? "" : v.trim();
    }

    private static HttpResult rpcWithRefresh(Context ctx, String base, String anon,
                                             String path, String jsonBody) {
        String access = prefs(ctx).getString(K_ACCESS, "");
        HttpResult r = httpRequest("POST", base + path, anon, access, jsonBody);
        if (r.code == 401 || r.code == 403) {
            if (refreshAccessToken(ctx)) {
                String fresh = prefs(ctx).getString(K_ACCESS, "");
                r = httpRequest("POST", base + path, anon, fresh, jsonBody);
            }
        }
        return r;
    }

    private static final class HttpResult {
        final int code;
        final String body;

        HttpResult(int code, String body) {
            this.code = code;
            this.body = body;
        }
    }

    private static HttpResult httpRequest(String method, String urlStr, String apiKey,
                                          String bearer, String jsonBody) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod(method);
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(12000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "MN-TV/3.6");
            conn.setRequestProperty("Accept", "application/json");
            if (apiKey != null && !apiKey.isEmpty()) {
                conn.setRequestProperty("apikey", apiKey);
            }
            if (bearer != null && !bearer.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + bearer);
            } else if (apiKey != null && !apiKey.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + apiKey);
            }
            if (jsonBody != null && ("POST".equals(method) || "PUT".equals(method))) {
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(bytes);
                }
            }
            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
            String resp = "";
            if (is != null) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
                resp = baos.toString(StandardCharsets.UTF_8.name());
                is.close();
            }
            return new HttpResult(code, resp);
        } catch (Throwable t) {
            return new HttpResult(-1, t.getMessage());
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readFile(File f) {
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

    private static void writeFile(File f, String content) {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(content.getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {
        }
    }

    private static void postSync(SyncCallback cb, boolean ok, String msg) {
        if (cb != null) MAIN.post(() -> cb.onComplete(ok, msg));
    }

    private static void postStart(TvLoginStartCallback cb, TvLoginSession s, String err) {
        if (cb != null) MAIN.post(() -> cb.onStarted(s, err));
    }

    private static void postPoll(TvLoginPollCallback cb, String status, String msg) {
        if (cb != null) MAIN.post(() -> cb.onResult(status, msg));
    }
}
