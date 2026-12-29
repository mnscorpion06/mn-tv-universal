package com.boxhome.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.PowerManager;

/**
 * Clean, power-safe boot receiver for MN TV:
 * - Runs ONLY on full BOOT_COMPLETED (never fights locked early boot / FBE).
 * - NEVER wakes a powered-off or sleeping device (strict PowerManager.isInteractive() guard).
 * - Only launches MN TV if the user's screen is actively ON and MN TV is not already default Home.
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;

        // Strictly refuse to launch if the TV/box is sleeping or powered off
        try {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            if (pm != null && !pm.isInteractive()) return;
        } catch (Throwable ignored) {
        }

        // If MN TV is already the system default Home, Android already launched it cleanly
        try {
            Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            ResolveInfo ri = context.getPackageManager().resolveActivity(query, PackageManager.MATCH_DEFAULT_ONLY);
            if (ri != null && ri.activityInfo != null
                    && context.getPackageName().equals(ri.activityInfo.packageName)) {
                return;
            }
        } catch (Throwable ignored) {
        }

        // Respect user-selected optional secondary launcher if installed
        try {
            if (LauncherPrefs.STYLE_TVOS.equals(LauncherPrefs.getLauncherStyle(context.getApplicationContext()))) {
                context.getPackageManager().getPackageInfo(LauncherPrefs.PKG_TVOS, 0);
                return;
            }
        } catch (Throwable ignored) {
        }

        try {
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.setClassName(context.getPackageName(), MainActivity.class.getName());
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            context.startActivity(home);
        } catch (RuntimeException ignored) {
        }
    }
}
