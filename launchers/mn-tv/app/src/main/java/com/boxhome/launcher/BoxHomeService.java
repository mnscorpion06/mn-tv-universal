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
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Universal Android TV / Google TV / Fire TV / OEM Smart TV / AOSP Home Redirect Service:
 * - Automatically discovers stock/OEM Home launchers on ANY TV firmware and redirects them to MN TV
 *   when the user is actively using the TV — without disabling stock launchers (preventing bricks).
 * - STRICT POWER-OFF / SLEEP SAFETY: Tracks ACTION_SCREEN_OFF / ACTION_SCREEN_ON and verifies
 *   PowerManager.isInteractive() before ANY redirect. Cancels all pending callbacks immediately on
 *   screen-off so turning the device off with the remote Power button NEVER wakes it back up.
 * - Android 8.0 (API 26) through Android 15 (API 35) safe (RECEIVER_NOT_EXPORTED).
 */
public class BoxHomeService extends AccessibilityService {

    private static final Set<String> ALLOWED_LAUNCHERS = new HashSet<>(Arrays.asList(
            "com.boxhome.launcher"
    ));

    private static final Set<String> IGNORED_SYSTEM_PACKAGES = new HashSet<>(Arrays.asList(
            "com.android.systemui",
            "android",
            "com.android.settings",
            "com.android.tv.settings",
            "com.android.dreams.basic",
            "com.android.dreams.phototable",
            "com.google.android.backdrop"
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
    private BroadcastReceiver screenStateReceiver;
    private long lastRedirectUptime;
    private volatile String currentTopPackage = "";
    private volatile boolean isScreenOn = true;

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

    private boolean isDeviceInteractive() {
        try {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            return pm == null || pm.isInteractive();
        } catch (Throwable ignored) {
            return true;
        }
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
        isScreenOn = isDeviceInteractive();
        discoverStockLaunchers();

        if (screenStateReceiver == null) {
            screenStateReceiver = new BroadcastReceiver() {
                @Override
                public void onReceive(Context context, Intent intent) {
                    if (intent == null) return;
                    String action = intent.getAction();
                    if (Intent.ACTION_SCREEN_OFF.equals(action)) {
                        // User pressed Power Off / device entered sleep: stop ALL redirects immediately!
                        isScreenOn = false;
                        handler.removeCallbacksAndMessages(null);
                    } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
                        // User turned the device back ON: only redirect if a stock OEM launcher is visibly on top
                        isScreenOn = true;
                        handler.removeCallbacksAndMessages(null);
                        handler.postDelayed(() -> {
                            if (isScreenOn && isDeviceInteractive()
                                    && detectedStockLaunchers.contains(currentTopPackage)
                                    && !isSecondaryLauncherAllowed(currentTopPackage)) {
                                launchMnTv(true);
                            }
                        }, 450);
                    }
                }
            };
            IntentFilter filter = new IntentFilter();
            filter.addAction(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            registerReceiverCompat(screenStateReceiver, filter);
        }

        // Only perform boot handover when the screen is actually ON (never wake a sleeping box)
        if (isScreenOn && isDeviceInteractive() && SystemClock.uptimeMillis() < 90_000L) {
            handler.postDelayed(() -> {
                if (isScreenOn && isDeviceInteractive()
                        && detectedStockLaunchers.contains(currentTopPackage)
                        && !isSecondaryLauncherAllowed(currentTopPackage)) {
                    launchMnTv(true);
                }
            }, 1200);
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
                        && !IGNORED_SYSTEM_PACKAGES.contains(pkg)) {
                    detectedStockLaunchers.add(pkg);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return;
        }
        // Never react to window events while the device is turned off / sleeping!
        if (!isScreenOn || !isDeviceInteractive()) {
            return;
        }
        CharSequence pkg = event.getPackageName();
        if (pkg == null) return;
        String pkgName = pkg.toString();
        if (IGNORED_SYSTEM_PACKAGES.contains(pkgName)) {
            return;
        }
        currentTopPackage = pkgName;
        if (isSecondaryLauncherAllowed(pkgName)) return;
        if (detectedStockLaunchers.contains(pkgName) && !ALLOWED_LAUNCHERS.contains(pkgName)) {
            launchMnTv(false);
        }
    }

    private void launchMnTv(boolean bypassDebounce) {
        // Hard guard: NEVER start an Activity while screen is off or device is non-interactive!
        if (!isScreenOn || !isDeviceInteractive()) return;
        long now = SystemClock.uptimeMillis();
        if (!bypassDebounce && (now - lastRedirectUptime < 500L)) return;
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
        if (screenStateReceiver != null) {
            try {
                unregisterReceiver(screenStateReceiver);
            } catch (RuntimeException ignored) {
            }
            screenStateReceiver = null;
        }
        super.onDestroy();
    }
}
