package com.boxhome.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Universal Android TV / Google TV / Fire TV / OEM Smart TV / AOSP Home Redirect Service:
 * - Automatically discovers stock/OEM Home launchers on ANY TV firmware and redirects them to MN TV
 *   on boot, wake, and Home press — without disabling stock launchers (preventing soft-bricks).
 * - Android 8.0 (API 26) through Android 15 (API 35) safe (RECEIVER_NOT_EXPORTED + Direct Boot).
 * - Respects user-selected optional secondary launcher (com.sid.tvos) when explicitly chosen.
 */
public class BoxHomeService extends AccessibilityService {

    private static final Set<String> ALLOWED_LAUNCHERS = new HashSet<>(Arrays.asList(
            "com.boxhome.launcher"
    ));

    private static final Set<String> KNOWN_STOCK_LAUNCHERS = new HashSet<>(Arrays.asList(
            "com.droidlogic.yxtlauncher3",
            "com.droidlogic.launcher",
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tvlauncher",
            "com.amazon.tv.launcher",
            "com.amazon.firehomestarter",
            "com.nvidia.tegrazone3",
            "com.xiaomi.mitv.tvhome",
            "com.mitv.tvhome",
            "com.tcl.tvlauncher",
            "com.tcl.home",
            "com.hisense.vidaa.launcher",
            "com.hisense.tv.launcher",
            "com.sony.dtv.homelauncher",
            "com.philips.tv.launcher",
            "com.tpvision.tvlauncher",
            "com.panasonic.tv.launcher",
            "com.skyworth.tv.launcher",
            "com.rockchip.launcher",
            "com.softwinner.launcher",
            "com.ugoos.launcher",
            "com.android.tv.launcher",
            "com.android.launcher3"
    ));

    private final Set<String> detectedStockLaunchers = new HashSet<>(KNOWN_STOCK_LAUNCHERS);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private BroadcastReceiver unlockReceiver;
    private BroadcastReceiver screenOnReceiver;
    private long lastRedirectUptime;
    private volatile String currentTopPackage = "";

    static boolean isServiceEnabled(Context ctx) {
        if (ctx == null) return false;
        try {
            String enabled = Settings.Secure.getString(
                    ctx.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            if (enabled == null || enabled.isEmpty()) return false;
            ComponentName self = new ComponentName(ctx.getPackageName(), BoxHomeService.class.getName());
            String flat = self.flattenToString();
            String shortFlat = self.flattenToShortString();
            for (String part : enabled.split(":")) {
                if (flat.equalsIgnoreCase(part) || shortFlat.equalsIgnoreCase(part)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    @SuppressWarnings("UnspecifiedRegisterReceiverFlag")
    private void registerReceiverCompat(BroadcastReceiver r, IntentFilter f) {
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(r, f);
        }
    }

    private boolean isSecondaryLauncherAllowed(String pkgName) {
        if (!LauncherPrefs.PKG_TVOS.equals(pkgName)) return false;
        if (!MnTvApplication.isUserUnlockedCompat(this)) return false;
        try {
            return LauncherPrefs.STYLE_TVOS.equals(LauncherPrefs.getLauncherStyle(getApplicationContext()));
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        discoverStockLaunchers();
        UserManager users = getSystemService(UserManager.class);
        if (users != null && !users.isUserUnlocked()) {
            unlockReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    unregisterUnlock();
                    onReady();
                }
            };
            registerReceiverCompat(unlockReceiver, new IntentFilter(Intent.ACTION_USER_UNLOCKED));
            if (users.isUserUnlocked()) {
                unregisterUnlock();
                onReady();
            }
        } else {
            onReady();
        }
    }

    /**
     * Dynamically discovers any other CATEGORY_HOME packages on the device so even unknown OEM
     * stock launchers are handled automatically without hardcoding every box brand.
     */
    private void discoverStockLaunchers() {
        try {
            PackageManager pm = getPackageManager();
            Intent homeIntent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            List<ResolveInfo> homes = pm.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY);
            for (ResolveInfo ri : homes) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg != null && !ALLOWED_LAUNCHERS.contains(pkg)
                        && !LauncherPrefs.PKG_TVOS.equals(pkg)
                        && !"android".equals(pkg) && !"com.android.settings".equals(pkg)) {
                    detectedStockLaunchers.add(pkg);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private void onReady() {
        if (screenOnReceiver == null) {
            screenOnReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                        handler.postDelayed(() -> {
                            if (detectedStockLaunchers.contains(currentTopPackage)
                                    || currentTopPackage.isEmpty()) {
                                launchMnTv(true);
                            }
                        }, 350);
                    }
                }
            };
            registerReceiverCompat(screenOnReceiver, new IntentFilter(Intent.ACTION_SCREEN_ON));
        }
        scheduleBootHandover();
    }

    private void scheduleBootHandover() {
        if (SystemClock.uptimeMillis() < 90_000L) {
            launchMnTv(true);
            handler.postDelayed(() -> {
                if (detectedStockLaunchers.contains(currentTopPackage) || currentTopPackage.isEmpty()) {
                    launchMnTv(true);
                }
            }, 1200);
            handler.postDelayed(() -> {
                if (detectedStockLaunchers.contains(currentTopPackage) || currentTopPackage.isEmpty()) {
                    launchMnTv(true);
                }
            }, 3000);
        }
    }

    private void unregisterUnlock() {
        if (unlockReceiver != null) {
            try {
                unregisterReceiver(unlockReceiver);
            } catch (RuntimeException ignored) {
            }
            unlockReceiver = null;
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return;
        }
        CharSequence pkg = event.getPackageName();
        if (pkg == null) return;
        String pkgName = pkg.toString();
        if (!"com.android.systemui".equals(pkgName)) {
            currentTopPackage = pkgName;
        }
        if (isSecondaryLauncherAllowed(pkgName)) return;
        if (detectedStockLaunchers.contains(pkgName) && !ALLOWED_LAUNCHERS.contains(pkgName)) {
            launchMnTv(false);
        }
    }

    private void launchMnTv(boolean bypassDebounce) {
        long now = SystemClock.uptimeMillis();
        if (!bypassDebounce && (now - lastRedirectUptime < 450L)) return;
        lastRedirectUptime = now;
        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.setClassName(getPackageName(), MainActivity.class.getName());
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            startActivity(home);
        } catch (RuntimeException ignored) {
        }
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        unregisterUnlock();
        if (screenOnReceiver != null) {
            try {
                unregisterReceiver(screenOnReceiver);
            } catch (RuntimeException ignored) {
            }
            screenOnReceiver = null;
        }
        super.onDestroy();
    }
}
