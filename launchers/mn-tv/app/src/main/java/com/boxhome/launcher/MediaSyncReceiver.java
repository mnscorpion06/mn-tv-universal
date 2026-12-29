package com.boxhome.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Universal real-time companion sync receiver for MN TV.
 * Ingests sanitized non-secret Continue Watching & Library metadata from
 * app-specific external storage (Android/data/com.boxhome.launcher/files/media_sync.json)
 * whenever triggered by ACTION_MEDIA_SYNC or on launcher resume.
 */
public class MediaSyncReceiver extends BroadcastReceiver {

    static final String ACTION_MEDIA_SYNC = "com.boxhome.launcher.ACTION_MEDIA_SYNC";
    private static final String TAG = "MNTV.Sync";
    private static final String SYNC_FILE = "media_sync.json";
    private static final String PREFS = "mntv_prefs";
    private static final String KEY_LAST_MTIME = "media_sync_last_mtime";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (!ACTION_MEDIA_SYNC.equals(intent.getAction())) return;
        ingestFile(context.getApplicationContext(), true);
    }

    /**
     * Lightweight timestamp check called on launcher startup/resume so sync updates pushed
     * while MN TV was sleeping or in the background appear immediately.
     */
    static void ingestIfNewer(Context ctx) {
        if (ctx == null) return;
        ingestFile(ctx.getApplicationContext(), false);
    }

    static synchronized boolean ingestFile(Context ctx, boolean force) {
        try {
            if (!MnTvApplication.isUserUnlockedCompat(ctx)) return false;
            File extDir = ctx.getExternalFilesDir(null);
            if (extDir == null) return false;
            File file = new File(extDir, SYNC_FILE);
            if (!file.exists() || !file.isFile() || file.length() <= 2L) return false;

            long mtime = file.lastModified();
            SharedPreferences prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            long lastMtime = prefs.getLong(KEY_LAST_MTIME, 0L);
            if (!force && mtime > 0L && mtime == lastMtime) return false;

            String json;
            try (FileInputStream fis = new FileInputStream(file)) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = fis.read(buf)) != -1) baos.write(buf, 0, n);
                json = baos.toString(StandardCharsets.UTF_8.name());
            }
            if (json == null || json.trim().isEmpty()) return false;

            JSONObject root = new JSONObject(json);
            String sourceName = root.optString("sourceName", "Nuvio").trim();
            String targetPkg = root.optString("targetPackage", "").trim();
            if (targetPkg.isEmpty()) return false;
            long syncedAt = root.optLong("syncedAt", System.currentTimeMillis());

            // Resolve display name cleanly from installed package if available
            String resolvedAppName = AppCatalog.resolveAppName(ctx, targetPkg);
            if (resolvedAppName == null || resolvedAppName.isEmpty() || resolvedAppName.equals(targetPkg)) {
                resolvedAppName = sourceName.isEmpty() ? targetPkg : sourceName;
            }

            // 1. Ingest Continue Watching entries
            JSONArray cwArr = root.optJSONArray("continueWatching");
            if (cwArr != null) {
                List<ContinueWatchingStore.Item> incomingCw = new ArrayList<>(cwArr.length());
                for (int i = 0; i < cwArr.length(); i++) {
                    JSONObject o = cwArr.optJSONObject(i);
                    if (o == null) continue;
                    String title = o.optString("title", "").trim();
                    if (title.isEmpty()) continue;
                    String subtitle = o.optString("subtitle", "").trim();
                    long posMs = o.optLong("positionMs", 0L);
                    long durMs = o.optLong("durationMs", 0L);
                    if (durMs < 30_000L || posMs < 15_000L) continue;
                    float prog = Math.max(0.005f, Math.min(1.0f, (float) posMs / (float) durMs));
                    if (prog >= 0.94f) continue;

                    String mediaId = o.optString("id", "").trim();
                    String mediaType = o.optString("type", "").trim();
                    String bgUrl = o.optString("backgroundUrl", "").trim();
                    String posterUrl = o.optString("posterUrl", "").trim();
                    String logoUrl = o.optString("logoUrl", "").trim();
                    String bestArt = !bgUrl.isEmpty() ? bgUrl : posterUrl;
                    String deepLink = o.optString("deepLinkUri", "").trim();
                    long updatedAt = o.optLong("updatedAt", syncedAt);

                    String cwId = ContinueWatchingStore.makeId(targetPkg, title);
                    incomingCw.add(new ContinueWatchingStore.Item(
                            cwId, targetPkg, resolvedAppName, title, subtitle,
                            posMs, durMs, prog, "", bestArt, deepLink, updatedAt, true,
                            logoUrl, mediaId, mediaType));
                }
                ContinueWatchingStore.applyExternalSync(ctx, targetPkg, incomingCw);
            }

            // 2. Ingest Synced Library entries
            JSONArray libArr = root.optJSONArray("library");
            if (libArr != null) {
                List<SyncedLibraryStore.Item> incomingLib = new ArrayList<>(libArr.length());
                for (int i = 0; i < libArr.length(); i++) {
                    JSONObject o = libArr.optJSONObject(i);
                    if (o == null) continue;
                    String title = o.optString("title", "").trim();
                    if (title.isEmpty()) continue;
                    String id = o.optString("id", "").trim();
                    if (id.isEmpty()) id = title.toLowerCase(java.util.Locale.US);
                    String type = o.optString("type", "movie").trim();
                    String metaLine = o.optString("metaLine", "").trim();
                    String desc = o.optString("description", "").trim();
                    String bgUrl = o.optString("backgroundUrl", "").trim();
                    String posterUrl = o.optString("posterUrl", "").trim();
                    String logoUrl = o.optString("logoUrl", "").trim();
                    String deepLink = o.optString("deepLinkUri", "").trim();
                    long addedAt = o.optLong("addedAt", syncedAt);

                    incomingLib.add(new SyncedLibraryStore.Item(
                            id, type, title, metaLine, desc,
                            bgUrl, posterUrl, logoUrl, deepLink,
                            targetPkg, resolvedAppName, addedAt));
                }
                SyncedLibraryStore.replaceAll(ctx, resolvedAppName, targetPkg, syncedAt, incomingLib);
            }

            prefs.edit().putLong(KEY_LAST_MTIME, mtime).apply();
            Log.i(TAG, "Ingested real-time sync for " + resolvedAppName
                    + " (cw=" + (cwArr != null ? cwArr.length() : 0)
                    + ", lib=" + (libArr != null ? libArr.length() : 0) + ")");
            return true;
        } catch (Throwable t) {
            Log.w(TAG, "ingestFile failed", t);
            return false;
        }
    }
}
