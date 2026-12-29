package com.boxhome.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.PaintDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RectShape;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.FocusFinder;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextClock;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.BufferedReader;
import java.io.FileReader;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * MN TV v3.0 — Customizable Interactive Android TV Home Launcher:
 * - MN TV Cinema Launcher Style with customizable Icon Styles & Backdrops
 * - 4 customizable Icon Styles + 4 Backdrops (including Nordic Mountains & Red Fuji Art)
 * - Strictly locked horizontal D-pad rows (Left/Right never jumps upward to another section)
 * - Disk-cached + network-retry Featured movie images with poster fallback
 * - Top-bar Device Settings (gear) & non-orange customizable Profile with Google Sign-In
 * - Search magnifying lens in Your apps + user preference toggles to add/remove suggestions
 * - Real-time MediaSession Continue Watching (hidden when empty) & Shneiderman's 8 Golden Rules.
 */
public class MainActivity extends Activity {

    private static final int TAB_HOME = 0;
    private static final int TAB_APPS = 1;
    private static final int TAB_LIBRARY = 2;
    private static final int TAB_SETTINGS = 3;

    private static final int REQ_VOICE_SEARCH = 4501;
    private static final int REQ_AUDIO_PERM = 4502;
    private VoiceMovieSearchDialog activeSearchDialog;

    private static final long AUTO_ROTATE_MS = 14_000L;
    private static final long AUTO_SYNC_CHECK_MS = 30 * 60_000L;
    private static final long NUVIO_CLOUD_POLL_MS = 120_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService sysExec = java.util.concurrent.Executors.newSingleThreadExecutor();
    // Exact Apple tvOS easing: cubic-bezier(0.22, 1, 0.36, 1)
    private final PathInterpolator tvosEase = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
    private final DecelerateInterpolator smoothOut = new DecelerateInterpolator(1.8f);
    private boolean libraryDirty = true;

    private int activeTab = TAB_HOME;
    private int screenW;
    private int screenH;
    private int outerPad;

    private AmbientGlowDrawable ambientGlow;
    private FrameLayout outerRoot;
    private FrameLayout mainCol;
    private FrameLayout homeHeroBackdropLayer;
    private FrameLayout topBarHost;
    private MorphingTabBar morphingTabBar;
    private final TextView[] tabViews = new TextView[4];
    private final View[] navAnchorViews = new View[4];
    private ImageView wifiBtn;
    private FrameLayout profileBtn;
    private ImageView profileIconView;
    private TextView profileInitialView;
    private TextView cinemaGreetingTitle;
    private View greetSearchBtn;
    private View greetCustomizeBtn;
    private int lastPosterAmbientColor = 0xFF28427D;

    private FrameLayout contentHost;
    private TextView feedbackPill;
    private FrameLayout quickSettingsOverlay;
    private LinearLayout quickSettingsDrawer;
    private View quickSettingsReturnFocus;

    // Home views (smooth vertically scrollable & style-rebuildable!)
    private ScrollView homeScrollView;
    private LinearLayout homeColumn;
    private FrameLayout heroCardView;
    private HeroStageView heroStageView;
    private View heroContentGroup;
    private TextView heroSourcePill;
    private ImageView heroLogoImage;
    private TextView heroTitle;
    private LinearLayout heroMetaRow;
    private TextView heroYearText;
    private TextView heroRuntimeText;
    private TextView heroRatingText;
    private TextView heroImdbBadge;
    private TextView heroGenresText;
    private TextView heroSubtitle;
    private LinearLayout heroActionBar;
    private TextView heroPlayText;
    private View heroPlayBtnView;
    private ImageView heroWatchLaterBtn;
    private View heroTrailerBtn;
    private ImageView heroPauseBtn;
    private LinearLayout heroDotsRow;

    private View yourAppsSection;
    private RecyclerView yourAppsRv;
    private TileAdapter yourAppsAdapter;

    private LinearLayout cwSectionContainer;
    private LinearLayout cwFilterBar;
    private TextView cwCountLabel;
    private RecyclerView continueRv;
    private ContinueAdapter continueAdapter;

    private LinearLayout trendingSectionContainer;
    private TextView trendingHeading;
    private RecyclerView trendingRv;
    private HighlightRowAdapter trendingAdapter;

    private LinearLayout nuvioSeriesSectionContainer;
    private TextView nuvioSeriesHeading;
    private RecyclerView nuvioSeriesRv;
    private HighlightRowAdapter nuvioSeriesAdapter;

    private LinearLayout homeUpdateFooter;
    private TextView homeUpdateStatusText;
    private TextView homeFeedbackActionPill;
    private TextView homeUpdateActionPill;
    private String lastOtaStatusText = "Tap to check GitHub Releases for new MN TV updates";
    private String lastNetworkStatusLabel = "Online";
    private int lastNetworkIconRes = 0;
    private NavSoundPlayer navSounds;
    private WelcomeBootOverlay welcomeBootOverlay;

    // Secondary tabs
    private LinearLayout appsTabView;
    private TextView appsTabCountLabel;
    private RecyclerView allAppsGridRv;
    private TileAdapter allAppsAdapter;

    private ScrollView libraryTabView;
    private LinearLayout libraryRowsContainer;

    private ScrollView settingsTabView;
    private TextView settingsSystemSummary;
    private TextView settingsStyleSub;
    private TextView settingsIconSub;
    private TextView settingsBackdropSub;
    private TextView settingsHeroSourceSub;
    private TextView settingsNuvioSyncTitle;
    private TextView settingsNuvioSyncSub;
    private TextView settingsHomeContentSub;

    // Live State
    private List<AppCatalog.Entry> allApps = new ArrayList<>();
    private List<AppCatalog.Entry> yourAppsRow = new ArrayList<>();
    private List<HighlightsRepository.Highlight> highlights = new ArrayList<>();
    private List<HighlightsRepository.Highlight> discoveryItems = new ArrayList<>();
    private List<HighlightsRepository.Highlight> nuvioSeriesItems = new ArrayList<>();
    private String lastSourceLabel = "Trending Movies";
    private String lastDiscoveryLabel = "Popular TV Series";
    private String lastNuvioSeriesLabel = "Popular TV Series  •  Nuvio TV";
    private int highlightIndex = 0;
    private String selectedCwFilter = "all";
    private boolean heroFocused = false;
    private String sortingPackage = null;
    private List<String> preSortOrderSnapshot = null;
    private long sortJustEndedAt = 0L;
    private boolean tileLongPressHandled = false;
    private boolean lastKnownStremioInstalled = false;
    private boolean lastKnownNuvioInstalled = false;
    private boolean suppressTabFocusSwitch = false;
    private String pendingLibraryFocusTag = null;

    private BroadcastReceiver pkgReceiver;
    private BroadcastReceiver cwReceiver;
    private BroadcastReceiver wlReceiver;
    private BroadcastReceiver syncedLibReceiver;
    private BroadcastReceiver dateReceiver;
    private BroadcastReceiver userUnlockedReceiver;
    private ConnectivityManager.NetworkCallback networkCallback;
    private boolean focusSetOnce;
    private volatile boolean isActivityResumed;

