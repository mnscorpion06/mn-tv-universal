package com.boxhome.launcher;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Real-time Continue Watching tracker using official Android MediaSessionManager + NotificationListenerService.
 * Captures exact movie/video titles, artwork, and playback progress across Stremio, SmartTube, Plex,
 * Kodi, VLC, Netflix, and any future media app automatically.
 */
public class MediaTrackerService extends NotificationListenerService {

    private static final long POLL_INTERVAL_MS = 10_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Map<MediaController, MediaController.Callback> tracked = new HashMap<>();
    private MediaSessionManager sessionManager;
    private ComponentName listenerComponent;

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener =
            this::syncControllers;

    private final Runnable periodicSnapshot = new Runnable() {
        @Override
        public void run() {
            for (MediaController ctrl : tracked.keySet()) {
                captureController(ctrl);
            }
            handler.postDelayed(this, POLL_INTERVAL_MS);
        }
    };

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        startTracking();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        listenerComponent = new ComponentName(this, MediaTrackerService.class);
        sessionManager = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
        startTracking();
    }

    private void startTracking() {
        if (sessionManager == null) return;
        try {
            sessionManager.removeOnActiveSessionsChangedListener(sessionsListener);
            sessionManager.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent, handler);
            syncControllers(sessionManager.getActiveSessions(listenerComponent));
        } catch (SecurityException ignored) {
            // Notification listener permission not yet granted
        }
        handler.removeCallbacks(periodicSnapshot);
        handler.postDelayed(periodicSnapshot, POLL_INTERVAL_MS);
    }

    private void syncControllers(List<MediaController> active) {
        Set<MediaController> current = new HashSet<>();
        if (active != null) current.addAll(active);

        // Unregister ended sessions after one final capture
        Set<MediaController> existing = new HashSet<>(tracked.keySet());
        for (MediaController old : existing) {
            if (!current.contains(old)) {
                captureController(old);
                MediaController.Callback cb = tracked.remove(old);
                if (cb != null) {
                    try {
                        old.unregisterCallback(cb);
                    } catch (RuntimeException ignored) {
                    }
                }
            }
        }

        // Register callbacks for new sessions
        for (MediaController ctrl : current) {
            if (tracked.containsKey(ctrl)) continue;
            MediaController.Callback cb = new MediaController.Callback() {
                @Override
                public void onMetadataChanged(MediaMetadata metadata) {
                    captureController(ctrl);
                }

                @Override
                public void onPlaybackStateChanged(PlaybackState state) {
                    captureController(ctrl);
                }

                @Override
                public void onSessionDestroyed() {
                    captureController(ctrl);
                }
            };
            try {
                ctrl.registerCallback(cb, handler);
                tracked.put(ctrl, cb);
                captureController(ctrl);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void captureController(MediaController ctrl) {
        if (ctrl == null) return;
        String pkg = ctrl.getPackageName();
        if (shouldIgnorePackage(pkg)) return;

        MediaMetadata meta = ctrl.getMetadata();
        if (meta == null) return;

        String title = firstNonEmpty(
                meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                meta.getString(MediaMetadata.METADATA_KEY_TITLE));
        if (title.isEmpty()) return;

        String subtitle = firstNonEmpty(
                meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
                meta.getString(MediaMetadata.METADATA_KEY_ARTIST),
                meta.getString(MediaMetadata.METADATA_KEY_ALBUM));

        long duration = meta.getLong(MediaMetadata.METADATA_KEY_DURATION);
        PlaybackState state = ctrl.getPlaybackState();
        long position = computePosition(state, duration);

        // Ignore error/empty states; capture as soon as playback starts or pauses
        if (state != null) {
            int st = state.getState();
            if (st == PlaybackState.STATE_NONE || st == PlaybackState.STATE_ERROR) return;
            if (st == PlaybackState.STATE_STOPPED && position < 2_000L) return;
        }
        if (duration > 0 && position < 1_000L) {
            if (state == null || state.getState() != PlaybackState.STATE_PLAYING) return;
        }

        float progress = (duration > 0)
                ? Math.max(0.03f, Math.min(1.0f, (float) position / duration))
                : 0.15f;

        String id = ContinueWatchingStore.makeId(pkg, title);

        Bitmap art = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (art == null) art = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        String thumbPath = (art != null) ? ContinueWatchingStore.saveThumbnail(this, id, art) : "";

        String artUri = firstNonEmpty(
                meta.getString(MediaMetadata.METADATA_KEY_ART_URI),
                meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI),
                meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI));

        String mediaUri = meta.getString(MediaMetadata.METADATA_KEY_MEDIA_URI);
        if (mediaUri == null) mediaUri = "";

        String appName = AppCatalog.resolveAppName(this, pkg);
        ContinueWatchingStore.upsert(this, new ContinueWatchingStore.Item(
                id, pkg, appName, title, subtitle, position, duration, progress,
                thumbPath, artUri, mediaUri, System.currentTimeMillis()));
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null) return;
        String pkg = sbn.getPackageName();
        if (shouldIgnorePackage(pkg)) return;
        Notification n = sbn.getNotification();
        if (n == null || n.extras == null) return;
        // Fallback only for media-style notifications
        boolean isMedia = Notification.CATEGORY_TRANSPORT.equals(n.category)
                || n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION);
        if (!isMedia) return;

        CharSequence rawTitle = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        if (rawTitle == null || rawTitle.toString().trim().isEmpty()) return;
        String title = rawTitle.toString().trim();
        CharSequence rawSub = n.extras.getCharSequence(Notification.EXTRA_TEXT);
        String sub = rawSub != null ? rawSub.toString().trim() : "";

        String id = ContinueWatchingStore.makeId(pkg, title);
        String appName = AppCatalog.resolveAppName(this, pkg);
        ContinueWatchingStore.upsert(this, new ContinueWatchingStore.Item(
                id, pkg, appName, title, sub, 0L, 0L, 0.20f,
                "", "", "", System.currentTimeMillis()));
    }

    private long computePosition(PlaybackState state, long duration) {
        if (state == null) return 0L;
        long pos = Math.max(0L, state.getPosition());
        if (state.getState() == PlaybackState.STATE_PLAYING && state.getLastPositionUpdateTime() > 0) {
            long elapsed = Math.max(0L, SystemClock.elapsedRealtime() - state.getLastPositionUpdateTime());
            float speed = state.getPlaybackSpeed() > 0 ? state.getPlaybackSpeed() : 1.0f;
            pos += Math.round(elapsed * speed);
        }
        if (duration > 0 && pos > duration) pos = duration;
        return pos;
    }

    private boolean shouldIgnorePackage(String pkg) {
        return pkg == null || pkg.isEmpty()
                || pkg.equals(getPackageName())
                || pkg.equals("com.android.systemui")
                || pkg.equals("android");
    }

    private static String firstNonEmpty(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (sessionManager != null) {
            try {
                sessionManager.removeOnActiveSessionsChangedListener(sessionsListener);
            } catch (RuntimeException ignored) {
            }
        }
        for (Map.Entry<MediaController, MediaController.Callback> e : tracked.entrySet()) {
            try {
                e.getKey().unregisterCallback(e.getValue());
            } catch (RuntimeException ignored) {
            }
        }
        tracked.clear();
        super.onDestroy();
    }
}
