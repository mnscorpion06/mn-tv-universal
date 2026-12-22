package com.boxhome.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Built-in Over-The-Air (OTA) Update Manager for MN TV & CleanFrame.
 * Checks GitHub Releases (update.json) over HTTPS, verifies SHA-256 integrity,
 * shows a clear output dialog whether an update is available or already up to date,
 * and hands verified release APKs directly to Android's system PackageInstaller.
 */
final class UpdateManager {

    // Automatically populated with the published GitHub repository slug (<owner>/<repo>)
    static final String UPDATE_MANIFEST_URL =
            "https://github.com/mnscorpion06/mn-tv-universal/releases/latest/download/update.json";

    private static final String PREFS = "mntv_ota";
    private static final String KEY_LAST_CHECK = "last_check_ms";
    private static final long AUTO_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface FeedbackSink {
        void show(String message);
    }

    interface StatusSink {
        void onStatus(String statusLine);
    }

    static final class ReleaseEntry {
        final String appName;
        final String packageName;
        final int installedCode;
        final String installedName;
        final int versionCode;
        final String versionName;
        final String apkUrl;
        final String sha256;
        final String notes;

        ReleaseEntry(String appName, String packageName, int installedCode, String installedName,
                     int versionCode, String versionName, String apkUrl, String sha256, String notes) {
            this.appName = appName;
            this.packageName = packageName;
            this.installedCode = installedCode;
            this.installedName = installedName;
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.apkUrl = apkUrl;
            this.sha256 = sha256;
            this.notes = notes;
        }
    }