    private boolean isDeviceInteractive() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            return pm == null || pm.isInteractive();
        } catch (Throwable ignored) {
            return true;
        }
    }

    @Override
    public android.content.SharedPreferences getSharedPreferences(String name, int mode) {
        if (Build.VERSION.SDK_INT >= 24 && !MnTvApplication.isUserUnlockedCompat(this)) {
            return createDeviceProtectedStorageContext().getSharedPreferences(name, mode);
        }
        return super.getSharedPreferences(name, mode);
    }

    @Override
    public java.io.File getCacheDir() {
        if (Build.VERSION.SDK_INT >= 24 && !MnTvApplication.isUserUnlockedCompat(this)) {
            return createDeviceProtectedStorageContext().getCacheDir();
        }
        return super.getCacheDir();
    }

    @Override
    public java.io.File getFilesDir() {
        if (Build.VERSION.SDK_INT >= 24 && !MnTvApplication.isUserUnlockedCompat(this)) {
            return createDeviceProtectedStorageContext().getFilesDir();
        }
        return super.getFilesDir();
    }

    private void mirrorDirectBootFlagsIfUnlocked() {
        if (Build.VERSION.SDK_INT < 24 || !MnTvApplication.isUserUnlockedCompat(this)) return;
        try {
            boolean done = LauncherPrefs.isV4OnboardingDone(this);
            boolean snd = LauncherPrefs.isNavSoundsEnabled(this);
            String src = HighlightsRepository.getSelectedSource(this);
            Context de = createDeviceProtectedStorageContext();
            de.getSharedPreferences("mntv_custom", Context.MODE_PRIVATE).edit()
                    .putBoolean("v4_onboarding_done", done)
                    .putBoolean("nav_sounds", snd)
                    .apply();
            de.getSharedPreferences("mntv_prefs", Context.MODE_PRIVATE).edit()
                    .putString("highlight_source", src)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    private final Runnable autoSyncTask = new Runnable() {
        @Override
        public void run() {
            if (!isActivityResumed || !isDeviceInteractive()) return;
            if (isOnline() && HighlightsRepository.needsDailyOrRealtimeRefresh(MainActivity.this)) {
                loadHighlights(true);
            }
            handler.postDelayed(this, AUTO_SYNC_CHECK_MS);
        }
    };

    private final Runnable autoRotateTask = new Runnable() {
        @Override
        public void run() {
            if (!isActivityResumed || !isDeviceInteractive()) return;
            if (activeTab == TAB_HOME && !heroFocused && highlights.size() > 1
                    && LauncherPrefs.showHeroSuggestions(MainActivity.this)
                    && HighlightsRepository.isAutoRotate(MainActivity.this)) {
                stepHighlight(1, false);
            }
            handler.postDelayed(this, AUTO_ROTATE_MS);
        }
    };

    private final Runnable hideFeedbackTask = () -> {
        if (feedbackPill != null) {
            feedbackPill.animate().alpha(0f).translationY(screenH * 0.02f).setDuration(220).start();
        }
    };

    private final Runnable networkPollTask = new Runnable() {
        @Override
        public void run() {
            if (!isActivityResumed || !isDeviceInteractive()) return;
            updateWifiBadge();
            handler.postDelayed(this, 15_000L);
        }
    };

    private final Runnable nuvioCloudPollTask = new Runnable() {
        @Override
        public void run() {
            if (!isActivityResumed || !isDeviceInteractive()) return;
            if (isOnline() && NuvioCloudSync.isSignedIn(MainActivity.this)) {
                NuvioCloudSync.syncIfSignedIn(MainActivity.this, false);
            }
            handler.postDelayed(this, NUVIO_CLOUD_POLL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ImageLoader.init(this);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        screenW = Math.max(dm.widthPixels, dm.heightPixels);
        screenH = Math.min(dm.widthPixels, dm.heightPixels);
        outerPad = Math.round(screenW * 0.036f);

        ambientGlow = new AmbientGlowDrawable();

        outerRoot = new FrameLayout(this);
        outerRoot.setClipChildren(false);
        outerRoot.setClipToPadding(false);
        applyBackdrop();

        mainCol = new FrameLayout(this);
        mainCol.setClipChildren(false);
        mainCol.setClipToPadding(false);

        // Layer 0 inside mainCol: Full-bleed Home Hero cinema backdrop extending behind the Top Bar & Trending row!
        homeHeroBackdropLayer = buildFullBleedHeroBackdropLayer();
        mainCol.addView(homeHeroBackdropLayer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Layer 1 inside mainCol: Scrollable tab content (Home / Apps / Library / Customize)
        contentHost = new FrameLayout(this) {
            @Override
            public View focusSearch(View focused, int direction) {
                if (direction == View.FOCUS_UP) {
                    View inside = FocusFinder.getInstance().findNextFocus(this, focused, View.FOCUS_UP);
                    if (inside != null && inside != focused) return inside;
                    View anchor = (activeTab >= 0 && activeTab < navAnchorViews.length)
                            ? navAnchorViews[activeTab] : null;
                    if (anchor != null && anchor.isFocusable()) {
                        restoreTopBarAndScrollTop();
                        return anchor;
                    }
                }
                return super.focusSearch(focused, direction);
            }
        };
        contentHost.setClipChildren(false);
        contentHost.setClipToPadding(false);
        mainCol.addView(contentHost, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Layer 2 inside mainCol: Floating transparent Prototype C Top Bar on top of full-bleed Hero!
        topBarHost = new FrameLayout(this) {
            @Override
            public View focusSearch(View focused, int direction) {
                if (direction == View.FOCUS_DOWN) {
                    View target = findFirstFocusableInActiveTab();
                    if (target != null) return target;
                }
                return super.focusSearch(focused, direction);
            }
        };
        topBarHost.setClipChildren(false);
        topBarHost.setClipToPadding(false);
        FrameLayout.LayoutParams tbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.gravity = Gravity.TOP;
        mainCol.addView(topBarHost, tbLp);

        appsTabView = buildAppsTabView();
        libraryTabView = buildLibraryTabView();
        settingsTabView = buildSettingsTabView();

        rebuildStyledChromeAndHome();

        outerRoot.addView(mainCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        feedbackPill = buildFeedbackPill();
        feedbackPill.setVisibility(View.GONE);
        FrameLayout.LayoutParams fbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fbLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        fbLp.bottomMargin = Math.round(screenH * 0.032f);
        outerRoot.addView(feedbackPill, fbLp);

        setContentView(outerRoot);

        navSounds = new NavSoundPlayer(this);

        MediaSyncReceiver.ingestIfNewer(this);
        NuvioCloudSync.syncIfSignedIn(this, false);
        reloadAppsAndContinueWatching();
        loadHighlights(false);
        selectTab(TAB_HOME, false);
        registerReceivers();
        registerNetworkCallback();
        handler.postDelayed(() -> UpdateManager.checkSilentlyIfDue(this, this::showFeedback, this::updateOtaStatusText), 5000L);
        maybeShowV4WelcomeAndTour(false);
    }

    private void maybeShowV4WelcomeAndTour(boolean forceReplay) {
        if (!forceReplay && LauncherPrefs.isV4OnboardingDone(this)) return;
        if (welcomeBootOverlay != null) return;
        if (mainCol != null) mainCol.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        welcomeBootOverlay = new WelcomeBootOverlay(this, () -> {
            if (welcomeBootOverlay != null && outerRoot != null) {
                outerRoot.removeView(welcomeBootOverlay);
            }
            welcomeBootOverlay = null;
            if (mainCol != null) mainCol.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            if (!isFinishing() && !isDestroyed()) {
                OnboardingGuideDialog.show(this, screenW, screenH, navSounds, this::focusFirstHomeApp);
            }
        });
        outerRoot.addView(welcomeBootOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        welcomeBootOverlay.bringToFront();
        handler.postDelayed(() -> {
            if (navSounds != null) navSounds.playBootChime();
        }, 280L);
    }

    private FrameLayout buildFullBleedHeroBackdropLayer() {
        FrameLayout layer = new FrameLayout(this);
        layer.setClipChildren(true);
        layer.setClipToPadding(true);

        heroStageView = new HeroStageView(this);
        layer.addView(heroStageView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return layer;
    }

    private void updateHeroBackdropVisibility(boolean animate) {
        if (homeHeroBackdropLayer == null) return;
        boolean show = (activeTab == TAB_HOME) && LauncherPrefs.showHeroSuggestions(this);
        float scrollAlpha = 1f;
        if (show && homeScrollView != null) {
            int sy = homeScrollView.getScrollY();
            scrollAlpha = Math.max(0f, 1f - (sy / (screenH * 0.50f)));
            homeHeroBackdropLayer.setTranslationY(-sy * 0.24f);
        } else {
            homeHeroBackdropLayer.setTranslationY(0f);
        }
        float target = show ? scrollAlpha : 0f;
        homeHeroBackdropLayer.animate().cancel();
        if (animate) {
            if (show) homeHeroBackdropLayer.setVisibility(View.VISIBLE);
            homeHeroBackdropLayer.animate().alpha(target).setDuration(300).withLayer().setInterpolator(tvosEase)
                    .withEndAction(() -> {
                        if (!show && homeHeroBackdropLayer != null) {
                            homeHeroBackdropLayer.setVisibility(View.GONE);
                        }
                    }).start();
        } else {
            homeHeroBackdropLayer.setAlpha(target);
            homeHeroBackdropLayer.setVisibility(show ? View.VISIBLE : View.GONE);
        }
    }

    private void rebuildStyledChromeAndHome() {
        String style = LauncherPrefs.getLauncherStyle(this);
        applyBackdrop();

        topBarHost.removeAllViews();
        for (int i = 0; i < tabViews.length; i++) {
            tabViews[i] = null;
            navAnchorViews[i] = null;
        }
        wifiBtn = null;
        lastNetworkIconRes = 0;
        topBarHost.addView(buildTopBarForStyle(style), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        contentHost.removeAllViews();
        homeScrollView = buildHomeScrollViewForStyle(style);
        contentHost.addView(homeScrollView);
        contentHost.addView(appsTabView);
        contentHost.addView(libraryTabView);
        contentHost.addView(settingsTabView);

        if (yourAppsAdapter != null && !yourAppsRow.isEmpty()) {
            yourAppsAdapter.setItems(yourAppsRow);
        }
        if (allAppsAdapter != null && !allApps.isEmpty()) {
            allAppsAdapter.setItems(allApps);
        }
        applyHighlightsToViews();
        refreshContinueWatchingViews();
        refreshDateAndGreeting();
        refreshProfileAvatar();
        refreshSettingsSummary();
    }

    private void applyStyleAndRebuild(boolean stayOnSettings, String feedbackMsg) {
        int keepTab = stayOnSettings ? TAB_SETTINGS : TAB_HOME;
        rebuildStyledChromeAndHome();
        selectTab(keepTab, !stayOnSettings);
        if (feedbackMsg != null) showFeedback(feedbackMsg);
    }

    private void applyBackdrop() {
        if (outerRoot == null) return;
        String bg = LauncherPrefs.getBackdrop(this);
        if (LauncherPrefs.BG_OLED.equals(bg)) {
            ambientGlow.setPosterAmbientMode(false);
            outerRoot.setBackground(new ScenicBackdropDrawable(ScenicBackdropDrawable.MODE_OLED));
            if (heroStageView != null) heroStageView.animateBaseColor(0xFF04060B);
        } else if (LauncherPrefs.BG_POSTER_AMBIENT.equals(bg)) {
            ambientGlow.setPosterAmbientMode(true);
            outerRoot.setBackground(ambientGlow);
            applyPosterAmbientColor(lastPosterAmbientColor);
        } else {
            ambientGlow.setPosterAmbientMode(false);
            outerRoot.setBackground(ambientGlow);
            if (heroStageView != null) heroStageView.animateBaseColor(0xFF0A0F1A);
        }
    }

    private void applyPosterAmbientColor(int color) {
        if (color == 0) return;
        lastPosterAmbientColor = color;
        if (!LauncherPrefs.BG_POSTER_AMBIENT.equals(LauncherPrefs.getBackdrop(this))) return;
        ambientGlow.animateToColor(color);
        if (heroStageView != null) {
            heroStageView.animateBaseColor(blendColor(0xFF080D18, color, 0.24f));
        }
    }

    private void applyPosterAmbientFromBitmap(Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return;
        int dom = ImageLoader.extractDominantColor(bmp);
        applyPosterAmbientColor(dom);
    }

    private boolean topBarHidden = false;

    private void updateTopBarForScroll(int scrollY) {
        if (topBarHost == null) return;
        // Binary show/hide (never half-shifted!) as soon as the user scrolls down on Home or Library
        boolean shouldHide = scrollY > Math.round(screenH * 0.045f);
        if (shouldHide == topBarHidden) return;
        topBarHidden = shouldHide;
        float topH = topBarHost.getHeight() > 0 ? topBarHost.getHeight() : (screenH * 0.12f);
        topBarHost.animate().cancel();
        if (shouldHide) {
            topBarHost.animate().alpha(0f).translationY(-topH).setDuration(200).setInterpolator(tvosEase)
                    .withEndAction(() -> { if (topBarHidden && topBarHost != null) topBarHost.setVisibility(View.INVISIBLE); })
                    .start();
        } else {
            topBarHost.setVisibility(View.VISIBLE);
            topBarHost.animate().alpha(1f).translationY(0f).setDuration(200).setInterpolator(tvosEase).start();
        }
    }

    private void restoreTopBarAndScrollTop() {
        topBarHidden = false;
        if (topBarHost != null) {
            topBarHost.animate().cancel();
            topBarHost.setVisibility(View.VISIBLE);
            topBarHost.animate().alpha(1f).translationY(0f).setDuration(180).setInterpolator(tvosEase).start();
        }
        if (activeTab == TAB_HOME && homeScrollView != null && homeScrollView.getScrollY() > 0) {
            homeScrollView.smoothScrollTo(0, 0);
        } else if (activeTab == TAB_LIBRARY && libraryTabView != null && libraryTabView.getScrollY() > 0) {
            libraryTabView.smoothScrollTo(0, 0);
        } else if (activeTab == TAB_SETTINGS && settingsTabView != null && settingsTabView.getScrollY() > 0) {
            settingsTabView.smoothScrollTo(0, 0);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isActivityResumed = true;
        updateWifiBadge();
        refreshDateAndGreeting();
        refreshProfileAvatar();
        MediaSyncReceiver.ingestIfNewer(this);
        if (isOnline()) {
            NuvioCloudSync.syncIfSignedIn(this, false);
        }
        reloadAppsAndContinueWatching();
        refreshSettingsSummary();
        mirrorDirectBootFlagsIfUnlocked();
        handler.removeCallbacks(autoRotateTask);
        handler.postDelayed(autoRotateTask, AUTO_ROTATE_MS);
        handler.removeCallbacks(networkPollTask);
        handler.postDelayed(networkPollTask, 15_000L);
        handler.removeCallbacks(autoSyncTask);
        handler.postDelayed(autoSyncTask, AUTO_SYNC_CHECK_MS);
        handler.removeCallbacks(nuvioCloudPollTask);
        handler.postDelayed(nuvioCloudPollTask, NUVIO_CLOUD_POLL_MS);

        // Retry highlight/image load cleanly if we booted offline, if Stremio/Nuvio changed,
        // OR if a new day / 6-hour real-time refresh window has arrived!
        boolean curStremio = HighlightsRepository.hasStremio(this);
        boolean curNuvio = HighlightsRepository.hasNuvio(this);
        boolean mediaAppsChanged = (curStremio != lastKnownStremioInstalled || curNuvio != lastKnownNuvioInstalled);
        lastKnownStremioInstalled = curStremio;
        lastKnownNuvioInstalled = curNuvio;

        if (mediaAppsChanged) {
            loadHighlights(true);
        } else if (isOnline() && (highlights.isEmpty()
                || "fallback".equals(highlights.get(0).type)
                || HighlightsRepository.needsDailyOrRealtimeRefresh(this))) {
            loadHighlights(true);
        } else {
            if (trendingAdapter != null && trendingAdapter.getItemCount() > 0) {
                trendingAdapter.notifyDataSetChanged();
            }
            if (nuvioSeriesAdapter != null && nuvioSeriesAdapter.getItemCount() > 0) {
                nuvioSeriesAdapter.notifyDataSetChanged();
            }
        }
        updateHeroWatchLaterButton();

        if (!focusSetOnce) {
            focusSetOnce = true;
            focusFirstHomeApp();
        }
    }

    private void focusFirstHomeApp() {
        if (yourAppsRv == null) return;
        yourAppsRv.post(() -> {
            RecyclerView.ViewHolder vh = yourAppsRv.findViewHolderForAdapterPosition(0);
            if (vh != null && vh.itemView != null) vh.itemView.requestFocus();
            else yourAppsRv.requestFocus();
        });
    }

    @Override
    protected void onPause() {
        isActivityResumed = false;
        handler.removeCallbacks(autoRotateTask);
        handler.removeCallbacks(networkPollTask);
        handler.removeCallbacks(autoSyncTask);
        handler.removeCallbacks(nuvioCloudPollTask);
        super.onPause();
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) {
            ImageLoader.clearMemoryCache();
            AvatarCatalog.clearCache();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Release decoded bitmap cache when a video app takes foreground (disk cache keeps return instant!)
        ImageLoader.clearMemoryCache();
        AvatarCatalog.clearCache();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        selectTab(TAB_HOME, true);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        sysExec.shutdownNow();
        if (navSounds != null) {
            navSounds.release();
            navSounds = null;
        }
        unregisterSafe(pkgReceiver);
        unregisterSafe(cwReceiver);
        unregisterSafe(wlReceiver);
        unregisterSafe(syncedLibReceiver);
        unregisterSafe(dateReceiver);
        unregisterSafe(userUnlockedReceiver);
        unregisterNetworkCallback();
        super.onDestroy();
    }

    private void unregisterSafe(BroadcastReceiver r) {
        if (r != null) {
            try {
                unregisterReceiver(r);
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void registerNetworkCallback() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return;
            networkCallback = new ConnectivityManager.NetworkCallback() {
                @Override
                public void onAvailable(@NonNull Network network) {
                    handler.post(() -> {
                        if (!isActivityResumed || !isDeviceInteractive() || isFinishing() || isDestroyed()) return;
                        updateWifiBadge();
                        // Immediately recover Featured movie images & on-box Nuvio Cloud Sync when Wi-Fi connects!
                        NuvioCloudSync.syncIfSignedIn(MainActivity.this, false);
                        if (highlights.isEmpty() || "fallback".equals(highlights.get(0).type)) {
                            loadHighlights(true);
                        } else {
                            renderCurrentHighlight(false);
                            if (trendingAdapter != null) trendingAdapter.notifyDataSetChanged();
                        }
                    });
                }

                @Override
                public void onLost(@NonNull Network network) {
                    handler.post(() -> {
                        if (!isActivityResumed || !isDeviceInteractive() || isFinishing() || isDestroyed()) return;
                        updateWifiBadge();
                    });
                }

                @Override
                public void onCapabilitiesChanged(@NonNull Network network,
                                                  @NonNull NetworkCapabilities caps) {
                    handler.post(() -> {
                        if (!isActivityResumed || !isDeviceInteractive() || isFinishing() || isDestroyed()) return;
                        updateWifiBadge();
                    });
                }
            };
            cm.registerDefaultNetworkCallback(networkCallback);
        } catch (Throwable ignored) {
        }
    }

    private void unregisterNetworkCallback() {
        if (networkCallback == null) return;
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (cm != null) cm.unregisterNetworkCallback(networkCallback);
        } catch (Throwable ignored) {
        }
        networkCallback = null;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // NEVER intercept remote Power / Sleep keys so turning the device off ALWAYS works immediately!
        int rawCode = event.getKeyCode();
        if (rawCode == KeyEvent.KEYCODE_POWER
                || rawCode == KeyEvent.KEYCODE_SLEEP
                || rawCode == KeyEvent.KEYCODE_SOFT_SLEEP
                || rawCode == KeyEvent.KEYCODE_TV_POWER
                || rawCode == KeyEvent.KEYCODE_STB_POWER) {
            return super.dispatchKeyEvent(event);
        }
        if (welcomeBootOverlay != null) {
            return true; // Wait cleanly for Welcome Boot Screen to complete
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int kc = event.getKeyCode();
            if (kc == KeyEvent.KEYCODE_DPAD_LEFT) MotionEngine.recordDpadDirection(-1, 0);
            else if (kc == KeyEvent.KEYCODE_DPAD_RIGHT) MotionEngine.recordDpadDirection(1, 0);
            else if (kc == KeyEvent.KEYCODE_DPAD_UP) MotionEngine.recordDpadDirection(0, -1);
            else if (kc == KeyEvent.KEYCODE_DPAD_DOWN) MotionEngine.recordDpadDirection(0, 1);

            if (navSounds != null) {
                if (kc == KeyEvent.KEYCODE_DPAD_LEFT || kc == KeyEvent.KEYCODE_DPAD_RIGHT
                        || kc == KeyEvent.KEYCODE_DPAD_UP || kc == KeyEvent.KEYCODE_DPAD_DOWN) {
                    boolean horizontalOnTabs = (kc == KeyEvent.KEYCODE_DPAD_LEFT || kc == KeyEvent.KEYCODE_DPAD_RIGHT)
                            && isTopTabFocused();
                    if (!horizontalOnTabs) {
                        navSounds.playMove();
                    }
                } else if (kc == KeyEvent.KEYCODE_DPAD_CENTER || kc == KeyEvent.KEYCODE_ENTER) {
                    navSounds.playSelect();
                }
            }
        }
        if (quickSettingsOverlay != null && quickSettingsOverlay.getVisibility() == View.VISIBLE) {
            int code = event.getKeyCode();
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_DPAD_LEFT) {
                    closeQuickSettingsDrawer();
                    return true;
                }
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    return true; // Clamp inside Quick Settings drawer
                }
            }
            return super.dispatchKeyEvent(event);
        }
        if (sortingPackage != null) {
            int code = event.getKeyCode();
            boolean isSortKey = (code == KeyEvent.KEYCODE_DPAD_LEFT
                    || code == KeyEvent.KEYCODE_DPAD_RIGHT
                    || code == KeyEvent.KEYCODE_DPAD_UP
                    || code == KeyEvent.KEYCODE_DPAD_DOWN
                    || code == KeyEvent.KEYCODE_DPAD_CENTER
                    || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_BACK);
            if (isSortKey) {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                        stepSortingApp(-1);
                    } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        stepSortingApp(1);
                    } else if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                        finishSortingMode(true);
                    } else if (code == KeyEvent.KEYCODE_BACK) {
                        finishSortingMode(false);
                    }
                }
                return true;
            }
        } else if (event.getAction() == KeyEvent.ACTION_UP
                && (System.currentTimeMillis() - sortJustEndedAt) < 350L) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_DPAD_CENTER
                    || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_BACK) {
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (activeTab != TAB_HOME) {
                selectTab(TAB_HOME, true);
                showFeedback("Returned to Home");
                return true;
            }
            if (homeScrollView != null && homeScrollView.getScrollY() > 10) {
                homeScrollView.smoothScrollTo(0, 0);
                focusFirstHomeApp();
                return true;
            }
        }
        if (keyCode == KeyEvent.KEYCODE_SEARCH) {
            showInteractiveSearchDialog();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_MENU) {
            showProfileDialog();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void registerReceivers() {
        pkgReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                AppCatalog.invalidateCache();
                ContinueWatchingStore.pruneUninstalledPackages(MainActivity.this);
                reloadAppsAndContinueWatching();
                // Auto-optimize Hero source & Stremio/Nuvio Series rows whenever an app is installed or removed!
                lastKnownStremioInstalled = HighlightsRepository.hasStremio(MainActivity.this);
                lastKnownNuvioInstalled = HighlightsRepository.hasNuvio(MainActivity.this);
                loadHighlights(false);
            }
        };
        IntentFilter pkgFilter = new IntentFilter();
        pkgFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        pkgFilter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        pkgFilter.addDataScheme("package");
        registerReceiverCompat(pkgReceiver, pkgFilter, true);

        cwReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                refreshContinueWatchingViews();
                if (HighlightsRepository.SRC_CONTINUE_WATCHING.equals(
                        HighlightsRepository.getSelectedSource(MainActivity.this))) {
                    highlightIndex = 0;
                    loadHighlights(false);
                }
            }
        };
        registerReceiverCompat(cwReceiver, new IntentFilter(ContinueWatchingStore.ACTION_UPDATED), false);

        wlReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                updateHeroWatchLaterButton();
                libraryDirty = true;
                if (activeTab == TAB_LIBRARY) rebuildLibraryPerAppRows();
                refreshSettingsSummary();
            }
        };
        registerReceiverCompat(wlReceiver, new IntentFilter(WatchLaterStore.ACTION_UPDATED), false);

        syncedLibReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                libraryDirty = true;
                if (activeTab == TAB_LIBRARY) rebuildLibraryPerAppRows();
                if (HighlightsRepository.SRC_NUVIO_LIBRARY.equals(
                        HighlightsRepository.getSelectedSource(MainActivity.this))) {
                    loadHighlights(false);
                }
                refreshSettingsSummary();
            }
        };
        IntentFilter syncFilter = new IntentFilter(SyncedLibraryStore.ACTION_UPDATED);
        syncFilter.addAction(NuvioCloudSync.ACTION_AUTH_CHANGED);
        registerReceiverCompat(syncedLibReceiver, syncFilter, false);

        // Automatically refresh live cinema & platform highlights at midnight every single day!
        dateReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                if (!isActivityResumed || !isDeviceInteractive()) return;
                refreshDateAndGreeting();
                if (isOnline()) {
                    loadHighlights(true);
                }
            }
        };
        registerReceiverCompat(dateReceiver, new IntentFilter(Intent.ACTION_DATE_CHANGED), true);

        // Seamless Direct-Boot -> Unlocked handoff: immediately reloads CE prefs & Nuvio data once FBE unlocks!
        userUnlockedReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                ImageLoader.init(MainActivity.this);
                AppCatalog.invalidateCache();
                MediaSyncReceiver.ingestIfNewer(MainActivity.this);
                reloadAppsAndContinueWatching();
                loadHighlights(false);
                libraryDirty = true;
                if (activeTab == TAB_LIBRARY) rebuildLibraryPerAppRows();
                refreshSettingsSummary();
                mirrorDirectBootFlagsIfUnlocked();
            }
        };
        registerReceiverCompat(userUnlockedReceiver, new IntentFilter(Intent.ACTION_USER_UNLOCKED), true);
    }

    @SuppressWarnings("UnspecifiedRegisterReceiverFlag")
    private void registerReceiverCompat(BroadcastReceiver r, IntentFilter f, boolean exported) {
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(r, f, exported ? Context.RECEIVER_EXPORTED : Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(r, f);
        }
    }

    private void smoothScrollSection(View section) {
        if (section == null) return;
        if (homeColumn != null && isDescendantOf(section, homeColumn)) {
            smoothScrollHomeTo(section);
        } else if (libraryRowsContainer != null && isDescendantOf(section, libraryRowsContainer)) {
            smoothScrollLibraryTo(section);
        }
    }

    private void smoothScrollLibraryTo(View section) {
        if (libraryTabView == null || libraryRowsContainer == null || section == null) return;
        libraryTabView.post(() -> {
            if (libraryTabView == null || libraryRowsContainer == null || !section.isAttachedToWindow()) return;
            int viewH = libraryTabView.getHeight();
            if (viewH <= 0) return;

            if (libraryRowsContainer.getChildCount() > 0 && section == libraryRowsContainer.getChildAt(0)) {
                libraryTabView.smoothScrollTo(0, 0);
                return;
            }

            Rect r = new Rect();
            section.getDrawingRect(r);
            try {
                libraryRowsContainer.offsetDescendantRectToMyCoords(section, r);
            } catch (IllegalArgumentException ignored) {
                return;
            }
            int secTop = r.top;
            int secBottom = r.bottom;
            int topPad = Math.round(screenH * 0.022f);
            int bottomPad = Math.round(screenH * 0.045f);
            int curY = libraryTabView.getScrollY();
            int maxScroll = Math.max(0, libraryRowsContainer.getHeight() - viewH);
            int targetY = curY;

            if (secBottom + bottomPad > curY + viewH) {
                targetY = Math.min(maxScroll, secBottom - viewH + bottomPad);
            } else if (secTop - topPad < curY) {
                targetY = Math.max(0, secTop - topPad);
            }
            if (targetY != curY) {
                libraryTabView.smoothScrollTo(0, targetY);
            }
        });
    }

    private void smoothScrollHomeTo(View section) {
        if (homeScrollView == null || homeColumn == null || section == null) return;
        homeScrollView.post(() -> {
            if (homeScrollView == null || homeColumn == null || !section.isAttachedToWindow()) return;
            int viewH = homeScrollView.getHeight();
            if (viewH <= 0) return;

            if (section == heroCardView || section == trendingSectionContainer
                    || section == nuvioSeriesSectionContainer) {
                homeScrollView.smoothScrollTo(0, 0);
                return;
            }
            if (section == homeUpdateFooter) {
                int maxScroll = Math.max(0, homeColumn.getHeight() - viewH);
                homeScrollView.smoothScrollTo(0, maxScroll);
                return;
            }

            Rect r = new Rect();
            section.getDrawingRect(r);
            try {
                homeColumn.offsetDescendantRectToMyCoords(section, r);
            } catch (IllegalArgumentException ignored) {
                return;
            }
            int secTop = r.top;
            int secBottom = r.bottom;
            int bottomPad = Math.round(screenH * 0.045f);
            int topPad = Math.round(screenH * 0.030f);

            int curY = homeScrollView.getScrollY();
            int maxScroll = Math.max(0, homeColumn.getHeight() - viewH);
            int targetY = curY;

            if (secBottom + bottomPad > curY + viewH) {
                // Section extends below viewport -> scroll down smoothly so full section + labels are visible
                targetY = Math.min(maxScroll, secBottom - viewH + bottomPad);
            } else if (secTop - topPad < curY) {
                // Section is above current viewport -> scroll up smoothly to show its heading cleanly
                targetY = Math.max(0, secTop - topPad);
            }

            if (targetY != curY) {
                homeScrollView.smoothScrollTo(0, targetY);
            }
        });
    }

    private TextView buildFeedbackPill() {
        TextView tv = new TextView(this);
        tv.setTextColor(Color.WHITE);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.019f);
        tv.setPadding(Math.round(screenW * 0.018f), Math.round(screenH * 0.011f),
                Math.round(screenW * 0.018f), Math.round(screenH * 0.011f));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xF0101A30);
        bg.setCornerRadius(screenH * 0.05f);
        bg.setStroke(2, 0x887CB2FF);
        tv.setBackground(bg);
        tv.setLetterSpacing(0.01f);
        tv.setAlpha(0f);
        tv.setElevation(24f);
        return tv;
    }

    private void showFeedback(String msg) {
        // Popup banners removed globally per user preference (no floating toast pills on button clicks or Hero nav).
    }

    private void showFeedback(String msg, boolean persistent) {
        // Popup banners removed globally per user preference.
    }

    // =========================================================================
    // TOP BAR (Device Settings Gear + Custom Profile)
    // =========================================================================
    private View buildTopBarForStyle(String style) {
        return buildCinemaTopBar();
    }

    // Prototype C Top Bar: MN TV · Search · [Home] · Apps · Library · Customize ... Settings · Wi-Fi · Clock · Profile
    private View buildCinemaTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        bar.setPadding(outerPad, Math.round(screenH * 0.026f), outerPad, Math.round(screenH * 0.018f));

        TextView brand = new TextView(this);
        brand.setText("MN TV");
        brand.setTextColor(Color.WHITE);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        brand.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0275f);
        brand.setLetterSpacing(0.03f);
        LinearLayout.LayoutParams brandLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brandLp.setMarginEnd(Math.round(screenW * 0.024f));
        bar.addView(brand, brandLp);

        // Liquid Glass Voice + Movie Search Pill right before the Liquid Glass tab capsule
        float spRad = screenH * 0.05f;
        LiquidGlassView searchGlass = new LiquidGlassView(this, spRad, 0xA6111A2B);
        searchGlass.setSpecStrength(0.86f);
        FrameLayout searchPillWrap = new FrameLayout(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                int w = getMeasuredWidth(), h = getMeasuredHeight();
                if (w > 0 && h > 0) {
                    searchGlass.measure(
                            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
                }
            }
        };
        searchPillWrap.setFocusable(true);
        searchPillWrap.setFocusableInTouchMode(true);
        searchPillWrap.setClickable(true);
        searchPillWrap.setSoundEffectsEnabled(false);
        searchPillWrap.setClipChildren(false);
        searchPillWrap.setClipToPadding(false);
        searchPillWrap.addView(searchGlass, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout searchPill = new LinearLayout(this);
        searchPill.setOrientation(LinearLayout.HORIZONTAL);
        searchPill.setGravity(Gravity.CENTER_VERTICAL);
        int spPadX = Math.round(screenW * 0.015f);
        // Match MorphingTabBar exact total vertical height (containerPad 0.0055f + vPad 0.0095f = 0.0150f)!
        int spPadY = Math.round(screenH * 0.0150f);
        searchPill.setPadding(spPadX, spPadY, spPadX, spPadY);
        int sIconSz = Math.round(screenH * 0.021f);
        ImageView sIcon = new ImageView(this);
        sIcon.setImageResource(R.drawable.ic_search);
        sIcon.setColorFilter(0xFFD0DCF0, PorterDuff.Mode.SRC_IN);
        LinearLayout.LayoutParams siLp = new LinearLayout.LayoutParams(sIconSz, sIconSz);
        siLp.setMarginEnd(Math.round(screenW * 0.006f));
        searchPill.addView(sIcon, siLp);
        TextView sLbl = new TextView(this);
        sLbl.setText("Search");
        sLbl.setTextColor(0xFFD0DCF0);
        sLbl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        sLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0205f);
        searchPill.addView(sLbl);
        searchPillWrap.addView(searchPill, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        searchPillWrap.setOnFocusChangeListener((v, hasFocus) -> {
            searchGlass.setVisibility(hasFocus ? View.INVISIBLE : View.VISIBLE);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(spRad);
            bg.setColor(hasFocus ? Color.WHITE : Color.TRANSPARENT);
            searchPillWrap.setBackground(bg);
            sLbl.setTextColor(hasFocus ? 0xFF0A0F1A : 0xFFD0DCF0);
            sLbl.setTypeface(Typeface.create("sans-serif-medium", hasFocus ? Typeface.BOLD : Typeface.NORMAL));
            sIcon.setColorFilter(hasFocus ? 0xFF0A0F1A : 0xFFD0DCF0, PorterDuff.Mode.SRC_IN);
            animateFocusScale(v, hasFocus, 1.07f);
        });
        searchPillWrap.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                MotionEngine.triggerBoundaryBounce(v, View.FOCUS_LEFT);
                if (navSounds != null) navSounds.playLimit();
                return true;
            }
            return false;
        });
        searchPillWrap.setOnClickListener(v -> showInteractiveSearchDialog());
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.setMarginEnd(Math.round(screenW * 0.012f));
        bar.addView(searchPillWrap, spLp);

        // Pattern 1: Apple tvOS Morphing Sliding Pill Indicator inside dark glassmorphic pill container!
        String[] tabLabels = {"Home", "Apps", "Library", "Customize"};
        morphingTabBar = new MorphingTabBar(this, tabLabels, screenW, screenH,
                new MorphingTabBar.OnTabSelectListener() {
                    @Override
                    public void onTabFocused(int index) {
                        if (index != activeTab && !suppressTabFocusSwitch) {
                            selectTab(index, false);
                        }
                        ambientGlow.animateToColor(0xFF1A2844);
                        if (activeTab == TAB_HOME && homeScrollView != null) homeScrollView.smoothScrollTo(0, 0);
                    }

                    @Override
                    public void onTabClicked(int index) {
                        selectTab(index, true);
                    }
                });
        TextView[] barTabs = morphingTabBar.getTabViews();
        for (int i = 0; i < barTabs.length && i < tabViews.length; i++) {
            tabViews[i] = barTabs[i];
            navAnchorViews[i] = barTabs[i];
        }
        morphingTabBar.setActiveTab(activeTab, false);
        LinearLayout.LayoutParams mtbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mtbLp.setMarginEnd(Math.round(screenW * 0.012f));
        bar.addView(morphingTabBar, mtbLp);

        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        // Right System Controls inside a matching Liquid Glass pill so Clock/Wi-Fi/Settings stay 100% crisp over bright Hero backgrounds!
        int iconBtnSize = Math.round(screenH * 0.042f);
        int iconGap = Math.round(screenW * 0.007f);
        float rightRad = screenH * 0.05f;
        LiquidGlassView rightGlass = new LiquidGlassView(this, rightRad, 0xA6111A2B);
        rightGlass.setSpecStrength(0.84f);
        FrameLayout rightPillWrap = new FrameLayout(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                int w = getMeasuredWidth(), h = getMeasuredHeight();
                if (w > 0 && h > 0) {
                    rightGlass.measure(
                            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
                }
            }
        };
        rightPillWrap.setClipChildren(false);
        rightPillWrap.setClipToPadding(false);
        rightPillWrap.addView(rightGlass, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout rightRow = new LinearLayout(this);
        rightRow.setOrientation(LinearLayout.HORIZONTAL);
        rightRow.setGravity(Gravity.CENTER_VERTICAL);
        rightRow.setClipChildren(false);
        rightRow.setClipToPadding(false);
        int rPadY = Math.max(4, Math.round(screenH * 0.0055f));
        int rPadX = Math.round(screenW * 0.007f);
        rightRow.setPadding(rPadX, rPadY, rPadX, rPadY);

        ImageView devSettingsBtn = makeCircleIconButton(R.drawable.ic_settings, iconBtnSize, 0x00000000);
        devSettingsBtn.setColorFilter(0xFFEAF3FF, PorterDuff.Mode.SRC_IN);
        devSettingsBtn.setOnClickListener(v -> showDeviceSettingsDialog());
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(iconBtnSize, iconBtnSize);
        sLp.setMarginEnd(iconGap);
        rightRow.addView(devSettingsBtn, sLp);

        wifiBtn = makeCircleIconButton(R.drawable.ic_wifi_full, iconBtnSize, 0x00000000);
        wifiBtn.setOnClickListener(v -> {
            updateWifiBadge();
            openWifiSettings();
        });
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(iconBtnSize, iconBtnSize);
        wLp.setMarginEnd(Math.round(screenW * 0.007f));
        rightRow.addView(wifiBtn, wLp);

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("h:mm a");
        clock.setTextColor(0xFFF0F5FF);
        clock.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0195f);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.setMarginEnd(Math.round(screenW * 0.010f));
        rightRow.addView(clock, cLp);

        rightRow.addView(buildProfileButton(iconBtnSize), new LinearLayout.LayoutParams(iconBtnSize, iconBtnSize));
        rightPillWrap.addView(rightRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bar.addView(rightPillWrap, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        updateWifiBadge();
        return bar;
    }

    private boolean isTopTabFocused() {
        View cur = getCurrentFocus();
        if (cur == null) return false;
        for (TextView tv : tabViews) {
            if (tv == cur) return true;
        }
        return false;
    }

    private TextView makeNavTab(int tabIdx, String label, boolean glassPillStyle) {
        TextView tab = new TextView(this);
        tab.setId(View.generateViewId());
        tab.setSoundEffectsEnabled(false);
        tab.setText(label);
        tab.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        tab.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.021f);
        tab.setGravity(Gravity.CENTER);
        int hPad = Math.round(screenW * 0.0185f);
        int vPad = Math.round(screenH * 0.0105f);
        tab.setPadding(hPad, vPad, hPad, vPad);
        tab.setFocusable(true);
        tab.setFocusableInTouchMode(true);
        // Pressing OK on a tab enters that section's content directly; navigating Left/Right switches live on focus!
        tab.setOnClickListener(v -> selectTab(tabIdx, true));
        tab.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && tabIdx != activeTab && !suppressTabFocusSwitch) {
                selectTab(tabIdx, false);
            }
            styleTab(tab, tabIdx == activeTab, hasFocus, glassPillStyle);
            animateFocusScale(v, hasFocus, 1.05f);
            if (hasFocus) {
                ambientGlow.animateToColor(0xFF1A2844);
                if (activeTab == TAB_HOME && homeScrollView != null) homeScrollView.smoothScrollTo(0, 0);
            }
        });
        return tab;
    }

    private View findFirstFocusableInActiveTab() {
        if (activeTab == TAB_HOME) {
            if (heroPlayBtnView != null && heroPlayBtnView.getVisibility() == View.VISIBLE) {
                return heroPlayBtnView;
            }
            if (greetSearchBtn != null && greetSearchBtn.getVisibility() == View.VISIBLE) {
                return greetSearchBtn;
            }
            if (yourAppsRv != null) {
                RecyclerView.ViewHolder vh = yourAppsRv.findViewHolderForAdapterPosition(0);
                if (vh != null && vh.itemView != null) return vh.itemView;
                return yourAppsRv;
            }
        } else if (activeTab == TAB_APPS && allAppsGridRv != null) {
            RecyclerView.ViewHolder vh = allAppsGridRv.findViewHolderForAdapterPosition(0);
            if (vh != null && vh.itemView != null) return vh.itemView;
            return allAppsGridRv;
        } else if (activeTab == TAB_LIBRARY && libraryTabView != null) {
            return FocusFinder.getInstance().findNextFocus(libraryTabView, null, View.FOCUS_DOWN);
        } else if (activeTab == TAB_SETTINGS && settingsTabView != null) {
            return FocusFinder.getInstance().findNextFocus(settingsTabView, null, View.FOCUS_DOWN);
        }
        return null;
    }

    private FrameLayout buildProfileButton(int avatarSize) {
        profileBtn = new FrameLayout(this);
        profileBtn.setFocusable(true);
        profileBtn.setFocusableInTouchMode(true);
        profileBtn.setSoundEffectsEnabled(false);
        int ringInset = Math.max(2, Math.round(avatarSize * 0.05f));
        profileBtn.setPadding(ringInset, ringInset, ringInset, ringInset);

        profileIconView = new ImageView(this);
        profileIconView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        profileIconView.setClipToOutline(true);
        profileIconView.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        profileBtn.addView(profileIconView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        profileInitialView = new TextView(this);
        profileInitialView.setTextColor(0xFFF0F5FF);
        profileInitialView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        profileInitialView.setTextSize(TypedValue.COMPLEX_UNIT_PX, avatarSize * 0.44f);
        profileInitialView.setGravity(Gravity.CENTER);
        profileInitialView.setVisibility(View.GONE);
        profileBtn.addView(profileInitialView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        profileBtn.setOnFocusChangeListener((v, hasFocus) -> {
            styleAvatar(profileBtn, hasFocus);
            animateFocusScale(v, hasFocus, 1.14f);
            if (hasFocus) ambientGlow.animateToColor(0xFF3E6AE1);
        });
        profileBtn.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                MotionEngine.triggerBoundaryBounce(v, View.FOCUS_RIGHT);
                if (navSounds != null) navSounds.playLimit();
                return true;
            }
            return false;
        });
        profileBtn.setOnClickListener(v -> showProfileDialog());
        refreshProfileAvatar();
        return profileBtn;
    }

    private void refreshProfileAvatar() {
        if (profileBtn == null) return;
        String avatar = LauncherPrefs.getProfileAvatar(this);
        Bitmap bmp = AvatarCatalog.loadBitmap(this, avatar);
        if (bmp != null) {
            profileInitialView.setVisibility(View.GONE);
            profileIconView.setVisibility(View.VISIBLE);
            profileIconView.setImageBitmap(bmp);
        } else {
            String name = LauncherPrefs.getProfileName(this);
            profileIconView.setVisibility(View.GONE);
            profileInitialView.setVisibility(View.VISIBLE);
            String letter = (!name.isEmpty()) ? name.substring(0, 1).toUpperCase(Locale.US) : "G";
            profileInitialView.setText(letter);
        }
        styleAvatar(profileBtn, profileBtn.hasFocus());
    }

    private void updateWifiBadge() {
        int iconRes = R.drawable.ic_wifi_off;
        int tint = 0xFFFF8A65;
        String label = "Offline";

        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            Network net = (cm != null) ? cm.getActiveNetwork() : null;
            NetworkCapabilities caps = (cm != null && net != null) ? cm.getNetworkCapabilities(net) : null;

            if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                    iconRes = R.drawable.ic_ethernet;
                    tint = 0xFFE6F6FF;
                    label = "Ethernet";
                } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    int rssi = -60;
                    if (Build.VERSION.SDK_INT >= 29) {
                        int s = caps.getSignalStrength();
                        if (s != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED) rssi = s;
                    }
                    if (rssi == -60) {
                        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                        if (wm != null) {
                            @SuppressWarnings("deprecation")
                            WifiInfo wi = wm.getConnectionInfo();
                            if (wi != null && wi.getRssi() != -127 && wi.getRssi() < 0) {
                                rssi = wi.getRssi();
                            }
                        }
                    }
                    @SuppressWarnings("deprecation")
                    int level = WifiManager.calculateSignalLevel(rssi, 5);
                    if (level >= 3) {
                        iconRes = R.drawable.ic_wifi_full;
                        tint = 0xFFEAF3FF;
                        label = "Wi-Fi (Strong)";
                    } else if (level == 2) {
                        iconRes = R.drawable.ic_wifi_med;
                        tint = 0xFFEAF3FF;
                        label = "Wi-Fi (Medium)";
                    } else {
                        iconRes = R.drawable.ic_wifi_weak;
                        tint = 0xFFFFD27D;
                        label = "Wi-Fi (Weak)";
                    }
                } else {
                    iconRes = R.drawable.ic_wifi_full;
                    tint = 0xFFEAF3FF;
                    label = "Online";
                }
            }
        } catch (Throwable ignored) {
            if (isOnline()) {
                iconRes = R.drawable.ic_wifi_full;
                tint = 0xFFEAF3FF;
                label = "Online";
            }
        }

        lastNetworkStatusLabel = label;
        if (wifiBtn != null) {
            if (lastNetworkIconRes != iconRes) {
                lastNetworkIconRes = iconRes;
                wifiBtn.setImageResource(iconRes);
                wifiBtn.animate().scaleX(1.12f).scaleY(1.12f).setDuration(120)
                        .withEndAction(() -> wifiBtn.animate().scaleX(1f).scaleY(1f).setDuration(140).start())
                        .start();
            }
            wifiBtn.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
            wifiBtn.setContentDescription(label);
        }
    }

    private ImageView makeCircleIconButton(int iconRes, int sizePx, int fillColor) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        int pad = Math.round(sizePx * 0.24f);
        iv.setPadding(pad, pad, pad, pad);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setFocusable(true);
        iv.setFocusableInTouchMode(true);
        styleCircleIcon(iv, fillColor, false);
        iv.setOnFocusChangeListener((v, hasFocus) -> {
            styleCircleIcon(iv, fillColor, hasFocus);
            animateFocusScale(v, hasFocus, 1.12f);
            if (hasFocus) ambientGlow.animateToColor(0xFF3E6AE1);
        });
        return iv;
    }

    private void styleCircleIcon(View v, int baseFill, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(focused ? 0xCC2B3C5E : baseFill);
        if (focused) {
            d.setStroke(Math.max(2, Math.round(screenH * 0.0032f)), Color.WHITE);
        } else if (baseFill != 0) {
            d.setStroke(1, 0x2AFFFFFF);
        }
        v.setBackground(d);
    }

    private void styleAvatar(View v, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(LauncherPrefs.getProfileColor(this));
        if (focused) {
            d.setStroke(Math.max(2, Math.round(screenH * 0.0036f)), Color.WHITE);
        } else {
            d.setStroke(Math.max(1, Math.round(screenH * 0.0016f)), 0x44FFFFFF);
        }
        v.setBackground(d);
    }

    private void styleTab(TextView tv, boolean selected, boolean focused, boolean glassPill) {
        if (tv == null) return;
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.05f);
        if (selected || focused) {
            // Exact Prototype C pure solid white pill with crisp dark text (ZERO clunky blue ring!)
            d.setColor(focused ? Color.WHITE : 0xF2F5F8FC);
            tv.setTextColor(0xFF0A0F1A);
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            tv.setElevation(focused ? 16f : 8f);
        } else {
            d.setColor(Color.TRANSPARENT);
            tv.setTextColor(0xFFBAC8DC);
            tv.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
            tv.setElevation(0f);
        }
        tv.setBackground(d);
    }

    private View viewForTab(int tab) {
        if (tab == TAB_HOME) return homeScrollView;
        if (tab == TAB_APPS) return appsTabView;
        if (tab == TAB_LIBRARY) return libraryTabView;
        return settingsTabView;
    }

    private void selectTab(int tab, boolean moveFocusToContent) {
        int prevTab = activeTab;
        boolean changed = (tab != activeTab);
        activeTab = tab;
        if (changed && navSounds != null) navSounds.playTab();
        if (morphingTabBar != null) {
            morphingTabBar.setActiveTab(activeTab, changed);
        }

        updateHeroBackdropVisibility(changed);

        View prevView = viewForTab(prevTab);
        View targetView = viewForTab(tab);

        // Cancel any lingering transitions cleanly (zero layout shift & instant responsiveness!)
        View[] allTabs = {homeScrollView, appsTabView, libraryTabView, settingsTabView};
        for (View v : allTabs) {
            if (v == null) continue;
            v.animate().cancel();
            if (v != targetView && (!changed || v != prevView)) {
                v.setVisibility(View.GONE);
                v.setAlpha(1f);
                v.setTranslationX(0f);
            }
        }

        if (changed && targetView != null) {
            // Pattern 2: Fade-Through & Subtle Shared-Axis Slide (18px shift, 300ms, cubic-bezier(0.22, 1, 0.36, 1))
            int dir = (tab > prevTab) ? 1 : -1;
            float shiftPx = Math.round(screenW * 0.0095f); // ~18px at 1080p (15-20px spec)

            if (prevView != null && prevView != targetView && prevView.getVisibility() == View.VISIBLE) {
                final int fadingTab = prevTab;
                prevView.animate()
                        .alpha(0f)
                        .translationX(-dir * shiftPx)
                        .setDuration(220)
                        .withLayer()
                        .setInterpolator(tvosEase)
                        .withEndAction(() -> {
                            if (activeTab != fadingTab) {
                                prevView.setVisibility(View.GONE);
                                prevView.setAlpha(1f);
                                prevView.setTranslationX(0f);
                            }
                        }).start();
            }
            targetView.setVisibility(View.VISIBLE);
            targetView.bringToFront();
            targetView.setAlpha(0f);
            targetView.setScaleX(1f);
            targetView.setScaleY(1f);
            targetView.setTranslationY(0f);
            targetView.setTranslationX(dir * shiftPx);
            targetView.animate()
                    .alpha(1f)
                    .translationX(0f)
                    .setDuration(300)
                    .withLayer()
                    .setInterpolator(tvosEase)
                    .start();
        } else if (targetView != null) {
            targetView.setVisibility(View.VISIBLE);
            targetView.setAlpha(1f);
            targetView.setTranslationX(0f);
        }

        if (tab == TAB_HOME && homeScrollView != null) {
            if (homeScrollView.getScrollY() != 0) homeScrollView.scrollTo(0, 0);
        } else if (tab == TAB_LIBRARY) {
            if (libraryTabView != null && libraryTabView.getScrollY() != 0) libraryTabView.scrollTo(0, 0);
            if (libraryDirty) rebuildLibraryPerAppRows();
            if (isOnline()) NuvioCloudSync.syncIfSignedIn(this, false);
        } else if (tab == TAB_SETTINGS) {
            if (settingsTabView != null && settingsTabView.getScrollY() != 0) settingsTabView.scrollTo(0, 0);
            refreshSettingsSummary();
        }
        updateTopBarForScroll(0);

        if (moveFocusToContent) {
            if (tab == TAB_HOME) {
                focusFirstHomeApp();
            } else if (tab == TAB_APPS) {
                allAppsGridRv.post(() -> allAppsGridRv.requestFocus());
            } else if (tab == TAB_LIBRARY) {
                libraryTabView.post(() -> libraryTabView.requestFocus());
            } else if (tab == TAB_SETTINGS) {
                settingsTabView.post(() -> settingsTabView.requestFocus());
            }
        }
    }

    // =========================================================================
    // HOME VIEW BUILDER FOR ALL 3 LAUNCHER STYLES (Bulletproof Vertical Focus!)
    // =========================================================================
    private ScrollView buildHomeScrollViewForStyle(String style) {
        ScrollView scroll = new ScrollView(this) {
            @Override
            public boolean arrowScroll(int direction) {
                if (direction == View.FOCUS_DOWN || direction == View.FOCUS_UP) {
                    View cur = findFocus();
                    View next = findHomeVerticalTarget(cur, direction);
                    if (next != null) {
                        next.requestFocus();
                        return true;
                    }
                }
                return super.arrowScroll(direction);
            }

            @Override
            public View focusSearch(View focused, int direction) {
                if (direction == View.FOCUS_DOWN || direction == View.FOCUS_UP) {
                    View next = findHomeVerticalTarget(focused, direction);
                    if (next != null) return next;
                }
                return super.focusSearch(focused, direction);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);
        scroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            updateHeroBackdropVisibility(false);
            if (activeTab == TAB_HOME) updateTopBarForScroll(scrollY);
        });

        homeColumn = new LinearLayout(this);
        homeColumn.setOrientation(LinearLayout.VERTICAL);
        homeColumn.setClipChildren(false);
        homeColumn.setClipToPadding(false);

        int topClearance = Math.round(screenH * 0.112f);
        homeColumn.setPadding(0, topClearance, 0, Math.round(screenH * 0.050f));

        // Reset foreground view references (heroBackdropImage stays in full-bleed homeHeroBackdropLayer!)
        heroCardView = null;
        heroContentGroup = null;
        heroSourcePill = null;
        heroLogoImage = null;
        heroTitle = null;
        heroMetaRow = null;
        heroYearText = null;
        heroRuntimeText = null;
        heroRatingText = null;
        heroImdbBadge = null;
        heroGenresText = null;
        heroSubtitle = null;
        heroActionBar = null;
        heroPlayText = null;
        heroPlayBtnView = null;
        heroWatchLaterBtn = null;
        heroTrailerBtn = null;
        heroPauseBtn = null;
        heroDotsRow = null;
        nuvioSeriesSectionContainer = null;
        nuvioSeriesHeading = null;
        nuvioSeriesRv = null;
        nuvioSeriesAdapter = null;
        cinemaGreetingTitle = null;
        greetSearchBtn = null;
        greetCustomizeBtn = null;

        int contentW = screenW - 2 * outerPad;
        buildCinemaHeroSection(homeColumn);

        // Prototype C Row Order: Trending TV Series -> Your apps -> Continue Watching -> Updates & Feedback!
        buildFeaturedSuggestionsSection(homeColumn, contentW);
        buildNuvioSeriesSection(homeColumn, contentW);
        buildYourAppsSection(homeColumn, contentW);

        LinearLayout lowerPadded = new LinearLayout(this);
        lowerPadded.setOrientation(LinearLayout.VERTICAL);
        lowerPadded.setClipChildren(false);
        lowerPadded.setClipToPadding(false);
        lowerPadded.setPadding(outerPad, 0, outerPad, 0);
        buildContinueWatchingSection(lowerPadded, contentW);
        buildHomeUpdateFooterSection(lowerPadded);
        homeColumn.addView(lowerPadded, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scroll.addView(homeColumn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        updateHeroBackdropVisibility(false);
        return scroll;
    }

    // --- CINEMA HERO (Live Suggestions OR Clean Personal Greeting when Hero Suggestions is OFF) ---
    private void buildCinemaHeroSection(LinearLayout parent) {
        if (!LauncherPrefs.showHeroSuggestions(this)) {
            // User turned OFF Hero Suggestions -> clean personal greeting banner!
            LinearLayout greetCard = new LinearLayout(this);
            greetCard.setOrientation(LinearLayout.VERTICAL);
            greetCard.setGravity(Gravity.CENTER_VERTICAL);
            int padX = Math.round(screenW * 0.028f);
            int padY = Math.round(screenH * 0.032f);
            greetCard.setPadding(padX, padY, padX, padY);
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                    new int[]{0xC814213B, 0xC80C1222});
            bg.setCornerRadius(screenH * 0.022f);
            bg.setStroke(2, 0x28FFFFFF);
            greetCard.setBackground(bg);

            cinemaGreetingTitle = new TextView(this);
            cinemaGreetingTitle.setTextColor(Color.WHITE);
            cinemaGreetingTitle.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            cinemaGreetingTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.046f);
            greetCard.addView(cinemaGreetingTitle);

            TextView sub = new TextView(this);
            sub.setText("Suggestions are hidden by your preference. Open Customize anytime to turn them back on.");
            sub.setTextColor(0xFFC4D1E8);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0195f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = Math.round(screenH * 0.008f);
            sLp.bottomMargin = Math.round(screenH * 0.020f);
            greetCard.addView(sub, sLp);

            LinearLayout btns = new LinearLayout(this);
            btns.setOrientation(LinearLayout.HORIZONTAL);
            btns.setClipChildren(false);
            btns.setClipToPadding(false);

            View searchPill = makeOutlinePillButton("Search Movies & Series", false);
            searchPill.setId(View.generateViewId());
            greetSearchBtn = searchPill;
            searchPill.setOnClickListener(v -> showInteractiveSearchDialog());
            LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            b1.setMarginEnd(Math.round(screenW * 0.010f));
            btns.addView(searchPill, b1);

            View customPill = makeOutlinePillButton("Customize Launcher", false);
            customPill.setId(View.generateViewId());
            greetCustomizeBtn = customPill;
            customPill.setOnClickListener(v -> selectTab(TAB_SETTINGS, true));
            btns.addView(customPill);

            searchPill.setNextFocusLeftId(searchPill.getId());
            searchPill.setNextFocusRightId(customPill.getId());
            customPill.setNextFocusLeftId(searchPill.getId());
            customPill.setNextFocusRightId(customPill.getId());
            searchPill.setOnKeyListener((v, kc, ev) -> {
                if (ev.getAction() == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_LEFT) {
                    MotionEngine.triggerBoundaryBounce(v, View.FOCUS_LEFT);
                    if (navSounds != null) navSounds.playLimit();
                    return true;
                }
                return false;
            });
            customPill.setOnKeyListener((v, kc, ev) -> {
                if (ev.getAction() == KeyEvent.ACTION_DOWN && kc == KeyEvent.KEYCODE_DPAD_RIGHT) {
                    MotionEngine.triggerBoundaryBounce(v, View.FOCUS_RIGHT);
                    if (navSounds != null) navSounds.playLimit();
                    return true;
                }
                return false;
            });

            greetCard.addView(btns);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = outerPad;
            lp.rightMargin = outerPad;
            lp.bottomMargin = Math.round(screenH * 0.028f);
            parent.addView(greetCard, lp);
            return;
        }

        // Transparent Prototype C Hero foreground floating cleanly over full-bleed homeHeroBackdropLayer!
        // Top bar (0.112) + heroH (0.410) = 0.522 -> exact Prototype C Image 1 split!
        int heroH = Math.round(screenH * 0.410f);

        heroCardView = new FrameLayout(this);
        heroCardView.setClipChildren(false);
        heroCardView.setClipToPadding(false);

        LinearLayout heroText = new LinearLayout(this);
        heroContentGroup = heroText;
        heroText.setOrientation(LinearLayout.VERTICAL);
        heroText.setGravity(Gravity.BOTTOM);
        heroText.setClipChildren(false);
        heroText.setClipToPadding(false);
        heroText.setPadding(outerPad, Math.round(screenH * 0.015f), outerPad, Math.round(screenH * 0.014f));

        // 1. Sleek Liquid Glass Source Pill: [▷ Nuvio]
        float srcRad = screenH * 0.04f;
        LiquidGlassView srcGlass = new LiquidGlassView(this, srcRad, 0xA6131C2D);
        srcGlass.setSpecStrength(0.88f);
        FrameLayout srcPillOuter = new FrameLayout(this) {
            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec);
                int w = getMeasuredWidth(), h = getMeasuredHeight();
                if (w > 0 && h > 0) {
                    srcGlass.measure(
                            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
                }
            }
        };
        srcPillOuter.addView(srcGlass, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout srcPillWrap = new LinearLayout(this);
        srcPillWrap.setOrientation(LinearLayout.HORIZONTAL);
        srcPillWrap.setGravity(Gravity.CENTER_VERTICAL);
        int spX = Math.round(screenW * 0.0085f);
        int spY = Math.round(screenH * 0.0055f);
        srcPillWrap.setPadding(spX, spY, Math.round(screenW * 0.010f), spY);

        ImageView srcDot = new ImageView(this);
        srcDot.setImageResource(R.drawable.ic_play);
        srcDot.setColorFilter(0xFF9F8CFF, PorterDuff.Mode.SRC_IN);
        int sdSz = Math.round(screenH * 0.014f);
        LinearLayout.LayoutParams sdLp = new LinearLayout.LayoutParams(sdSz, sdSz);
        sdLp.setMarginEnd(Math.round(screenW * 0.005f));
        srcPillWrap.addView(srcDot, sdLp);

        heroSourcePill = new TextView(this);
        heroSourcePill.setText("Nuvio");
        heroSourcePill.setTextColor(0xFFE4ECF8);
        heroSourcePill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        heroSourcePill.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0165f);
        srcPillWrap.addView(heroSourcePill);
        srcPillOuter.addView(srcPillWrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams pillRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pillRowLp.bottomMargin = Math.round(screenH * 0.014f);
        heroText.addView(srcPillOuter, pillRowLp);

        // 2. Official logo PNG (when crisp) or Giant Regular-Weight ALL-CAPS Editorial Title (exact Prototype C!)
        heroLogoImage = new ImageView(this);
        heroLogoImage.setScaleType(ImageView.ScaleType.FIT_START);
        heroLogoImage.setAdjustViewBounds(true);
        heroLogoImage.setVisibility(View.GONE);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(
                Math.round(screenW * 0.34f), Math.round(screenH * 0.105f));
        logoLp.bottomMargin = Math.round(screenH * 0.014f);
        heroText.addView(heroLogoImage, logoLp);

        heroTitle = new TextView(this);
        heroTitle.setText("EVENING HIGHLIGHTS");
        heroTitle.setTextColor(Color.WHITE);
        heroTitle.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        heroTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.068f);
        heroTitle.setLetterSpacing(0.025f);
        heroTitle.setShadowLayer(14f, 0f, 3f, 0x80000000);
        heroTitle.setMaxLines(1);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                Math.round(screenW * 0.56f), ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.bottomMargin = Math.round(screenH * 0.014f);
        heroText.addView(heroTitle, titleLp);

        // 3. Single-Line Metadata Row + Right Minimal 4 Dots (exact Prototype C Image 1!)
        LinearLayout metaAndDotsRow = new LinearLayout(this);
        metaAndDotsRow.setOrientation(LinearLayout.HORIZONTAL);
        metaAndDotsRow.setGravity(Gravity.CENTER_VERTICAL);

        heroMetaRow = new LinearLayout(this);
        heroMetaRow.setOrientation(LinearLayout.HORIZONTAL);
        heroMetaRow.setGravity(Gravity.CENTER_VERTICAL);

        int metaGap = Math.round(screenW * 0.0085f);

        heroYearText = makeHeroMetaLabel(false);
        LinearLayout.LayoutParams yLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        yLp.setMarginEnd(metaGap);
        heroMetaRow.addView(heroYearText, yLp);

        heroRuntimeText = makeHeroMetaLabel(false);
        LinearLayout.LayoutParams rtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rtLp.setMarginEnd(metaGap);
        heroMetaRow.addView(heroRuntimeText, rtLp);

        heroImdbBadge = new TextView(this);
        heroImdbBadge.setText("IMDb");
        heroImdbBadge.setTextColor(0xFFD6E0F0);
        heroImdbBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        heroImdbBadge.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0135f);
        int imPadX = Math.round(screenW * 0.0045f);
        int imPadY = Math.round(screenH * 0.0020f);
        heroImdbBadge.setPadding(imPadX, imPadY, imPadX, imPadY);
        GradientDrawable imdbBg = new GradientDrawable();
        imdbBg.setColor(0x1EFFFFFF);
        imdbBg.setStroke(1, 0x45FFFFFF);
        imdbBg.setCornerRadius(screenH * 0.0045f);
        heroImdbBadge.setBackground(imdbBg);
        LinearLayout.LayoutParams imLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        imLp.setMarginEnd(Math.round(screenW * 0.005f));
        heroMetaRow.addView(heroImdbBadge, imLp);

        heroRatingText = makeHeroMetaLabel(false);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.setMarginEnd(metaGap);
        heroMetaRow.addView(heroRatingText, rLp);

        heroGenresText = makeHeroMetaLabel(false);
        heroGenresText.setSingleLine(true);
        heroGenresText.setEllipsize(TextUtils.TruncateAt.END);
        heroMetaRow.addView(heroGenresText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        metaAndDotsRow.addView(heroMetaRow, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        heroDotsRow = new LinearLayout(this);
        heroDotsRow.setOrientation(LinearLayout.HORIZONTAL);
        heroDotsRow.setGravity(Gravity.CENTER_VERTICAL);
        metaAndDotsRow.addView(heroDotsRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        heroText.addView(metaAndDotsRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 4. Sleek Focus-Revealed Action Row (alpha=0 when unfocused so Home stays 100% clean Prototype C;
        //    smoothly fades in when user navigates UP into Hero for Watch / Watch Later / Prev / Next!)
        heroActionBar = new LinearLayout(this);
        heroActionBar.setOrientation(LinearLayout.HORIZONTAL);
        heroActionBar.setGravity(Gravity.CENTER_VERTICAL);
        heroActionBar.setClipChildren(false);
        heroActionBar.setClipToPadding(false);
        heroActionBar.setAlpha(0f);

        heroPlayBtnView = makeHeroPlayButton();
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        playLp.setMarginEnd(Math.round(screenW * 0.009f));
        heroActionBar.addView(heroPlayBtnView, playLp);

        int actionCircleSz = Math.round(screenH * 0.044f);
        heroWatchLaterBtn = makeHeroNavArrow(R.drawable.ic_hero_info, actionCircleSz);
        heroWatchLaterBtn.setOnFocusChangeListener((v, hasFocus) -> {
            setHeroFocusState(hasFocus);
            boolean saved = isCurrentHighlightInWatchLater();
            styleWatchLaterArrow(heroWatchLaterBtn, saved, hasFocus);
            animateFocusScale(v, hasFocus, 1.10f);
            if (hasFocus) smoothScrollHomeTo(heroCardView);
        });
        heroWatchLaterBtn.setOnClickListener(v -> toggleCurrentHighlightWatchLater());
        heroWatchLaterBtn.setOnLongClickListener(v -> {
            showHighlightDetailDialog();
            return true;
        });
        LinearLayout.LayoutParams infLp = new LinearLayout.LayoutParams(actionCircleSz, actionCircleSz);
        infLp.setMarginEnd(Math.round(screenW * 0.007f));
        heroActionBar.addView(heroWatchLaterBtn, infLp);

        ImageView trailerCircleBtn = makeHeroNavArrow(R.drawable.ic_clapperboard, actionCircleSz);
        trailerCircleBtn.setOnClickListener(v -> playCurrentHighlightTrailer());
        heroTrailerBtn = trailerCircleBtn;
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(actionCircleSz, actionCircleSz);
        trLp.setMarginEnd(Math.round(screenW * 0.007f));
        heroActionBar.addView(trailerCircleBtn, trLp);

        ImageView prevBtn = makeHeroNavArrow(R.drawable.ic_chevron_left, actionCircleSz);
        prevBtn.setOnClickListener(v -> stepHighlight(-1, true));
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(actionCircleSz, actionCircleSz);
        prevLp.setMarginEnd(Math.round(screenW * 0.006f));
        heroActionBar.addView(prevBtn, prevLp);

        ImageView nextBtn = makeHeroNavArrow(R.drawable.ic_chevron_right, actionCircleSz);
        nextBtn.setOnClickListener(v -> stepHighlight(1, true));
        heroActionBar.addView(nextBtn, new LinearLayout.LayoutParams(actionCircleSz, actionCircleSz));

        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = Math.round(screenH * 0.012f);
        heroText.addView(heroActionBar, actLp);

        heroCardView.addView(heroText, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, heroH);
        heroLp.bottomMargin = Math.round(screenH * 0.004f);
        parent.addView(heroCardView, heroLp);
    }

    private void setHeroFocusState(boolean focused) {
        heroFocused = focused;
        if (heroActionBar == null) return;
        handler.post(() -> {
            if (heroActionBar == null) return;
            boolean anyHeroChildFocused = heroCardView != null && isDescendantOf(getCurrentFocus(), heroCardView);
            heroFocused = anyHeroChildFocused;
            heroActionBar.animate().cancel();
            heroActionBar.animate().alpha(anyHeroChildFocused ? 1f : 0f)
                    .setDuration(160).setInterpolator(smoothOut).start();
        });
    }

    private TextView makeHeroMetaLabel(boolean bold) {
        TextView tv = new TextView(this);
        tv.setTextColor(bold ? Color.WHITE : 0xFFC8D4E6);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif",
                bold ? Typeface.BOLD : Typeface.NORMAL));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.020f);
        tv.setShadowLayer(6f, 0f, 1f, 0x70000000);
        return tv;
    }

    // HeroStageView handles universal framing + seamless 4-edge feathering for every aspect ratio!

    // --- YOUR APPS ROW (Prototype C: 7 wide borderless brand cards + 8th peeking on right, zero clutter labels on Home!) ---
    private void buildYourAppsSection(LinearLayout parent, int contentW) {
        LinearLayout appsSec = new LinearLayout(this);
        yourAppsSection = appsSec;
        appsSec.setOrientation(LinearLayout.VERTICAL);
        appsSec.setClipChildren(false);
        appsSec.setClipToPadding(false);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(outerPad, 0, outerPad, 0);
        hdr.addView(makeSectionHeading("Your apps"));
        hdr.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        appsSec.addView(hdr);

        int appGap = Math.round(screenW * 0.014f);
        int appCardW = Math.round((screenW - outerPad - 6.35f * appGap) / 7.25f);
        int appCardH = Math.round(appCardW * 0.52f);

        yourAppsRv = makeHorizontalRow();
        int extraY = Math.round(screenH * 0.010f);
        yourAppsRv.setPadding(outerPad, extraY, outerPad, extraY);
        yourAppsRv.setClipToPadding(false);
        yourAppsAdapter = new TileAdapter(appCardW, appCardH, appGap, false, yourAppsRv, appsSec, false, false);
        yourAppsRv.setAdapter(yourAppsAdapter);

        LinearLayout.LayoutParams appsRvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        appsRvLp.topMargin = Math.round(screenH * 0.006f);
        appsSec.addView(yourAppsRv, appsRvLp);

        LinearLayout.LayoutParams appsSecLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        appsSecLp.bottomMargin = Math.round(screenH * 0.055f);
        parent.addView(appsSec, appsSecLp);
    }

    // --- FEATURED SUGGESTIONS ROW (Exact Prototype C: clean edge-to-edge 16:9 artwork, 5 full + 6th peeking!) ---
    private void buildFeaturedSuggestionsSection(LinearLayout parent, int contentW) {
        trendingSectionContainer = new LinearLayout(this);
        trendingSectionContainer.setOrientation(LinearLayout.VERTICAL);
        trendingSectionContainer.setClipChildren(false);
        trendingSectionContainer.setClipToPadding(false);

        LinearLayout trendHdr = new LinearLayout(this);
        trendHdr.setOrientation(LinearLayout.HORIZONTAL);
        trendHdr.setGravity(Gravity.CENTER_VERTICAL);
        trendHdr.setPadding(outerPad, 0, outerPad, 0);
        trendingHeading = makeSectionHeading("Trending TV Series");
        trendHdr.addView(trendingHeading);
        trendingSectionContainer.addView(trendHdr);

        int trendGap = Math.round(screenW * 0.014f);
        int trendCardW = Math.round((screenW - outerPad - 4.35f * trendGap) / 5.20f);
        int trendCardH = Math.round(trendCardW * 0.5625f);

        trendingRv = makeHorizontalRow();
        int extraY = Math.round(screenH * 0.010f);
        trendingRv.setPadding(outerPad, extraY, outerPad, extraY);
        trendingRv.setClipToPadding(false);
        trendingAdapter = new HighlightRowAdapter(trendCardW, trendCardH, trendGap, trendingRv, trendingSectionContainer, true);
        trendingRv.setAdapter(trendingAdapter);
        LinearLayout.LayoutParams trRvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trRvLp.topMargin = Math.round(screenH * 0.004f);
        trendingSectionContainer.addView(trendingRv, trRvLp);

        LinearLayout.LayoutParams trSecLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trSecLp.bottomMargin = Math.round(screenH * 0.026f);
        parent.addView(trendingSectionContainer, trSecLp);
    }

    // --- NUVIO TV POPULAR SERIES ROW (Exact Prototype C clean artwork + 6th card peeking off right edge!) ---
    private void buildNuvioSeriesSection(LinearLayout parent, int contentW) {
        nuvioSeriesSectionContainer = new LinearLayout(this);
        nuvioSeriesSectionContainer.setOrientation(LinearLayout.VERTICAL);
        nuvioSeriesSectionContainer.setClipChildren(false);
        nuvioSeriesSectionContainer.setClipToPadding(false);
        nuvioSeriesSectionContainer.setVisibility(View.GONE);

        LinearLayout nuvioHdr = new LinearLayout(this);
        nuvioHdr.setOrientation(LinearLayout.HORIZONTAL);
        nuvioHdr.setGravity(Gravity.CENTER_VERTICAL);
        nuvioHdr.setPadding(outerPad, 0, outerPad, 0);
        nuvioSeriesHeading = makeSectionHeading("Trending TV Series  •  Nuvio TV");
        nuvioHdr.addView(nuvioSeriesHeading);
        nuvioSeriesSectionContainer.addView(nuvioHdr);

        int gap = Math.round(screenW * 0.014f);
        int cardW = Math.round((screenW - outerPad - 4.35f * gap) / 5.20f);
        int cardH = Math.round(cardW * 0.5625f);

        nuvioSeriesRv = makeHorizontalRow();
        int extraY = Math.round(screenH * 0.010f);
        nuvioSeriesRv.setPadding(outerPad, extraY, outerPad, extraY);
        nuvioSeriesRv.setClipToPadding(false);
        nuvioSeriesAdapter = new HighlightRowAdapter(cardW, cardH, gap, nuvioSeriesRv, nuvioSeriesSectionContainer, true);
        nuvioSeriesRv.setAdapter(nuvioSeriesAdapter);
        LinearLayout.LayoutParams rvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rvLp.topMargin = Math.round(screenH * 0.004f);
        nuvioSeriesSectionContainer.addView(nuvioSeriesRv, rvLp);

        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        secLp.bottomMargin = Math.round(screenH * 0.026f);
        parent.addView(nuvioSeriesSectionContainer, secLp);
    }

    // --- CONTINUE WATCHING SECTION (Below Featured; Strictly Hidden When Empty!) ---
    private void buildContinueWatchingSection(LinearLayout parent, int contentW) {
        cwSectionContainer = new LinearLayout(this);
        cwSectionContainer.setOrientation(LinearLayout.VERTICAL);
        cwSectionContainer.setClipChildren(false);
        cwSectionContainer.setClipToPadding(false);
        cwSectionContainer.setVisibility(View.GONE);

        LinearLayout cwHeaderRow = new LinearLayout(this);
        cwHeaderRow.setOrientation(LinearLayout.HORIZONTAL);
        cwHeaderRow.setGravity(Gravity.CENTER_VERTICAL);
        cwHeaderRow.setClipChildren(false);
        cwHeaderRow.setClipToPadding(false);

        TextView cwHeading = makeSectionHeading("Continue watching");
        LinearLayout.LayoutParams cwhLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cwhLp.setMarginEnd(Math.round(screenW * 0.014f));
        cwHeaderRow.addView(cwHeading, cwhLp);

        cwFilterBar = new LinearLayout(this) {
            @Override
            public View focusSearch(View focused, int direction) {
                if (direction == View.FOCUS_LEFT || direction == View.FOCUS_RIGHT) {
                    int idx = indexOfChild(focused);
                    if (idx >= 0) {
                        int next = (direction == View.FOCUS_RIGHT) ? (idx + 1) : (idx - 1);
                        if (next >= 0 && next < getChildCount()) return getChildAt(next);
                        return focused; // Clamp horizontally — NEVER escape upward!
                    }
                }
                return super.focusSearch(focused, direction);
            }
        };
        cwFilterBar.setOrientation(LinearLayout.HORIZONTAL);
        cwFilterBar.setGravity(Gravity.CENTER_VERTICAL);
        cwFilterBar.setClipChildren(false);
        cwHeaderRow.addView(cwFilterBar, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        cwCountLabel = new TextView(this);
        cwCountLabel.setTextColor(0x99B4C2DE);
        cwCountLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.016f);
        cwHeaderRow.addView(cwCountLabel);

        LinearLayout.LayoutParams cwHdrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cwHdrLp.bottomMargin = Math.round(screenH * 0.008f);
        cwSectionContainer.addView(cwHeaderRow, cwHdrLp);

        int contGap = Math.round(screenW * 0.014f);
        int contCardW = (contentW - 4 * contGap) / 5;
        int contCardH = Math.round(contCardW * 0.56f);

        continueRv = makeHorizontalRow();
        continueAdapter = new ContinueAdapter(contCardW, contCardH, contGap, continueRv, cwSectionContainer);
        continueRv.setAdapter(continueAdapter);
        cwSectionContainer.addView(continueRv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams cwSecLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cwSecLp.bottomMargin = Math.round(screenH * 0.022f);
        parent.addView(cwSectionContainer, cwSecLp);
    }

    private boolean isDescendantOf(View child, View ancestor) {
        if (child == null || ancestor == null) return false;
        View cur = child;
        while (cur != null) {
            if (cur == ancestor) return true;
            if (cur.getParent() instanceof View) cur = (View) cur.getParent();
            else break;
        }
        return false;
    }

    private View firstVisibleItemOf(RecyclerView rv) {
        if (rv == null || rv.getVisibility() != View.VISIBLE) return null;
        if (rv.getChildCount() > 0) {
            View best = rv.getChildAt(0);
            for (int i = 0; i < rv.getChildCount(); i++) {
                View c = rv.getChildAt(i);
                if (c != null && c.isFocusable() && c.getLeft() >= -20) {
                    best = c;
                    break;
                }
            }
            if (best != null && best.isFocusable()) return best;
        }
        RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(0);
        return (vh != null && vh.itemView != null) ? vh.itemView : rv;
    }

    private View findHomeVerticalTarget(View focused, int direction) {
        if (focused == null) return null;
        boolean hasFeatured = trendingSectionContainer != null
                && trendingSectionContainer.getVisibility() == View.VISIBLE
                && trendingAdapter != null && trendingAdapter.getItemCount() > 0;
        boolean hasNuvio = nuvioSeriesSectionContainer != null
                && nuvioSeriesSectionContainer.getVisibility() == View.VISIBLE
                && nuvioSeriesAdapter != null && nuvioSeriesAdapter.getItemCount() > 0;
        boolean hasCw = cwSectionContainer != null
                && cwSectionContainer.getVisibility() == View.VISIBLE
                && continueAdapter != null && continueAdapter.getItemCount() > 0;
        boolean hasUpdate = homeUpdateActionPill != null
                && homeUpdateFooter != null
                && homeUpdateFooter.getVisibility() == View.VISIBLE;

        if (direction == View.FOCUS_DOWN) {
            if (focused == greetSearchBtn || focused == greetCustomizeBtn) {
                if (hasFeatured) return firstVisibleItemOf(trendingRv);
                if (hasNuvio) return firstVisibleItemOf(nuvioSeriesRv);
                return firstVisibleItemOf(yourAppsRv);
            }
            if (heroCardView != null && isDescendantOf(focused, heroCardView)) {
                if (hasFeatured) return firstVisibleItemOf(trendingRv);
                if (hasNuvio) return firstVisibleItemOf(nuvioSeriesRv);
                return firstVisibleItemOf(yourAppsRv);
            }
            if (trendingRv != null && isDescendantOf(focused, trendingRv)) {
                if (hasNuvio) return firstVisibleItemOf(nuvioSeriesRv);
                return firstVisibleItemOf(yourAppsRv);
            }
            if (nuvioSeriesRv != null && isDescendantOf(focused, nuvioSeriesRv)) {
                return firstVisibleItemOf(yourAppsRv);
            }
            if (yourAppsRv != null && isDescendantOf(focused, yourAppsRv)) {
                if (hasCw) {
                    if (cwFilterBar != null && cwFilterBar.getVisibility() == View.VISIBLE
                            && cwFilterBar.getChildCount() > 0) {
                        return cwFilterBar.getChildAt(0);
                    }
                    return firstVisibleItemOf(continueRv);
                }
                if (hasUpdate) return homeUpdateActionPill;
                return null;
            }
            if (cwFilterBar != null && isDescendantOf(focused, cwFilterBar)) {
                return firstVisibleItemOf(continueRv);
            }
            if (continueRv != null && isDescendantOf(focused, continueRv)) {
                if (hasUpdate) return homeUpdateActionPill;
                return null;
            }
        } else if (direction == View.FOCUS_UP) {
            if (focused == homeUpdateActionPill || focused == homeFeedbackActionPill
                    || focused == homeUpdateFooter || isDescendantOf(focused, homeUpdateFooter)) {
                if (hasCw) return firstVisibleItemOf(continueRv);
                return firstVisibleItemOf(yourAppsRv);
            }
            if (continueRv != null && isDescendantOf(focused, continueRv)) {
                if (cwFilterBar != null && cwFilterBar.getVisibility() == View.VISIBLE
                        && cwFilterBar.getChildCount() > 0) {
                    return cwFilterBar.getChildAt(0);
                }
                return firstVisibleItemOf(yourAppsRv);
            }
            if (cwFilterBar != null && isDescendantOf(focused, cwFilterBar)) {
                return firstVisibleItemOf(yourAppsRv);
            }
            if (yourAppsRv != null && isDescendantOf(focused, yourAppsRv)) {
                if (hasNuvio) return firstVisibleItemOf(nuvioSeriesRv);
                if (hasFeatured) return firstVisibleItemOf(trendingRv);
                if (heroPlayBtnView != null && heroPlayBtnView.getVisibility() == View.VISIBLE) {
                    return heroPlayBtnView;
                }
                if (greetSearchBtn != null && greetSearchBtn.getVisibility() == View.VISIBLE) {
                    return greetSearchBtn;
                }
                return null;
            }
            if (nuvioSeriesRv != null && isDescendantOf(focused, nuvioSeriesRv)) {
                if (hasFeatured) return firstVisibleItemOf(trendingRv);
                if (heroPlayBtnView != null && heroPlayBtnView.getVisibility() == View.VISIBLE) {
                    return heroPlayBtnView;
                }
                if (greetSearchBtn != null && greetSearchBtn.getVisibility() == View.VISIBLE) {
                    return greetSearchBtn;
                }
                return null;
            }
            if (trendingRv != null && isDescendantOf(focused, trendingRv)) {
                if (heroPlayBtnView != null && heroPlayBtnView.getVisibility() == View.VISIBLE) {
                    return heroPlayBtnView;
                }
                if (greetSearchBtn != null && greetSearchBtn.getVisibility() == View.VISIBLE) {
                    return greetSearchBtn;
                }
                return null; // Route UP cleanly to active top tab
            }
        }
        return null;
    }

    // --- ONLINE UPDATES FOOTER BAR (Only the "Check for Updates" button is focusable & clickable!) ---
    private void buildHomeUpdateFooterSection(LinearLayout parent) {
        homeUpdateFooter = new LinearLayout(this);
        homeUpdateFooter.setId(View.generateViewId());
        homeUpdateFooter.setOrientation(LinearLayout.HORIZONTAL);
        homeUpdateFooter.setGravity(Gravity.CENTER_VERTICAL);
        homeUpdateFooter.setClipChildren(false);
        homeUpdateFooter.setClipToPadding(false);
        homeUpdateFooter.setFocusable(false);
        homeUpdateFooter.setClickable(false);

        int padX = Math.round(screenW * 0.022f);
        int padY = Math.round(screenH * 0.020f);
        homeUpdateFooter.setPadding(padX, padY, padX, padY);

        GradientDrawable cardBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xD0111A2C, 0xD00B111F});
        cardBg.setCornerRadius(screenH * 0.020f);
        cardBg.setStroke(Math.max(1, Math.round(screenH * 0.0016f)), 0x26FFFFFF);
        homeUpdateFooter.setBackground(cardBg);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);

        String verName = UpdateManager.getInstalledVersionName(this, getPackageName());
        TextView title = new TextView(this);
        title.setText("System Updates  •  MN TV v" + (verName != null ? verName : "4.0"));
        title.setTextColor(0xFFF5F8FF);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0215f);
        title.setLetterSpacing(-0.01f);
        infoCol.addView(title);

        homeUpdateStatusText = new TextView(this);
        homeUpdateStatusText.setText(lastOtaStatusText);
        homeUpdateStatusText.setTextColor(0xFFA2B4D2);
        homeUpdateStatusText.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0168f);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = Math.round(screenH * 0.004f);
        infoCol.addView(homeUpdateStatusText, stLp);

        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        infoLp.rightMargin = Math.round(screenW * 0.018f);
        homeUpdateFooter.addView(infoCol, infoLp);

        homeFeedbackActionPill = new TextView(this);
        homeFeedbackActionPill.setId(View.generateViewId());
        homeFeedbackActionPill.setText("Feedback");
        homeFeedbackActionPill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        homeFeedbackActionPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0185f);
        homeFeedbackActionPill.setGravity(Gravity.CENTER);
        int bPadX = Math.round(screenW * 0.018f);
        int bPadY = Math.round(screenH * 0.011f);
        homeFeedbackActionPill.setPadding(bPadX, bPadY, bPadX, bPadY);
        homeFeedbackActionPill.setMinHeight(Math.round(screenH * 0.046f));
        homeFeedbackActionPill.setFocusable(true);
        homeFeedbackActionPill.setFocusableInTouchMode(true);
        homeFeedbackActionPill.setClickable(true);
        homeFeedbackActionPill.setSoundEffectsEnabled(false);
        styleOutlineButton(homeFeedbackActionPill, false);
        homeFeedbackActionPill.setOnFocusChangeListener((v, hasFocus) -> {
            styleOutlineButton(homeFeedbackActionPill, hasFocus);
            animateFocusScale(v, hasFocus, 1.06f);
            if (hasFocus) {
                ambientGlow.animateToColor(0xFF3E6AE1);
                smoothScrollHomeTo(homeUpdateFooter);
            }
        });
        homeFeedbackActionPill.setOnClickListener(v -> showFeedbackQrDialog());
        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fbLp.rightMargin = Math.round(screenW * 0.010f);
        homeUpdateFooter.addView(homeFeedbackActionPill, fbLp);

        homeUpdateActionPill = new TextView(this);
        homeUpdateActionPill.setId(View.generateViewId());
        homeUpdateActionPill.setText("Check for Updates");
        homeUpdateActionPill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        homeUpdateActionPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0185f);
        homeUpdateActionPill.setGravity(Gravity.CENTER);
        homeUpdateActionPill.setPadding(bPadX, bPadY, bPadX, bPadY);
        homeUpdateActionPill.setMinHeight(Math.round(screenH * 0.046f));
        homeUpdateActionPill.setFocusable(true);
        homeUpdateActionPill.setFocusableInTouchMode(true);
        homeUpdateActionPill.setClickable(true);
        homeUpdateActionPill.setSoundEffectsEnabled(false);
        styleOutlineButton(homeUpdateActionPill, false);
        homeUpdateActionPill.setOnFocusChangeListener((v, hasFocus) -> {
            styleOutlineButton(homeUpdateActionPill, hasFocus);
            animateFocusScale(v, hasFocus, 1.06f);
            if (hasFocus) {
                ambientGlow.animateToColor(0xFF3E6AE1);
                smoothScrollHomeTo(homeUpdateFooter);
            }
        });
        homeUpdateActionPill.setOnClickListener(v -> runManualUpdateCheck());
        homeUpdateFooter.addView(homeUpdateActionPill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Lock clean horizontal D-pad movement between Feedback and Check for Updates
        homeFeedbackActionPill.setNextFocusLeftId(homeFeedbackActionPill.getId());
        homeFeedbackActionPill.setNextFocusRightId(homeUpdateActionPill.getId());
        homeFeedbackActionPill.setNextFocusDownId(homeFeedbackActionPill.getId());
        homeUpdateActionPill.setNextFocusLeftId(homeFeedbackActionPill.getId());
        homeUpdateActionPill.setNextFocusRightId(homeUpdateActionPill.getId());
        homeUpdateActionPill.setNextFocusDownId(homeUpdateActionPill.getId());

        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = Math.round(screenH * 0.024f);
        parent.addView(homeUpdateFooter, fLp);
    }

    private static final String FEEDBACK_EMAIL = "promt.1238@gmail.com";

    private String encodeMailtoComponent(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(raw.length() + 12);
        byte[] bytes = raw.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        for (byte b : bytes) {
            int c = b & 0xFF;
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '_'
                    || c == '.' || c == '~' || c == ':') {
                sb.append((char) c);
            } else {
                sb.append('%');
                sb.append(Character.toUpperCase(Character.forDigit((c >>> 4) & 0xF, 16)));
                sb.append(Character.toUpperCase(Character.forDigit(c & 0xF, 16)));
            }
        }
        return sb.toString();
    }

    private String buildFeedbackMailtoUri(String categorySubject) {
        String rawModel = (Build.MODEL != null && !Build.MODEL.trim().isEmpty())
                ? Build.MODEL.trim().replaceAll("\\s+", " ") : "AndroidTV";
        if (rawModel.length() > 16) rawModel = rawModel.substring(0, 16).trim();
        String rawAndroid = (Build.VERSION.RELEASE != null && !Build.VERSION.RELEASE.trim().isEmpty())
                ? Build.VERSION.RELEASE.trim() : "11";
        if (rawAndroid.length() > 8) rawAndroid = rawAndroid.substring(0, 8);
        String verName = UpdateManager.getInstalledVersionName(this, getPackageName());
        if (verName == null || verName.trim().isEmpty()) verName = "4.0";

        String subject = "MN TV " + categorySubject;
        String body = "Model:" + rawModel + "\nAndroid:" + rawAndroid + "\nMNTV:" + verName + "\n";
        return "mailto:" + FEEDBACK_EMAIL
                + "?subject=" + encodeMailtoComponent(subject)
                + "&body=" + encodeMailtoComponent(body);
    }

    private void showFeedbackQrDialog() {
        final String[] catLabels = {
                "Bug Report",
                "Feature Idea",
                "UI / Design Feedback",
                "Performance / Lag"
        };
        final String[] catSubjects = {
                "Bug Report",
                "Feature Idea",
                "UI Feedback",
                "Performance"
        };
        final String[] catPrefixes = {
                "\uD83D\uDC1E  ",
                "\uD83D\uDCA1  ",
                "\uD83C\uDFA8  ",
                "\u26A1  "
        };
        final int[] selectedIdx = {0};

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        // Root card matching the dark-navy two-column QR feedback style
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        int padX = Math.round(screenW * 0.032f);
        int padY = Math.round(screenH * 0.036f);
        root.setPadding(padX, padY, padX, padY);
        GradientDrawable rootBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0A1020, 0xFF070B16});
        rootBg.setCornerRadius(screenH * 0.026f);
        rootBg.setStroke(Math.max(2, Math.round(screenH * 0.0020f)), 0x2EFFFFFF);
        root.setBackground(rootBg);

        // Top header bar: [MN TV] [Feedback] ... [Zero Credentials in APK] [Close]
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);

        TextView brand = new TextView(this);
        brand.setText("MN TV");
        brand.setTextColor(Color.WHITE);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        brand.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.024f);
        topBar.addView(brand);

        TextView pillBadge = new TextView(this);
        pillBadge.setText("Feedback");
        pillBadge.setTextColor(0xFFE2EBF8);
        pillBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        pillBadge.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.017f);
        pillBadge.setPadding(Math.round(screenW * 0.013f), Math.round(screenH * 0.006f),
                Math.round(screenW * 0.013f), Math.round(screenH * 0.006f));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setCornerRadius(screenH * 0.03f);
        pillBg.setColor(0xFF182236);
        pillBg.setStroke(1, 0x38FFFFFF);
        pillBadge.setBackground(pillBg);
        LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pbLp.leftMargin = Math.round(screenW * 0.012f);
        topBar.addView(pillBadge, pbLp);

        View topSpacer = new View(this);
        topBar.addView(topSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView privacyBadge = new TextView(this);
        privacyBadge.setText("Zero Credentials in APK");
        privacyBadge.setTextColor(0xFF7BE3B5);
        privacyBadge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        privacyBadge.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.016f);
        privacyBadge.setPadding(Math.round(screenW * 0.014f), Math.round(screenH * 0.0065f),
                Math.round(screenW * 0.014f), Math.round(screenH * 0.0065f));
        GradientDrawable privBg = new GradientDrawable();
        privBg.setCornerRadius(screenH * 0.03f);
        privBg.setColor(0x1E10B981);
        privBg.setStroke(1, 0x6634D399);
        privacyBadge.setBackground(privBg);
        topBar.addView(privacyBadge);

        root.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Main 2-column split
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.HORIZONTAL);
        body.setGravity(Gravity.CENTER_VERTICAL);
        body.setClipChildren(false);
        body.setClipToPadding(false);
        LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.topMargin = Math.round(screenH * 0.022f);

        // --- LEFT COLUMN ---
        LinearLayout leftCol = new LinearLayout(this);
        leftCol.setOrientation(LinearLayout.VERTICAL);
        leftCol.setClipChildren(false);
        leftCol.setClipToPadding(false);

        TextView heading = new TextView(this);
        heading.setText("Send Feedback or Report a Bug");
        heading.setTextColor(Color.WHITE);
        heading.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        heading.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.036f);
        heading.setLetterSpacing(-0.015f);
        leftCol.addView(heading);

        TextView desc = new TextView(this);
        desc.setText("Pick a category on your TV remote, then scan the QR code with your phone to type comfortably. Your TV model, Android version, and MN TV version are auto-attached privately.");
        desc.setTextColor(0xFFA2B3CE);
        desc.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0175f);
        desc.setLineSpacing(screenH * 0.0045f, 1f);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = Math.round(screenH * 0.014f);
        descLp.bottomMargin = Math.round(screenH * 0.024f);
        leftCol.addView(desc, descLp);

        // 2x2 Category Pill Grid
        final TextView[] catBtns = new TextView[4];
        int btnGapX = Math.round(screenW * 0.011f);
        int btnGapY = Math.round(screenH * 0.014f);
        int btnPadX = Math.round(screenW * 0.015f);
        int btnPadY = Math.round(screenH * 0.016f);

        // Preview link box + QR references declared before listeners
        TextView linkValue = new TextView(this);
        ImageView qrImage = new ImageView(this);
        TextView qrTitle = new TextView(this);
        final int qrRenderSize = Math.round(screenH * 0.30f);

        final Runnable updateSelection = () -> {
            int active = selectedIdx[0];
            for (int i = 0; i < 4; i++) {
                TextView btn = catBtns[i];
                if (btn == null) continue;
                boolean isSel = (i == active);
                boolean isFoc = btn.hasFocus();
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(screenH * 0.016f);
                if (isSel) {
                    bg.setColor(Color.WHITE);
                    bg.setStroke(Math.max(2, Math.round(screenH * (isFoc ? 0.0036f : 0.0020f))),
                            isFoc ? 0xFF7CB7FF : Color.WHITE);
                    btn.setTextColor(0xFF0B1220);
                } else {
                    bg.setColor(isFoc ? 0xFF1F2D49 : 0xFF131C2E);
                    bg.setStroke(Math.max(1, Math.round(screenH * (isFoc ? 0.0030f : 0.0016f))),
                            isFoc ? Color.WHITE : 0x33FFFFFF);
                    btn.setTextColor(0xFFF0F5FF);
                }
                btn.setBackground(bg);
            }
            String uri = buildFeedbackMailtoUri(catSubjects[active]);
            linkValue.setText(uri);
            qrTitle.setText("Scan to submit " + catLabels[active]);
            Bitmap bmp = QrCodeRenderer.renderBitmap(uri, qrRenderSize);
            if (bmp == null) {
                bmp = QrCodeRenderer.renderBitmap("mailto:" + FEEDBACK_EMAIL + "?subject=MN%20TV%20Feedback", qrRenderSize);
            }
            if (bmp != null) {
                BitmapDrawable bd = new BitmapDrawable(getResources(), bmp);
                bd.setFilterBitmap(false);
                bd.setAntiAlias(false);
                qrImage.setImageDrawable(bd);
            }
        };

        for (int row = 0; row < 2; row++) {
            LinearLayout rowLayout = new LinearLayout(this);
            rowLayout.setOrientation(LinearLayout.HORIZONTAL);
            rowLayout.setClipChildren(false);
            rowLayout.setClipToPadding(false);
            for (int col = 0; col < 2; col++) {
                final int idx = row * 2 + col;
                TextView btn = new TextView(this);
                btn.setId(View.generateViewId());
                btn.setText(catPrefixes[idx] + catLabels[idx]);
                btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                btn.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0185f);
                btn.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                btn.setSingleLine(true);
                btn.setEllipsize(TextUtils.TruncateAt.END);
                btn.setPadding(btnPadX, btnPadY, btnPadX, btnPadY);
                btn.setFocusable(true);
                btn.setFocusableInTouchMode(true);
                btn.setClickable(true);
                btn.setOnFocusChangeListener((v, hasFocus) -> {
                    if (hasFocus) selectedIdx[0] = idx;
                    animateFocusScale(v, hasFocus, 1.03f);
                    updateSelection.run();
                });
                btn.setOnClickListener(v -> {
                    selectedIdx[0] = idx;
                    updateSelection.run();
                });
                catBtns[idx] = btn;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col == 0) lp.rightMargin = btnGapX;
                rowLayout.addView(btn, lp);
            }
            LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (row == 0) rLp.bottomMargin = btnGapY;
            leftCol.addView(rowLayout, rLp);
        }

        // Explicit 2x2 D-pad focus wiring
        catBtns[0].setNextFocusRightId(catBtns[1].getId());
        catBtns[0].setNextFocusDownId(catBtns[2].getId());
        catBtns[0].setNextFocusLeftId(catBtns[0].getId());
        catBtns[0].setNextFocusUpId(catBtns[0].getId());

        catBtns[1].setNextFocusLeftId(catBtns[0].getId());
        catBtns[1].setNextFocusDownId(catBtns[3].getId());
        catBtns[1].setNextFocusRightId(catBtns[1].getId());
        catBtns[1].setNextFocusUpId(catBtns[1].getId());

        catBtns[2].setNextFocusUpId(catBtns[0].getId());
        catBtns[2].setNextFocusRightId(catBtns[3].getId());
        catBtns[2].setNextFocusLeftId(catBtns[2].getId());

        catBtns[3].setNextFocusUpId(catBtns[1].getId());
        catBtns[3].setNextFocusLeftId(catBtns[2].getId());
        catBtns[3].setNextFocusRightId(catBtns[3].getId());

        // Auto-filled phone link preview box
        LinearLayout linkBox = new LinearLayout(this);
        linkBox.setOrientation(LinearLayout.VERTICAL);
        linkBox.setPadding(Math.round(screenW * 0.015f), Math.round(screenH * 0.015f),
                Math.round(screenW * 0.015f), Math.round(screenH * 0.015f));
        GradientDrawable linkBg = new GradientDrawable();
        linkBg.setCornerRadius(screenH * 0.016f);
        linkBg.setColor(0xFF0C1322);
        linkBg.setStroke(1, 0x26FFFFFF);
        linkBox.setBackground(linkBg);

        TextView linkLabel = new TextView(this);
        linkLabel.setText("AUTO-FILLED EMAIL LINK (ENCODED IN QR):");
        linkLabel.setTextColor(0xFF7B8FAF);
        linkLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        linkLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0135f);
        linkLabel.setLetterSpacing(0.06f);
        linkBox.addView(linkLabel);

        linkValue.setTextColor(0xFF72B7FF);
        linkValue.setTypeface(Typeface.MONOSPACE);
        linkValue.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.015f);
        linkValue.setLineSpacing(screenH * 0.003f, 1f);
        LinearLayout.LayoutParams lvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lvLp.topMargin = Math.round(screenH * 0.007f);
        linkBox.addView(linkValue, lvLp);

        LinearLayout.LayoutParams lbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lbLp.topMargin = Math.round(screenH * 0.022f);
        leftCol.addView(linkBox, lbLp);

        // Close button below link box for easy D-pad & touch exit
        TextView closeBtn = new TextView(this);
        closeBtn.setId(View.generateViewId());
        closeBtn.setText("Close  (Back)");
        closeBtn.setTextColor(0xFFE6EEFF);
        closeBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.017f);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setPadding(Math.round(screenW * 0.018f), Math.round(screenH * 0.010f),
                Math.round(screenW * 0.018f), Math.round(screenH * 0.010f));
        closeBtn.setFocusable(true);
        closeBtn.setFocusableInTouchMode(true);
        closeBtn.setClickable(true);
        styleOutlineButton(closeBtn, false);
        closeBtn.setOnFocusChangeListener((v, hasFocus) -> {
            styleOutlineButton(closeBtn, hasFocus);
            closeBtn.setTextColor(hasFocus ? Color.WHITE : 0xFFE6EEFF);
            animateFocusScale(v, hasFocus, 1.06f);
        });
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.topMargin = Math.round(screenH * 0.018f);
        leftCol.addView(closeBtn, cbLp);

        catBtns[2].setNextFocusDownId(closeBtn.getId());
        catBtns[3].setNextFocusDownId(closeBtn.getId());
        closeBtn.setNextFocusUpId(catBtns[2].getId());
        closeBtn.setNextFocusDownId(closeBtn.getId());
        closeBtn.setNextFocusLeftId(closeBtn.getId());
        closeBtn.setNextFocusRightId(closeBtn.getId());

        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.45f);
        leftLp.rightMargin = Math.round(screenW * 0.026f);
        body.addView(leftCol, leftLp);

        // --- RIGHT COLUMN (QR Card) ---
        LinearLayout rightCard = new LinearLayout(this);
        rightCard.setOrientation(LinearLayout.VERTICAL);
        rightCard.setGravity(Gravity.CENTER_HORIZONTAL);
        int rcPadX = Math.round(screenW * 0.022f);
        int rcPadY = Math.round(screenH * 0.032f);
        rightCard.setPadding(rcPadX, rcPadY, rcPadX, rcPadY);
        GradientDrawable rightBg = new GradientDrawable();
        rightBg.setCornerRadius(screenH * 0.024f);
        rightBg.setColor(0xFF10192D);
        rightBg.setStroke(1, 0x29FFFFFF);
        rightCard.setBackground(rightBg);

        int qrBoxPx = Math.round(screenH * 0.34f);
        qrImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int qrPad = Math.round(screenH * 0.014f);
        qrImage.setPadding(qrPad, qrPad, qrPad, qrPad);
        GradientDrawable qrFrame = new GradientDrawable();
        qrFrame.setColor(Color.WHITE);
        qrFrame.setCornerRadius(screenH * 0.022f);
        qrImage.setBackground(qrFrame);
        rightCard.addView(qrImage, new LinearLayout.LayoutParams(qrBoxPx, qrBoxPx));

        qrTitle.setTextColor(Color.WHITE);
        qrTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        qrTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.020f);
        qrTitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams qtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qtLp.topMargin = Math.round(screenH * 0.022f);
        rightCard.addView(qrTitle, qtLp);

        TextView qrSub = new TextView(this);
        qrSub.setText("Opens your phone's email app directly to\n" + FEEDBACK_EMAIL + " — no SMTP keys in APK.");
        qrSub.setTextColor(0xFF93A6C6);
        qrSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0155f);
        qrSub.setLineSpacing(screenH * 0.004f, 1f);
        qrSub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams qsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qsLp.topMargin = Math.round(screenH * 0.010f);
        rightCard.addView(qrSub, qsLp);

        body.addView(rightCard, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        root.addView(body, bodyLp);

        dialog.setContentView(root);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams wlp = win.getAttributes();
            wlp.width = Math.round(screenW * 0.86f);
            wlp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            wlp.dimAmount = 0.78f;
            wlp.gravity = Gravity.CENTER;
            win.setAttributes(wlp);
        }

        dialog.setOnDismissListener(d -> {
            if (homeFeedbackActionPill != null && homeFeedbackActionPill.isAttachedToWindow()) {
                homeFeedbackActionPill.post(() -> homeFeedbackActionPill.requestFocus());
            }
        });

        updateSelection.run();
        dialog.show();
        catBtns[0].post(() -> catBtns[0].requestFocus());
    }

    private void runManualUpdateCheck() {
        UpdateManager.checkNow(this, false, this::showFeedback, this::updateOtaStatusText);
    }

    private void updateOtaStatusText(String status) {
        if (status == null || status.isEmpty()) return;
        lastOtaStatusText = status;
        if (homeUpdateStatusText != null) homeUpdateStatusText.setText(status);
    }

    private void refreshDateAndGreeting() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greet = (hour < 12) ? "Good morning"
                : (hour < 18) ? "Good afternoon" : "Good evening";
        String name = LauncherPrefs.getProfileName(this);

        if (cinemaGreetingTitle != null) {
            cinemaGreetingTitle.setText("Guest".equalsIgnoreCase(name) ? (greet + ".") : (greet + ", " + name + "."));
        }
    }

    private View makeHeroPlayButton() {
        LinearLayout btn = new LinearLayout(this);
        btn.setOrientation(LinearLayout.HORIZONTAL);
        btn.setGravity(Gravity.CENTER);
        int hPad = Math.round(screenW * 0.022f);
        int vPad = Math.round(screenH * 0.013f);
        btn.setPadding(hPad, vPad, hPad, vPad);
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);

        ImageView tri = new ImageView(this);
        tri.setImageResource(R.drawable.ic_play);
        tri.setColorFilter(0xFF141414);
        int iconSz = Math.round(screenH * 0.019f);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(iconSz, iconSz);
        iLp.setMarginEnd(Math.round(screenW * 0.006f));
        btn.addView(tri, iLp);

        heroPlayText = new TextView(this);
        heroPlayText.setText("Watch");
        heroPlayText.setTextColor(0xFF141414);
        heroPlayText.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        heroPlayText.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0205f);
        btn.addView(heroPlayText);

        styleWatchButton(btn, false);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            setHeroFocusState(hasFocus);
            styleWatchButton(btn, hasFocus);
            animateFocusScale(v, hasFocus, 1.07f);
            if (hasFocus) {
                ambientGlow.animateToColor(0xFF284272);
                smoothScrollHomeTo(heroCardView);
            }
        });
        btn.setOnClickListener(v -> playCurrentHighlight());
        return btn;
    }

    private void styleWatchButton(View v, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.05f);
        d.setColor(focused ? Color.WHITE : 0xEBEEF3FC);
        if (focused) d.setStroke(Math.max(2, Math.round(screenH * 0.0032f)), 0xFF93C5FD);
        v.setBackground(d);
    }

    private void stylePlayButton(View v, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.05f);
        d.setColor(focused ? 0xFF93BAFF : 0xFF6B9EFF);
        if (focused) d.setStroke(Math.max(2, Math.round(screenH * 0.0036f)), Color.WHITE);
        v.setBackground(d);
    }

    private View makeOutlinePillButton(String text, boolean partOfHero) {
        TextView btn = new TextView(this);
        btn.setText(text);
        btn.setSingleLine(true);
        btn.setTextColor(0xFFEBF2FF);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0185f);
        btn.setGravity(Gravity.CENTER);
        int hPad = Math.round(screenW * 0.0165f);
        int vPad = Math.round(screenH * 0.0105f);
        btn.setPadding(hPad, vPad, hPad, vPad);
        btn.setMinHeight(Math.round(screenH * 0.046f));
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);
        btn.setSoundEffectsEnabled(false);
        styleOutlineButton(btn, false);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            if (partOfHero) heroFocused = hasFocus;
            styleOutlineButton(btn, hasFocus);
            animateFocusScale(v, hasFocus, 1.06f);
            if (hasFocus && partOfHero) {
                ambientGlow.animateToColor(0xFF5A6EE0);
                smoothScrollHomeTo(heroCardView);
            }
        });
        return btn;
    }

    private void styleOutlineButton(View v, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.05f);
        d.setColor(focused ? Color.WHITE : 0x6616233A);
        d.setStroke(focused ? 2 : 1, focused ? Color.WHITE : 0x4EFFFFFF);
        v.setBackground(d);
        if (v instanceof TextView) {
            TextView tv = (TextView) v;
            tv.setTextColor(focused ? 0xFF0A0F1A : 0xFFEBF2FF);
            tv.setTypeface(Typeface.create("sans-serif-medium", focused ? Typeface.BOLD : Typeface.NORMAL));
        }
    }

    private void styleHeroSourcePill(TextView tv, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.04f);
        d.setColor(focused ? 0xFF334978 : 0x65141E36);
        d.setStroke(Math.max(2, Math.round(screenH * (focused ? 0.0032f : 0.0018f))),
                focused ? Color.WHITE : 0x55FFFFFF);
        tv.setBackground(d);
    }

    private ImageView makeHeroNavArrow(int iconRes, int sizePx) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        int pad = Math.round(sizePx * 0.24f);
        iv.setPadding(pad, pad, pad, pad);
        iv.setFocusable(true);
        iv.setFocusableInTouchMode(true);
        styleHeroArrow(iv, false);
        iv.setOnFocusChangeListener((v, hasFocus) -> {
            setHeroFocusState(hasFocus);
            styleHeroArrow(iv, hasFocus);
            animateFocusScale(v, hasFocus, 1.10f);
            if (hasFocus) smoothScrollHomeTo(heroCardView);
        });
        return iv;
    }

    private void styleHeroArrow(View v, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(focused ? 0x66FFFFFF : 0x681A2434);
        d.setStroke(Math.max(2, Math.round(screenH * (focused ? 0.0034f : 0.0016f))),
                focused ? Color.WHITE : 0x3CFFFFFF);
        v.setBackground(d);
    }

    private TextView makeSectionHeading(String title) {
        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextColor(0xFFF5F8FF);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0235f);
        tv.setLetterSpacing(-0.015f);
        return tv;
    }

    // STRICTLY LOCKED HORIZONTAL ROW with Apple tvOS 3D Boundary Nudge Bounce & tactile limit sound!
    private RecyclerView makeHorizontalRow() {
        LockedHorizontalRecyclerView rv = new LockedHorizontalRecyclerView(this);
        int extra = Math.round(screenH * 0.015f);
        rv.setPadding(0, extra, 0, extra);
        rv.setOnBoundaryHitListener((edgeCard, dir) -> {
            if (navSounds != null) navSounds.playLimit();
        });
        return rv;
    }

    // =========================================================================
    // LIVE INTERACTIVE HIGHLIGHTS & FEATURED SUGGESTIONS ROW
    // =========================================================================
    private void loadHighlights(boolean forceNetwork) {
        HighlightsRepository.load(this, forceNetwork, (items, sourceLabel) -> {
            highlights = items;
            lastSourceLabel = sourceLabel;
            highlightIndex = 0;
            applyHighlightsToViews();
            refreshSettingsSummary();
        });
        HighlightsRepository.loadStremioSeriesRow(this, forceNetwork, (items, rowLabel) -> {
            discoveryItems = items;
            lastDiscoveryLabel = rowLabel;
            applyDiscoveryRowToViews();
            refreshSettingsSummary();
        });
        HighlightsRepository.loadNuvioSeriesRow(this, forceNetwork, (items, rowLabel) -> {
            nuvioSeriesItems = items;
            lastNuvioSeriesLabel = rowLabel;
            applyDiscoveryRowToViews();
            refreshSettingsSummary();
        });
    }

    private void applyHighlightsToViews() {
        renderCurrentHighlight(false);
        applyDiscoveryRowToViews();
    }

    private void applyDiscoveryRowToViews() {
        boolean showRows = LauncherPrefs.showSuggestionsRow(this);

        if (trendingSectionContainer != null && trendingAdapter != null) {
            if (!showRows) {
                trendingSectionContainer.setVisibility(View.GONE);
            } else {
                List<HighlightsRepository.Highlight> realItems = new ArrayList<>();
                for (HighlightsRepository.Highlight h : discoveryItems) {
                    if (!"fallback".equals(h.type)) realItems.add(h);
                }
                if (realItems.isEmpty()) {
                    trendingSectionContainer.setVisibility(View.GONE);
                } else {
                    trendingSectionContainer.setVisibility(View.VISIBLE);
                    trendingHeading.setText(lastDiscoveryLabel);
                    trendingAdapter.setItems(realItems);
                }
            }
        }

        if (nuvioSeriesSectionContainer != null && nuvioSeriesAdapter != null) {
            if (!showRows) {
                nuvioSeriesSectionContainer.setVisibility(View.GONE);
            } else {
                List<HighlightsRepository.Highlight> nuvioReal = new ArrayList<>();
                for (HighlightsRepository.Highlight h : nuvioSeriesItems) {
                    if (!"fallback".equals(h.type)) nuvioReal.add(h);
                }
                if (nuvioReal.isEmpty()) {
                    nuvioSeriesSectionContainer.setVisibility(View.GONE);
                } else {
                    nuvioSeriesSectionContainer.setVisibility(View.VISIBLE);
                    nuvioSeriesHeading.setText(lastNuvioSeriesLabel);
                    nuvioSeriesAdapter.setItems(nuvioReal);
                }
            }
        }
    }

    private void stepHighlight(int delta, boolean userInitiated) {
        if (highlights.isEmpty()) return;
        highlightIndex = (highlightIndex + delta + highlights.size()) % highlights.size();
        renderCurrentHighlight(true);
    }

    private void renderCurrentHighlight(boolean animate) {
        if (highlights.isEmpty()) return;
        HighlightsRepository.Highlight h = highlights.get(highlightIndex);

        if (heroTitle == null) return;

        Runnable applyText = () -> {
            if (heroSourcePill != null) {
                String srcLabel = (h.badge != null && !h.badge.isEmpty()) ? h.badge : "Nuvio";
                if (srcLabel.toLowerCase(Locale.US).contains("nuvio")) srcLabel = "Nuvio";
                heroSourcePill.setText(srcLabel);
            }
            heroTitle.setText(h.title != null ? h.title.toUpperCase(Locale.US) : "");
            heroTitle.setVisibility(View.VISIBLE);
            if (heroLogoImage != null) {
                heroLogoImage.setImageDrawable(null);
                heroLogoImage.setVisibility(View.GONE);
            }

            if (heroMetaRow != null) {
                boolean hasYear = h.year != null && !h.year.isEmpty();
                boolean hasRun = h.runtime != null && !h.runtime.isEmpty();
                boolean hasRate = h.imdbRating != null && !h.imdbRating.isEmpty();
                boolean hasGen = h.genresLine != null && !h.genresLine.isEmpty();

                heroYearText.setVisibility(hasYear ? View.VISIBLE : View.GONE);
                heroYearText.setText(hasYear ? (h.year + ((hasRun || hasRate || hasGen) ? "  •" : "")) : "");
                heroRuntimeText.setVisibility(hasRun ? View.VISIBLE : View.GONE);
                heroRuntimeText.setText(hasRun ? (h.runtime + ((hasRate || hasGen) ? "  •" : "")) : "");
                heroImdbBadge.setVisibility(hasRate ? View.VISIBLE : View.GONE);
                heroRatingText.setVisibility(hasRate ? View.VISIBLE : View.GONE);
                heroRatingText.setText(hasRate ? (h.imdbRating + (hasGen ? "  •" : "")) : "");
                heroGenresText.setVisibility(hasGen ? View.VISIBLE : View.GONE);
                heroGenresText.setText(hasGen ? h.genresLine : "");

                heroMetaRow.setVisibility((hasYear || hasRun || hasRate || hasGen)
                        ? View.VISIBLE : View.GONE);
            }
            if (heroSubtitle != null) {
                heroSubtitle.setText(h.description);
            }

            if ("continue".equals(h.type)) {
                if (heroPlayText != null) heroPlayText.setText("Resume");
                if (heroTrailerBtn != null) heroTrailerBtn.setVisibility(View.GONE);
            } else {
                if (heroPlayText != null) heroPlayText.setText("Watch");
                if (heroTrailerBtn != null) {
                    heroTrailerBtn.setVisibility((h.trailerYtId != null && !h.trailerYtId.isEmpty())
                            ? View.VISIBLE : View.GONE);
                }
            }
            if (heroWatchLaterBtn != null) {
                boolean canSave = !"fallback".equals(h.type);
                heroWatchLaterBtn.setVisibility(canSave ? View.VISIBLE : View.GONE);
                updateHeroWatchLaterButton();
            }
            if (heroPauseBtn != null) {
                heroPauseBtn.setImageResource(
                        HighlightsRepository.isAutoRotate(this) ? R.drawable.ic_pause : R.drawable.ic_play);
            }
            rebuildHeroDots();
        };

        if (animate && heroContentGroup != null) {
            heroContentGroup.animate().alpha(0.30f).translationX(-screenW * 0.008f).setDuration(110).withEndAction(() -> {
                applyText.run();
                heroContentGroup.setTranslationX(screenW * 0.008f);
                heroContentGroup.animate().alpha(1f).translationX(0f)
                        .setDuration(220).setInterpolator(smoothOut).start();
            }).start();
        } else {
            applyText.run();
        }

        final String loadId = h.id;

        // Prototype C always uses crisp flush-left ALL-CAPS editorial typography (never off-center third-party logo PNGs!)

        // Load crisp 720p HD RGB_565 hero backdrop into HeroStageView (4.5x less Native Heap, instant GPU upload!)
        boolean hasImg = (h.backgroundUrl != null && !h.backgroundUrl.isEmpty())
                || (h.posterUrl != null && !h.posterUrl.isEmpty())
                || (h.thumbPath != null && !h.thumbPath.isEmpty());
        if (heroStageView != null && hasImg) {
            ImageLoader.loadPreferUrlThenFile(h.backgroundUrl, h.posterUrl, h.thumbPath,
                    1280, 720, bmp -> {
                if (heroStageView == null || highlights.isEmpty()
                        || !loadId.equals(highlights.get(highlightIndex).id)) return;
                if (bmp != null) {
                    heroStageView.setBackdrop(bmp, animate);
                    applyPosterAmbientFromBitmap(bmp);
                    prefetchNextHeroBackdrop();
                } else {
                    heroStageView.clearBackdrop();
                }
            });
        } else if (heroStageView != null) {
            heroStageView.clearBackdrop();
        }
    }

    private void prefetchNextHeroBackdrop() {
        if (highlights.size() <= 1) return;
        HighlightsRepository.Highlight next = highlights.get((highlightIndex + 1) % highlights.size());
        if (next == null) return;
        if ((next.backgroundUrl != null && !next.backgroundUrl.isEmpty())
                || (next.posterUrl != null && !next.posterUrl.isEmpty())) {
            ImageLoader.loadPreferUrlThenFile(next.backgroundUrl, next.posterUrl, next.thumbPath,
                    1280, 720, bmp -> { /* warmed into memory LRU */ });
        }
    }

    private boolean isCurrentHighlightInWatchLater() {
        if (highlights.isEmpty() || highlightIndex < 0 || highlightIndex >= highlights.size()) return false;
        HighlightsRepository.Highlight h = highlights.get(highlightIndex);
        if (h == null || "fallback".equals(h.type)) return false;
        String key = (h.id != null && !h.id.isEmpty()) ? h.id : h.title.trim().toLowerCase(Locale.US);
        return WatchLaterStore.contains(this, key);
    }

    private void updateHeroWatchLaterButton() {
        if (heroWatchLaterBtn == null) return;
        boolean saved = isCurrentHighlightInWatchLater();
        styleWatchLaterArrow(heroWatchLaterBtn, saved, heroWatchLaterBtn.hasFocus());
    }

    private void styleWatchLaterArrow(ImageView iv, boolean saved, boolean focused) {
        if (iv == null) return;
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        if (saved) {
            d.setColor(focused ? 0xCCF7CF79 : 0x55F7CF79);
            d.setStroke(Math.max(2, Math.round(screenH * (focused ? 0.0034f : 0.0020f))),
                    focused ? Color.WHITE : 0xFFF7CF79);
            iv.setColorFilter(focused ? 0xFF141414 : 0xFFF7CF79, PorterDuff.Mode.SRC_IN);
        } else {
            d.setColor(focused ? 0x66FFFFFF : 0x681A2434);
            d.setStroke(Math.max(2, Math.round(screenH * (focused ? 0.0034f : 0.0016f))),
                    focused ? Color.WHITE : 0x3CFFFFFF);
            iv.clearColorFilter();
        }
        iv.setBackground(d);
    }

    private void toggleCurrentHighlightWatchLater() {
        if (highlights.isEmpty() || highlightIndex < 0 || highlightIndex >= highlights.size()) return;
        HighlightsRepository.Highlight h = highlights.get(highlightIndex);
        if (h == null || "fallback".equals(h.type)) {
            showFeedback("Select a movie or series first");
            return;
        }
        boolean added = WatchLaterStore.toggle(this, h);
        updateHeroWatchLaterButton();
        if (added && NuvioCloudSync.isSignedIn(this) && h.id != null && h.id.startsWith("tt")) {
            NuvioCloudSync.pushHighlightToNuvioLibraryAsync(this, h);
            showFeedback("Added \"" + h.title + "\" to Watch Later & synced to Nuvio Cloud");
        } else {
            showFeedback(added
                    ? ("Added \"" + h.title + "\" to Watch Later in Library")
                    : ("Removed \"" + h.title + "\" from Watch Later"));
        }
    }

    private void rebuildHeroDots() {
        if (heroDotsRow == null) return;
        heroDotsRow.removeAllViews();
        int count = Math.min(highlights.size(), 4);
        if (count <= 1) return;
        // Exact Prototype C Image 1: 4 crisp circular dots on the bottom-right of Hero
        int dotSz = Math.max(8, Math.round(screenH * 0.010f));
        int gap = Math.round(screenW * 0.0065f);
        int activeIdx = highlightIndex % count;
        for (int i = 0; i < count; i++) {
            boolean active = (i == activeIdx);
            View dot = new View(this);
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.OVAL);
            bg.setColor(active ? 0xFFFFFFFF : 0x4DFFFFFF);
            dot.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dotSz, dotSz);
            if (i > 0) lp.setMarginStart(gap);
            heroDotsRow.addView(dot, lp);
        }
    }

    private void showHighlightSourcePicker() {
        List<HighlightsRepository.SourceOption> opts =
                HighlightsRepository.getAvailableSources(this, allApps);
        String current = HighlightsRepository.getSelectedSource(this);
        String[] labels = new String[opts.size()];
        int checked = 0;
        for (int i = 0; i < opts.size(); i++) {
            HighlightsRepository.SourceOption o = opts.get(i);
            labels[i] = o.label + "\n" + o.description;
            if (o.key.equals(current)) checked = i;
        }
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Choose Suggestion Source")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    HighlightsRepository.SourceOption chosen = opts.get(which);
                    HighlightsRepository.setSelectedSource(this, chosen.key);
                    dialog.dismiss();
                    showFeedback("Suggestions switched to " + chosen.label);
                    loadHighlights(false);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void playCurrentHighlight() {
        if (highlights.isEmpty()) return;
        openHighlight(highlights.get(highlightIndex));
    }

    private boolean openInNuvioDirect(String imdbId, String contentType, String title,
                                      String backdropUrl, String posterUrl, String logoUrl,
                                      int season, int episode) {
        if (!isPackageInstalled(HighlightsRepository.PKG_NUVIO)) return false;
        if (imdbId == null || imdbId.isEmpty()) return false;
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setClassName(HighlightsRepository.PKG_NUVIO, "com.nuvio.tv.MainActivity");
            i.putExtra("contentId", imdbId);
            String normType = ("series".equalsIgnoreCase(contentType) || "tv".equalsIgnoreCase(contentType))
                    ? "series" : "movie";
            i.putExtra("contentType", normType);
            if (title != null && !title.isEmpty()) i.putExtra("name", title);
            if (posterUrl != null && !posterUrl.isEmpty()) i.putExtra("poster", posterUrl);
            if (backdropUrl != null && !backdropUrl.isEmpty()) i.putExtra("backdrop", backdropUrl);
            if (logoUrl != null && !logoUrl.isEmpty()) i.putExtra("logo", logoUrl);
            if (season > 0) i.putExtra("season", season);
            if (episode > 0) i.putExtra("episode", episode);
            // CLEAR_TASK guarantees Nuvio's MainActivity routes directly to the exact movie/series page
            // whether Nuvio is cold-started or already open on its Home page!
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            AppCatalog.recordLaunch(this, HighlightsRepository.PKG_NUVIO);
            startActivity(i);
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void openHighlight(HighlightsRepository.Highlight h) {
        if (h == null) return;
        LauncherPrefs.recordBrowsedGenres(this, h.genresLine + " " + h.metaLine);
        String resolvedPkg = HighlightsRepository.resolvePreferredMediaPkg(this, h.targetPackage);
        String imdbId = VoiceMovieSearchDialog.extractImdbId(h.id, h.stremioUri);
        String mediaType = ("series".equalsIgnoreCase(h.type) || "movie".equalsIgnoreCase(h.type))
                ? h.type : VoiceMovieSearchDialog.extractTypeFromUri(h.stremioUri);

        // Verified direct-to-movie/series page launch for Nuvio TV!
        if (HighlightsRepository.PKG_NUVIO.equals(resolvedPkg) && !imdbId.isEmpty()) {
            if (openInNuvioDirect(imdbId, mediaType, h.title, h.backgroundUrl, h.posterUrl, h.logoUrl, -1, -1)) {
                return;
            }
        }

        if ((HighlightsRepository.PKG_STREMIO.equals(resolvedPkg)
                || HighlightsRepository.PKG_NUVIO.equals(resolvedPkg))
                && h.stremioUri != null && h.stremioUri.startsWith("stremio://")) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(h.stremioUri));
                i.setPackage(resolvedPkg);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                AppCatalog.recordLaunch(this, resolvedPkg);
                startActivity(i);
                return;
            } catch (RuntimeException ignored) {
            }
        }

        if (h.stremioUri != null && !h.stremioUri.isEmpty()) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(h.stremioUri));
                if (!resolvedPkg.isEmpty()) i.setPackage(resolvedPkg);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return;
            } catch (RuntimeException ignored) {
            }
        }

        if (!resolvedPkg.isEmpty() && isPackageInstalled(resolvedPkg)) {
            launchPackage(resolvedPkg, h.title);
            return;
        }
        if (h.trailerYtId != null && !h.trailerYtId.isEmpty()) {
            openTrailer(h);
        } else {
            showHighlightDetailDialogFor(h);
        }
    }

    private void playCurrentHighlightTrailer() {
        if (!highlights.isEmpty()) openTrailer(highlights.get(highlightIndex));
    }

    private void openTrailer(HighlightsRepository.Highlight h) {
        if (h == null || h.trailerYtId == null || h.trailerYtId.isEmpty()) {
            showFeedback("No trailer available for this title");
            return;
        }
        Uri yt = Uri.parse("https://youtu.be/" + h.trailerYtId);
        String[] preferred = {"org.smarttube.stable", "com.google.android.youtube.tv", "com.google.android.youtube", null};
        for (String pkg : preferred) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, yt);
                if (pkg != null) i.setPackage(pkg);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                showFeedback("Opening trailer: " + h.title);
                return;
            } catch (RuntimeException ignored) {
            }
        }
        showFeedback("Could not open trailer player");
    }

    private void showHighlightDetailDialog() {
        if (!highlights.isEmpty()) showHighlightDetailDialogFor(highlights.get(highlightIndex));
    }

    private void showHighlightDetailDialogFor(HighlightsRepository.Highlight h) {
        if (h == null) return;
        StringBuilder body = new StringBuilder();
        if (!h.metaLine.isEmpty()) body.append(h.metaLine).append("\n\n");
        body.append(h.description);
        if (!h.castLine.isEmpty()) body.append("\n\nCast: ").append(h.castLine);

        String wlKey = (h.id != null && !h.id.isEmpty()) ? h.id : h.title.trim().toLowerCase(Locale.US);
        boolean inWatchLater = WatchLaterStore.contains(this, wlKey);
        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(h.title)
                .setMessage(body.toString())
                .setPositiveButton("Play / Open", (d, w) -> openHighlight(h))
                .setNegativeButton(inWatchLater ? "Remove from Watch Later" : "Add to Watch Later", (d, w) -> {
                    if (activeTab == TAB_LIBRARY) {
                        if (pendingLibraryFocusTag == null && h.id != null && !h.id.isEmpty()) {
                            pendingLibraryFocusTag = "sl:" + h.id;
                        }
                    }
                    boolean added = WatchLaterStore.toggle(this, h);
                    updateHeroWatchLaterButton();
                    if (added && NuvioCloudSync.isSignedIn(this) && h.id != null && h.id.startsWith("tt")) {
                        NuvioCloudSync.pushHighlightToNuvioLibraryAsync(this, h);
                        showFeedback("Added \"" + h.title + "\" to Watch Later & synced to Nuvio Cloud");
                    } else {
                        showFeedback(added
                                ? ("Added \"" + h.title + "\" to Watch Later in Library")
                                : ("Removed \"" + h.title + "\" from Watch Later"));
                    }
                });
        if (h.trailerYtId != null && !h.trailerYtId.isEmpty()) {
            b.setNeutralButton("Watch Trailer", (d, w) -> openTrailer(h));
        }
        b.show();
    }

    // =========================================================================
    // CONTINUE WATCHING (ONLY SHOWN WHEN AN APP ACTUALLY HAS AN UNFINISHED VIDEO!)
    // =========================================================================
    private void reloadAppsAndContinueWatching() {
        ContinueWatchingStore.pruneUninstalledPackages(this);
        allApps = AppCatalog.loadAllApps(this);
        yourAppsRow = AppCatalog.buildYourAppsRow(this, allApps);

        if (yourAppsAdapter != null) yourAppsAdapter.setItems(yourAppsRow);
        if (allAppsAdapter != null) allAppsAdapter.setItems(allApps);
        if (appsTabCountLabel != null) {
            appsTabCountLabel.setText(allApps.size() + " installed");
        }
        refreshContinueWatchingViews();
    }

    private void refreshContinueWatchingViews() {
        if (cwSectionContainer == null) return;
        List<ContinueWatchingStore.Item> allCw = ContinueWatchingStore.getAll(this);

        if (allCw.isEmpty()) {
            selectedCwFilter = "all";
            cwSectionContainer.setVisibility(View.GONE);
            libraryDirty = true;
            if (activeTab == TAB_LIBRARY) rebuildLibraryPerAppRows();
            refreshSettingsSummary();
            return;
        }

        Map<String, String> activeApps = new LinkedHashMap<>();
        for (ContinueWatchingStore.Item it : allCw) {
            if (!activeApps.containsKey(it.packageName)) {
                activeApps.put(it.packageName, it.appName);
            }
        }
        if (!"all".equals(selectedCwFilter) && !activeApps.containsKey(selectedCwFilter)) {
            selectedCwFilter = "all";
        }

        boolean wasFocusedInCw = isDescendantOf(getCurrentFocus(), cwSectionContainer);
        cwFilterBar.removeAllViews();
        if (activeApps.size() > 1) {
            cwFilterBar.setVisibility(View.VISIBLE);
            addCwChip("all", "All");
            for (Map.Entry<String, String> e : activeApps.entrySet()) {
                addCwChip(e.getKey(), e.getValue());
            }
        } else {
            selectedCwFilter = "all";
            cwFilterBar.setVisibility(View.INVISIBLE);
        }

        List<ContinueWatchingStore.Item> filtered =
                ContinueWatchingStore.getForPackage(this, selectedCwFilter);

        cwCountLabel.setText(filtered.size()
                + (filtered.size() == 1 ? " video in progress" : " videos in progress"));
        continueAdapter.setItems(filtered);

        if (cwSectionContainer.getVisibility() != View.VISIBLE) {
            cwSectionContainer.setAlpha(0f);
            cwSectionContainer.setVisibility(View.VISIBLE);
            cwSectionContainer.animate().alpha(1f).setDuration(240).start();
        }
        if (wasFocusedInCw && continueRv != null) {
            continueRv.post(() -> {
                View target = firstVisibleItemOf(continueRv);
                if (target != null) target.requestFocus();
            });
        }
        libraryDirty = true;
        if (activeTab == TAB_LIBRARY) rebuildLibraryPerAppRows();
        refreshSettingsSummary();
    }

    private void addCwChip(String filterKey, String label) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTag(filterKey);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0165f);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        int hPad = Math.round(screenW * 0.010f);
        int vPad = Math.round(screenH * 0.005f);
        chip.setPadding(hPad, vPad, hPad, vPad);
        chip.setFocusable(true);
        chip.setFocusableInTouchMode(true);
        styleCwChip(chip, filterKey.equals(selectedCwFilter), false);

        chip.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && !filterKey.equals(selectedCwFilter)) {
                selectedCwFilter = filterKey;
                List<ContinueWatchingStore.Item> filtered =
                        ContinueWatchingStore.getForPackage(this, selectedCwFilter);
                cwCountLabel.setText(filtered.size()
                        + (filtered.size() == 1 ? " video in progress" : " videos in progress"));
                continueAdapter.setItems(filtered);
                for (int i = 0; i < cwFilterBar.getChildCount(); i++) {
                    View c = cwFilterBar.getChildAt(i);
                    if (c instanceof TextView) {
                        Object tag = c.getTag();
                        styleCwChip((TextView) c, selectedCwFilter.equals(tag), c == v);
                    }
                }
            } else {
                styleCwChip(chip, filterKey.equals(selectedCwFilter), hasFocus);
            }
            animateFocusScale(v, hasFocus, 1.07f);
            if (hasFocus) smoothScrollHomeTo(cwSectionContainer);
        });
        chip.setOnClickListener(v -> {
            selectedCwFilter = filterKey;
            if (continueRv != null) continueRv.requestFocus();
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(Math.round(screenW * 0.006f));
        cwFilterBar.addView(chip, lp);
    }

    private void styleCwChip(TextView tv, boolean active, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.04f);
        if (focused) {
            d.setColor(active ? 0xFF4267B2 : 0xFF28344E);
            d.setStroke(Math.max(2, Math.round(screenH * 0.0028f)), Color.WHITE);
            tv.setTextColor(Color.WHITE);
        } else if (active) {
            d.setColor(0xFF2D4573);
            d.setStroke(1, 0x6684B0FF);
            tv.setTextColor(Color.WHITE);
        } else {
            d.setColor(0xFF171E2E);
            tv.setTextColor(0xFFA8B5CE);
        }
        tv.setBackground(d);
    }

    // =========================================================================
    // APPS TAB (Exact Prototype C Image 2: Large "Apps" + "11 installed" + 6-col seamless cards)
    // =========================================================================
    private LinearLayout buildAppsTabView() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setClipChildren(true);
        wrap.setClipToPadding(true);
        wrap.setClipToOutline(true);
        wrap.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
        wrap.setPadding(outerPad, Math.round(screenH * 0.148f), outerPad, Math.round(screenH * 0.025f));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView appsTitle = new TextView(this);
        appsTitle.setText("Apps");
        appsTitle.setTextColor(Color.WHITE);
        appsTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        appsTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.036f);
        appsTitle.setLetterSpacing(-0.015f);
        header.addView(appsTitle);
        header.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        appsTabCountLabel = new TextView(this);
        appsTabCountLabel.setTextColor(0xFF91A0B8);
        appsTabCountLabel.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        appsTabCountLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0195f);
        header.addView(appsTabCountLabel);

        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = Math.round(screenH * 0.026f);
        wrap.addView(header, hLp);

        int cols = 6;
        int contentW = screenW - 2 * outerPad;
        int gap = Math.round(screenW * 0.016f);
        int cardW = (contentW - (cols - 1) * gap) / cols;
        int cardH = Math.round(cardW * 0.56f);

        allAppsGridRv = new RecyclerView(this);
        allAppsGridRv.setLayoutManager(new GridLayoutManager(this, cols));
        allAppsGridRv.setClipChildren(false);
        allAppsGridRv.setClipToPadding(false);
        allAppsGridRv.setItemAnimator(null);
        int gridPadY = Math.round(screenH * 0.015f);
        allAppsGridRv.setPadding(0, gridPadY, 0, gridPadY);
        allAppsGridRv.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override
            public void getItemOffsets(@NonNull Rect outRect, @NonNull View view,
                                       @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                int pos = parent.getChildAdapterPosition(view);
                if (pos == RecyclerView.NO_POSITION) return;
                int col = pos % cols;
                outRect.left = (col * gap) / cols;
                outRect.right = gap - ((col + 1) * gap) / cols;
                outRect.bottom = Math.round(screenH * 0.022f);
            }
        });
        allAppsAdapter = new TileAdapter(cardW, cardH, gap, true, allAppsGridRv, null, false, true);
        allAppsGridRv.setAdapter(allAppsAdapter);

        wrap.addView(allAppsGridRv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return wrap;
    }

    // =========================================================================
    // LIBRARY TAB: WATCH LATER, CONTINUE WATCHING & SYNCED LIBRARY (Prototype C Image 3)
    // =========================================================================
    private ScrollView buildLibraryTabView() {
        ScrollView scroll = new ScrollView(this) {
            @Override
            public View focusSearch(View focused, int direction) {
                if (direction == View.FOCUS_UP) {
                    View inside = FocusFinder.getInstance().findNextFocus(this, focused, View.FOCUS_UP);
                    if (inside == null || inside == focused) {
                        restoreTopBarAndScrollTop();
                        if (navAnchorViews[TAB_LIBRARY] != null) return navAnchorViews[TAB_LIBRARY];
                    }
                }
                return super.focusSearch(focused, direction);
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        scroll.setClipToOutline(true);
        scroll.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
        scroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (activeTab == TAB_LIBRARY) updateTopBarForScroll(scrollY);
        });

        libraryRowsContainer = new LinearLayout(this);
        libraryRowsContainer.setOrientation(LinearLayout.VERTICAL);
        libraryRowsContainer.setClipChildren(false);
        libraryRowsContainer.setClipToPadding(false);
        libraryRowsContainer.setPadding(outerPad, Math.round(screenH * 0.122f),
                outerPad, Math.round(screenH * 0.055f));

        scroll.addView(libraryRowsContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private String captureFocusedLibraryTag() {
        View cur = getCurrentFocus();
        while (cur != null && cur != libraryRowsContainer) {
            Object tag = cur.getTag();
            if (tag instanceof String) {
                String s = (String) tag;
                if (s.startsWith("wl:") || s.startsWith("cw:") || s.startsWith("sl:")) return s;
            }
            if (!(cur.getParent() instanceof View)) break;
            cur = (View) cur.getParent();
        }
        return null;
    }

    private View findViewByCardTag(View root, String wantedTag) {
        if (root == null || wantedTag == null) return null;
        if (wantedTag.equals(root.getTag())) return root;
        if (root instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) root;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View found = findViewByCardTag(vg.getChildAt(i), wantedTag);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void rebuildLibraryPerAppRows() {
        if (libraryRowsContainer == null) return;
        libraryDirty = false;

        final boolean wasInLibrary = (activeTab == TAB_LIBRARY);
        final boolean focusWasInLibrary = wasInLibrary
                && (isDescendantOf(getCurrentFocus(), libraryTabView) || pendingLibraryFocusTag != null);
        final int savedScrollY = (libraryTabView != null) ? libraryTabView.getScrollY() : 0;
        final String targetFocusTag = (pendingLibraryFocusTag != null)
                ? pendingLibraryFocusTag : captureFocusedLibraryTag();
        pendingLibraryFocusTag = null;

        // Prevent Android's focus fallback from landing on the Home tab while swapping Library views!
        suppressTabFocusSwitch = true;
        libraryRowsContainer.removeAllViews();

        List<WatchLaterStore.Item> watchLater = WatchLaterStore.getAll(this);
        List<ContinueWatchingStore.Item> allCw = ContinueWatchingStore.getAll(this);
        SyncedLibraryStore.Snapshot syncedLib = SyncedLibraryStore.getSnapshot(this);

        int contentW = screenW - 2 * outerPad;
        int gap = Math.round(screenW * 0.014f);
        int cardW = (contentW - 4 * gap) / 5;
        int cardH = Math.round(cardW * 0.56f);

        // --- SECTION 1: WATCH LATER (Added from Hero Banner or Library!) ---
        if (!watchLater.isEmpty()) {
            LinearLayout wlSection = new LinearLayout(this);
            wlSection.setOrientation(LinearLayout.VERTICAL);
            wlSection.setClipChildren(false);
            wlSection.setClipToPadding(false);

            TextView wlTitle = makeSectionHeading("Watch Later  •  " + watchLater.size());
            LinearLayout.LayoutParams wlLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wlLp.bottomMargin = Math.round(screenH * 0.012f);
            wlSection.addView(wlTitle, wlLp);

            RecyclerView wlRv = makeHorizontalRow();
            WatchLaterAdapter wlAdapter = new WatchLaterAdapter(cardW, cardH, gap, wlRv, wlSection);
            wlAdapter.setItems(watchLater);
            wlRv.setAdapter(wlAdapter);
            wlSection.addView(wlRv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            secLp.bottomMargin = Math.round(screenH * 0.028f);
            libraryRowsContainer.addView(wlSection, secLp);
        }

        // --- SECTION 2: CONTINUE WATCHING (Real playback + synced account progress, grouped per app!) ---
        if (!allCw.isEmpty()) {
            Map<String, List<ContinueWatchingStore.Item>> byApp = new LinkedHashMap<>();
            for (ContinueWatchingStore.Item it : allCw) {
                List<ContinueWatchingStore.Item> bucket = byApp.get(it.packageName);
                if (bucket == null) {
                    bucket = new ArrayList<>();
                    byApp.put(it.packageName, bucket);
                }
                bucket.add(it);
            }

            boolean firstCwGroup = true;
            for (Map.Entry<String, List<ContinueWatchingStore.Item>> entry : byApp.entrySet()) {
                List<ContinueWatchingStore.Item> items = entry.getValue();
                String appName = items.get(0).appName;

                LinearLayout cwGroupSection = new LinearLayout(this);
                cwGroupSection.setOrientation(LinearLayout.VERTICAL);
                cwGroupSection.setClipChildren(false);
                cwGroupSection.setClipToPadding(false);

                if (firstCwGroup) {
                    TextView pageTitle = makeSectionHeading("Continue watching");
                    LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    ptLp.bottomMargin = Math.round(screenH * 0.010f);
                    cwGroupSection.addView(pageTitle, ptLp);
                    firstCwGroup = false;
                }

                TextView rTitle = new TextView(this);
                rTitle.setText(appName + "  •  " + items.size()
                        + (items.size() == 1 ? " video" : " videos"));
                rTitle.setTextColor(0xFF94A3BC);
                rTitle.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
                rTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0185f);
                LinearLayout.LayoutParams rhLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rhLp.bottomMargin = Math.round(screenH * 0.010f);
                cwGroupSection.addView(rTitle, rhLp);

                RecyclerView rv = makeHorizontalRow();
                ContinueAdapter adapter = new ContinueAdapter(cardW, cardH, gap, rv, cwGroupSection);
                adapter.setItems(items);
                rv.setAdapter(adapter);
                cwGroupSection.addView(rv, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                secLp.bottomMargin = Math.round(screenH * 0.028f);
                libraryRowsContainer.addView(cwGroupSection, secLp);
            }
        }

        // --- SECTION 3: SYNCED ACCOUNT LIBRARY (e.g. Nuvio Library synced from PC / Cloud!) ---
        if (!syncedLib.items.isEmpty()) {
            List<SyncedLibraryStore.Item> movies = new ArrayList<>();
            List<SyncedLibraryStore.Item> series = new ArrayList<>();
            for (SyncedLibraryStore.Item it : syncedLib.items) {
                if ("series".equalsIgnoreCase(it.type) || "tv".equalsIgnoreCase(it.type)) {
                    series.add(it);
                } else {
                    movies.add(it);
                }
            }
            String libPrefix = (syncedLib.sourceName != null && !syncedLib.sourceName.isEmpty())
                    ? (syncedLib.sourceName + " Library") : "Synced Library";

            if (!movies.isEmpty() && !series.isEmpty() && syncedLib.items.size() > 12) {
                addSyncedLibraryRow(libPrefix + " · Movies  •  " + movies.size(), movies, cardW, cardH, gap);
                addSyncedLibraryRow(libPrefix + " · TV Series  •  " + series.size(), series, cardW, cardH, gap);
            } else {
                addSyncedLibraryRow(libPrefix + "  •  " + syncedLib.items.size(), syncedLib.items, cardW, cardH, gap);
            }
        }

        // Compact on-box Nuvio Cloud Sync strip inside Library when Nuvio TV is installed
        if (HighlightsRepository.hasNuvio(this)) {
            LinearLayout syncBar = new LinearLayout(this);
            syncBar.setOrientation(LinearLayout.HORIZONTAL);
            syncBar.setGravity(Gravity.CENTER_VERTICAL);
            int padX = Math.round(screenW * 0.020f);
            int padY = Math.round(screenH * 0.016f);
            syncBar.setPadding(padX, padY, padX, padY);
            GradientDrawable sBg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                    new int[]{0xCC131F36, 0xCC0D1628});
            sBg.setCornerRadius(screenH * 0.018f);
            sBg.setStroke(1, 0x2AFFFFFF);
            syncBar.setBackground(sBg);

            LinearLayout infoCol = new LinearLayout(this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            TextView sTitle = new TextView(this);
            sTitle.setText("Nuvio Cloud Sync (On-Box)");
            sTitle.setTextColor(0xFFF6F9FF);
            sTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            sTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.020f);
            infoCol.addView(sTitle);

            TextView sSub = new TextView(this);
            sSub.setText(NuvioCloudSync.formatStatusSummary(this));
            sSub.setTextColor(0xFFA7B8D4);
            sSub.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.016f);
            infoCol.addView(sSub);
            syncBar.addView(infoCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            View syncActionBtn = makeOutlinePillButton(
                    NuvioCloudSync.isSignedIn(this) ? "Sync Now" : "Connect On-Box", false);
            syncActionBtn.setTag("sl:__nuvio_sync__");
            syncActionBtn.setOnFocusChangeListener((v, hasFocus) -> {
                styleOutlineButton(v, hasFocus);
                animateFocusScale(v, hasFocus, 1.05f);
                if (hasFocus) smoothScrollLibraryTo(syncBar);
            });
            syncActionBtn.setOnClickListener(v -> {
                if (NuvioCloudSync.isSignedIn(this)) {
                    showFeedback("Syncing Nuvio progress & library on-box...");
                    NuvioCloudSync.syncIfSignedIn(this, true, (ok, msg) -> {
                        showFeedback(msg);
                        rebuildLibraryPerAppRows();
                        refreshSettingsSummary();
                    });
                } else {
                    showNuvioCloudSyncDialog();
                }
            });
            syncBar.addView(syncActionBtn);

            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sbLp.bottomMargin = Math.round(screenH * 0.024f);
            libraryRowsContainer.addView(syncBar, sbLp);
        }

        // Only show empty prompt if ALL Library sections are empty
        if (watchLater.isEmpty() && allCw.isEmpty() && syncedLib.items.isEmpty()) {
            TextView pageTitle = makeSectionHeading("Continue watching");
            LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ptLp.bottomMargin = Math.round(screenH * 0.014f);
            libraryRowsContainer.addView(pageTitle, ptLp);

            LinearLayout emptyCard = new LinearLayout(this);
            emptyCard.setOrientation(LinearLayout.VERTICAL);
            int pad = Math.round(screenW * 0.026f);
            emptyCard.setPadding(pad, Math.round(screenH * 0.030f), pad, Math.round(screenH * 0.030f));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xD8131B2E);
            bg.setCornerRadius(screenH * 0.022f);
            bg.setStroke(2, 0x26FFFFFF);
            emptyCard.setBackground(bg);

            TextView t = new TextView(this);
            t.setText("No unfinished movies or saved library yet");
            t.setTextColor(Color.WHITE);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.025f);
            emptyCard.addView(t);

            TextView sub = new TextView(this);
            sub.setText("Start watching a movie or video in any media app installed on your TV, or save movies from the Home banner using the Watch Later button.");
            sub.setTextColor(0xFFB5C2DC);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0185f);
            sub.setLineSpacing(0f, 1.25f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    Math.round(screenW * 0.65f), ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = Math.round(screenH * 0.010f);
            sLp.bottomMargin = Math.round(screenH * 0.022f);
            emptyCard.addView(sub, sLp);

            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setClipChildren(false);

            int addedQuick = 0;
            for (AppCatalog.Entry e : allApps) {
                if (AppCatalog.isStreamingOrMediaApp(e.packageName)) {
                    View appBtn = makeOutlinePillButton("Open " + e.label, false);
                    appBtn.setOnClickListener(v -> launchEntry(e));
                    LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    bLp.setMarginEnd(Math.round(screenW * 0.012f));
                    btnRow.addView(appBtn, bLp);
                    if (++addedQuick >= 2) break;
                }
            }
            View allBtn = makeOutlinePillButton("Browse All Apps", false);
            allBtn.setOnClickListener(v -> selectTab(TAB_APPS, true));
            btnRow.addView(allBtn);

            emptyCard.addView(btnRow);
            libraryRowsContainer.addView(emptyCard);
        }

        // Restore exact Library scroll position and card focus cleanly without EVER jumping back to Home!
        if (libraryTabView != null) {
            libraryTabView.post(() -> {
                if (libraryTabView == null) {
                    suppressTabFocusSwitch = false;
                    return;
                }
                if (wasInLibrary && activeTab == TAB_LIBRARY) {
                    if (savedScrollY > 0) libraryTabView.scrollTo(0, savedScrollY);
                    if (focusWasInLibrary) {
                        if (!focusLibraryCardByTag(libraryRowsContainer, targetFocusTag)) {
                            View fallback = FocusFinder.getInstance().findNextFocus(libraryTabView, null, View.FOCUS_DOWN);
                            if (fallback != null) {
                                fallback.requestFocus();
                            } else if (navAnchorViews[TAB_LIBRARY] != null) {
                                navAnchorViews[TAB_LIBRARY].requestFocus();
                            }
                        }
                    }
                }
                handler.postDelayed(() -> suppressTabFocusSwitch = false, 220L);
            });
        } else {
            suppressTabFocusSwitch = false;
        }
    }

    private boolean focusLibraryCardByTag(ViewGroup root, String wantedTag) {
        if (root == null || wantedTag == null || wantedTag.isEmpty() || "__library_first__".equals(wantedTag)) {
            return false;
        }
        // 1. Check already-laid-out child views first
        View direct = findViewByCardTag(root, wantedTag);
        if (direct != null) {
            direct.requestFocus();
            return true;
        }
        // 2. Scan horizontal RecyclerView adapters (handles scrolled items like #25 of 41!)
        for (int i = 0; i < root.getChildCount(); i++) {
            View child = root.getChildAt(i);
            if (child instanceof RecyclerView) {
                RecyclerView rv = (RecyclerView) child;
                int matchPos = findAdapterPosForTag(rv.getAdapter(), wantedTag);
                if (matchPos >= 0) {
                    rv.scrollToPosition(matchPos);
                    rv.post(() -> {
                        RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(matchPos);
                        if (vh != null && vh.itemView != null) vh.itemView.requestFocus();
                    });
                    return true;
                }
            } else if (child instanceof ViewGroup) {
                if (focusLibraryCardByTag((ViewGroup) child, wantedTag)) return true;
            }
        }
        return false;
    }

    private int findAdapterPosForTag(RecyclerView.Adapter<?> adapter, String wantedTag) {
        if (adapter == null || wantedTag == null) return -1;
        if (adapter instanceof WatchLaterAdapter && wantedTag.startsWith("wl:")) {
            String id = wantedTag.substring(3);
            List<WatchLaterStore.Item> list = ((WatchLaterAdapter) adapter).items;
            for (int i = 0; i < list.size(); i++) {
                if (id.equals(list.get(i).id)) return i;
            }
        } else if (adapter instanceof ContinueAdapter && wantedTag.startsWith("cw:")) {
            String id = wantedTag.substring(3);
            List<ContinueWatchingStore.Item> list = ((ContinueAdapter) adapter).items;
            for (int i = 0; i < list.size(); i++) {
                if (id.equals(list.get(i).id)) return i;
            }
        } else if (adapter instanceof SyncedLibraryAdapter && wantedTag.startsWith("sl:")) {
            String id = wantedTag.substring(3);
            List<SyncedLibraryStore.Item> list = ((SyncedLibraryAdapter) adapter).items;
            for (int i = 0; i < list.size(); i++) {
                if (id.equals(list.get(i).id)) return i;
            }
        }
        return -1;
    }

    private void addSyncedLibraryRow(String heading, List<SyncedLibraryStore.Item> items,
                                     int cardW, int cardH, int gap) {
        LinearLayout section = new LinearLayout(this);
        section.setOrientation(LinearLayout.VERTICAL);
        section.setClipChildren(false);
        section.setClipToPadding(false);

        TextView title = makeSectionHeading(heading);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.bottomMargin = Math.round(screenH * 0.012f);
        section.addView(title, tLp);

        RecyclerView rv = makeHorizontalRow();
        SyncedLibraryAdapter adapter = new SyncedLibraryAdapter(cardW, cardH, gap, rv, section);
        adapter.setItems(items);
        rv.setAdapter(adapter);
        section.addView(rv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        secLp.bottomMargin = Math.round(screenH * 0.028f);
        libraryRowsContainer.addView(section, secLp);
    }

    private void showSyncedLibraryActionMenu(SyncedLibraryStore.Item item) {
        if (item == null) return;
        HighlightsRepository.Highlight hl = SyncedLibraryStore.toHighlight(this, item);
        boolean inWl = WatchLaterStore.contains(this, item.id);
        final String restoreKey = "sl:" + item.id;
        String[] actions = {
                "Play / Open in " + (item.sourceName != null && !item.sourceName.isEmpty() ? item.sourceName : "Player"),
                inWl ? "Remove from Watch Later" : "Add to Watch Later",
                "View Details"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(item.title)
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        openHighlight(hl);
                    } else if (which == 1) {
                        pendingLibraryFocusTag = restoreKey;
                        boolean added = WatchLaterStore.toggle(this, hl);
                        showFeedback(added ? ("Added \"" + item.title + "\" to Watch Later")
                                : ("Removed \"" + item.title + "\" from Watch Later"));
                    } else if (which == 2) {
                        pendingLibraryFocusTag = restoreKey;
                        showHighlightDetailDialogFor(hl);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showWatchLaterActionMenu(WatchLaterStore.Item item) {
        if (item == null) return;
        String[] actions = {
                "Play / Open",
                "Remove from Watch Later",
                "Clear All Watch Later"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(item.title)
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        openHighlight(WatchLaterStore.toHighlight(this, item));
                    } else if (which == 1) {
                        // Pick next sibling Watch Later card so focus stays smoothly inside Library!
                        List<WatchLaterStore.Item> curWl = WatchLaterStore.getAll(this);
                        String nextKey = null;
                        for (WatchLaterStore.Item w : curWl) {
                            if (!w.id.equals(item.id)) {
                                nextKey = "wl:" + w.id;
                                break;
                            }
                        }
                        pendingLibraryFocusTag = (nextKey != null) ? nextKey : "__library_first__";
                        WatchLaterStore.remove(this, item.id);
                        showFeedback("Removed \"" + item.title + "\" from Watch Later");
                    } else if (which == 2) {
                        pendingLibraryFocusTag = "__library_first__";
                        WatchLaterStore.clearAll(this);
                        showFeedback("Watch Later cleared");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // =========================================================================
    // CUSTOMIZE TAB — EXACT PROTOTYPE C IMAGE 4 FROSTED GLASS STUDIO!
    // =========================================================================
    private ScrollView buildSettingsTabView() {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        scroll.setClipToOutline(true);
        scroll.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);
        scroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (activeTab == TAB_SETTINGS) updateTopBarForScroll(scrollY);
        });

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);
        wrap.setPadding(outerPad, Math.round(screenH * 0.138f), outerPad, Math.round(screenH * 0.036f));

        int gap = Math.round(screenW * 0.018f);
        int cardW = (screenW - 2 * outerPad - 2 * gap) / 3;
        int cardH = Math.round(screenH * 0.228f);

        // --- SECTION 1: APPEARANCE ---
        TextView sec1 = makeSectionHeading("Appearance");
        LinearLayout.LayoutParams s1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        s1Lp.bottomMargin = Math.round(screenH * 0.018f);
        wrap.addView(sec1, s1Lp);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setClipChildren(false);

        TextView[] styleRef = new TextView[1];
        row1.addView(makeModernCustomizeCard(R.drawable.ic_plus, "Launcher Style", "MN TV Cinema",
                0xD6263042, cardW, cardH, gap, styleRef, this::showLauncherStylePicker));
        settingsStyleSub = styleRef[0];

        TextView[] iconRef = new TextView[1];
        row1.addView(makeModernCustomizeCard(R.drawable.ic_grid, "Icon Style", "Brand Cards",
                0xD6263042, cardW, cardH, gap, iconRef, this::showIconStylePicker));
        settingsIconSub = iconRef[0];

        TextView[] bgRef = new TextView[1];
        row1.addView(makeModernCustomizeCard(R.drawable.ic_avatar_tv, "Backdrop", "Dynamic Glow",
                0xD6263042, cardW, cardH, 0, bgRef, this::showBackdropPicker));
        settingsBackdropSub = bgRef[0];

        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1Lp.bottomMargin = Math.round(screenH * 0.034f);
        wrap.addView(row1, r1Lp);

        // --- SECTION 2: HOME & SYSTEM ---
        TextView sec2 = makeSectionHeading("Home & System");
        LinearLayout.LayoutParams s2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        s2Lp.bottomMargin = Math.round(screenH * 0.018f);
        wrap.addView(sec2, s2Lp);

        int row2Gap = Math.round(screenW * 0.016f);
        int row2CardW = (screenW - 2 * outerPad - 3 * row2Gap) / 4;

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setClipChildren(false);

        TextView[] heroSrcRef = new TextView[1];
        row2.addView(makeModernCustomizeCard(R.drawable.ic_play, "Hero Highlights",
                HighlightsRepository.getSourceDisplayName(this, HighlightsRepository.getSelectedSource(this)),
                0xD6263042, row2CardW, cardH, row2Gap, heroSrcRef, this::showHighlightSourcePicker));
        settingsHeroSourceSub = heroSrcRef[0];

        boolean showNuvioCard = HighlightsRepository.hasNuvio(this) || NuvioCloudSync.isSignedIn(this);
        TextView[] nuvioSyncRef = new TextView[1];
        TextView[] nuvioTitleRef = new TextView[1];
        View syncOrOtaCard = makeModernCustomizeCard(
                R.drawable.ic_cloud_sync,
                showNuvioCard ? "Nuvio Cloud Sync" : "Online Updates",
                showNuvioCard ? NuvioCloudSync.formatShortCardStatus(this) : "Check GitHub Releases for updates",
                0xD6263042, row2CardW, cardH, row2Gap, nuvioTitleRef, nuvioSyncRef, () -> {
                    if (HighlightsRepository.hasNuvio(this) || NuvioCloudSync.isSignedIn(this)) {
                        showNuvioCloudSyncDialog();
                    } else {
                        UpdateManager.checkNow(this, false, this::showFeedback, this::updateOtaStatusText);
                    }
                });
        settingsNuvioSyncTitle = nuvioTitleRef[0];
        settingsNuvioSyncSub = nuvioSyncRef[0];
        row2.addView(syncOrOtaCard);

        TextView[] contentRef = new TextView[1];
        row2.addView(makeModernCustomizeCard(R.drawable.ic_avatar_tv, "Home Content",
                "Hero On  •  Series Rows On",
                0xD6263042, row2CardW, cardH, row2Gap, contentRef, this::showHomeContentDialog));
        settingsHomeContentSub = contentRef[0];

        row2.addView(makeModernCustomizeCard(R.drawable.ic_settings, "System & Setup",
                "Universal TV setup, sounds, guide or reset",
                0xD6263042, row2CardW, cardH, 0, null, this::showSystemBackupDialog));

        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.bottomMargin = Math.round(screenH * 0.036f);
        wrap.addView(row2, r2Lp);

        // Exact Prototype C Image 4 single-line frosted rounded telemetry capsule!
        settingsSystemSummary = new TextView(this);
        settingsSystemSummary.setTextColor(0xFFA6B4CA);
        settingsSystemSummary.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        settingsSystemSummary.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0170f);
        settingsSystemSummary.setGravity(Gravity.CENTER);
        settingsSystemSummary.setSingleLine(true);
        settingsSystemSummary.setEllipsize(TextUtils.TruncateAt.END);
        int padX = Math.round(screenW * 0.022f);
        int padY = Math.round(screenH * 0.0145f);
        settingsSystemSummary.setPadding(padX, padY, padX, padY);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xC81C2434, 0xC8182030});
        bg.setCornerRadius(screenH * 0.05f);
        bg.setStroke(Math.max(1, Math.round(screenH * 0.0014f)), 0x2EFFFFFF);
        settingsSystemSummary.setBackground(bg);
        wrap.addView(settingsSystemSummary, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        scroll.addView(wrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refreshSettingsSummary();
        return scroll;
    }

    private View makeModernCustomizeCard(int iconRes, String title, String desc, int color,
                                         int w, int h, int marginEnd,
                                         TextView[] descOut, Runnable action) {
        return makeModernCustomizeCard(iconRes, title, desc, color, w, h, marginEnd, null, descOut, action);
    }

    private View makeModernCustomizeCard(int iconRes, String title, String desc, int color,
                                         int w, int h, int marginEnd,
                                         TextView[] titleOut, TextView[] descOut, Runnable action) {
        float cardRadius = screenH * 0.020f;
        FrameLayout card = new FrameLayout(this);
        card.setClipChildren(true);
        card.setClipToPadding(true);
        card.setClipToOutline(true);
        card.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), cardRadius);
            }
        });
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        card.setSoundEffectsEnabled(false);

        // Real AGSL RuntimeShader / Refractive Liquid Glass surface on Customize cards!
        LiquidGlassView cardGlass = new LiquidGlassView(this, cardRadius, 0xCC161E2E);
        cardGlass.setSpecStrength(0.82f);
        card.addView(cardGlass, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        inner.setGravity(Gravity.TOP);
        int padX = Math.round(screenW * 0.020f);
        int padY = Math.round(screenH * 0.024f);
        inner.setPadding(padX, padY, padX, padY);

        int iconBoxSz = Math.round(screenH * 0.058f);
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        int ip = Math.round(iconBoxSz * 0.27f);
        icon.setPadding(ip, ip, ip, ip);
        icon.setColorFilter(0xFFEAF3FF, PorterDuff.Mode.SRC_IN);
        GradientDrawable iBg = new GradientDrawable();
        iBg.setShape(GradientDrawable.OVAL);
        iBg.setColor(0x24FFFFFF);
        iBg.setStroke(1, 0x22FFFFFF);
        icon.setBackground(iBg);
        inner.addView(icon, new LinearLayout.LayoutParams(iconBoxSz, iconBoxSz));

        inner.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(0xFFF6F9FF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.023f);
        t.setLetterSpacing(-0.008f);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        inner.addView(t);
        if (titleOut != null && titleOut.length > 0) titleOut[0] = t;

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextColor(0xFF93A3BC);
        d.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0170f);
        d.setMaxLines(2);
        d.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = Math.round(screenH * 0.006f);
        inner.addView(d, dLp);
        if (descOut != null && descOut.length > 0) descOut[0] = d;

        card.addView(inner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Pattern 3: Crisp 2px solid white focus ring + ~15% internal soft radial white light bloom!
        RadialBloomOverlay bloom = new RadialBloomOverlay(this, cardRadius, false);
        card.addView(bloom, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        applyFocusHalo(card, false);
        card.setOnFocusChangeListener((v, hasFocus) -> {
            bloom.setFocusedAnimated(hasFocus, tvosEase);
            applyFocusHalo(card, hasFocus);
            animateFocusScale(v, hasFocus, 1.06f);
            v.setZ(hasFocus ? 18f : 0f);
            if (hasFocus) ambientGlow.animateToColor(color);
        });
        card.setOnHoverListener((v, ev) -> {
            if (ev.getAction() == android.view.MotionEvent.ACTION_HOVER_ENTER) v.requestFocus();
            return false;
        });
        card.setOnClickListener(v -> action.run());

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMarginEnd(marginEnd);
        card.setLayoutParams(lp);
        return card;
    }

    private void showHomeContentDialog() {
        boolean heroOn = LauncherPrefs.showHeroSuggestions(this);
        boolean rowOn = LauncherPrefs.showSuggestionsRow(this);
        String[] labels = {
                "Hero Cinema Banner",
                "Popular TV Series Rows"
        };
        boolean[] checked = {heroOn, rowOn};
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Home Content")
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton("Apply", (d, w) -> {
                    boolean heroChanged = (checked[0] != heroOn);
                    LauncherPrefs.setShowHeroSuggestions(this, checked[0]);
                    LauncherPrefs.setShowSuggestionsRow(this, checked[1]);
                    if (heroChanged) {
                        applyStyleAndRebuild(true, "Home content preferences updated");
                    } else {
                        applyDiscoveryRowToViews();
                        refreshSettingsSummary();
                        showFeedback("Home content preferences updated");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void styleSettingsCard(View v, int fillColor, boolean focused) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                focused ? new int[]{0xEC3F4E66, 0xEC242F42}
                        : new int[]{0xD8273142, 0xD81D2534});
        d.setCornerRadius(screenH * 0.020f);
        d.setStroke(Math.max(focused ? 4 : 1, Math.round(screenH * (focused ? 0.0042f : 0.0014f))),
                focused ? 0xF8FFFFFF : 0x2CFFFFFF);
        v.setBackground(d);
        applyFocusHalo(v, focused);
    }

    private void refreshSettingsSummary() {
        if (settingsStyleSub != null) {
            boolean hasTvOs = isPackageInstalled(LauncherPrefs.PKG_TVOS);
            settingsStyleSub.setText(hasTvOs ? "MN TV Cinema  •  tvOS Ready" : "MN TV Cinema");
        }
        if (settingsIconSub != null) {
            settingsIconSub.setText(LauncherPrefs.iconStyleName(LauncherPrefs.getIconStyle(this)));
        }
        if (settingsBackdropSub != null) {
            settingsBackdropSub.setText(LauncherPrefs.backdropName(LauncherPrefs.getBackdrop(this)));
        }
        if (settingsHeroSourceSub != null) {
            String curSrc = HighlightsRepository.getSelectedSource(this);
            settingsHeroSourceSub.setText(HighlightsRepository.getSourceDisplayName(this, curSrc));
        }
        if (settingsNuvioSyncSub != null) {
            boolean showNuvioCard = HighlightsRepository.hasNuvio(this) || NuvioCloudSync.isSignedIn(this);
            if (settingsNuvioSyncTitle != null) {
                settingsNuvioSyncTitle.setText(showNuvioCard ? "Nuvio Cloud Sync" : "Online Updates");
            }
            settingsNuvioSyncSub.setText(showNuvioCard
                    ? NuvioCloudSync.formatShortCardStatus(this)
                    : lastOtaStatusText);
        }
        if (settingsHomeContentSub != null) {
            boolean h = LauncherPrefs.showHeroSuggestions(this);
            boolean r = LauncherPrefs.showSuggestionsRow(this);
            settingsHomeContentSub.setText((h ? "Hero On" : "Hero Off") + "  •  "
                    + (r ? "Series Rows On" : "Series Rows Off"));
        }
        if (settingsSystemSummary != null) {
            sysExec.execute(() -> {
                final String summary = buildSystemSummary();
                handler.post(() -> {
                    if (settingsSystemSummary != null && !isFinishing() && !isDestroyed()) {
                        settingsSystemSummary.setText(summary);
                    }
                });
            });
        }
    }

    // =========================================================================
    // CUSTOMIZATION PICKERS (Liquid Glass Launcher Style with Secondary tvOS v4.1)
    // =========================================================================
    private void showLauncherStylePicker() {
        boolean tvosInstalled = isPackageInstalled(LauncherPrefs.PKG_TVOS);

        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        float rad = screenH * 0.026f;
        FrameLayout outer = new FrameLayout(this);
        outer.setClipChildren(false);
        outer.setClipToPadding(false);

        LiquidGlassView bgGlass = new LiquidGlassView(this, rad, 0xEC0A1120);
        bgGlass.setSpecStrength(0.92f);
        outer.addView(bgGlass, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        int padX = Math.round(screenW * 0.028f);
        int padY = Math.round(screenH * 0.028f);
        root.setPadding(padX, padY, padX, padY);

        TextView title = new TextView(this);
        title.setText("Choose Launcher Style");
        title.setTextColor(Color.WHITE);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.030f);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Switch instantly between MN TV Cinema and the secondary tvOS Launcher v4.1");
        sub.setTextColor(0xFFA0B4D4);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0175f);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = Math.round(screenH * 0.006f);
        sLp.bottomMargin = Math.round(screenH * 0.024f);
        root.addView(sub, sLp);

        LinearLayout cardsRow = new LinearLayout(this);
        cardsRow.setOrientation(LinearLayout.HORIZONTAL);
        cardsRow.setClipChildren(false);
        cardsRow.setClipToPadding(false);

        int cardGap = Math.round(screenW * 0.018f);
        int cardW = Math.round((screenW * 0.66f - cardGap) / 2f);
        int cardH = Math.round(screenH * 0.25f);

        View mnCard = buildStyleChoiceCard(
                "MN TV Cinema (v4.6)",
                "Active Primary",
                "Full-bleed Cinema Hero, AGSL Liquid Glass, 3D Tilt & Bounce, Voice Movie Search & Random Picker.",
                0xFF2563EB, cardW, cardH, cardGap, () -> {
                    LauncherPrefs.setLauncherStyle(this, LauncherPrefs.STYLE_CINEMA);
                    dialog.dismiss();
                    refreshSettingsSummary();
                });
        cardsRow.addView(mnCard);

        View tvosCard = buildStyleChoiceCard(
                "tvOS Launcher (v4.1)",
                tvosInstalled ? "Secondary Style  •  Installed" : "Optional  •  Not Installed",
                "Apple tvOS-inspired Liquid Glass Top Shelf & 3D parallax home launcher (com.sid.tvos).",
                0xFF7C3AED, cardW, cardH, 0, () -> {
                    dialog.dismiss();
                    if (isPackageInstalled(LauncherPrefs.PKG_TVOS)) {
                        LauncherPrefs.setLauncherStyle(this, LauncherPrefs.STYLE_TVOS);
                        launchSecondaryTvOsLauncher();
                    } else {
                        showFeedback("tvOS Launcher is optional and not installed on this TV");
                    }
                });
        cardsRow.addView(tvosCard);

        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crLp.bottomMargin = Math.round(screenH * 0.044f);
        root.addView(cardsRow, crLp);

        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        footer.setClipChildren(false);

        View homeAppBtn = makeOutlinePillButton("Set Default System Home", false);
        homeAppBtn.setOnClickListener(v -> {
            dialog.dismiss();
            openHomeAppChooser();
        });
        LinearLayout.LayoutParams haLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        haLp.setMarginEnd(Math.round(screenW * 0.012f));
        footer.addView(homeAppBtn, haLp);

        View closeBtn = makeOutlinePillButton("Close", false);
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        footer.addView(closeBtn);

        root.addView(footer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        outer.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.setContentView(outer);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams wlp = win.getAttributes();
            wlp.width = Math.round(screenW * 0.72f);
            wlp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            wlp.dimAmount = 0.78f;
            wlp.gravity = Gravity.CENTER;
            win.setAttributes(wlp);
        }
        dialog.show();
        (tvosInstalled ? tvosCard : mnCard).post(() -> (tvosInstalled ? tvosCard : mnCard).requestFocus());
    }

    private View buildStyleChoiceCard(String title, String badge, String desc, int accent,
                                      int w, int h, int marginEnd, Runnable onClick) {
        float r = screenH * 0.020f;
        FrameLayout card = new FrameLayout(this);
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        card.setClickable(true);
        card.setSoundEffectsEnabled(false);
        card.setClipToOutline(true);
        card.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r);
            }
        });

        LiquidGlassView glass = new LiquidGlassView(this, r, 0xD4162134);
        glass.setSpecStrength(0.88f);
        card.addView(glass, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout inner = new LinearLayout(this);
        inner.setOrientation(LinearLayout.VERTICAL);
        int px = Math.round(screenW * 0.018f);
        int py = Math.round(screenH * 0.022f);
        inner.setPadding(px, py, px, py);

        TextView badgeTv = new TextView(this);
        badgeTv.setText(badge);
        badgeTv.setTextColor(Color.WHITE);
        badgeTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badgeTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0145f);
        int bpx = Math.round(screenW * 0.010f);
        int bpy = Math.round(screenH * 0.0045f);
        badgeTv.setPadding(bpx, bpy, bpx, bpy);
        GradientDrawable bBg = new GradientDrawable();
        bBg.setCornerRadius(screenH * 0.03f);
        bBg.setColor((accent & 0x00FFFFFF) | 0xCC000000);
        badgeTv.setBackground(bBg);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.bottomMargin = Math.round(screenH * 0.016f);
        inner.addView(badgeTv, bLp);

        TextView titleTv = new TextView(this);
        titleTv.setText(title);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.024f);
        inner.addView(titleTv);

        TextView descTv = new TextView(this);
        descTv.setText(desc);
        descTv.setTextColor(0xFFB3C4DF);
        descTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0162f);
        descTv.setLineSpacing(screenH * 0.004f, 1f);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = Math.round(screenH * 0.008f);
        inner.addView(descTv, dLp);

        card.addView(inner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        RadialBloomOverlay bloom = new RadialBloomOverlay(this, r, false);
        card.addView(bloom, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        card.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && navSounds != null) navSounds.playMove();
            bloom.setFocusedAnimated(hasFocus, MotionEngine.FOCUS_IN_EASE);
            MotionEngine.animateCardFocus(v, hasFocus, 1.05f);
            v.setZ(hasFocus ? 20f : 0f);
        });
        card.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            onClick.run();
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMarginEnd(marginEnd);
        card.setLayoutParams(lp);
        return card;
    }

    private void launchSecondaryTvOsLauncher() {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.setClassName(LauncherPrefs.PKG_TVOS, "com.sid.tvos.MainActivity");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            startActivity(i);
            return;
        } catch (RuntimeException ignored) {
        }
        launchPackage(LauncherPrefs.PKG_TVOS, "tvOS Launcher");
    }

    private void openHomeAppChooser() {
        Intent[] tries = {
                new Intent(Settings.ACTION_HOME_SETTINGS),
                new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
                new Intent(Settings.ACTION_SETTINGS)
        };
        for (Intent i : tries) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (i.resolveActivity(getPackageManager()) != null) {
                    startActivity(i);
                    return;
                }
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void showIconStylePicker() {
        String[] keys = {
                LauncherPrefs.ICON_BRAND,
                LauncherPrefs.ICON_DARK_GLASS,
                LauncherPrefs.ICON_MINIMAL,
                LauncherPrefs.ICON_CIRCLE
        };
        String[] labels = {
                "Brand Cards — Vivid true-to-app color cards",
                "Dark Glass — Sleek obsidian glass tiles",
                "Minimal Spotlight — Floating icons popping into a white circle",
                "Circle Badges — Round brand-colored badges"
        };
        String cur = LauncherPrefs.getIconStyle(this);
        int checked = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(cur)) checked = i;

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Choose Icon Style")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    LauncherPrefs.setIconStyle(this, keys[which]);
                    dialog.dismiss();
                    if (yourAppsAdapter != null) yourAppsAdapter.notifyDataSetChanged();
                    if (allAppsAdapter != null) allAppsAdapter.notifyDataSetChanged();
                    refreshSettingsSummary();
                    showFeedback("Icon style: " + LauncherPrefs.iconStyleName(keys[which]));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showBackdropPicker() {
        String[] keys = {
                LauncherPrefs.BG_POSTER_AMBIENT,
                LauncherPrefs.BG_DYNAMIC,
                LauncherPrefs.BG_OLED
        };
        String[] labels = {
                "Poster Ambient — Background adapts smoothly to each movie & series poster color",
                "Dynamic Glow — Shifts smoothly with focused app color",
                "Pure Midnight — Ultra-clean OLED dark background"
        };
        String cur = LauncherPrefs.getBackdrop(this);
        int checked = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(cur)) checked = i;

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Choose Backdrop / Wallpaper")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    LauncherPrefs.setBackdrop(this, keys[which]);
                    dialog.dismiss();
                    applyBackdrop();
                    refreshSettingsSummary();
                    showFeedback("Backdrop: " + LauncherPrefs.backdropName(keys[which]));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // =========================================================================
    // TOP-BAR SETTINGS GEAR -> DIRECTLY OPENS ANDROID TV DEVICE SETTINGS
    // =========================================================================
    private void showDeviceSettingsDialog() {
        openTvSettings();
    }

    private void openQuickSettingsDrawer() {
        if (outerRoot == null) return;
        closeQuickSettingsDrawerImmediate();
        quickSettingsReturnFocus = getCurrentFocus();
        updateWifiBadge();

        FrameLayout overlay = new FrameLayout(this);
        quickSettingsOverlay = overlay;
        overlay.setBackgroundColor(0xA6050912);
        overlay.setAlpha(0f);
        overlay.setClickable(true);
        overlay.setOnClickListener(v -> closeQuickSettingsDrawer());

        int drawerW = Math.round(screenW * 0.34f);
        LinearLayout drawer = new LinearLayout(this);
        quickSettingsDrawer = drawer;
        drawer.setOrientation(LinearLayout.VERTICAL);
        drawer.setClipChildren(false);
        drawer.setClipToPadding(false);
        drawer.setClickable(true);
        int padX = Math.round(screenW * 0.022f);
        int padY = Math.round(screenH * 0.036f);
        drawer.setPadding(padX, padY, padX, padY);
        GradientDrawable drawerBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xF4101829, 0xF40A101D});
        drawerBg.setStroke(Math.max(1, Math.round(screenH * 0.0016f)), 0x30FFFFFF);
        drawer.setBackground(drawerBg);
        drawer.setElevation(32f);

        // Header: Quick Settings + Live Digital Clock
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(this);
        title.setText("Quick Settings");
        title.setTextColor(0xFFF6F9FF);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.030f);
        title.setLetterSpacing(-0.015f);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextClock clk = new TextClock(this);
        clk.setFormat12Hour("h:mm a");
        clk.setFormat24Hour("H:mm");
        clk.setTextColor(0xFF9FB2D1);
        clk.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        clk.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.020f);
        hdr.addView(clk);

        LinearLayout.LayoutParams hdrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrLp.bottomMargin = Math.round(screenH * 0.010f);
        drawer.addView(hdr, hdrLp);

        // Subtitle bar showing live Device + Network status
        TextView subHdr = new TextView(this);
        subHdr.setText(Build.MODEL + "  •  " + lastNetworkStatusLabel);
        subHdr.setTextColor(0xFF8AA2C7);
        subHdr.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0165f);
        LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        shLp.bottomMargin = Math.round(screenH * 0.024f);
        drawer.addView(subHdr, shLp);

        // Compute live storage for Apps & Storage tile
        String storageSub = "Manage installed apps & storage";
        try {
            StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
            double freeGb = (sf.getAvailableBlocksLong() * sf.getBlockSizeLong()) / (1024.0 * 1024.0 * 1024.0);
            double totalGb = (sf.getBlockCountLong() * sf.getBlockSizeLong()) / (1024.0 * 1024.0 * 1024.0);
            storageSub = String.format(Locale.US, "%.1f GB free of %.1f GB  •  %d apps", freeGb, totalGb, allApps.size());
        } catch (Throwable ignored) {
        }

        ScrollView listScroll = new ScrollView(this);
        listScroll.setVerticalScrollBarEnabled(false);
        listScroll.setClipChildren(false);
        listScroll.setClipToPadding(false);

        LinearLayout listCol = new LinearLayout(this);
        listCol.setOrientation(LinearLayout.VERTICAL);
        listCol.setClipChildren(false);
        listCol.setClipToPadding(false);

        if (mainCol != null) {
            mainCol.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        }

        List<View> tiles = new ArrayList<>();
        int netIcon = (lastNetworkIconRes != 0) ? lastNetworkIconRes : R.drawable.ic_wifi_full;
        tiles.add(addQuickSettingTile(listCol, netIcon, "Network & Wi-Fi",
                lastNetworkStatusLabel, () -> {
                    closeQuickSettingsDrawer();
                    openWifiSettings();
                }));
        tiles.add(addQuickSettingTile(listCol, R.drawable.ic_avatar_tv, "Display & Sound",
                screenW + " × " + screenH + "  •  TV Display & Audio", () -> {
                    closeQuickSettingsDrawer();
                    openDisplaySettings();
                }));
        tiles.add(addQuickSettingTile(listCol, R.drawable.ic_bluetooth, "Bluetooth & Remotes",
                "Pair remotes, speakers & accessories", () -> {
                    closeQuickSettingsDrawer();
                    openBluetoothSettings();
                }));
        tiles.add(addQuickSettingTile(listCol, R.drawable.ic_grid, "Apps & Storage",
                storageSub, () -> {
                    closeQuickSettingsDrawer();
                    openManageApps();
                }));
        tiles.add(addQuickSettingTile(listCol, R.drawable.ic_settings, "System Settings",
                "Full Android TV preferences", () -> {
                    closeQuickSettingsDrawer();
                    openTvSettings();
                }));
        if (isPackageInstalled("com.android.vending")) {
            tiles.add(addQuickSettingTile(listCol, R.drawable.ic_play, "Google Play Store",
                    "Browse & update TV apps", () -> {
                        closeQuickSettingsDrawer();
                        launchPackage("com.android.vending", "Google Play Store");
                    }));
        }

        // Explicitly chain D-pad Up/Down focus across all Quick Settings tiles so every single row is 100% selectable!
        for (int i = 0; i < tiles.size(); i++) {
            View cur = tiles.get(i);
            cur.setId(View.generateViewId());
        }
        for (int i = 0; i < tiles.size(); i++) {
            View cur = tiles.get(i);
            cur.setNextFocusUpId(i > 0 ? tiles.get(i - 1).getId() : cur.getId());
            cur.setNextFocusDownId(i < tiles.size() - 1 ? tiles.get(i + 1).getId() : cur.getId());
            cur.setNextFocusRightId(cur.getId());
        }
        View firstTile = tiles.isEmpty() ? null : tiles.get(0);

        listScroll.addView(listCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        drawer.addView(listScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        FrameLayout.LayoutParams dLp = new FrameLayout.LayoutParams(
                drawerW, ViewGroup.LayoutParams.MATCH_PARENT);
        dLp.gravity = Gravity.END;
        overlay.addView(drawer, dLp);

        outerRoot.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        drawer.setTranslationX(drawerW);
        overlay.animate().alpha(1f).setDuration(200).start();
        drawer.animate().translationX(0f).setDuration(230).setInterpolator(smoothOut).start();

        if (firstTile != null) {
            firstTile.post(firstTile::requestFocus);
        }
    }

    private View addQuickSettingTile(LinearLayout parent, int iconRes, String title,
                                     String subtitle, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(true);
        int padX = Math.round(screenW * 0.013f);
        int padY = Math.round(screenH * 0.015f);
        row.setPadding(padX, padY, padX, padY);

        int iconSz = Math.round(screenH * 0.044f);
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        int ip = Math.round(iconSz * 0.24f);
        iv.setPadding(ip, ip, ip, ip);
        iv.setColorFilter(0xFFEAF3FF, PorterDuff.Mode.SRC_IN);
        GradientDrawable iBg = new GradientDrawable();
        iBg.setShape(GradientDrawable.OVAL);
        iBg.setColor(0x26FFFFFF);
        iv.setBackground(iBg);
        LinearLayout.LayoutParams iLp = new LinearLayout.LayoutParams(iconSz, iconSz);
        iLp.setMarginEnd(Math.round(screenW * 0.012f));
        row.addView(iv, iLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(0xFFF6F9FF);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0195f);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(t);

        TextView s = new TextView(this);
        s.setText(subtitle);
        s.setTextColor(0xFF99AECB);
        s.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0148f);
        s.setSingleLine(true);
        s.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = Math.round(screenH * 0.0025f);
        textCol.addView(s, sLp);

        row.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        styleQuickTile(row, false);
        row.setOnFocusChangeListener((v, hasFocus) -> {
            styleQuickTile(row, hasFocus);
            animateFocusScale(v, hasFocus, 1.03f);
            t.setTextColor(hasFocus ? Color.WHITE : 0xFFEAF0FA);
            s.setTextColor(hasFocus ? 0xFFD4E4FF : 0xFF99AECB);
        });
        row.setOnClickListener(v -> onClick.run());

        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.bottomMargin = Math.round(screenH * 0.012f);
        parent.addView(row, rLp);
        return row;
    }

    private void styleQuickTile(View v, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.016f);
        d.setColor(focused ? 0xE6243E70 : 0x80182236);
        d.setStroke(Math.max(focused ? 2 : 1, Math.round(screenH * (focused ? 0.0032f : 0.0012f))),
                focused ? 0xFFF4F8FF : 0x20FFFFFF);
        v.setBackground(d);
    }

    private void closeQuickSettingsDrawer() {
        if (quickSettingsOverlay == null) return;
        final FrameLayout overlay = quickSettingsOverlay;
        final LinearLayout drawer = quickSettingsDrawer;
        final View ret = quickSettingsReturnFocus;
        quickSettingsOverlay = null;
        quickSettingsDrawer = null;
        quickSettingsReturnFocus = null;

        int slideOut = (drawer != null && drawer.getWidth() > 0) ? drawer.getWidth() : Math.round(screenW * 0.34f);
        if (drawer != null) {
            drawer.animate().translationX(slideOut).setDuration(180).setInterpolator(smoothOut).start();
        }
        overlay.animate().alpha(0f).setDuration(180).withEndAction(() -> {
            if (outerRoot != null) outerRoot.removeView(overlay);
            if (mainCol != null) mainCol.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            if (ret != null && ret.isAttachedToWindow()) ret.requestFocus();
        }).start();
    }

    private void closeQuickSettingsDrawerImmediate() {
        if (quickSettingsOverlay != null && outerRoot != null) {
            outerRoot.removeView(quickSettingsOverlay);
        }
        if (mainCol != null) mainCol.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        quickSettingsOverlay = null;
        quickSettingsDrawer = null;
        quickSettingsReturnFocus = null;
    }

    private void openBluetoothSettings() {
        // Android TV official Remotes & Accessories pairing screen first, then standard Bluetooth settings
        Intent[] candidates = {
                new Intent("com.google.android.intent.action.CONNECT_INPUT"),
                new Intent(Settings.ACTION_BLUETOOTH_SETTINGS),
                new Intent(Settings.ACTION_SETTINGS)
        };
        for (Intent i : candidates) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (i.resolveActivity(getPackageManager()) != null) {
                    startActivity(i);
                    return;
                }
            } catch (RuntimeException ignored) {
            }
        }
        openTvSettings();
    }

    private void startAmbientScreensaver() {
        try {
            Intent dream = new Intent(Intent.ACTION_MAIN);
            dream.setClassName("com.android.systemui", "com.android.systemui.Somnambulator");
            dream.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(dream);
        } catch (RuntimeException ignored) {
        }
    }

    // =========================================================================
    // PROFILE DIALOG (Liquid Glass 56-Avatar Picker — NO Nuvio Sync / Badge Color)
    // =========================================================================
    private void showProfileDialog() {
        ProfileAvatarDialog.show(this, screenW, screenH, navSounds, new ProfileAvatarDialog.Callback() {
            @Override
            public void onAvatarSelected(String avatarId) {
                refreshProfileAvatar();
            }

            @Override
            public void onEditNameClicked() {
                showEditProfileNameDialog();
            }

            @Override
            public void onGoogleAccountClicked() {
                openGoogleAccountSignIn();
            }
        });
    }

    private boolean isDefaultHomeLauncher() {
        try {
            Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
            android.content.pm.ResolveInfo ri = getPackageManager().resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
            return ri != null && ri.activityInfo != null
                    && getPackageName().equals(ri.activityInfo.packageName);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private boolean isNotificationTrackerEnabled() {
        try {
            String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
            if (flat == null || flat.isEmpty()) return false;
            return flat.contains(getPackageName() + "/" + MediaTrackerService.class.getName())
                    || flat.contains(getPackageName() + "/.MediaTrackerService");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void openAccessibilitySettingsCompat() {
        Intent[] tries = {
                new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                new Intent(Settings.ACTION_SETTINGS)
        };
        for (Intent i : tries) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (i.resolveActivity(getPackageManager()) != null) {
                    startActivity(i);
                    return;
                }
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void openNotificationListenerSettingsCompat() {
        Intent[] tries = {
                new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
                new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"),
                new Intent(Settings.ACTION_APPLICATION_SETTINGS),
                new Intent(Settings.ACTION_SETTINGS)
        };
        for (Intent i : tries) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (i.resolveActivity(getPackageManager()) != null) {
                    startActivity(i);
                    return;
                }
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void openInstallUnknownAppsCompat() {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (i.resolveActivity(getPackageManager()) != null) {
                    startActivity(i);
                    return;
                }
            } catch (RuntimeException ignored) {
            }
        }
        openTvSettings();
    }

    private void showUniversalTvSetupDialog() {
        String fw = MnTvApplication.detectFirmwareFamily(this);
        boolean isHome = isDefaultHomeLauncher();
        boolean a11yOn = BoxHomeService.isServiceEnabled(this);
        boolean trackerOn = isNotificationTrackerEnabled();
        boolean otaAllowed = Build.VERSION.SDK_INT < 26 || getPackageManager().canRequestPackageInstalls();

        String[] items = {
                "Default Home Launcher:  " + (isHome ? "Active (MN TV)" : "Tap to Set MN TV as Home"),
                "Home Button & Boot Redirect:  " + (a11yOn ? "Active" : "Tap to Enable Accessibility"),
                "Real-Time Continue Watching:  " + (trackerOn ? "Active" : "Tap to Enable Notification Access"),
                "GitHub Online Updates Permission:  " + (otaAllowed ? "Allowed" : "Tap to Allow App Updates"),
                "Check for GitHub Updates Now"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Universal TV Setup  •  " + fw + " (Android " + Build.VERSION.RELEASE + ")")
                .setItems(items, (d, which) -> {
                    if (which == 0) {
                        openHomeAppChooser();
                    } else if (which == 1) {
                        openAccessibilitySettingsCompat();
                    } else if (which == 2) {
                        openNotificationListenerSettingsCompat();
                    } else if (which == 3) {
                        openInstallUnknownAppsCompat();
                    } else if (which == 4) {
                        runManualUpdateCheck();
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showSystemBackupDialog() {
        boolean sndOn = LauncherPrefs.isNavSoundsEnabled(this);
        String fw = MnTvApplication.detectFirmwareFamily(this);
        String[] actions = {
                "Universal TV & Firmware Setup (" + fw + ")",
                "Navigation Sounds: " + (sndOn ? "ON" : "OFF"),
                "Replay Welcome Screen & Setup Guide",
                "Reset Defaults (Style, Order, or History)"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("System & Setup")
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        showUniversalTvSetupDialog();
                    } else if (which == 1) {
                        LauncherPrefs.setNavSoundsEnabled(this, !sndOn);
                        showFeedback("Navigation sounds " + (!sndOn ? "enabled" : "muted"));
                    } else if (which == 2) {
                        selectTab(TAB_HOME, false);
                        maybeShowV4WelcomeAndTour(true);
                    } else if (which == 3) {
                        showResetConfirmationDialog();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // =========================================================================
    // ON-BOX NUVIO CLOUD SYNC DIALOGS (TV Code Pairing + Email/Password + Controls)
    // =========================================================================
    private void showNuvioCloudSyncDialog() {
        if (!NuvioCloudSync.isSignedIn(this)) {
            String[] actions = {
                    "Sign In with QR Code (Scan with Phone)",
                    "Sign In with Email & Password"
            };
            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setTitle("Nuvio Cloud Sync (On-Box)")
                    .setItems(actions, (d, which) -> {
                        if (which == 0) showNuvioTvCodeLoginDialog();
                        else if (which == 1) showNuvioEmailLoginDialog();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }

        String email = NuvioCloudSync.getSignedInEmail(this);
        String[] actions = {
                "Sync Now (Watch Progress & Library)",
                "Set Hero Banner to Continue Watching",
                "Set Hero Banner to Nuvio TV · My Library",
                "Sign Out of Nuvio Cloud"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Nuvio Cloud  •  " + (!email.isEmpty() ? email : "Connected"))
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        showFeedback("Syncing Nuvio progress & library on-box...");
                        NuvioCloudSync.syncIfSignedIn(this, true, (ok, msg) -> {
                            showFeedback(msg);
                            refreshContinueWatchingViews();
                            if (activeTab == TAB_LIBRARY) rebuildLibraryPerAppRows();
                            refreshSettingsSummary();
                        });
                    } else if (which == 1) {
                        HighlightsRepository.setSelectedSource(this, HighlightsRepository.SRC_CONTINUE_WATCHING);
                        loadHighlights(false);
                        refreshSettingsSummary();
                        showFeedback("Hero Banner switched to Continue Watching");
                    } else if (which == 2) {
                        HighlightsRepository.setSelectedSource(this, HighlightsRepository.SRC_NUVIO_LIBRARY);
                        loadHighlights(false);
                        refreshSettingsSummary();
                        showFeedback("Hero Banner switched to Nuvio TV · My Library");
                    } else if (which == 3) {
                        NuvioCloudSync.signOut(this);
                        refreshSettingsSummary();
                        if (activeTab == TAB_LIBRARY) rebuildLibraryPerAppRows();
                        showFeedback("Signed out of Nuvio Cloud Sync");
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showNuvioTvCodeLoginDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = Math.round(screenW * 0.024f);
        box.setPadding(pad, Math.round(screenH * 0.018f), pad, Math.round(screenH * 0.014f));

        TextView intro = new TextView(this);
        intro.setText("Scan this QR code with your phone camera to sign in & approve this TV box:");
        intro.setTextColor(0xFFD0DCF0);
        intro.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0185f);
        intro.setGravity(Gravity.CENTER);
        box.addView(intro);

        int qrBoxSize = Math.round(screenH * 0.30f);
        ImageView qrImage = new ImageView(this);
        qrImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int qrPad = Math.round(screenH * 0.012f);
        qrImage.setPadding(qrPad, qrPad, qrPad, qrPad);
        GradientDrawable qrFrame = new GradientDrawable();
        qrFrame.setColor(Color.WHITE);
        qrFrame.setCornerRadius(screenH * 0.018f);
        qrImage.setBackground(qrFrame);
        qrImage.setVisibility(View.GONE);
        LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(qrBoxSize, qrBoxSize);
        qLp.topMargin = Math.round(screenH * 0.016f);
        qLp.bottomMargin = Math.round(screenH * 0.014f);
        box.addView(qrImage, qLp);

        TextView codeView = new TextView(this);
        codeView.setTextColor(Color.WHITE);
        codeView.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        codeView.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.036f);
        codeView.setLetterSpacing(0.14f);
        codeView.setGravity(Gravity.CENTER);
        int cPadX = Math.round(screenW * 0.024f);
        int cPadY = Math.round(screenH * 0.010f);
        codeView.setPadding(cPadX, cPadY, cPadX, cPadY);
        GradientDrawable codeBg = new GradientDrawable();
        codeBg.setColor(0xFF152238);
        codeBg.setCornerRadius(screenH * 0.014f);
        codeBg.setStroke(2, 0xFF4D8DFF);
        codeView.setBackground(codeBg);
        codeView.setVisibility(View.GONE);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.bottomMargin = Math.round(screenH * 0.012f);
        box.addView(codeView, cLp);

        TextView urlView = new TextView(this);
        urlView.setText("Requesting pairing QR from Nuvio Cloud...");
        urlView.setTextColor(0xFF7CB7FF);
        urlView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        urlView.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.019f);
        urlView.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        uLp.bottomMargin = Math.round(screenH * 0.008f);
        box.addView(urlView, uLp);

        TextView statusView = new TextView(this);
        statusView.setText("Connecting to api.nuvio.tv...");
        statusView.setTextColor(0xFFA7B8D4);
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.017f);
        statusView.setGravity(Gravity.CENTER);
        box.addView(statusView);

        final boolean[] cancelled = {false};
        final Runnable[] pollHolder = new Runnable[1];

        AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Nuvio Cloud  •  QR TV Sign-In")
                .setView(box)
                .setNeutralButton("Use Email & Password", (d, w) -> {
                    cancelled[0] = true;
                    showNuvioEmailLoginDialog();
                })
                .setNegativeButton("Cancel", (d, w) -> cancelled[0] = true)
                .create();

        dialog.setOnDismissListener(d -> {
            cancelled[0] = true;
            if (pollHolder[0] != null) handler.removeCallbacks(pollHolder[0]);
        });
        dialog.show();

        NuvioCloudSync.startTvLoginAsync(this, (session, error) -> {
            if (cancelled[0] || !dialog.isShowing()) return;
            if (session == null) {
                urlView.setText("Could not generate QR session");
                statusView.setText(error != null ? error : "Please try Email & Password.");
                return;
            }
            String qrTarget = (session.verificationUriComplete != null && !session.verificationUriComplete.isEmpty())
                    ? session.verificationUriComplete : session.verificationUri;
            Bitmap qrBmp = QrCodeRenderer.renderBitmap(qrTarget, qrBoxSize);
            if (qrBmp != null) {
                qrImage.setImageBitmap(qrBmp);
                qrImage.setVisibility(View.VISIBLE);
            }
            if (session.userCode != null && !session.userCode.isEmpty() && session.userCode.length() <= 12) {
                codeView.setText(session.userCode);
                codeView.setVisibility(View.VISIBLE);
            }
            urlView.setText(session.verificationUri);
            statusView.setText("Waiting for approval on phone... (auto-checks every " + session.pollIntervalSec + "s)");

            final long intervalMs = session.pollIntervalSec * 1000L;
            pollHolder[0] = new Runnable() {
                @Override
                public void run() {
                    if (cancelled[0] || !dialog.isShowing()) return;
                    NuvioCloudSync.pollTvLoginOnceAsync(MainActivity.this, session, (status, msg) -> {
                        if (cancelled[0] || !dialog.isShowing()) return;
                        if ("signed_in".equals(status)) {
                            cancelled[0] = true;
                            dialog.dismiss();
                            showFeedback("Nuvio Cloud connected! Syncing progress & library on-box...");
                            refreshSettingsSummary();
                            if (activeTab == TAB_LIBRARY) rebuildLibraryPerAppRows();
                            if (HighlightsRepository.SRC_CONTINUE_WATCHING.equals(
                                    HighlightsRepository.getSelectedSource(MainActivity.this))
                                    || HighlightsRepository.SRC_NUVIO_LIBRARY.equals(
                                    HighlightsRepository.getSelectedSource(MainActivity.this))) {
                                loadHighlights(false);
                            }
                        } else if ("expired".equals(status) || "error".equals(status)) {
                            statusView.setText(msg);
                        } else {
                            statusView.setText(msg);
                            handler.postDelayed(pollHolder[0], intervalMs);
                        }
                    });
                }
            };
            handler.postDelayed(pollHolder[0], intervalMs);
        });
    }

    private void showNuvioEmailLoginDialog() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(screenW * 0.022f);
        form.setPadding(pad, Math.round(screenH * 0.016f), pad, Math.round(screenH * 0.010f));

        EditText emailEt = new EditText(this);
        emailEt.setSingleLine(true);
        emailEt.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        emailEt.setHint("Nuvio Email Address");
        emailEt.setTextColor(Color.WHITE);
        emailEt.setHintTextColor(0x88FFFFFF);
        form.addView(emailEt);

        EditText passEt = new EditText(this);
        passEt.setSingleLine(true);
        passEt.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passEt.setHint("Password");
        passEt.setTextColor(Color.WHITE);
        passEt.setHintTextColor(0x88FFFFFF);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLp.topMargin = Math.round(screenH * 0.014f);
        form.addView(passEt, pLp);

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Nuvio Cloud  •  Sign In")
                .setView(form)
                .setPositiveButton("Sign In & Sync", (d, w) -> {
                    String em = emailEt.getText().toString().trim();
                    String pw = passEt.getText().toString();
                    if (em.isEmpty() || pw.isEmpty()) {
                        showFeedback("Enter both email and password");
                        return;
                    }
                    showFeedback("Signing in to Nuvio Cloud on-box...");
                    NuvioCloudSync.signInWithPasswordAsync(this, em, pw, (ok, msg) -> {
                        showFeedback(msg);
                        refreshContinueWatchingViews();
                        refreshSettingsSummary();
                        if (activeTab == TAB_LIBRARY) rebuildLibraryPerAppRows();
                        if (ok && (HighlightsRepository.SRC_CONTINUE_WATCHING.equals(
                                HighlightsRepository.getSelectedSource(this))
                                || HighlightsRepository.SRC_NUVIO_LIBRARY.equals(
                                HighlightsRepository.getSelectedSource(this)))) {
                            loadHighlights(false);
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showEditProfileNameDialog() {
        EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setText(LauncherPrefs.getProfileName(this));
        et.setSelection(et.getText().length());
        et.setTextColor(Color.WHITE);
        et.setHint("Enter your name (e.g. Guest)");
        et.setHintTextColor(0x88FFFFFF);
        int pad = Math.round(screenW * 0.020f);
        FrameLayout wrap = new FrameLayout(this);
        wrap.setPadding(pad, pad / 2, pad, pad / 2);
        wrap.addView(et);

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Set Profile Name")
                .setView(wrap)
                .setPositiveButton("Save", (d, w) -> {
                    LauncherPrefs.setProfileName(this, et.getText().toString());
                    refreshProfileAvatar();
                    refreshDateAndGreeting();
                    refreshSettingsSummary();
                    showFeedback("Profile updated: " + LauncherPrefs.getProfileName(this));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openGoogleAccountSignIn() {
        try {
            Intent i = new Intent(Settings.ACTION_ADD_ACCOUNT);
            i.putExtra(Settings.EXTRA_ACCOUNT_TYPES, new String[]{"com.google"});
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            showFeedback("Opening Google Account Sign-In...");
            return;
        } catch (RuntimeException ignored) {
        }
        try {
            startActivity(new Intent(Settings.ACTION_SYNC_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            showFeedback("Opening Accounts settings...");
            return;
        } catch (RuntimeException ignored) {
        }
        launchPackage("com.android.vending", "Google Play Store");
    }

    private void openPlayStoreApp(String pkg, String label) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + pkg));
            i.setPackage("com.android.vending");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            showFeedback("Opening " + label + " in Google Play Store...");
            return;
        } catch (RuntimeException ignored) {
        }
        try {
            Intent web = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=" + pkg));
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(web);
        } catch (RuntimeException e) {
            showFeedback("Sign in to Google Play Store to install " + label);
        }
    }

    // =========================================================================
    // VOICE & TEXT MOVIE / TV SERIES SEARCH (NO APP SEARCH, DIRECT DEEP-LINK!)
    // =========================================================================
    private void showInteractiveSearchDialog() {
        List<HighlightsRepository.Highlight> pool = new ArrayList<>(highlights);
        if (discoveryItems != null) pool.addAll(discoveryItems);
        if (nuvioSeriesItems != null) pool.addAll(nuvioSeriesItems);

        activeSearchDialog = new VoiceMovieSearchDialog(this, screenW, screenH, navSounds, pool,
                new VoiceMovieSearchDialog.Callback() {
                    @Override
                    public void onOpenMovieOrSeries(VoiceMovieSearchDialog.MovieResult hit) {
                        if (hit == null) return;
                        String targetPkg = HighlightsRepository.resolvePreferredMediaPkg(MainActivity.this, "");
                        if (HighlightsRepository.PKG_NUVIO.equals(targetPkg) && !hit.id.isEmpty()) {
                            if (openInNuvioDirect(hit.id, hit.type, hit.title,
                                    hit.backdropUrl, hit.posterUrl, hit.logoUrl, hit.season, hit.episode)) {
                                return;
                            }
                        }
                        HighlightsRepository.Highlight hl = new HighlightsRepository.Highlight(
                                hit.id, hit.type, hit.sourceBadge, hit.title, "",
                                hit.year, "", "", "", hit.subtitle, "",
                                hit.backdropUrl, hit.posterUrl, hit.logoUrl, "",
                                hit.stremioUri, "", targetPkg);
                        openHighlight(hl);
                    }

                    @Override
                    public void onToggleWatchLater(VoiceMovieSearchDialog.MovieResult hit) {
                        if (hit == null) return;
                        String targetPkg = HighlightsRepository.resolvePreferredMediaPkg(MainActivity.this, "");
                        HighlightsRepository.Highlight hl = new HighlightsRepository.Highlight(
                                hit.id, hit.type, hit.sourceBadge, hit.title, "",
                                hit.year, "", "", "", hit.subtitle, "",
                                hit.backdropUrl, hit.posterUrl, hit.logoUrl, "",
                                hit.stremioUri, "", targetPkg);
                        WatchLaterStore.toggle(MainActivity.this, hl);
                        updateHeroWatchLaterButton();
                    }

                    @Override
                    public void onRequestSystemVoiceIntent(Intent recognizerIntent) {
                        try {
                            startActivityForResult(recognizerIntent, REQ_VOICE_SEARCH);
                        } catch (RuntimeException ignored) {
                        }
                    }

                    @Override
                    public boolean hasRecordAudioPermission() {
                        if (Build.VERSION.SDK_INT < 23) return true;
                        return checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                                == PackageManager.PERMISSION_GRANTED;
                    }

                    @Override
                    public void requestRecordAudioPermission() {
                        if (Build.VERSION.SDK_INT >= 23) {
                            requestPermissions(new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_AUDIO_PERM);
                        }
                    }
                });
        activeSearchDialog.show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_VOICE_SEARCH && activeSearchDialog != null && activeSearchDialog.isShowing()) {
            ArrayList<String> matches = (resultCode == RESULT_OK && data != null)
                    ? data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
                    : null;
            activeSearchDialog.onExternalVoiceResults(matches);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO_PERM && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED
                && activeSearchDialog != null && activeSearchDialog.isShowing()) {
            activeSearchDialog.onRecordAudioPermissionGranted();
        }
    }

    private TextView makeSearchResultRow(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(0xFFEAF0FC);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.020f);
        tv.setPadding(Math.round(screenW * 0.012f), Math.round(screenH * 0.012f),
                Math.round(screenW * 0.012f), Math.round(screenH * 0.012f));
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setOnFocusChangeListener((v, hasFocus) ->
                v.setBackgroundColor(hasFocus ? 0xFF2A3D66 : Color.TRANSPARENT));
        return tv;
    }

    private void showAppActionMenu(AppCatalog.Entry entry) {
        if (entry == null || entry.packageName.startsWith("__box_")) return;
        String[] options = {
                "Move (◀ / ▶)",
                "Sort Apps",
                "App Info"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(entry.label)
                .setItems(options, (d, which) -> {
                    switch (which) {
                        case 0:
                            startSortingMode(entry);
                            break;
                        case 1:
                            showSortAllAppsDialog();
                            break;
                        case 2:
                            openAppInfo(entry.packageName);
                            break;
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void startSortingMode(AppCatalog.Entry entry) {
        if (entry == null || entry.packageName.startsWith("__box_")) return;
        if (activeTab != TAB_HOME) {
            selectTab(TAB_HOME, false);
        }
        preSortOrderSnapshot = AppCatalog.getOrderSnapshot(this, allApps);
        sortingPackage = entry.packageName;
        if (yourAppsAdapter != null) yourAppsAdapter.notifyDataSetChanged();
        focusAppInYourApps(sortingPackage);
        showFeedback("Sorting " + entry.label + "  •  ◀ / ▶ Move  •  OK Save  •  Back Cancel", true);
    }

    private void stepSortingApp(int delta) {
        if (sortingPackage == null) return;
        int newRealIdx = AppCatalog.moveAppInOrder(this, allApps, sortingPackage, delta);
        if (newRealIdx < 0) return;
        yourAppsRow = AppCatalog.buildYourAppsRow(this, allApps);
        if (yourAppsAdapter != null) yourAppsAdapter.setItems(yourAppsRow);
        focusAppInYourApps(sortingPackage);
    }

    private void finishSortingMode(boolean save) {
        if (sortingPackage == null) return;
        String pkg = sortingPackage;
        String appName = AppCatalog.resolveAppName(this, pkg);
        sortingPackage = null;
        sortJustEndedAt = System.currentTimeMillis();
        if (!save && preSortOrderSnapshot != null) {
            AppCatalog.saveOrderSnapshot(this, preSortOrderSnapshot);
            yourAppsRow = AppCatalog.buildYourAppsRow(this, allApps);
            if (yourAppsAdapter != null) yourAppsAdapter.setItems(yourAppsRow);
            showFeedback("Sort cancelled — original order restored");
        } else {
            if (yourAppsAdapter != null) yourAppsAdapter.notifyDataSetChanged();
            showFeedback("Saved position for " + appName);
        }
        preSortOrderSnapshot = null;
        focusAppInYourApps(pkg);
    }

    private void focusAppInYourApps(String pkg) {
        if (yourAppsRv == null || pkg == null) return;
        int idx = -1;
        for (int i = 0; i < yourAppsRow.size(); i++) {
            if (pkg.equals(yourAppsRow.get(i).packageName)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return;
        final int targetIdx = idx;
        yourAppsRv.scrollToPosition(targetIdx);
        yourAppsRv.post(() -> {
            RecyclerView.ViewHolder vh = yourAppsRv.findViewHolderForAdapterPosition(targetIdx);
            if (vh != null && vh.itemView != null) vh.itemView.requestFocus();
        });
    }

    private void showSortAllAppsDialog() {
        String[] choices = {
                "Alphabetical (A–Z)",
                "Recently Used First",
                "Reset Default App Order"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Sort Your Apps")
                .setItems(choices, (d, which) -> {
                    if (which == 0) {
                        AppCatalog.sortAlphabetical(this, allApps);
                        reloadAppsAndContinueWatching();
                        showFeedback("Apps sorted A–Z");
                    } else if (which == 1) {
                        AppCatalog.sortByRecentlyUsed(this, allApps);
                        reloadAppsAndContinueWatching();
                        showFeedback("Apps sorted by recently used");
                    } else if (which == 2) {
                        AppCatalog.resetPins(this);
                        reloadAppsAndContinueWatching();
                        showFeedback("Default app order restored");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showContinueActionMenu(ContinueWatchingStore.Item item) {
        String[] options = {
                "Resume in " + item.appName,
                "Mark as Watched (Remove)",
                "App Info (" + item.appName + ")"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(item.title)
                .setItems(options, (d, which) -> {
                    if (which == 0) resumeContinueItem(item);
                    else if (which == 1) {
                        ContinueWatchingStore.remove(this, item.id);
                        showFeedback("Removed from Continue watching");
                    } else if (which == 2) openAppInfo(item.packageName);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showResetConfirmationDialog() {
        String[] choices = {
                "Reset Launcher Style, Icons & Backdrop to Default",
                "Reset App Order to Default",
                "Clear Continue Watching History",
                "Reset Suggestion Source to Trending Movies"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Reset / Undo Options")
                .setItems(choices, (d, which) -> {
                    if (which == 0) {
                        LauncherPrefs.resetAll(this);
                        applyStyleAndRebuild(true, "Launcher style & customization restored to default");
                    } else if (which == 1) {
                        AppCatalog.resetPins(this);
                        reloadAppsAndContinueWatching();
                        showFeedback("Pinned apps restored to default");
                    } else if (which == 2) {
                        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                .setTitle("Clear Continue Watching?")
                                .setMessage("Remove all tracked unfinished videos from MN TV? Your apps' own history is untouched.")
                                .setPositiveButton("Clear", (d2, w2) -> {
                                    ContinueWatchingStore.clearAll(this);
                                    showFeedback("Continue watching cleared");
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    } else if (which == 3) {
                        HighlightsRepository.setSelectedSource(this, HighlightsRepository.SRC_STREMIO_MOVIES);
                        loadHighlights(false);
                        showFeedback("Suggestions reset to Trending Movies");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showSystemInfoDialog() {
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("MN TV System Overview")
                .setMessage(buildSystemSummary())
                .setPositiveButton("TV Settings", (d, w) -> openTvSettings())
                .setNeutralButton("Check Updates", (d, w) -> runManualUpdateCheck())
                .setNegativeButton("Close", null)
                .show();
    }

    // =========================================================================
    // LAUNCH & SYSTEM HELPERS
    // =========================================================================
    private void handleAppTileClick(AppCatalog.Entry entry) {
        if (sortingPackage != null) {
            finishSortingMode(true);
            return;
        }
        if (AppCatalog.SPECIAL_ALL_APPS.equals(entry.packageName)) {
            selectTab(TAB_APPS, true);
            return;
        }
        launchEntry(entry);
    }

    private void launchEntry(AppCatalog.Entry entry) {
        if (entry == null || entry.launchIntent == null) return;
        try {
            AppCatalog.recordLaunch(this, entry.packageName);
            showFeedback("Opening " + entry.label + "...");
            startActivity(entry.launchIntent);
        } catch (RuntimeException e) {
            showFeedback("Could not open " + entry.label);
        }
    }

    private void launchPackage(String pkg, String label) {
        for (AppCatalog.Entry e : allApps) {
            if (e.packageName.equals(pkg)) {
                launchEntry(e);
                return;
            }
        }
        try {
            Intent i = getPackageManager().getLeanbackLaunchIntentForPackage(pkg);
            if (i == null) i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                AppCatalog.recordLaunch(this, pkg);
                showFeedback("Opening " + (label != null ? label : pkg) + "...");
                startActivity(i);
                return;
            }
        } catch (RuntimeException ignored) {
        }
        showFeedback("App not installed: " + AppCatalog.resolveAppName(this, pkg));
    }

    private boolean isPackageInstalled(String pkg) {
        try {
            getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private void resumeContinueItem(ContinueWatchingStore.Item item) {
        if (item == null) return;
        // Direct-to-movie/series page launch for Nuvio TV!
        if (HighlightsRepository.PKG_NUVIO.equals(item.packageName)) {
            String imdbId = VoiceMovieSearchDialog.extractImdbId(item.mediaId, item.deepLinkUri);
            String mType = !item.mediaType.isEmpty() ? item.mediaType
                    : VoiceMovieSearchDialog.extractTypeFromUri(item.deepLinkUri);
            if (!imdbId.isEmpty()) {
                if (openInNuvioDirect(imdbId, mType, item.title, item.posterUrl, item.posterUrl, item.logoUrl, -1, -1)) {
                    return;
                }
            }
        }
        if (item.deepLinkUri != null && !item.deepLinkUri.isEmpty()) {
            if (item.deepLinkUri.startsWith("stremio://") || item.deepLinkUri.startsWith("nuvio://")) {
                try {
                    Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(item.deepLinkUri));
                    if (item.packageName != null && !item.packageName.isEmpty()) {
                        i.setPackage(item.packageName);
                    }
                    i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    AppCatalog.recordLaunch(this, item.packageName);
                    startActivity(i);
                    return;
                } catch (Exception ignored) {
                }
            }
            try {
                Intent i = Intent.parseUri(item.deepLinkUri, Intent.URI_INTENT_SCHEME);
                if (item.packageName != null && !item.packageName.isEmpty() && i.getPackage() == null) {
                    i.setPackage(item.packageName);
                }
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                AppCatalog.recordLaunch(this, item.packageName);
                startActivity(i);
                return;
            } catch (Exception ignored) {
            }
        }
        launchPackage(item.packageName, item.title + " (" + item.appName + ")");
    }

    private void openAppInfo(String pkg) {
        if (pkg == null || pkg.startsWith("__box_")) return;
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", pkg, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException ignored) {
        }
    }

    private void openTvSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException ignored) {
        }
    }

    private void openDisplaySettings() {
        Intent[] candidates = {
                new Intent(Settings.ACTION_DISPLAY_SETTINGS),
                new Intent(Settings.ACTION_SOUND_SETTINGS),
                new Intent(Settings.ACTION_SETTINGS)
        };
        for (Intent i : candidates) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (i.resolveActivity(getPackageManager()) != null) {
                    startActivity(i);
                    return;
                }
            } catch (RuntimeException ignored) {
            }
        }
        openTvSettings();
    }

    private void openWifiSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            openTvSettings();
        }
    }

    private void openManageApps() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            openTvSettings();
        }
    }

    private void launchSystemVoiceSearch() {
        try {
            startActivity(new Intent(Intent.ACTION_ASSIST).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            showFeedback("Voice search unavailable");
        }
    }

    private String buildSystemSummary() {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        long availMb = 0, totalMb = 0;
        if (am != null) {
            am.getMemoryInfo(mi);
            availMb = mi.availMem / (1024 * 1024);
            totalMb = mi.totalMem / (1024 * 1024);
        }
        long realAvailMb = readProcMemAvailableMb();
        if (realAvailMb > 0) availMb = realAvailMb;
        if (totalMb > 0 && availMb > totalMb) availMb = totalMb;

        StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
        double freeGb = (sf.getAvailableBlocksLong() * sf.getBlockSizeLong()) / (1024.0 * 1024.0 * 1024.0);
        double totalGb = (sf.getBlockCountLong() * sf.getBlockSizeLong()) / (1024.0 * 1024.0 * 1024.0);
        int cwCount = ContinueWatchingStore.getAll(this).size();
        int wlCount = WatchLaterStore.getAll(this).size();
        String styleName = LauncherPrefs.launcherStyleName(LauncherPrefs.getLauncherStyle(this));
        String iconName = LauncherPrefs.iconStyleName(LauncherPrefs.getIconStyle(this));
        String syncStatus = HighlightsRepository.formatLastSyncStatus(this);
        String cloudSync = NuvioCloudSync.isSignedIn(this)
                ? NuvioCloudSync.formatStatusSummary(this)
                : SyncedLibraryStore.formatSyncBadge(this);
        String syncTail = (cloudSync != null && !cloudSync.isEmpty()) ? ("  •  " + cloudSync) : "";

        String verName = UpdateManager.getInstalledVersionName(this, getPackageName());
        String fwFamily = MnTvApplication.detectFirmwareFamily(this);
        return String.format(Locale.US,
                "MN TV v%s  •  %s (%s)  •  Android %s  •  %s  •  Memory: %d MB / %d MB  •  Storage: %.1f GB free / %.1f GB",
                verName != null ? verName : "4.6", Build.MODEL, fwFamily, Build.VERSION.RELEASE,
                lastNetworkStatusLabel, availMb, totalMb, freeGb, totalGb);
    }

    private long readProcMemAvailableMb() {
        try (BufferedReader br = new BufferedReader(new FileReader("/proc/meminfo"))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("MemAvailable:")) {
                    String digits = line.replaceAll("[^0-9]", "");
                    if (!digits.isEmpty()) return Long.parseLong(digits) / 1024L;
                }
            }
        } catch (Throwable ignored) {
        }
        return -1L;
    }

    private boolean isOnline() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        Network n = cm.getActiveNetwork();
        if (n == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(n);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    private void animateFocusScale(View v, boolean focused, float target) {
        MotionEngine.animateCardFocus(v, focused, target);
    }

    /**
     * Pattern 3: Soft Apple tvOS elevation drop shadow on focused cards & tiles (zero layout shift).
     */
    private void applyFocusHalo(View card, boolean focused) {
        if (card == null) return;
        if (Build.VERSION.SDK_INT >= 28) {
            card.setOutlineAmbientShadowColor(focused ? 0xCC000000 : 0x66000000);
            card.setOutlineSpotShadowColor(focused ? 0xE6000000 : 0x66000000);
        }
        card.setElevation(focused ? 24f : 2f);
    }

    private Drawable findIconForPackage(String pkg) {
        for (AppCatalog.Entry e : allApps) {
            if (e.packageName.equals(pkg)) return e.icon;
        }
        return null;
    }

    private int blendColor(int base, int tint, float ratio) {
        int r = Math.round(Color.red(base) * (1f - ratio) + Color.red(tint) * ratio);
        int g = Math.round(Color.green(base) * (1f - ratio) + Color.green(tint) * ratio);
        int b = Math.round(Color.blue(base) * (1f - ratio) + Color.blue(tint) * ratio);
        return Color.argb(Color.alpha(base), r, g, b);
    }

    // =========================================================================
    // APP TILE ADAPTER — Supports ALL 4 Customizable Icon Styles!
    // =========================================================================
    private final class TileAdapter extends RecyclerView.Adapter<TileAdapter.VH> {

        private final int cardW;
        private final int cardH;
        private final int gap;
        private final boolean gridMode;
        private final boolean zenDock;
        private final boolean showLabels;
        private final RecyclerView hostRv;
        private final View scrollSection;
        private List<AppCatalog.Entry> items = new ArrayList<>();

        TileAdapter(int cardW, int cardH, int gap, boolean gridMode,
                    RecyclerView hostRv, View scrollSection, boolean zenDock, boolean showLabels) {
            this.cardW = cardW;
            this.cardH = cardH;
            this.gap = gap;
            this.gridMode = gridMode;
            this.hostRv = hostRv;
            this.scrollSection = scrollSection;
            this.zenDock = zenDock;
            this.showLabels = showLabels;
        }

        void setItems(List<AppCatalog.Entry> list) {
            this.items = new ArrayList<>(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout item = new LinearLayout(parent.getContext());
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setClipChildren(false);
            item.setClipToPadding(false);
            item.setFocusable(true);
            item.setFocusableInTouchMode(true);
            item.setSoundEffectsEnabled(false);

            FrameLayout card = new FrameLayout(parent.getContext());
            card.setClipChildren(false);
            item.addView(card, new LinearLayout.LayoutParams(cardW, cardH));

            // Unified Inside-Card Brand Container (supports both Horizontal "[icon] Name" & Stacked icon-above-name!)
            LinearLayout brandContent = new LinearLayout(parent.getContext());
            brandContent.setGravity(Gravity.CENTER);
            brandContent.setClipChildren(false);
            brandContent.setClipToPadding(false);
            int innerPadX = Math.round(cardW * 0.08f);
            brandContent.setPadding(innerPadX, 0, innerPadX, 0);

            ImageView iconView = new ImageView(parent.getContext());
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            brandContent.addView(iconView, new LinearLayout.LayoutParams(
                    Math.round(cardH * 0.46f), Math.round(cardH * 0.44f)));

            TextView insideLabel = new TextView(parent.getContext());
            insideLabel.setSingleLine(true);
            insideLabel.setEllipsize(TextUtils.TruncateAt.END);
            insideLabel.setGravity(Gravity.CENTER);
            brandContent.addView(insideLabel, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            FrameLayout.LayoutParams bcLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            bcLp.gravity = Gravity.CENTER;
            card.addView(brandContent, bcLp);

            // Pattern 3: 2px crisp white focus ring + ~15% internal radial white light bloom!
            RadialBloomOverlay bloom = new RadialBloomOverlay(parent.getContext(), screenH * 0.018f, false);
            card.addView(bloom, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView sortPill = new TextView(parent.getContext());
            sortPill.setText("◀  Move  ▶");
            sortPill.setTextColor(Color.WHITE);
            sortPill.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            sortPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.013f);
            int spX = Math.round(screenW * 0.007f);
            int spY = Math.round(screenH * 0.003f);
            sortPill.setPadding(spX, spY, spX, spY);
            GradientDrawable spBg = new GradientDrawable();
            spBg.setColor(0xEB1D4ED8);
            spBg.setCornerRadius(screenH * 0.03f);
            spBg.setStroke(2, 0xFF93C5FD);
            sortPill.setBackground(spBg);
            sortPill.setElevation(26f);
            sortPill.setVisibility(View.GONE);
            FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            spLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
            spLp.topMargin = -Math.round(screenH * 0.014f);
            card.addView(sortPill, spLp);

            TextView label = new TextView(parent.getContext());
            label.setTextColor(0xFFD5DDF0);
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * (zenDock ? 0.019f : 0.017f));
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.topMargin = Math.round(screenH * (zenDock ? 0.012f : 0.008f));
            item.addView(label, lLp);

            return new VH(item, card, brandContent, iconView, insideLabel, bloom, sortPill, label);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            AppCatalog.Entry entry = items.get(pos);
            String rawStyle = LauncherPrefs.getIconStyle(MainActivity.this);
            String iconStyle = (gridMode && LauncherPrefs.ICON_MINIMAL.equals(rawStyle))
                    ? LauncherPrefs.ICON_DARK_GLASS : rawStyle;

            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    gridMode ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            if (gridMode) {
                lp.rightMargin = 0;
                lp.bottomMargin = 0;
            } else {
                lp.rightMargin = (pos == items.size() - 1) ? 0 : gap;
            }
            h.itemView.setLayoutParams(lp);
            h.label.setText(entry.label);

            boolean circular = LauncherPrefs.ICON_MINIMAL.equals(iconStyle)
                    || LauncherPrefs.ICON_CIRCLE.equals(iconStyle);
            // Inside-card label renders cleanly in rectangular cards (Brand Cards / Dark Glass),
            // so external label only displays for circular styles!
            h.label.setVisibility((circular && showLabels) ? View.VISIBLE : View.GONE);

            ViewGroup.LayoutParams clp = h.card.getLayoutParams();
            int targetW = circular ? Math.min(cardW, cardH) : cardW;
            if (clp.width != targetW || clp.height != cardH) {
                clp.width = targetW;
                clp.height = cardH;
                h.card.setLayoutParams(clp);
            }

            boolean zenMinimal = LauncherPrefs.ICON_MINIMAL.equals(iconStyle);
            if (entry.specialIconRes != 0) {
                h.iconView.setImageResource(entry.specialIconRes);
            } else if (!circular && entry.brandIconRes != 0) {
                h.iconView.setImageResource(entry.brandIconRes);
            } else if (zenMinimal && entry.rawIcon != null) {
                h.iconView.setImageDrawable(entry.rawIcon);
            } else if (entry.icon != null) {
                h.iconView.setImageDrawable(entry.icon);
            } else {
                h.iconView.setImageResource(R.drawable.ic_grid);
            }

            // Configure exact inside-card layout matching the user's reference image!
            if (circular) {
                h.brandContent.setOrientation(LinearLayout.VERTICAL);
                h.insideLabel.setVisibility(View.GONE);
                LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(
                        Math.round(cardH * 0.66f), Math.round(cardH * 0.66f));
                h.iconView.setLayoutParams(ivLp);
            } else if (entry.horizontalBrand) {
                // Horizontal Iconic Wordmark Card (Nuvio, YouTube, VLC)
                h.brandContent.setOrientation(LinearLayout.HORIZONTAL);
                h.insideLabel.setVisibility(View.VISIBLE);
                h.insideLabel.setText(entry.label);
                boolean isYt = entry.packageName.contains("youtube");
                int iconH = Math.round(cardH * (isYt ? 0.34f : 0.46f));
                int iconW = Math.round(iconH * (isYt ? 1.40f : 1.0f));
                LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(iconW, iconH);
                ivLp.setMarginEnd(Math.round(cardW * (isYt ? 0.032f : 0.048f)));
                h.iconView.setLayoutParams(ivLp);
                LinearLayout.LayoutParams ilLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                h.insideLabel.setLayoutParams(ilLp);
                h.insideLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, cardH * (isYt ? 0.255f : 0.275f));
                h.insideLabel.setTypeface(Typeface.create("sans-serif-medium", isYt ? Typeface.BOLD : Typeface.NORMAL));
                h.insideLabel.setLetterSpacing(isYt ? -0.04f : -0.01f);
            } else {
                // Stacked Inside-Card Layout (SmartTube, Media Center, Chrome, DLNA, Play Store, F-Droid, Downloader, etc.)
                h.brandContent.setOrientation(LinearLayout.VERTICAL);
                h.insideLabel.setVisibility(View.VISIBLE);
                h.insideLabel.setText(entry.label);
                int iconH = Math.round(cardH * 0.42f);
                int iconW = Math.round(cardH * 0.50f);
                LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(iconW, iconH);
                ivLp.bottomMargin = Math.round(cardH * 0.075f);
                h.iconView.setLayoutParams(ivLp);
                LinearLayout.LayoutParams ilLp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                h.insideLabel.setLayoutParams(ilLp);
                h.insideLabel.setTextSize(TypedValue.COMPLEX_UNIT_PX, cardH * 0.165f);
                h.insideLabel.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
                h.insideLabel.setLetterSpacing(0f);
            }

            boolean isSorting = (!gridMode && sortingPackage != null
                    && sortingPackage.equals(entry.packageName));
            boolean isLight = AppCatalog.isLightCard(entry.gradient);
            h.bloom.setLightCard(isLight);
            h.bloom.setVisibility(circular ? View.GONE : View.VISIBLE);
            boolean initFocus = h.itemView.hasFocus() || isSorting;
            h.bloom.setFocusedImmediate(initFocus);
            applyTileVisuals(h, entry, iconStyle, initFocus, isSorting);
            h.card.setScaleX(isSorting ? 1.10f : (h.itemView.hasFocus() ? MotionEngine.TILE_FOCUS_SCALE : 1.0f));
            h.card.setScaleY(isSorting ? 1.10f : (h.itemView.hasFocus() ? MotionEngine.TILE_FOCUS_SCALE : 1.0f));
            h.card.setTranslationY(isSorting ? -Math.round(screenH * 0.008f) : 0f);
            h.itemView.setZ(isSorting ? 24f : (h.itemView.hasFocus() ? 18f : 0f));

            h.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                boolean sortingThis = (!gridMode && sortingPackage != null
                        && sortingPackage.equals(entry.packageName));
                boolean active = hasFocus || sortingThis;
                applyTileVisuals(h, entry, iconStyle, active, sortingThis);
                if (!circular) h.bloom.setFocusedAnimated(active, MotionEngine.FOCUS_IN_EASE);
                animateFocusScale(h.card, active, sortingThis ? 1.10f : MotionEngine.TILE_FOCUS_SCALE);
                if (sortingThis) {
                    h.card.animate().translationY(-Math.round(screenH * 0.008f))
                            .setDuration(200).setInterpolator(tvosEase).start();
                }
                v.setZ(sortingThis ? 24f : (hasFocus ? 20f : 0f));
                if (hasFocus) {
                    ambientGlow.animateToColor(entry.gradient[0]);
                    if (!gridMode && hostRv != null) {
                        int adapterPos = h.getBindingAdapterPosition();
                        if (adapterPos != RecyclerView.NO_POSITION) hostRv.smoothScrollToPosition(adapterPos);
                    }
                    if (scrollSection != null) smoothScrollSection(scrollSection);
                }
            });
            h.itemView.setOnHoverListener((v, ev) -> {
                if (ev.getAction() == android.view.MotionEvent.ACTION_HOVER_ENTER) v.requestFocus();
                return false;
            });
            h.itemView.setOnClickListener(v -> {
                if (tileLongPressHandled) {
                    tileLongPressHandled = false;
                    return;
                }
                handleAppTileClick(entry);
            });
            h.itemView.setOnLongClickListener(v -> {
                if (tileLongPressHandled) return true;
                tileLongPressHandled = true;
                if (sortingPackage != null) {
                    finishSortingMode(true);
                    return true;
                }
                showAppActionMenu(entry);
                return true;
            });
            h.itemView.setOnKeyListener((v, keyCode, event) -> {
                if (sortingPackage != null) return false;
                if (gridMode && event.getAction() == KeyEvent.ACTION_DOWN) {
                    int adapterPos = h.getBindingAdapterPosition();
                    if (adapterPos != RecyclerView.NO_POSITION) {
                        int cols = 6;
                        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && (adapterPos % cols == 0)) {
                            MotionEngine.triggerBoundaryBounce(h.card, View.FOCUS_LEFT);
                            if (navSounds != null) navSounds.playLimit();
                            return true;
                        }
                        if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                                && (adapterPos % cols == cols - 1 || adapterPos == items.size() - 1)) {
                            MotionEngine.triggerBoundaryBounce(h.card, View.FOCUS_RIGHT);
                            if (navSounds != null) navSounds.playLimit();
                            return true;
                        }
                        int lastRowStart = ((items.size() - 1) / cols) * cols;
                        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && adapterPos >= lastRowStart) {
                            MotionEngine.triggerBoundaryBounce(h.card, View.FOCUS_DOWN);
                            if (navSounds != null) navSounds.playLimit();
                            return true;
                        }
                    }
                }
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) {
                            tileLongPressHandled = false;
                        } else if (!tileLongPressHandled && (event.isLongPress() || event.getRepeatCount() >= 2)) {
                            tileLongPressHandled = true;
                            showAppActionMenu(entry);
                            return true;
                        }
                    } else if (event.getAction() == KeyEvent.ACTION_UP && tileLongPressHandled) {
                        tileLongPressHandled = false;
                        return true;
                    }
                }
                return false;
            });
        }

        private void applyTileVisuals(VH h, AppCatalog.Entry entry, String iconStyle,
                                      boolean focused, boolean isSorting) {
            h.iconView.clearColorFilter();
            h.sortPill.setVisibility(isSorting ? View.VISIBLE : View.GONE);
            int focusStrokeColor = isSorting ? 0xFF60A5FA : Color.WHITE;
            int focusStrokeWidth = Math.max(isSorting ? 4 : 3,
                    Math.round(screenH * (isSorting ? 0.0052f : 0.0040f)));

            if (LauncherPrefs.ICON_MINIMAL.equals(iconStyle)) {
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.OVAL);
                bg.setColor(focused ? Color.WHITE : Color.TRANSPARENT);
                if (isSorting) bg.setStroke(focusStrokeWidth, focusStrokeColor);
                h.card.setBackground(bg);
                h.card.setElevation(focused ? 18f : 0f);
                h.iconView.setAlpha(focused ? 1.0f : 0.88f);
                if (focused && entry.specialIconRes != 0) {
                    h.iconView.setColorFilter(0xFF101624, PorterDuff.Mode.SRC_IN);
                }
                h.label.setAlpha(zenDock ? (focused ? 1.0f : 0.0f) : 1.0f);
                h.label.setTextColor(isSorting ? 0xFF93C5FD : (focused ? Color.WHITE : 0xFFD5DDF0));
                h.label.setTypeface(Typeface.create(focused ? "sans-serif-medium" : "sans-serif",
                        focused ? Typeface.BOLD : Typeface.NORMAL));
                return;
            }

            h.label.setAlpha(1.0f);
            h.iconView.setAlpha(1.0f);
            h.label.setTextColor(isSorting ? 0xFF93C5FD : (focused ? Color.WHITE : 0xFFD5DDF0));
            h.label.setTypeface(Typeface.create(focused ? "sans-serif-medium" : "sans-serif",
                    focused ? Typeface.BOLD : Typeface.NORMAL));

            boolean isCircle = LauncherPrefs.ICON_CIRCLE.equals(iconStyle);
            boolean isLight = AppCatalog.isLightCard(entry.gradient);

            if (LauncherPrefs.ICON_DARK_GLASS.equals(iconStyle)) {
                int top = blendColor(0xE8131B2A, entry.gradient[0], focused ? 0.28f : 0.20f);
                int bot = blendColor(0xEC0A0F1A, entry.gradient[1], focused ? 0.20f : 0.14f);
                GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{top, bot});
                bg.setCornerRadius(screenH * 0.020f);
                bg.setStroke(focused ? focusStrokeWidth : Math.max(1, Math.round(screenH * 0.0014f)),
                        focused ? focusStrokeColor : 0x36FFFFFF);
                h.card.setBackground(bg);
                h.card.setElevation(focused ? 20f : 4f);
                h.insideLabel.setTextColor(Color.WHITE);
                return;
            }

            if (isCircle) {
                GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, entry.gradient);
                bg.setShape(GradientDrawable.OVAL);
                bg.setStroke(focused ? focusStrokeWidth : Math.max(1, Math.round(screenH * 0.0014f)),
                        focused ? focusStrokeColor : 0x26FFFFFF);
                h.card.setBackground(bg);
                h.card.setElevation(focused ? 16f : 3f);
                return;
            }

            // Default: Unified Brand Cards (subtle resting border; 2px crisp white focus ring + ~15% radial bloom via RadialBloomOverlay!)
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, entry.gradient);
            bg.setCornerRadius(screenH * 0.018f);
            bg.setStroke(1, isSorting ? 0xFF60A5FA : (isLight ? 0x26000000 : 0x24FFFFFF));
            h.card.setBackground(bg);
            applyFocusHalo(h.card, focused);
            if (isLight) {
                h.insideLabel.setTextColor(entry.horizontalBrand ? 0xFF1A1E26 : 0xFF4B5563);
            } else {
                h.insideLabel.setTextColor(entry.horizontalBrand ? Color.WHITE : 0xFFF2F6FC);
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final FrameLayout card;
            final LinearLayout brandContent;
            final ImageView iconView;
            final TextView insideLabel;
            final RadialBloomOverlay bloom;
            final TextView sortPill;
            final TextView label;

            VH(View itemView, FrameLayout card, LinearLayout brandContent,
               ImageView iconView, TextView insideLabel, RadialBloomOverlay bloom,
               TextView sortPill, TextView label) {
                super(itemView);
                this.card = card;
                this.brandContent = brandContent;
                this.iconView = iconView;
                this.insideLabel = insideLabel;
                this.bloom = bloom;
                this.sortPill = sortPill;
                this.label = label;
            }
        }
    }

    // =========================================================================
    // CONTINUE WATCHING ADAPTER (ONLY REAL UNFINISHED VIDEOS!)
    // =========================================================================
    private final class ContinueAdapter extends RecyclerView.Adapter<ContinueAdapter.VH> {

        private final int cardW;
        private final int cardH;
        private final int gap;
        private final RecyclerView hostRv;
        private final View scrollSection;
        private List<ContinueWatchingStore.Item> items = new ArrayList<>();

        ContinueAdapter(int cardW, int cardH, int gap, RecyclerView hostRv, View scrollSection) {
            this.cardW = cardW;
            this.cardH = cardH;
            this.gap = gap;
            this.hostRv = hostRv;
            this.scrollSection = scrollSection;
        }

        void setItems(List<ContinueWatchingStore.Item> list) {
            this.items = new ArrayList<>(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout item = new LinearLayout(parent.getContext());
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.START);
            item.setClipChildren(false);
            item.setClipToPadding(false);
            item.setFocusable(true);
            item.setFocusableInTouchMode(true);

            float radius = screenH * 0.017f;
            FrameLayout card = new FrameLayout(parent.getContext());
            card.setClipToOutline(true);
            card.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
            item.addView(card, new LinearLayout.LayoutParams(cardW, cardH));

            SmartPosterView posterView = new SmartPosterView(parent.getContext());
            card.addView(posterView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            View bottomScrim = new View(parent.getContext());
            bottomScrim.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x14000000, 0x38000000, 0xE2070B14}));
            card.addView(bottomScrim, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            ImageView iconView = new ImageView(parent.getContext());
            int iconSz = Math.round(cardH * 0.42f);
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            FrameLayout.LayoutParams iLp = new FrameLayout.LayoutParams(iconSz, iconSz);
            iLp.gravity = Gravity.CENTER;
            iLp.bottomMargin = Math.round(cardH * 0.08f);
            card.addView(iconView, iLp);

            TextView appChip = new TextView(parent.getContext());
            appChip.setTextColor(Color.WHITE);
            appChip.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            appChip.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0135f);
            int cpX = Math.round(cardW * 0.042f);
            int cpY = Math.round(cardH * 0.028f);
            appChip.setPadding(cpX, cpY, cpX, cpY);
            GradientDrawable chipBg = new GradientDrawable();
            chipBg.setColor(0xA60B1020);
            chipBg.setCornerRadius(screenH * 0.02f);
            appChip.setBackground(chipBg);
            FrameLayout.LayoutParams acLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            acLp.gravity = Gravity.TOP | Gravity.START;
            acLp.setMargins(Math.round(cardW * 0.045f), Math.round(cardH * 0.06f), 0, 0);
            card.addView(appChip, acLp);

            TextView statusBadge = new TextView(parent.getContext());
            statusBadge.setTextColor(0xFFEAF2FF);
            statusBadge.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0135f);
            FrameLayout.LayoutParams sbLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sbLp.gravity = Gravity.BOTTOM | Gravity.START;
            sbLp.setMargins(Math.round(cardW * 0.045f), 0, Math.round(cardW * 0.045f), Math.round(cardH * 0.14f));
            card.addView(statusBadge, sbLp);

            int barH = Math.max(3, Math.round(screenH * 0.0044f));
            int barPad = Math.round(cardW * 0.045f);
            FrameLayout barWrap = new FrameLayout(parent.getContext());
            FrameLayout.LayoutParams bwLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, barH);
            bwLp.gravity = Gravity.BOTTOM;
            bwLp.setMargins(barPad, 0, barPad, Math.round(cardH * 0.065f));

            View track = new View(parent.getContext());
            GradientDrawable trackBg = new GradientDrawable();
            trackBg.setColor(0x55FFFFFF);
            trackBg.setCornerRadius(barH);
            track.setBackground(trackBg);
            barWrap.addView(track, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, barH));

            View fill = new View(parent.getContext());
            GradientDrawable fillBg = new GradientDrawable();
            fillBg.setColor(0xFFFFFFFF);
            fillBg.setCornerRadius(barH);
            fill.setBackground(fillBg);
            barWrap.addView(fill, new FrameLayout.LayoutParams(10, barH));

            card.addView(barWrap, bwLp);

            // Resting subtle 1px translucent border + Pattern 3 RadialBloomOverlay (2px white ring + ~15% radial bloom!)
            View restingBorder = new View(parent.getContext());
            GradientDrawable rb = new GradientDrawable();
            rb.setColor(Color.TRANSPARENT);
            rb.setCornerRadius(radius);
            rb.setStroke(1, 0x26FFFFFF);
            restingBorder.setBackground(rb);
            card.addView(restingBorder, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            RadialBloomOverlay focusRing = new RadialBloomOverlay(parent.getContext(), radius, false);
            card.addView(focusRing, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView label = new TextView(parent.getContext());
            label.setTextColor(0xFFD5DDF0);
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.017f);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.topMargin = Math.round(screenH * 0.008f);
            item.addView(label, lLp);

            return new VH(item, card, posterView, iconView, appChip, statusBadge, barWrap, fill, focusRing, label);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            ContinueWatchingStore.Item cw = items.get(pos);
            h.itemView.setTag("cw:" + cw.id);
            int[] grad = AppCatalog.CONTINUE_GRADIENTS[pos % AppCatalog.CONTINUE_GRADIENTS.length];

            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (pos == items.size() - 1) ? 0 : gap;
            h.itemView.setLayoutParams(lp);

            GradientDrawable gradBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, grad);
            gradBg.setCornerRadius(screenH * 0.017f);
            h.card.setBackground(gradBg);

            h.label.setText(cw.title);
            h.appChip.setText(cw.appName);
            h.statusBadge.setText(cw.formatRemaining());

            boolean hasRealProgress = cw.hasDisplayProgress();
            if (hasRealProgress) {
                h.progressBarWrap.setVisibility(View.VISIBLE);
                int usableW = cardW - Math.round(cardW * 0.09f);
                int fillW = Math.max(6, Math.round(usableW * Math.max(0.01f, Math.min(0.99f, cw.progress))));
                ViewGroup.LayoutParams flp = h.progressFill.getLayoutParams();
                flp.width = fillW;
                h.progressFill.setLayoutParams(flp);
            } else {
                h.progressBarWrap.setVisibility(View.GONE);
            }

            h.posterView.animate().cancel();
            h.posterView.clearPoster();
            h.posterView.setVisibility(View.GONE);
            h.iconView.setVisibility(View.VISIBLE);
            Drawable appIcon = findIconForPackage(cw.packageName);
            if (appIcon != null) h.iconView.setImageDrawable(appIcon);
            else h.iconView.setImageResource(R.drawable.ic_play);

            String cwImdb = VoiceMovieSearchDialog.extractImdbId(cw.mediaId, cw.deepLinkUri);
            boolean cwUrlIsPortrait = cw.posterUrl != null && cw.posterUrl.contains("/poster/");
            String cwMetahubBg = !cwImdb.isEmpty()
                    ? ("https://images.metahub.space/background/medium/" + cwImdb + "/img") : null;
            String cwPrimary = (!cwUrlIsPortrait && cw.posterUrl != null && !cw.posterUrl.isEmpty())
                    ? cw.posterUrl : cwMetahubBg;
            String cwFallback = (!cwUrlIsPortrait) ? cwMetahubBg : cw.posterUrl;
            if ((cwPrimary != null && !cwPrimary.isEmpty())
                    || (cwFallback != null && !cwFallback.isEmpty())
                    || (cw.thumbPath != null && !cw.thumbPath.isEmpty())) {
                final String tag = cw.id;
                h.posterView.setTag(tag);
                // Prefer true 16:9 backdrop, with SmartPosterView ambient portrait framing if only portrait exists!
                ImageLoader.loadWithTripleFallback(cwPrimary, cwFallback, cw.posterUrl, cw.thumbPath, 440, 248, bmp -> {
                    if (bmp != null && tag.equals(h.posterView.getTag())) {
                        h.posterView.setPosterBitmap(bmp);
                        h.posterView.setVisibility(View.VISIBLE);
                        h.iconView.setVisibility(View.GONE);
                        if (h.itemView.hasFocus()) applyPosterAmbientFromBitmap(bmp);
                    }
                });
            }

            if (h.focusRing instanceof RadialBloomOverlay) {
                ((RadialBloomOverlay) h.focusRing).setFocusedImmediate(h.itemView.hasFocus());
            }
            applyFocusHalo(h.card, h.itemView.hasFocus());
            h.itemView.setSoundEffectsEnabled(false);
            h.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                if (h.focusRing instanceof RadialBloomOverlay) {
                    ((RadialBloomOverlay) h.focusRing).setFocusedAnimated(hasFocus, tvosEase);
                }
                applyFocusHalo(h.card, hasFocus);
                h.label.setTextColor(hasFocus ? Color.WHITE : 0xFFD5DDF0);
                h.label.setTypeface(Typeface.create(hasFocus ? "sans-serif-medium" : "sans-serif",
                        hasFocus ? Typeface.BOLD : Typeface.NORMAL));
                animateFocusScale(h.card, hasFocus, MotionEngine.TILE_FOCUS_SCALE);
                v.setZ(hasFocus ? 18f : 0f);
                if (hasFocus) {
                    int dom = h.posterView.getDominantColor();
                    if (LauncherPrefs.BG_POSTER_AMBIENT.equals(LauncherPrefs.getBackdrop(MainActivity.this)) && dom != 0) {
                        applyPosterAmbientColor(dom);
                    } else {
                        ambientGlow.animateToColor(grad[0]);
                    }
                    int adapterPos = h.getBindingAdapterPosition();
                    if (adapterPos != RecyclerView.NO_POSITION && hostRv != null) {
                        hostRv.smoothScrollToPosition(adapterPos);
                    }
                    if (scrollSection != null) smoothScrollSection(scrollSection);
                }
            });
            h.itemView.setOnHoverListener((v, ev) -> {
                if (ev.getAction() == android.view.MotionEvent.ACTION_HOVER_ENTER) v.requestFocus();
                return false;
            });
            h.itemView.setOnClickListener(v -> {
                if (tileLongPressHandled) {
                    tileLongPressHandled = false;
                    return;
                }
                resumeContinueItem(cw);
            });
            h.itemView.setOnLongClickListener(v -> {
                if (tileLongPressHandled) return true;
                tileLongPressHandled = true;
                showContinueActionMenu(cw);
                return true;
            });
            h.itemView.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) tileLongPressHandled = false;
                        else if (!tileLongPressHandled && (event.isLongPress() || event.getRepeatCount() >= 2)) {
                            tileLongPressHandled = true;
                            showContinueActionMenu(cw);
                            return true;
                        }
                    } else if (event.getAction() == KeyEvent.ACTION_UP && tileLongPressHandled) {
                        tileLongPressHandled = false;
                        return true;
                    }
                }
                return false;
            });
        }

        private void styleFocusRing(View ring, boolean focused) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(Color.TRANSPARENT);
            d.setCornerRadius(screenH * 0.017f);
            if (focused) d.setStroke(Math.max(4, Math.round(screenH * 0.0044f)), 0xF8FFFFFF);
            else d.setStroke(Math.max(1, Math.round(screenH * 0.0014f)), 0x26FFFFFF);
            ring.setBackground(d);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final FrameLayout card;
            final SmartPosterView posterView;
            final ImageView iconView;
            final TextView appChip;
            final TextView statusBadge;
            final View progressBarWrap;
            final View progressFill;
            final View focusRing;
            final TextView label;

            VH(View itemView, FrameLayout card, SmartPosterView posterView, ImageView iconView,
               TextView appChip, TextView statusBadge, View progressBarWrap, View progressFill,
               View focusRing, TextView label) {
                super(itemView);
                this.card = card;
                this.posterView = posterView;
                this.iconView = iconView;
                this.appChip = appChip;
                this.statusBadge = statusBadge;
                this.progressBarWrap = progressBarWrap;
                this.progressFill = progressFill;
                this.focusRing = focusRing;
                this.label = label;
            }
        }
    }

    // =========================================================================
    // LIVE FEATURED MOVIES & SHOWS ROW ADAPTER (Disk-Cached + Poster Fallback!)
    // =========================================================================
    private final class HighlightRowAdapter extends RecyclerView.Adapter<HighlightRowAdapter.VH> {

        private final int cardW;
        private final int cardH;
        private final int gap;
        private final RecyclerView hostRv;
        private final View scrollSection;
        private final boolean cleanHomeStyle;
        private List<HighlightsRepository.Highlight> items = new ArrayList<>();

        HighlightRowAdapter(int cardW, int cardH, int gap, RecyclerView hostRv, View scrollSection, boolean cleanHomeStyle) {
            this.cardW = cardW;
            this.cardH = cardH;
            this.gap = gap;
            this.hostRv = hostRv;
            this.scrollSection = scrollSection;
            this.cleanHomeStyle = cleanHomeStyle;
        }

        void setItems(List<HighlightsRepository.Highlight> list) {
            this.items = new ArrayList<>(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout item = new LinearLayout(parent.getContext());
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.START);
            item.setClipChildren(false);
            item.setClipToPadding(false);
            item.setFocusable(true);
            item.setFocusableInTouchMode(true);

            float radius = screenH * 0.017f;
            FrameLayout card = new FrameLayout(parent.getContext());
            card.setClipToOutline(true);
            card.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
            item.addView(card, new LinearLayout.LayoutParams(cardW, cardH));

            SmartPosterView poster = new SmartPosterView(parent.getContext());
            card.addView(poster, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            View scrim = new View(parent.getContext());
            scrim.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x08000000, 0x10000000, cleanHomeStyle ? 0x24080C17 : 0xCC080C17}));
            card.addView(scrim, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView badge = new TextView(parent.getContext());
            badge.setTextColor(0xFF9BC0FF);
            badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            badge.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0135f);
            badge.setSingleLine(true);
            badge.setEllipsize(TextUtils.TruncateAt.END);
            badge.setVisibility(cleanHomeStyle ? View.GONE : View.VISIBLE);
            FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.gravity = Gravity.BOTTOM | Gravity.START;
            bLp.setMargins(Math.round(cardW * 0.045f), 0, Math.round(cardW * 0.045f), Math.round(cardH * 0.06f));
            card.addView(badge, bLp);

            // Resting subtle 1px translucent border + Pattern 3 RadialBloomOverlay (2px white ring + ~15% radial bloom!)
            View restingBorder = new View(parent.getContext());
            GradientDrawable rb = new GradientDrawable();
            rb.setColor(Color.TRANSPARENT);
            rb.setCornerRadius(radius);
            rb.setStroke(1, 0x26FFFFFF);
            restingBorder.setBackground(rb);
            card.addView(restingBorder, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            RadialBloomOverlay focusRing = new RadialBloomOverlay(parent.getContext(), radius, false);
            card.addView(focusRing, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView label = new TextView(parent.getContext());
            label.setTextColor(0xFFD5DDF0);
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.017f);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.topMargin = Math.round(screenH * 0.008f);
            item.addView(label, lLp);

            return new VH(item, card, poster, badge, focusRing, label);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            HighlightsRepository.Highlight hl = items.get(pos);
            int[] grad = AppCatalog.CONTINUE_GRADIENTS[pos % AppCatalog.CONTINUE_GRADIENTS.length];

            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (pos == items.size() - 1) ? 0 : gap;
            h.itemView.setLayoutParams(lp);

            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, grad);
            bg.setCornerRadius(screenH * 0.017f);
            h.card.setBackground(bg);

            h.label.setText(hl.title);
            h.badge.setText(hl.metaLine != null && !hl.metaLine.isEmpty() ? hl.metaLine : hl.badge);

            h.poster.animate().cancel();
            h.poster.setAlpha(1f);
            h.poster.clearPoster();
            final String tag = hl.id + "_" + pos;
            h.poster.setTag(tag);
            String hlImdb = VoiceMovieSearchDialog.extractImdbId(hl.id, hl.stremioUri);
            boolean hlBgIsPoster = hl.backgroundUrl == null || hl.backgroundUrl.isEmpty()
                    || hl.backgroundUrl.contains("/poster/")
                    || (hl.posterUrl != null && hl.backgroundUrl.equals(ImageLoader.upgradeImageUrl(hl.posterUrl, true)));
            String hlMetahubBg = !hlImdb.isEmpty()
                    ? ("https://images.metahub.space/background/medium/" + hlImdb + "/img") : null;
            String hlPrimary = hlBgIsPoster ? hlMetahubBg : hl.backgroundUrl;
            String hlSecond = hlBgIsPoster ? hl.backgroundUrl : hlMetahubBg;
            ImageLoader.loadWithTripleFallback(hlPrimary, hlSecond, hl.posterUrl, hl.thumbPath, 560, 315, bmp -> {
                if (bmp != null && tag.equals(h.poster.getTag())) {
                    h.poster.setAlpha(0f);
                    h.poster.setPosterBitmap(bmp);
                    h.poster.animate().alpha(1f).setDuration(220).start();
                    if (h.itemView.hasFocus()) applyPosterAmbientFromBitmap(bmp);
                }
            });

            if (h.focusRing instanceof RadialBloomOverlay) {
                ((RadialBloomOverlay) h.focusRing).setFocusedImmediate(h.itemView.hasFocus());
            }
            applyFocusHalo(h.card, h.itemView.hasFocus());
            h.itemView.setSoundEffectsEnabled(false);
            h.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                if (h.focusRing instanceof RadialBloomOverlay) {
                    ((RadialBloomOverlay) h.focusRing).setFocusedAnimated(hasFocus, tvosEase);
                }
                applyFocusHalo(h.card, hasFocus);
                h.label.setTextColor(hasFocus ? Color.WHITE : 0xFFD5DDF0);
                h.label.setTypeface(Typeface.create(hasFocus ? "sans-serif-medium" : "sans-serif",
                        hasFocus ? Typeface.BOLD : Typeface.NORMAL));
                animateFocusScale(h.card, hasFocus, MotionEngine.TILE_FOCUS_SCALE);
                v.setZ(hasFocus ? 18f : 0f);
                if (hasFocus) {
                    int dom = h.poster.getDominantColor();
                    if (LauncherPrefs.BG_POSTER_AMBIENT.equals(LauncherPrefs.getBackdrop(MainActivity.this)) && dom != 0) {
                        applyPosterAmbientColor(dom);
                    } else {
                        ambientGlow.animateToColor(grad[0]);
                    }
                    int adapterPos = h.getBindingAdapterPosition();
                    if (adapterPos != RecyclerView.NO_POSITION && hostRv != null) {
                        hostRv.smoothScrollToPosition(adapterPos);
                    }
                    if (scrollSection != null) smoothScrollSection(scrollSection);
                }
            });
            h.itemView.setOnHoverListener((v, ev) -> {
                if (ev.getAction() == android.view.MotionEvent.ACTION_HOVER_ENTER) v.requestFocus();
                return false;
            });
            h.itemView.setOnClickListener(v -> {
                if (tileLongPressHandled) {
                    tileLongPressHandled = false;
                    return;
                }
                openHighlight(hl);
            });
            h.itemView.setOnLongClickListener(v -> {
                if (tileLongPressHandled) return true;
                tileLongPressHandled = true;
                showHighlightDetailDialogFor(hl);
                return true;
            });
            h.itemView.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) tileLongPressHandled = false;
                        else if (!tileLongPressHandled && (event.isLongPress() || event.getRepeatCount() >= 2)) {
                            tileLongPressHandled = true;
                            showHighlightDetailDialogFor(hl);
                            return true;
                        }
                    } else if (event.getAction() == KeyEvent.ACTION_UP && tileLongPressHandled) {
                        tileLongPressHandled = false;
                        return true;
                    }
                }
                return false;
            });
        }

        private void styleFocusRing(View ring, boolean focused) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(Color.TRANSPARENT);
            d.setCornerRadius(screenH * 0.017f);
            if (focused) d.setStroke(Math.max(4, Math.round(screenH * 0.0044f)), 0xF8FFFFFF);
            else d.setStroke(Math.max(1, Math.round(screenH * 0.0014f)), 0x26FFFFFF);
            ring.setBackground(d);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final FrameLayout card;
            final SmartPosterView poster;
            final TextView badge;
            final View focusRing;
            final TextView label;

            VH(View itemView, FrameLayout card, SmartPosterView poster, TextView badge, View focusRing, TextView label) {
                super(itemView);
                this.card = card;
                this.poster = poster;
                this.badge = badge;
                this.focusRing = focusRing;
                this.label = label;
            }
        }
    }

    // =========================================================================
    // WATCH LATER ADAPTER (Saved from Hero Banner Watch Later Button -> Library)
    // =========================================================================
    private final class WatchLaterAdapter extends RecyclerView.Adapter<WatchLaterAdapter.VH> {

        private final int cardW;
        private final int cardH;
        private final int gap;
        private final RecyclerView hostRv;
        private final View scrollSection;
        private List<WatchLaterStore.Item> items = new ArrayList<>();

        WatchLaterAdapter(int cardW, int cardH, int gap, RecyclerView hostRv, View scrollSection) {
            this.cardW = cardW;
            this.cardH = cardH;
            this.gap = gap;
            this.hostRv = hostRv;
            this.scrollSection = scrollSection;
        }

        void setItems(List<WatchLaterStore.Item> list) {
            this.items = new ArrayList<>(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout item = new LinearLayout(parent.getContext());
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.START);
            item.setClipChildren(false);
            item.setClipToPadding(false);
            item.setFocusable(true);
            item.setFocusableInTouchMode(true);

            float radius = screenH * 0.017f;
            FrameLayout card = new FrameLayout(parent.getContext());
            card.setClipToOutline(true);
            card.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
            item.addView(card, new LinearLayout.LayoutParams(cardW, cardH));

            SmartPosterView poster = new SmartPosterView(parent.getContext());
            card.addView(poster, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            View scrim = new View(parent.getContext());
            scrim.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x14000000, 0x2E000000, 0xE2070B14}));
            card.addView(scrim, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView chip = new TextView(parent.getContext());
            chip.setText("Watch Later");
            chip.setTextColor(0xFFF7CF79);
            chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.013f);
            int cpX = Math.round(cardW * 0.042f);
            int cpY = Math.round(cardH * 0.028f);
            chip.setPadding(cpX, cpY, cpX, cpY);
            GradientDrawable chipBg = new GradientDrawable();
            chipBg.setColor(0xB80B1020);
            chipBg.setCornerRadius(screenH * 0.02f);
            chipBg.setStroke(1, 0x55F7CF79);
            chip.setBackground(chipBg);
            FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.gravity = Gravity.TOP | Gravity.START;
            cLp.setMargins(Math.round(cardW * 0.045f), Math.round(cardH * 0.06f), 0, 0);
            card.addView(chip, cLp);

            TextView meta = new TextView(parent.getContext());
            meta.setTextColor(0xFFDCE7FB);
            meta.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0135f);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            FrameLayout.LayoutParams mLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mLp.gravity = Gravity.BOTTOM | Gravity.START;
            mLp.setMargins(Math.round(cardW * 0.045f), 0, Math.round(cardW * 0.045f), Math.round(cardH * 0.06f));
            card.addView(meta, mLp);

            // Resting subtle 1px translucent border + Pattern 3 RadialBloomOverlay (2px white ring + ~15% radial bloom!)
            View restingBorder = new View(parent.getContext());
            GradientDrawable rb = new GradientDrawable();
            rb.setColor(Color.TRANSPARENT);
            rb.setCornerRadius(radius);
            rb.setStroke(1, 0x26FFFFFF);
            restingBorder.setBackground(rb);
            card.addView(restingBorder, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            RadialBloomOverlay focusRing = new RadialBloomOverlay(parent.getContext(), radius, false);
            card.addView(focusRing, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView label = new TextView(parent.getContext());
            label.setTextColor(0xFFD5DDF0);
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.017f);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.topMargin = Math.round(screenH * 0.008f);
            item.addView(label, lLp);

            return new VH(item, card, poster, meta, focusRing, label);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            WatchLaterStore.Item wl = items.get(pos);
            h.itemView.setTag("wl:" + wl.id);
            int[] grad = AppCatalog.CONTINUE_GRADIENTS[pos % AppCatalog.CONTINUE_GRADIENTS.length];

            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (pos == items.size() - 1) ? 0 : gap;
            h.itemView.setLayoutParams(lp);

            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, grad);
            bg.setCornerRadius(screenH * 0.017f);
            h.card.setBackground(bg);

            h.label.setText(wl.title);
            h.meta.setText(wl.metaLine != null && !wl.metaLine.isEmpty() ? wl.metaLine : "Saved to Watch Later");

            h.poster.animate().cancel();
            h.poster.setAlpha(1f);
            h.poster.clearPoster();
            final String tag = "wl_" + wl.id;
            h.poster.setTag(tag);
            String wlMetahubBg = (wl.id != null && wl.id.startsWith("tt"))
                    ? ("https://images.metahub.space/background/medium/" + wl.id + "/img") : null;
            String wlMetahubPoster = (wl.id != null && wl.id.startsWith("tt"))
                    ? ("https://images.metahub.space/poster/medium/" + wl.id + "/img") : null;
            String wlPrimary = (wl.backgroundUrl != null && !wl.backgroundUrl.isEmpty()
                    && !wl.backgroundUrl.contains("/poster/")) ? wl.backgroundUrl : wlMetahubBg;
            ImageLoader.loadWithTripleFallback(wlPrimary, wl.posterUrl, wlMetahubPoster, null, 440, 248, bmp -> {
                if (bmp != null && tag.equals(h.poster.getTag())) {
                    h.poster.setAlpha(0f);
                    h.poster.setPosterBitmap(bmp);
                    h.poster.animate().alpha(1f).setDuration(220).start();
                    if (h.itemView.hasFocus()) applyPosterAmbientFromBitmap(bmp);
                }
            });

            if (h.focusRing instanceof RadialBloomOverlay) {
                ((RadialBloomOverlay) h.focusRing).setFocusedImmediate(h.itemView.hasFocus());
            }
            applyFocusHalo(h.card, h.itemView.hasFocus());
            h.itemView.setSoundEffectsEnabled(false);
            h.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                if (h.focusRing instanceof RadialBloomOverlay) {
                    ((RadialBloomOverlay) h.focusRing).setFocusedAnimated(hasFocus, tvosEase);
                }
                applyFocusHalo(h.card, hasFocus);
                h.label.setTextColor(hasFocus ? Color.WHITE : 0xFFD5DDF0);
                h.label.setTypeface(Typeface.create(hasFocus ? "sans-serif-medium" : "sans-serif",
                        hasFocus ? Typeface.BOLD : Typeface.NORMAL));
                animateFocusScale(h.card, hasFocus, MotionEngine.TILE_FOCUS_SCALE);
                v.setZ(hasFocus ? 18f : 0f);
                if (hasFocus) {
                    int dom = h.poster.getDominantColor();
                    if (LauncherPrefs.BG_POSTER_AMBIENT.equals(LauncherPrefs.getBackdrop(MainActivity.this)) && dom != 0) {
                        applyPosterAmbientColor(dom);
                    } else {
                        ambientGlow.animateToColor(grad[0]);
                    }
                    int adapterPos = h.getBindingAdapterPosition();
                    if (adapterPos != RecyclerView.NO_POSITION && hostRv != null) {
                        hostRv.smoothScrollToPosition(adapterPos);
                    }
                    if (scrollSection != null) smoothScrollSection(scrollSection);
                }
            });
            h.itemView.setOnHoverListener((v, ev) -> {
                if (ev.getAction() == android.view.MotionEvent.ACTION_HOVER_ENTER) v.requestFocus();
                return false;
            });
            h.itemView.setOnClickListener(v -> {
                if (tileLongPressHandled) {
                    tileLongPressHandled = false;
                    return;
                }
                openHighlight(WatchLaterStore.toHighlight(MainActivity.this, wl));
            });
            h.itemView.setOnLongClickListener(v -> {
                if (tileLongPressHandled) return true;
                tileLongPressHandled = true;
                showWatchLaterActionMenu(wl);
                return true;
            });
            h.itemView.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) tileLongPressHandled = false;
                        else if (!tileLongPressHandled && (event.isLongPress() || event.getRepeatCount() >= 2)) {
                            tileLongPressHandled = true;
                            showWatchLaterActionMenu(wl);
                            return true;
                        }
                    } else if (event.getAction() == KeyEvent.ACTION_UP && tileLongPressHandled) {
                        tileLongPressHandled = false;
                        return true;
                    }
                }
                return false;
            });
        }

        private void styleFocusRing(View ring, boolean focused) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(Color.TRANSPARENT);
            d.setCornerRadius(screenH * 0.017f);
            if (focused) d.setStroke(Math.max(4, Math.round(screenH * 0.0044f)), 0xF8FFFFFF);
            else d.setStroke(Math.max(1, Math.round(screenH * 0.0014f)), 0x26FFFFFF);
            ring.setBackground(d);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final FrameLayout card;
            final SmartPosterView poster;
            final TextView meta;
            final View focusRing;
            final TextView label;

            VH(View itemView, FrameLayout card, SmartPosterView poster, TextView meta, View focusRing, TextView label) {
                super(itemView);
                this.card = card;
                this.poster = poster;
                this.meta = meta;
                this.focusRing = focusRing;
                this.label = label;
            }
        }
    }

    // =========================================================================
    // SYNCED ACCOUNT LIBRARY ADAPTER (Full-HD 16:9 Cards synced from PC/Cloud)
    // =========================================================================
    private final class SyncedLibraryAdapter extends RecyclerView.Adapter<SyncedLibraryAdapter.VH> {

        private final int cardW;
        private final int cardH;
        private final int gap;
        private final RecyclerView hostRv;
        private final View scrollSection;
        private List<SyncedLibraryStore.Item> items = new ArrayList<>();

        SyncedLibraryAdapter(int cardW, int cardH, int gap, RecyclerView hostRv, View scrollSection) {
            this.cardW = cardW;
            this.cardH = cardH;
            this.gap = gap;
            this.hostRv = hostRv;
            this.scrollSection = scrollSection;
        }

        void setItems(List<SyncedLibraryStore.Item> list) {
            this.items = new ArrayList<>(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout item = new LinearLayout(parent.getContext());
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.START);
            item.setClipChildren(false);
            item.setClipToPadding(false);
            item.setFocusable(true);
            item.setFocusableInTouchMode(true);

            float radius = screenH * 0.017f;
            FrameLayout card = new FrameLayout(parent.getContext());
            card.setClipToOutline(true);
            card.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View view, android.graphics.Outline outline) {
                    outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                }
            });
            item.addView(card, new LinearLayout.LayoutParams(cardW, cardH));

            SmartPosterView poster = new SmartPosterView(parent.getContext());
            card.addView(poster, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            // Styled fallback title watermark shown only if remote artwork is unavailable (never a blank colored box!)
            TextView fallbackTitle = new TextView(parent.getContext());
            fallbackTitle.setTextColor(0xD8FFFFFF);
            fallbackTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            fallbackTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0195f);
            fallbackTitle.setGravity(Gravity.CENTER);
            fallbackTitle.setMaxLines(2);
            fallbackTitle.setEllipsize(TextUtils.TruncateAt.END);
            int ftPad = Math.round(cardW * 0.09f);
            fallbackTitle.setPadding(ftPad, 0, ftPad, 0);
            card.addView(fallbackTitle, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            View scrim = new View(parent.getContext());
            scrim.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x14000000, 0x34000000, 0xE4070B14}));
            card.addView(scrim, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView chip = new TextView(parent.getContext());
            chip.setTextColor(0xFF93C5FD);
            chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.013f);
            int cpX = Math.round(cardW * 0.042f);
            int cpY = Math.round(cardH * 0.028f);
            chip.setPadding(cpX, cpY, cpX, cpY);
            GradientDrawable chipBg = new GradientDrawable();
            chipBg.setColor(0xB80B1020);
            chipBg.setCornerRadius(screenH * 0.02f);
            chipBg.setStroke(1, 0x5560A5FA);
            chip.setBackground(chipBg);
            FrameLayout.LayoutParams cLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cLp.gravity = Gravity.TOP | Gravity.START;
            cLp.setMargins(Math.round(cardW * 0.045f), Math.round(cardH * 0.06f), 0, 0);
            card.addView(chip, cLp);

            TextView meta = new TextView(parent.getContext());
            meta.setTextColor(0xFFE6EEFF);
            meta.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0135f);
            meta.setSingleLine(true);
            meta.setEllipsize(TextUtils.TruncateAt.END);
            FrameLayout.LayoutParams mLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mLp.gravity = Gravity.BOTTOM | Gravity.START;
            mLp.setMargins(Math.round(cardW * 0.045f), 0, Math.round(cardW * 0.045f), Math.round(cardH * 0.06f));
            card.addView(meta, mLp);

            // Resting subtle 1px translucent border + Pattern 3 RadialBloomOverlay (2px white ring + ~15% radial bloom!)
            View restingBorder = new View(parent.getContext());
            GradientDrawable rb = new GradientDrawable();
            rb.setColor(Color.TRANSPARENT);
            rb.setCornerRadius(radius);
            rb.setStroke(1, 0x26FFFFFF);
            restingBorder.setBackground(rb);
            card.addView(restingBorder, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            RadialBloomOverlay focusRing = new RadialBloomOverlay(parent.getContext(), radius, false);
            card.addView(focusRing, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView label = new TextView(parent.getContext());
            label.setTextColor(0xFFD5DDF0);
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.017f);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            lLp.topMargin = Math.round(screenH * 0.008f);
            item.addView(label, lLp);

            return new VH(item, card, poster, fallbackTitle, chip, meta, focusRing, label);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            SyncedLibraryStore.Item sl = items.get(pos);
            h.itemView.setTag("sl:" + sl.id);
            int[] grad = AppCatalog.CONTINUE_GRADIENTS[pos % AppCatalog.CONTINUE_GRADIENTS.length];

            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = (pos == items.size() - 1) ? 0 : gap;
            h.itemView.setLayoutParams(lp);

            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, grad);
            bg.setCornerRadius(screenH * 0.017f);
            h.card.setBackground(bg);

            h.chip.setText(sl.sourceName != null && !sl.sourceName.isEmpty() ? sl.sourceName : "Synced");
            h.label.setText(sl.title);
            h.fallbackTitle.setText(sl.title);
            h.fallbackTitle.setVisibility(View.VISIBLE);
            h.meta.setText(sl.metaLine != null && !sl.metaLine.isEmpty()
                    ? sl.metaLine : ("series".equalsIgnoreCase(sl.type) ? "TV Series" : "Movie"));

            h.poster.animate().cancel();
            h.poster.setAlpha(1f);
            h.poster.clearPoster();
            final String tag = "sl_" + sl.id;
            h.poster.setTag(tag);
            String slMetahubBg = (sl.id != null && sl.id.startsWith("tt"))
                    ? ("https://images.metahub.space/background/medium/" + sl.id + "/img") : null;
            String metahubFallback = (sl.id != null && sl.id.startsWith("tt"))
                    ? ("https://images.metahub.space/poster/medium/" + sl.id + "/img") : null;
            String slPrimary = (sl.backgroundUrl != null && !sl.backgroundUrl.isEmpty()
                    && !sl.backgroundUrl.contains("/poster/")) ? sl.backgroundUrl : slMetahubBg;
            String slSecond = (sl.posterUrl != null && !sl.posterUrl.isEmpty()) ? sl.posterUrl : sl.backgroundUrl;
            ImageLoader.loadWithTripleFallback(slPrimary, slSecond, metahubFallback, null, 440, 248, bmp -> {
                if (bmp != null && tag.equals(h.poster.getTag())) {
                    h.fallbackTitle.setVisibility(View.GONE);
                    h.poster.setAlpha(0f);
                    h.poster.setPosterBitmap(bmp);
                    h.poster.animate().alpha(1f).setDuration(220).start();
                    if (h.itemView.hasFocus()) applyPosterAmbientFromBitmap(bmp);
                }
            });

            if (h.focusRing instanceof RadialBloomOverlay) {
                ((RadialBloomOverlay) h.focusRing).setFocusedImmediate(h.itemView.hasFocus());
            }
            applyFocusHalo(h.card, h.itemView.hasFocus());
            h.itemView.setSoundEffectsEnabled(false);
            h.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                if (h.focusRing instanceof RadialBloomOverlay) {
                    ((RadialBloomOverlay) h.focusRing).setFocusedAnimated(hasFocus, tvosEase);
                }
                applyFocusHalo(h.card, hasFocus);
                h.label.setTextColor(hasFocus ? Color.WHITE : 0xFFD5DDF0);
                h.label.setTypeface(Typeface.create(hasFocus ? "sans-serif-medium" : "sans-serif",
                        hasFocus ? Typeface.BOLD : Typeface.NORMAL));
                animateFocusScale(h.card, hasFocus, MotionEngine.TILE_FOCUS_SCALE);
                v.setZ(hasFocus ? 18f : 0f);
                if (hasFocus) {
                    int dom = h.poster.getDominantColor();
                    if (LauncherPrefs.BG_POSTER_AMBIENT.equals(LauncherPrefs.getBackdrop(MainActivity.this)) && dom != 0) {
                        applyPosterAmbientColor(dom);
                    } else {
                        ambientGlow.animateToColor(grad[0]);
                    }
                    int adapterPos = h.getBindingAdapterPosition();
                    if (adapterPos != RecyclerView.NO_POSITION && hostRv != null) {
                        hostRv.smoothScrollToPosition(adapterPos);
                    }
                    if (scrollSection != null) smoothScrollSection(scrollSection);
                }
            });
            h.itemView.setOnHoverListener((v, ev) -> {
                if (ev.getAction() == android.view.MotionEvent.ACTION_HOVER_ENTER) v.requestFocus();
                return false;
            });
            h.itemView.setOnClickListener(v -> {
                if (tileLongPressHandled) {
                    tileLongPressHandled = false;
                    return;
                }
                openHighlight(SyncedLibraryStore.toHighlight(MainActivity.this, sl));
            });
            h.itemView.setOnLongClickListener(v -> {
                if (tileLongPressHandled) return true;
                tileLongPressHandled = true;
                showSyncedLibraryActionMenu(sl);
                return true;
            });
            h.itemView.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (event.getRepeatCount() == 0) tileLongPressHandled = false;
                        else if (!tileLongPressHandled && (event.isLongPress() || event.getRepeatCount() >= 2)) {
                            tileLongPressHandled = true;
                            showSyncedLibraryActionMenu(sl);
                            return true;
                        }
                    } else if (event.getAction() == KeyEvent.ACTION_UP && tileLongPressHandled) {
                        tileLongPressHandled = false;
                        return true;
                    }
                }
                return false;
            });
        }

        private void styleFocusRing(View ring, boolean focused) {
            GradientDrawable d = new GradientDrawable();
            d.setColor(Color.TRANSPARENT);
            d.setCornerRadius(screenH * 0.017f);
            if (focused) d.setStroke(Math.max(4, Math.round(screenH * 0.0044f)), 0xF8FFFFFF);
            else d.setStroke(Math.max(1, Math.round(screenH * 0.0014f)), 0x26FFFFFF);
            ring.setBackground(d);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final FrameLayout card;
            final SmartPosterView poster;
            final TextView fallbackTitle;
            final TextView chip;
            final TextView meta;
            final View focusRing;
            final TextView label;

            VH(View itemView, FrameLayout card, SmartPosterView poster, TextView fallbackTitle, TextView chip,
               TextView meta, View focusRing, TextView label) {
                super(itemView);
                this.card = card;
                this.poster = poster;
                this.fallbackTitle = fallbackTitle;
                this.chip = chip;
                this.meta = meta;
                this.focusRing = focusRing;
                this.label = label;
            }
        }
    }
}
