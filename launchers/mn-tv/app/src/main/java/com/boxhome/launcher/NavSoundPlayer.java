package com.boxhome.launcher;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;

/**
 * Low-latency tactile navigation sound engine modeled after MN TV Prototype C.
 * Uses Android SoundPool with gentle debounce so rapid D-pad movement stays smooth and crisp.
 */
final class NavSoundPlayer {

    private final Context appCtx;
    private SoundPool pool;
    private int moveId;
    private int tabId;
    private int selectId;
    private int bootId;
    private boolean ready;
    private boolean bootLoaded;
    private boolean pendingBootChime;
    private long lastMoveMs;
    private long lastTabMs;

    NavSoundPlayer(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build();
            pool = new SoundPool.Builder()
                    .setMaxStreams(4)
                    .setAudioAttributes(attrs)
                    .build();
            pool.setOnLoadCompleteListener((sp, sampleId, status) -> {
                if (status == 0) {
                    ready = true;
                    if (sampleId == bootId && bootId != 0) {
                        bootLoaded = true;
                        if (pendingBootChime) {
                            pendingBootChime = false;
                            playBootChime();
                        }
                    }
                }
            });
            moveId = pool.load(appCtx, R.raw.sfx_nav_move, 1);
            tabId = pool.load(appCtx, R.raw.sfx_nav_tab, 1);
            selectId = pool.load(appCtx, R.raw.sfx_nav_select, 1);
            bootId = pool.load(appCtx, R.raw.sfx_boot_welcome, 1);
        } catch (Throwable ignored) {
            pool = null;
        }
    }

    void playMove() {
        if (pool == null || !ready || moveId == 0 || !LauncherPrefs.isNavSoundsEnabled(appCtx)) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastMoveMs < 42L) return;
        lastMoveMs = now;
        try {
            pool.play(moveId, 0.45f, 0.45f, 1, 0, 1.0f);
        } catch (Throwable ignored) {
        }
    }

    void playTab() {
        if (pool == null || !ready || tabId == 0 || !LauncherPrefs.isNavSoundsEnabled(appCtx)) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastTabMs < 90L) return;
        lastTabMs = now;
        try {
            pool.play(tabId, 0.52f, 0.52f, 1, 0, 1.0f);
        } catch (Throwable ignored) {
        }
    }

    void playSelect() {
        if (pool == null || !ready || selectId == 0 || !LauncherPrefs.isNavSoundsEnabled(appCtx)) return;
        try {
            pool.play(selectId, 0.56f, 0.56f, 1, 0, 1.0f);
        } catch (Throwable ignored) {
        }
    }

    void playBootChime() {
        if (pool == null || bootId == 0 || !LauncherPrefs.isNavSoundsEnabled(appCtx)) return;
        if (!bootLoaded) {
            pendingBootChime = true;
            return;
        }
        try {
            pool.play(bootId, 0.68f, 0.68f, 2, 0, 1.0f);
        } catch (Throwable ignored) {
        }
    }

    void release() {
        if (pool != null) {
            try {
                pool.release();
            } catch (Throwable ignored) {
            }
            pool = null;
        }
    }
}
