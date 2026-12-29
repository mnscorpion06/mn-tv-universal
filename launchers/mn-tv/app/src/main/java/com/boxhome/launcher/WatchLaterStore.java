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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Persists the user's "Watch Later" list (added from the Hero Banner bookmark button)
 * for display and quick playback inside the Library section.
 */
final class WatchLaterStore {

    static final String ACTION_UPDATED = "com.boxhome.launcher.ACTION_WL_UPDATED";
    private static final String TAG = "MNTV.WL";
    private static final String FILE_NAME = "watch_later.json";
    private static final int MAX_ITEMS = 60;

    static final class Item {
        final String id;
        final String type;
        final String title;
        final String metaLine;
        final String description;
        final String backgroundUrl;
        final String posterUrl;
        final String logoUrl;
        final String stremioUri;
        final String trailerYtId;
        final String targetPackage;
        final long addedAt;

        Item(String id, String type, String title, String metaLine, String description,
             String backgroundUrl, String posterUrl, String logoUrl,
             String stremioUri, String trailerYtId, String targetPackage, long addedAt) {
            this.id = id;
            this.type = type;
            this.title = title;
            this.metaLine = metaLine;
            this.description = description;
            this.backgroundUrl = backgroundUrl;
            this.posterUrl = posterUrl;
            this.logoUrl = logoUrl;
            this.stremioUri = stremioUri;
            this.trailerYtId = trailerYtId;
            this.targetPackage = targetPackage;
            this.addedAt = addedAt;
        }
    }

    static synchronized List<Item> getAll(Context ctx) {
        List<Item> out = readLocal(ctx);
        Collections.sort(out, (a, b) -> Long.compare(b.addedAt, a.addedAt));
        return out;
    }

    static synchronized boolean contains(Context ctx, String id) {
        if (id == null || id.isEmpty()) return false;
        for (Item it : readLocal(ctx)) {
            if (id.equals(it.id)) return true;
        }
        return false;
    }

    /**
     * Toggles a highlight inside Watch Later.
     * @return true if added, false if removed.
     */
    static synchronized boolean toggle(Context ctx, HighlightsRepository.Highlight h) {
        if (h == null || h.title == null || h.title.trim().isEmpty() || "fallback".equals(h.type)) {
            return false;
        }
        String key = (h.id != null && !h.id.isEmpty()) ? h.id : h.title.trim().toLowerCase(java.util.Locale.ROOT);
        List<Item> list = readLocal(ctx);
        List<Item> next = new ArrayList<>();
        boolean existed = false;
        for (Item it : list) {
            if (key.equals(it.id)) {
                existed = true;
            } else {
                next.add(it);
            }
        }
        if (!existed) {
            String bestPkg = HighlightsRepository.resolvePreferredMediaPkg(ctx, h.targetPackage);
            next.add(0, new Item(
                    key,
                    h.type != null ? h.type : "movie",
                    h.title.trim(),
                    h.metaLine != null ? h.metaLine : "",
                    h.description != null ? h.description : "",
                    h.backgroundUrl != null ? h.backgroundUrl : "",
                    h.posterUrl != null ? h.posterUrl : "",
                    h.logoUrl != null ? h.logoUrl : "",
                    h.stremioUri != null ? h.stremioUri : "",
                    h.trailerYtId != null ? h.trailerYtId : "",
                    bestPkg,
                    System.currentTimeMillis()
            ));
            while (next.size() > MAX_ITEMS) next.remove(next.size() - 1);
        }
        writeLocal(ctx, next);
        notifyChanged(ctx);
        return !existed;
    }

    static synchronized void remove(Context ctx, String id) {
        if (id == null || id.isEmpty()) return;
        List<Item> list = readLocal(ctx);
        List<Item> next = new ArrayList<>();
        for (Item it : list) {
            if (!id.equals(it.id)) next.add(it);
        }
        writeLocal(ctx, next);
        notifyChanged(ctx);
    }

    static synchronized void clearAll(Context ctx) {
        writeLocal(ctx, Collections.emptyList());
        notifyChanged(ctx);
    }

    static HighlightsRepository.Highlight toHighlight(Context ctx, Item it) {
        String bestPkg = HighlightsRepository.resolvePreferredMediaPkg(ctx, it.targetPackage);
        return new HighlightsRepository.Highlight(
                it.id, it.type, "Watch Later", it.title, it.description,
                "", "", "", "", it.metaLine, "",
                it.backgroundUrl, it.posterUrl, it.logoUrl, "",
                it.stremioUri, it.trailerYtId, bestPkg);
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
                if (title.isEmpty()) continue;
                out.add(new Item(
                        o.optString("id", title.toLowerCase(java.util.Locale.ROOT)),
                        o.optString("type", "movie"),
                        title,
                        o.optString("metaLine", ""),
                        o.optString("description", ""),
                        o.optString("backgroundUrl", ""),
                        o.optString("posterUrl", ""),
                        o.optString("logoUrl", ""),
                        o.optString("stremioUri", ""),
                        o.optString("trailerYtId", ""),
                        o.optString("targetPackage", ""),
                        o.optLong("addedAt", 0L)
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
                o.put("type", it.type);
                o.put("title", it.title);
                o.put("metaLine", it.metaLine);
                o.put("description", it.description);
                o.put("backgroundUrl", it.backgroundUrl);
                o.put("posterUrl", it.posterUrl);
                o.put("logoUrl", it.logoUrl);
                o.put("stremioUri", it.stremioUri);
                o.put("trailerYtId", it.trailerYtId);
                o.put("targetPackage", it.targetPackage);
                o.put("addedAt", it.addedAt);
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
}
