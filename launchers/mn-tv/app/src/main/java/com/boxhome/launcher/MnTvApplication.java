package com.boxhome.launcher;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.UserManager;

import java.io.File;
import java.util.Locale;

/**
 * Direct-Boot-safe Application class so MN TV can start IMMEDIATELY on boot
 * across ALL Android TV, Google TV, Fire TV, and AOSP firmware (including FBE-encrypted devices)
 * without ever crashing or waiting in the stock OEM launcher.
 */
public final class MnTvApplication extends Application {

    static boolean isUserUnlockedCompat(Context ctx) {
        if (Build.VERSION.SDK_INT < 24 || ctx == null) return true;
        try {
            UserManager um = ctx.getSystemService(UserManager.class);
            return um == null || um.isUserUnlocked();
        } catch (Throwable ignored) {
            return true;
        }
    }

    /**
     * Auto-detects the TV box / Smart TV firmware family cleanly on-device (zero root / zero ADB).
     */
    static String detectFirmwareFamily(Context ctx) {
        String mfr = safeLower(Build.MANUFACTURER);
        String brand = safeLower(Build.BRAND);
        String model = safeLower(Build.MODEL);
        String hw = safeLower(Build.HARDWARE) + " " + safeLower(Build.BOARD) + " " + safeLower(Build.DEVICE);
        if (mfr.contains("amazon") || brand.contains("amazon") || model.startsWith("aft")) {
            return "Amazon Fire TV";
        }
        if (hasPkg(ctx, "com.google.android.apps.tv.launcherx")) {
            return "Google TV";
        }
        if (mfr.contains("nvidia") || brand.contains("nvidia")) {
            return "NVIDIA Shield Android TV";
        }
        if (mfr.contains("sony") || brand.contains("sony")) {
            return "Sony Bravia Android TV";
        }
        if (mfr.contains("xiaomi") || brand.contains("xiaomi") || brand.contains("mi")) {
            return "Xiaomi / Mi TV";
        }
        if (mfr.contains("tcl") || mfr.contains("hisense") || mfr.contains("philips")
                || mfr.contains("tpvision") || mfr.contains("panasonic") || mfr.contains("sharp")) {
            return Build.MANUFACTURER + " Smart TV";
        }
        if (hw.contains("rk3") || hw.contains("rockchip")) {
            return "Rockchip Android TV Box";
        }
        if (hw.contains("amlogic") || hw.contains("meson") || hw.contains("g12") || hw.contains("s905") || hw.contains("s922")) {
            return "Amlogic Android TV Box";
        }
        if (hw.contains("sun50i") || hw.contains("sun8i") || hw.contains("allwinner") || hw.contains("h616") || hw.contains("h313")) {
            return "Allwinner Android TV Box";
        }
        if (hasPkg(ctx, "com.google.android.tvlauncher")) {
            return "Android TV";
        }
        return "Universal Android TV";
    }

    private static boolean hasPkg(Context ctx, String pkg) {
        if (ctx == null) return false;
        try {
            ctx.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String safeLower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    @Override
    public SharedPreferences getSharedPreferences(String name, int mode) {
        if (Build.VERSION.SDK_INT >= 24 && !isUserUnlockedCompat(this)) {
            return createDeviceProtectedStorageContext().getSharedPreferences(name, mode);
        }
        return super.getSharedPreferences(name, mode);
    }

    @Override
    public File getCacheDir() {
        if (Build.VERSION.SDK_INT >= 24 && !isUserUnlockedCompat(this)) {
            return createDeviceProtectedStorageContext().getCacheDir();
        }
        return super.getCacheDir();
    }

    @Override
    public File getFilesDir() {
        if (Build.VERSION.SDK_INT >= 24 && !isUserUnlockedCompat(this)) {
            return createDeviceProtectedStorageContext().getFilesDir();
        }
        return super.getFilesDir();
    }
}