    static String getInstalledVersionName(Context ctx, String pkg) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(pkg, 0);
            return (pi.versionName != null && !pi.versionName.isEmpty()) ? pi.versionName : "1.0";
        } catch (Exception e) {
            return null;
        }
    }

    static int getInstalledVersionCode(Context ctx, String pkg) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(pkg, 0);
            if (Build.VERSION.SDK_INT >= 28) {
                return (int) pi.getLongVersionCode();
            }
            @SuppressWarnings("deprecation")
            int code = pi.versionCode;
            return code;
        } catch (Exception e) {
            return -1;
        }
    }

    static void checkSilentlyIfDue(Activity activity, FeedbackSink feedback, StatusSink status) {
        if (UPDATE_MANIFEST_URL.contains("__GITHUB_REPO__")) return;
        SharedPreferences sp = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long last = sp.getLong(KEY_LAST_CHECK, 0L);
        if (System.currentTimeMillis() - last < AUTO_CHECK_INTERVAL_MS) return;
        sp.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply();
        checkNow(activity, true, feedback, status);
    }

    static void checkNow(Activity activity, boolean silentIfUpToDate,
                         FeedbackSink feedback, StatusSink status) {
        if (UPDATE_MANIFEST_URL.contains("__GITHUB_REPO__")) {
            if (!silentIfUpToDate && feedback != null) {
                feedback.show("Configure your GitHub repo URL in UpdateManager to enable online updates.");
            }
            return;
        }
        if (!silentIfUpToDate) {
            if (feedback != null) feedback.show("Checking for online updates...");
            if (status != null) status.onStatus("Checking GitHub Releases...");
        }
        final Context appCtx = activity.getApplicationContext();
        EXEC.execute(() -> {
            try {
                String json = downloadText(UPDATE_MANIFEST_URL);
                if (json == null || json.isEmpty()) {
                    if (!silentIfUpToDate) {
                        MAIN.post(() -> {
                            if (status != null) status.onStatus("Could not reach update server — check Wi-Fi");
                            if (feedback != null) feedback.show("Could not reach update server.");
                            if (!activity.isFinishing() && !activity.isDestroyed()) {
                                showErrorDialog(activity, feedback, status);
                            }
                        });
                    }
                    return;
                }
                JSONObject root = new JSONObject(json);
                String releaseTag = root.optString("releaseTag", "latest");
                String notes = root.optString("changelog", "Bug fixes and improvements.");

                ReleaseEntry mnUpdate = parseIfNewer(appCtx, "MN TV", "com.boxhome.launcher",
                        root.optJSONObject("mnTv"), notes);
                ReleaseEntry cfUpdate = parseIfNewer(appCtx, "CleanFrame", "com.cleanframe.tv",
                        root.optJSONObject("cleanFrame"), notes);

                MAIN.post(() -> {
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (mnUpdate != null) {
                        if (status != null) {
                            status.onStatus("Update available: MN TV v" + mnUpdate.versionName
                                    + " (" + releaseTag + ")");
                        }
                        showUpdateDialog(activity, releaseTag, mnUpdate, cfUpdate, feedback);
                    } else if (cfUpdate != null) {
                        if (status != null) {
                            status.onStatus("Update available: CleanFrame v" + cfUpdate.versionName
                                    + " (" + releaseTag + ")");
                        }
                        showUpdateDialog(activity, releaseTag, cfUpdate, null, feedback);
                    } else {
                        String mnVer = getInstalledVersionName(appCtx, "com.boxhome.launcher");
                        if (status != null) {
                            status.onStatus("Up to date (MN TV v" + (mnVer != null ? mnVer : "?")
                                    + "  •  Latest release: " + releaseTag + ")");
                        }
                        if (!silentIfUpToDate) {
                            if (feedback != null) feedback.show("No new updates — your system is up to date.");
                            showUpToDateDialog(activity, appCtx, releaseTag, feedback, status);
                        }
                    }
                });
            } catch (Throwable t) {
                if (!silentIfUpToDate) {
                    MAIN.post(() -> {
                        if (status != null) status.onStatus("Update check failed — try again");
                        if (feedback != null) feedback.show("Update check failed.");
                        if (!activity.isFinishing() && !activity.isDestroyed()) {
                            showErrorDialog(activity, feedback, status);
                        }
                    });
                }
            }
        });
    }

    private static ReleaseEntry parseIfNewer(Context ctx, String appName, String pkg,
                                             JSONObject obj, String globalNotes) {
        if (obj == null) return null;
        int installedCode = getInstalledVersionCode(ctx, pkg);
        if (installedCode < 0) return null; // App not installed on this TV
        String installedName = getInstalledVersionName(ctx, pkg);
        int remoteCode = obj.optInt("versionCode", 0);
        String remoteName = obj.optString("versionName", "");
        String apkUrl = obj.optString("apkUrl", "");
        String sha256 = obj.optString("sha256", "");
        String notes = obj.optString("changelog", globalNotes);
        if (remoteCode > installedCode && apkUrl.startsWith("https://")) {
            return new ReleaseEntry(appName, pkg, installedCode,
                    installedName != null ? installedName : "?",
                    remoteCode, remoteName, apkUrl, sha256, notes);
        }
        return null;
    }

    private static void showUpdateDialog(Activity activity, String releaseTag,
                                         ReleaseEntry primary, ReleaseEntry secondary,
                                         FeedbackSink feedback) {
        StringBuilder msg = new StringBuilder();
        msg.append("New online update found (Release ").append(releaseTag).append(")\n\n");
        msg.append(primary.appName).append(":  v").append(primary.installedName)
                .append(" (build ").append(primary.installedCode).append(")")
                .append("  →  v").append(primary.versionName)
                .append(" (build ").append(primary.versionCode).append(")");
        if (secondary != null) {
            msg.append("\n").append(secondary.appName).append(":  v").append(secondary.installedName)
                    .append("  →  v").append(secondary.versionName);
        }
        if (primary.notes != null && !primary.notes.isEmpty()) {
            msg.append("\n\nWhat's new:\n").append(primary.notes);
        }

        AlertDialog.Builder b = new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Online Update Available")
                .setMessage(msg.toString())
                .setPositiveButton("Download & Update", (d, w) -> downloadAndInstall(activity, primary, feedback))
                .setNegativeButton("Later", null);
        if (secondary != null) {
            b.setNeutralButton("Update " + secondary.appName, (d, w) -> downloadAndInstall(activity, secondary, feedback));
        }
        b.show();
    }

    private static void showUpToDateDialog(Activity activity, Context appCtx, String releaseTag,
                                           FeedbackSink feedback, StatusSink status) {
        String mnName = getInstalledVersionName(appCtx, "com.boxhome.launcher");
        int mnCode = getInstalledVersionCode(appCtx, "com.boxhome.launcher");
        String cfName = getInstalledVersionName(appCtx, "com.cleanframe.tv");
        int cfCode = getInstalledVersionCode(appCtx, "com.cleanframe.tv");

        StringBuilder msg = new StringBuilder();
        msg.append("No new updates are available right now.\n\n");
        msg.append("Installed on this TV:\n");
        msg.append("• MN TV: v").append(mnName != null ? mnName : "?")
                .append(" (build ").append(mnCode).append(")\n");
        if (cfCode >= 0) {
            msg.append("• CleanFrame: v").append(cfName != null ? cfName : "?")
                    .append(" (build ").append(cfCode).append(")\n");
        }
        msg.append("\nLatest GitHub Release checked: ").append(releaseTag);

        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("System Up to Date")
                .setMessage(msg.toString())
                .setPositiveButton("OK", null)
                .setNeutralButton("Check Again", (d, w) -> checkNow(activity, false, feedback, status))
                .show();
    }

    private static void showErrorDialog(Activity activity, FeedbackSink feedback, StatusSink status) {
        new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Update Check Failed")
                .setMessage("Could not reach GitHub Releases right now.\n\nPlease check that your TV is connected to Wi-Fi and try again.")
                .setPositiveButton("Retry", (d, w) -> checkNow(activity, false, feedback, status))
                .setNegativeButton("Close", null)
                .show();
    }

    private static void downloadAndInstall(Activity activity, ReleaseEntry entry, FeedbackSink feedback) {
        if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(activity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Allow App Updates")
                    .setMessage("To install online updates automatically, allow MN TV to install unknown apps in the next screen, then click Update again.")
                    .setPositiveButton("Open Setting", (d, w) -> {
                        try {
                            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:" + activity.getPackageName()));
                            activity.startActivity(i);
                        } catch (RuntimeException ignored) {
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }

        if (feedback != null) feedback.show("Downloading " + entry.appName + " v" + entry.versionName + "...");
        final Context appCtx = activity.getApplicationContext();

        EXEC.execute(() -> {
            File updateDir = new File(appCtx.getCacheDir(), "updates");
            if (!updateDir.exists()) updateDir.mkdirs();
            String safeName = entry.packageName.replace('.', '_') + "_v" + entry.versionCode + ".apk";
            File apkFile = new File(updateDir, safeName);

            boolean ok = downloadFileVerified(entry.apkUrl, apkFile, entry.sha256);
            MAIN.post(() -> {
                if (activity.isFinishing() || activity.isDestroyed()) return;
                if (!ok || !apkFile.exists()) {
                    if (feedback != null) feedback.show("Download or checksum verification failed.");
                    return;
                }
                try {
                    Uri contentUri = ApkFileProvider.uriForFile(apkFile);
                    Intent install = new Intent(Intent.ACTION_VIEW);
                    install.setDataAndType(contentUri, "application/vnd.android.package-archive");
                    install.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    activity.startActivity(install);
                } catch (RuntimeException e) {
                    if (feedback != null) feedback.show("Could not launch Android installer.");
                }
            });
        });
    }

    private static String downloadText(String urlStr) {
        HttpURLConnection conn = openWithRedirects(urlStr, 0);
        if (conn == null) return null;
        try (InputStream is = conn.getInputStream()) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) baos.write(buf, 0, n);
            return baos.toString(StandardCharsets.UTF_8.name());
        } catch (Throwable t) {
            return null;
        } finally {
            conn.disconnect();
        }
    }

    private static boolean downloadFileVerified(String urlStr, File dest, String expectedSha256) {
        HttpURLConnection conn = openWithRedirects(urlStr, 0);
        if (conn == null) return false;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream is = conn.getInputStream();
                 FileOutputStream fos = new FileOutputStream(dest)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = is.read(buf)) != -1) {
                    fos.write(buf, 0, n);
                    md.update(buf, 0, n);
                }
            }
            if (expectedSha256 != null && !expectedSha256.trim().isEmpty()) {
                byte[] digest = md.digest();
                StringBuilder hex = new StringBuilder();
                for (byte b : digest) hex.append(String.format(Locale.US, "%02x", b));
                if (!hex.toString().equalsIgnoreCase(expectedSha256.trim())) {
                    dest.delete();
                    return false;
                }
            }
            return dest.length() > 10_000;
        } catch (Throwable t) {
            dest.delete();
            return false;
        } finally {
            conn.disconnect();
        }
    }

    private static HttpURLConnection openWithRedirects(String urlStr, int depth) {
        if (depth > 5 || urlStr == null || !urlStr.startsWith("https://")) return null;
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(25000);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("User-Agent", "MN-TV-OTA/1.0");
            int code = conn.getResponseCode();
            if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc != null && !loc.isEmpty()) {
                    return openWithRedirects(new URL(new URL(urlStr), loc).toString(), depth + 1);
                }
                return null;
            }
            if (code != 200) {
                conn.disconnect();
                return null;
            }
            return conn;
        } catch (Throwable t) {
            return null;
        }
    }
}
