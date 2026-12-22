package com.boxhome.launcher;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserManager;
import android.view.accessibility.AccessibilityEvent;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Universal Android TV / Google TV / AOSP Home Redirect Service:
 * - Automatically discovers stock/OEM Home launchers on ANY TV model (Google TV, Android TV,
 *   Rockchip, Amlogic, Allwinner, Xiaomi, TCL, Hisense, Sony, Fire TV) and redirects them to MN TV
 *   on boot, wake, and Home press — without disabling stock launchers (preventing soft-bricks).
 * - Never interferes with MN TV or approved backup launchers (CleanFrame).
 */
public class BoxHomeService extends AccessibilityService {

    private static final Set<String> ALLOWED_LAUNCHERS = new HashSet<>(Arrays.asList(
            "com.boxhome.launcher",
            "com.cleanframe.tv"
    ));

    private static final Set<String> KNOWN_STOCK_LAUNCHERS = new HashSet<>(Arrays.asList(
            "com.droidlogic.yxtlauncher3",
            "com.google.android.apps.tv.launcherx",
            "com.google.android.tvlauncher",
            "com.amazon.tv.launcher",
            "com.xiaomi.mitv.tvhome",
            "com.tcl.tvlauncher",
            "com.hisense.vidaa.launcher",
            "com.sony.dtv.homelauncher",
            "com.rockchip.launcher",
            "com.softwinner.launcher",
            "com.android.tv.launcher"
    ));

    private final Set<String> detectedStockLaunchers = new HashSet<>(KNOWN_STOCK_LAUNCHERS);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private BroadcastReceiver unlockReceiver;
    private BroadcastReceiver screenOnReceiver;
    private long lastRedirectUptime;
    private volatile String currentTopPackage = "";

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
            registerReceiver(unlockReceiver, new IntentFilter(Intent.ACTION_USER_UNLOCKED));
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
            registerReceiver(screenOnReceiver, new IntentFilter(Intent.ACTION_SCREEN_ON));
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
