package com.boxhome.launcher;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;
import android.util.Log;

/**
 * Low-latency HDMI-audible tactile navigation sound engine modeled after MN TV Prototype C + tvOS limit thud.
 * Uses USAGE_MEDIA / CONTENT_TYPE_MUSIC so sounds always play crisply over TV HDMI speakers
 * (unlike USAGE_ASSISTANCE_SONIFICATION which many Android TV boxes mute on STREAM_SYSTEM).
 */
final class NavSoundPlayer {

    private static final String TAG = "MNTV_SFX";

    private final Context appCtx;
    private SoundPool pool;
    private int moveId;
    private int tabId;
    private int selectId;
    private int limitId;
    private int bootId;
    private boolean moveLoaded;
    private boolean tabLoaded;
    private boolean selectLoaded;
    private boolean limitLoaded;
    private boolean bootLoaded;
    private boolean pendingBootChime;
    private long lastMoveMs;
    private long lastTabMs;
    private long lastSelectMs;
    private long lastLimitMs;

    NavSoundPlayer(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build();
            pool = new SoundPool.Builder()
                    .setMaxStreams(6)
                    .setAudioAttributes(attrs)
                    .build();
            pool.setOnLoadCompleteListener((sp, sampleId, status) -> {
                if (status != 0) {
                    Log.w(TAG, "Sound load failed sample=" + sampleId + " status=" + status);
                    return;
                }
                if (sampleId == moveId) moveLoaded = true;
                else if (sampleId == tabId) tabLoaded = true;
                else if (sampleId == selectId) selectLoaded = true;
                else if (sampleId == limitId) limitLoaded = true;
                else if (sampleId == bootId && bootId != 0) {
                    bootLoaded = true;
                    if (pendingBootChime) {
                        pendingBootChime = false;
                        playBootChime();
                    }
                }
            });
            moveId = pool.load(appCtx, R.raw.sfx_nav_move, 1);
            tabId = pool.load(appCtx, R.raw.sfx_nav_tab, 1);
            selectId = pool.load(appCtx, R.raw.sfx_nav_select, 1);
            limitId = pool.load(appCtx, R.raw.sfx_nav_limit, 1);
            bootId = pool.load(appCtx, R.raw.sfx_boot_welcome, 1);
        } catch (Throwable t) {
            Log.w(TAG, "SoundPool init error", t);
            pool = null;
        }
    }

    void playMove() {
        if (pool == null || !moveLoaded || moveId == 0 || !LauncherPrefs.isNavSoundsEnabled(appCtx)) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastMoveMs < 38L || now - lastTabMs < 85L || now - lastLimitMs < 90L) return;
        lastMoveMs = now;
        try {
            pool.play(moveId, 0.80f, 0.80f, 1, 0, 1.0f);
        } catch (Throwable ignored) {
        }
    }

    void playTab() {
        if (pool == null || !tabLoaded || tabId == 0 || !LauncherPrefs.isNavSoundsEnabled(appCtx)) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastTabMs < 75L) return;
        lastTabMs = now;
        try {
            pool.play(tabId, 0.92f, 0.92f, 2, 0, 1.0f);
        } catch (Throwable ignored) {
        }
    }

    void playSelect() {
        if (pool == null || !selectLoaded || selectId == 0 || !LauncherPrefs.isNavSoundsEnabled(appCtx)) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastSelectMs < 60L) return;
        lastSelectMs = now;
        try {
            pool.play(selectId, 0.88f, 0.88f, 2, 0, 1.0f);
        } catch (Throwable ignored) {
        }
    }

    void playLimit() {
        if (pool == null || !limitLoaded || limitId == 0 || !LauncherPrefs.isNavSoundsEnabled(appCtx)) return;
        long now = SystemClock.uptimeMillis();
        if (now - lastLimitMs < 110L) return;
        lastLimitMs = now;
        try {
            pool.play(limitId, 0.85f, 0.85f, 2, 0, 1.0f);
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
            pool.play(bootId, 0.90f, 0.90f, 3, 0, 1.0f);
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
