package com.boxhome.launcher;

import android.content.Context;
import android.content.Intent;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Persists a synced media library (e.g., from Nuvio Sync or another companion bridge)
 * so the user's movies and TV series appear directly inside MN TV's Library tab
 * and launch straight into the installed media player.
 */
final class SyncedLibraryStore {

    static final String ACTION_UPDATED = "com.boxhome.launcher.ACTION_SYNCED_LIB_UPDATED";
    private static final String TAG = "MNTV.SyncedLib";
    private static final String FILE_NAME = "synced_library.json";
    private static final int MAX_ITEMS = 120;

    static final class Snapshot {
        final String sourceName;
        final String targetPackage;
        final long syncedAt;
        final List<Item> items;

        Snapshot(String sourceName, String targetPackage, long syncedAt, List<Item> items) {
            this.sourceName = sourceName;
            this.targetPackage = targetPackage;
            this.syncedAt = syncedAt;
            this.items = items;
        }
    }

    static final class Item {
        final String id;
        final String type; // movie or series
        final String title;
        final String metaLine;
        final String description;
        final String backgroundUrl;
        final String posterUrl;
        final String logoUrl;
        final String deepLinkUri;
        final String targetPackage;
        final String sourceName;
        final long addedAt;

        Item(String id, String type, String title, String metaLine, String description,
             String backgroundUrl, String posterUrl, String logoUrl,
             String deepLinkUri, String targetPackage, String sourceName, long addedAt) {
            this.id = id;
            this.type = type;
            this.title = title;
            this.metaLine = metaLine;
            this.description = description;
            this.backgroundUrl = backgroundUrl;
            this.posterUrl = posterUrl;
            this.logoUrl = logoUrl;
            this.deepLinkUri = deepLinkUri;
            this.targetPackage = targetPackage;
            this.sourceName = sourceName;
            this.addedAt = addedAt;
        }
    }

    static synchronized Snapshot getSnapshot(Context ctx) {
        Snapshot snap = readLocal(ctx);
        if (snap == null || snap.items.isEmpty()) {
            return new Snapshot("", "", 0L, Collections.emptyList());
        }
        // Auto-hide synced library if its target media app was uninstalled for 100% OS consistency
        if (snap.targetPackage != null && !snap.targetPackage.isEmpty()
                && !isPackageInstalled(ctx, snap.targetPackage)) {
            return new Snapshot(snap.sourceName, snap.targetPackage, snap.syncedAt, Collections.emptyList());
        }
        return snap;
    }

    static synchronized void replaceAll(Context ctx, String sourceName, String targetPackage,
                                        long syncedAt, List<Item> incoming) {
        List<Item> clean = new ArrayList<>();
        if (incoming != null) {
            for (Item it : incoming) {
                if (it == null || it.title == null || it.title.trim().isEmpty()) continue;
                clean.add(it);
                if (clean.size() >= MAX_ITEMS) break;
            }
        }
        String src = (sourceName != null && !sourceName.trim().isEmpty()) ? sourceName.trim() : "Synced";
        String pkg = targetPackage != null ? targetPackage.trim() : "";
        long ts = syncedAt > 0L ? syncedAt : System.currentTimeMillis();
        writeLocal(ctx, new Snapshot(src, pkg, ts, clean));
        notifyChanged(ctx);
    }

    static HighlightsRepository.Highlight toHighlight(Context ctx, Item it) {
        String bestPkg = HighlightsRepository.resolvePreferredMediaPkg(ctx, it.targetPackage);
        String badge = (it.sourceName != null && !it.sourceName.isEmpty())
                ? (it.sourceName + " Library") : "Library";
        return new HighlightsRepository.Highlight(
                it.id,
                it.type != null && !it.type.isEmpty() ? it.type : "movie",
                badge,
                it.title,
                it.description != null && !it.description.isEmpty()
                        ? it.description : "Open to view details and stream.",
                "", "", "", "",
                it.metaLine != null ? it.metaLine : "",
                "",
                it.backgroundUrl != null ? it.backgroundUrl : "",
                it.posterUrl != null ? it.posterUrl : "",
                it.logoUrl != null ? it.logoUrl : "",
                "",
                it.deepLinkUri != null ? it.deepLinkUri : "",
                "",
                bestPkg);
    }

    static String formatSyncBadge(Context ctx) {
        Snapshot snap = getSnapshot(ctx);
        if (snap.syncedAt <= 0L || snap.items.isEmpty()) return "";
        String t = new SimpleDateFormat("h:mm a", Locale.US).format(new Date(snap.syncedAt));
        return snap.sourceName + " Sync: Live (" + snap.items.size() + " library  •  " + t + ")";
    }

    private static boolean isPackageInstalled(Context ctx, String pkg) {
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void notifyChanged(Context ctx) {
        try {
            Intent i = new Intent(ACTION_UPDATED);
            i.setPackage(ctx.getPackageName());
            ctx.sendBroadcast(i);
        } catch (RuntimeException ignored) {
        }
    }

    private static Snapshot readLocal(Context ctx) {
        File file = new File(ctx.getFilesDir(), FILE_NAME);
        if (!file.exists()) return null;
        try (FileInputStream fis = new FileInputStream(file)) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fis.read(buf)) != -1) baos.write(buf, 0, n);
            JSONObject root = new JSONObject(baos.toString(StandardCharsets.UTF_8.name()));
            String sourceName = root.optString("sourceName", "Synced");
            String targetPkg = root.optString("targetPackage", "");
            long syncedAt = root.optLong("syncedAt", 0L);
            JSONArray arr = root.optJSONArray("items");
            List<Item> items = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o == null) continue;
                    String title = o.optString("title", "");
                    if (title.isEmpty()) continue;
                    items.add(new Item(
                            o.optString("id", title.toLowerCase(Locale.US)),
                            o.optString("type", "movie"),
                            title,
                            o.optString("metaLine", ""),
                            o.optString("description", ""),
                            o.optString("backgroundUrl", ""),
                            o.optString("posterUrl", ""),
                            o.optString("logoUrl", ""),
                            o.optString("deepLinkUri", ""),
                            o.optString("targetPackage", targetPkg),
                            o.optString("sourceName", sourceName),
                            o.optLong("addedAt", 0L)
                    ));
                }
            }
            return new Snapshot(sourceName, targetPkg, syncedAt, items);
        } catch (Throwable t) {
            Log.w(TAG, "readLocal failed", t);
            return null;
        }
    }

    private static void writeLocal(Context ctx, Snapshot snap) {
        try {
            JSONObject root = new JSONObject();
            root.put("sourceName", snap.sourceName);
            root.put("targetPackage", snap.targetPackage);
            root.put("syncedAt", snap.syncedAt);
            JSONArray arr = new JSONArray();
            for (Item it : snap.items) {
                JSONObject o = new JSONObject();
                o.put("id", it.id);
                o.put("type", it.type);
                o.put("title", it.title);
                o.put("metaLine", it.metaLine);
                o.put("description", it.description);
                o.put("backgroundUrl", it.backgroundUrl);
                o.put("posterUrl", it.posterUrl);
                o.put("logoUrl", it.logoUrl);
                o.put("deepLinkUri", it.deepLinkUri);
                o.put("targetPackage", it.targetPackage);
                o.put("sourceName", it.sourceName);
                o.put("addedAt", it.addedAt);
                arr.put(o);
            }
            root.put("items", arr);
            File file = new File(ctx.getFilesDir(), FILE_NAME);
            try (FileOutputStream fos = new FileOutputStream(file)) {
                fos.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable t) {
            Log.w(TAG, "writeLocal failed", t);
        }
    }
}
