package com.boxhome.launcher;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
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
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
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
 * - 3 live-switchable Launcher Styles: MN TV Cinema, HomeOS Editorial, Zen Minimal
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

    private static final long AUTO_ROTATE_MS = 14_000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final OvershootInterpolator focusSpring = new OvershootInterpolator(1.30f);
    private final DecelerateInterpolator smoothOut = new DecelerateInterpolator(1.8f);

    private int activeTab = TAB_HOME;
    private int screenW;
    private int screenH;
    private int outerPad;

    private AmbientGlowDrawable ambientGlow;
    private FrameLayout outerRoot;
    private FrameLayout topBarHost;
    private final TextView[] tabViews = new TextView[4];
    private final View[] navAnchorViews = new View[4];
    private ImageView wifiBtn;
    private FrameLayout profileBtn;
    private ImageView profileIconView;
    private TextView profileInitialView;
    private TextView homeOsDateCardLine;
    private TextView homeOsGreetingTitle;
    private TextView homeOsDateUpper;
    private TextView homeOsBadgeText;
    private TextView homeOsPickPill;
    private TextView cinemaGreetingTitle;
    private View zenFocusIndicator;
    private View zenTrackContainer;

    private FrameLayout contentHost;
    private TextView feedbackPill;

    // Home views (smooth vertically scrollable & style-rebuildable!)
    private ScrollView homeScrollView;
    private LinearLayout homeColumn;
    private FrameLayout heroCardView;
    private ImageView heroBackdropImage;
    private Bitmap heroBackdropBitmap;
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
    private TextView heroPlayText;
    private View heroPlayBtnView;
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

    private LinearLayout homeUpdateFooter;
    private TextView homeUpdateStatusText;
    private TextView settingsUpdateSub;
    private String lastOtaStatusText = "Tap to check GitHub Releases for new MN TV & CleanFrame updates";

    // Secondary tabs
    private LinearLayout appsTabView;
    private RecyclerView allAppsGridRv;
    private TileAdapter allAppsAdapter;

    private ScrollView libraryTabView;
    private LinearLayout libraryRowsContainer;

    private ScrollView settingsTabView;
    private TextView settingsSystemSummary;
    private TextView settingsStyleSub;
    private TextView settingsIconSub;
    private TextView settingsBackdropSub;
    private TextView settingsProfileSub;
    private TextView settingsSuggestRowSub;
    private TextView settingsHeroSuggestSub;
    private TextView settingsHighlightSubtitle;
    private TextView settingsRotateSubtitle;

    // Live State
    private List<AppCatalog.Entry> allApps = new ArrayList<>();
    private List<AppCatalog.Entry> yourAppsRow = new ArrayList<>();
    private List<HighlightsRepository.Highlight> highlights = new ArrayList<>();
    private String lastSourceLabel = "Trending Movies";
    private int highlightIndex = 0;
    private String selectedCwFilter = "all";
    private boolean heroFocused = false;
    private String sortingPackage = null;
    private List<String> preSortOrderSnapshot = null;
    private long sortJustEndedAt = 0L;
    private boolean tileLongPressHandled = false;

    private BroadcastReceiver pkgReceiver;
    private BroadcastReceiver cwReceiver;
    private ConnectivityManager.NetworkCallback networkCallback;
    private boolean focusSetOnce;

    private final Runnable autoRotateTask = new Runnable() {
        @Override
        public void run() {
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ImageLoader.init(this);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        screenW = Math.max(dm.widthPixels, dm.heightPixels);
        screenH = Math.min(dm.widthPixels, dm.heightPixels);
        outerPad = Math.round(screenW * 0.030f);

        ambientGlow = new AmbientGlowDrawable();

        outerRoot = new FrameLayout(this);
        outerRoot.setClipChildren(false);
        outerRoot.setClipToPadding(false);
        applyBackdrop();

        LinearLayout mainCol = new LinearLayout(this);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        mainCol.setClipChildren(false);
        mainCol.setClipToPadding(false);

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
        mainCol.addView(topBarHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        contentHost = new FrameLayout(this) {
            @Override
            public View focusSearch(View focused, int direction) {
                if (direction == View.FOCUS_UP) {
                    View inside = FocusFinder.getInstance().findNextFocus(this, focused, View.FOCUS_UP);
                    if (inside != null && inside != focused) return inside;
                    View anchor = (activeTab >= 0 && activeTab < navAnchorViews.length)
                            ? navAnchorViews[activeTab] : null;
                    if (anchor != null && anchor.isFocusable() && anchor.getVisibility() == View.VISIBLE) {
                        return anchor;
                    }
                }
                return super.focusSearch(focused, direction);
            }
        };
        contentHost.setClipChildren(false);
        contentHost.setClipToPadding(false);
        mainCol.addView(contentHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        appsTabView = buildAppsTabView();
        libraryTabView = buildLibraryTabView();
        settingsTabView = buildSettingsTabView();

        rebuildStyledChromeAndHome();

        outerRoot.addView(mainCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        feedbackPill = buildFeedbackPill();
        FrameLayout.LayoutParams fbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fbLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        fbLp.bottomMargin = Math.round(screenH * 0.032f);
        outerRoot.addView(feedbackPill, fbLp);

        setContentView(outerRoot);

        reloadAppsAndContinueWatching();
        loadHighlights(false);
        selectTab(TAB_HOME, false);
        registerReceivers();
        registerNetworkCallback();
        handler.postDelayed(() -> UpdateManager.checkSilentlyIfDue(this, this::showFeedback, this::updateOtaStatusText), 5000L);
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
        homeOsDateCardLine = null;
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
        if (LauncherPrefs.BG_NORDIC.equals(bg)) {
            outerRoot.setBackground(new ScenicBackdropDrawable(ScenicBackdropDrawable.MODE_NORDIC));
        } else if (LauncherPrefs.BG_ZEN_ART.equals(bg)) {
            outerRoot.setBackground(new ScenicBackdropDrawable(ScenicBackdropDrawable.MODE_ZEN_ART));
        } else if (LauncherPrefs.BG_OLED.equals(bg)) {
            outerRoot.setBackground(new ScenicBackdropDrawable(ScenicBackdropDrawable.MODE_OLED));
        } else {
            outerRoot.setBackground(ambientGlow);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateWifiBadge();
        refreshDateAndGreeting();
        refreshProfileAvatar();
        reloadAppsAndContinueWatching();
        refreshSettingsSummary();
        handler.removeCallbacks(autoRotateTask);
        handler.postDelayed(autoRotateTask, AUTO_ROTATE_MS);

        // Retry highlight/image load cleanly if we booted offline and came online now
        if (isOnline() && (highlights.isEmpty() || "fallback".equals(highlights.get(0).type))) {
            loadHighlights(true);
        } else if (trendingAdapter != null && trendingAdapter.getItemCount() > 0) {
            trendingAdapter.notifyDataSetChanged();
        }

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
        handler.removeCallbacks(autoRotateTask);
        super.onPause();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        selectTab(TAB_HOME, true);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        unregisterSafe(pkgReceiver);
        unregisterSafe(cwReceiver);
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
                        updateWifiBadge();
                        // Immediately recover Featured movie images when Wi-Fi connects after reboot!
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
                    handler.post(MainActivity.this::updateWifiBadge);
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
                reloadAppsAndContinueWatching();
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
                    loadHighlights(false);
                }
            }
        };
        registerReceiverCompat(cwReceiver, new IntentFilter(ContinueWatchingStore.ACTION_UPDATED), false);
    }

    @SuppressWarnings("UnspecifiedRegisterReceiverFlag")
    private void registerReceiverCompat(BroadcastReceiver r, IntentFilter f, boolean exported) {
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(r, f, exported ? Context.RECEIVER_EXPORTED : Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(r, f);
        }
    }

    private void smoothScrollHomeTo(View section) {
        if (homeScrollView == null || section == null) return;
        homeScrollView.post(() -> {
            int viewH = homeScrollView.getHeight();
            if (section == heroCardView || section == yourAppsSection) {
                homeScrollView.smoothScrollTo(0, 0);
                return;
            }
            if (viewH > 0 && section.getBottom() + Math.round(screenH * 0.015f) <= viewH) {
                homeScrollView.smoothScrollTo(0, 0);
                return;
            }
            int targetY = Math.max(0, section.getBottom() - viewH + Math.round(screenH * 0.035f));
            homeScrollView.smoothScrollTo(0, targetY);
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
        bg.setColor(0xEB152036);
        bg.setCornerRadius(screenH * 0.05f);
        bg.setStroke(2, 0x6678ACFF);
        tv.setBackground(bg);
        tv.setAlpha(0f);
        tv.setElevation(24f);
        return tv;
    }

    private void showFeedback(String msg) {
        showFeedback(msg, false);
    }

    private void showFeedback(String msg, boolean persistent) {
        if (feedbackPill == null || msg == null || msg.isEmpty()) return;
        handler.removeCallbacks(hideFeedbackTask);
        feedbackPill.setText(msg);
        feedbackPill.animate().cancel();
        feedbackPill.setTranslationY(screenH * 0.02f);
        feedbackPill.animate().alpha(1f).translationY(0f)
                .setDuration(180).setInterpolator(smoothOut).start();
        if (!persistent) {
            handler.postDelayed(hideFeedbackTask, 2600L);
        }
    }

    // =========================================================================
    // TOP BARS FOR ALL 3 LAUNCHER STYLES (Device Settings Gear + Custom Profile)
    // =========================================================================
    private View buildTopBarForStyle(String style) {
        if (LauncherPrefs.STYLE_HOMEOS.equals(style)) return buildHomeOsTopBar();
        if (LauncherPrefs.STYLE_ZEN.equals(style)) return buildZenTopBar();
        return buildCinemaTopBar();
    }

    // STYLE 1: MN TV Cinema Top Bar (Settings gear moved up, replacing magnifying lens!)
    private View buildCinemaTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        bar.setPadding(outerPad, Math.round(screenH * 0.020f), outerPad, Math.round(screenH * 0.012f));

        TextView brand = new TextView(this);
        brand.setText("MN TV");
        brand.setTextColor(Color.WHITE);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        brand.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.028f);
        brand.setLetterSpacing(0.03f);
        LinearLayout.LayoutParams brandLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brandLp.setMarginEnd(Math.round(screenW * 0.020f));
        bar.addView(brand, brandLp);

        String[] tabLabels = {"Home", "Apps", "Library", "Customize"};
        for (int i = 0; i < tabLabels.length; i++) {
            TextView tab = makeNavTab(i, tabLabels[i], false);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tLp.setMarginEnd(Math.round(screenW * 0.007f));
            bar.addView(tab, tLp);
            tabViews[i] = tab;
            navAnchorViews[i] = tab;
        }

        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        // Uniform icon button sizing across Search, Device Settings, Wi-Fi, and Profile
        int iconBtnSize = Math.round(screenH * 0.048f);
        int iconGap = Math.round(screenW * 0.0085f);

        ImageView searchBtn = makeCircleIconButton(R.drawable.ic_search, iconBtnSize, 0xFF1B2436);
        searchBtn.setOnClickListener(v -> showInteractiveSearchDialog());
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(iconBtnSize, iconBtnSize);
        srLp.setMarginEnd(iconGap);
        bar.addView(searchBtn, srLp);

        ImageView devSettingsBtn = makeCircleIconButton(R.drawable.ic_settings, iconBtnSize, 0xFF1B2436);
        devSettingsBtn.setOnClickListener(v -> showDeviceSettingsDialog());
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(iconBtnSize, iconBtnSize);
        sLp.setMarginEnd(iconGap);
        bar.addView(devSettingsBtn, sLp);

        wifiBtn = makeCircleIconButton(R.drawable.ic_wifi, iconBtnSize, 0x00000000);
        wifiBtn.setOnClickListener(v -> openWifiSettings());
        LinearLayout.LayoutParams wLp = new LinearLayout.LayoutParams(iconBtnSize, iconBtnSize);
        wLp.setMarginEnd(Math.round(screenW * 0.010f));
        bar.addView(wifiBtn, wLp);

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("h:mm a");
        clock.setTextColor(0xFFF0F4FC);
        clock.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.022f);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cLp.setMarginEnd(Math.round(screenW * 0.011f));
        bar.addView(clock, cLp);

        bar.addView(buildProfileButton(iconBtnSize), new LinearLayout.LayoutParams(iconBtnSize, iconBtnSize));

        updateWifiBadge();
        return bar;
    }

    // STYLE 2: HomeOS Editorial Top Bar (Pic 1: [MN] MN TV | Centered Glass Pill | Settings + Profile + Clock Card)
    private View buildHomeOsTopBar() {
        FrameLayout bar = new FrameLayout(this);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        bar.setPadding(outerPad, Math.round(screenH * 0.024f), outerPad, Math.round(screenH * 0.012f));

        // Left: [MN] rounded badge + MN TV
        LinearLayout leftBrand = new LinearLayout(this);
        leftBrand.setOrientation(LinearLayout.HORIZONTAL);
        leftBrand.setGravity(Gravity.CENTER_VERTICAL);

        TextView mono = new TextView(this);
        mono.setText("MN");
        mono.setTextColor(Color.WHITE);
        mono.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        mono.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0155f);
        mono.setGravity(Gravity.CENTER);
        int monoSz = Math.round(screenH * 0.040f);
        GradientDrawable monoBg = new GradientDrawable();
        monoBg.setColor(0x55121B2E);
        monoBg.setCornerRadius(screenH * 0.010f);
        monoBg.setStroke(Math.max(2, Math.round(screenH * 0.0018f)), 0x66FFFFFF);
        mono.setBackground(monoBg);
        LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(monoSz, monoSz);
        mLp.setMarginEnd(Math.round(screenW * 0.008f));
        leftBrand.addView(mono, mLp);

        TextView brand = new TextView(this);
        brand.setText("MN TV");
        brand.setTextColor(Color.WHITE);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        brand.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.026f);
        leftBrand.addView(brand);

        FrameLayout.LayoutParams lbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lbLp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        bar.addView(leftBrand, lbLp);

        // Center: Floating glass pill containing Home | Apps | Library | Settings
        LinearLayout pill = new LinearLayout(this);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setClipChildren(false);
        int pPadX = Math.round(screenW * 0.007f);
        int pPadY = Math.round(screenH * 0.006f);
        pill.setPadding(pPadX, pPadY, pPadX, pPadY);
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(0x88101826);
        pillBg.setCornerRadius(screenH * 0.05f);
        pillBg.setStroke(Math.max(1, Math.round(screenH * 0.0016f)), 0x33FFFFFF);
        pill.setBackground(pillBg);

        String[] tabLabels = {"Home", "Apps", "Library", "Customize"};
        for (int i = 0; i < tabLabels.length; i++) {
            TextView tab = makeNavTab(i, tabLabels[i], true);
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i < tabLabels.length - 1) tLp.setMarginEnd(Math.round(screenW * 0.004f));
            pill.addView(tab, tLp);
            tabViews[i] = tab;
            navAnchorViews[i] = tab;
        }
        FrameLayout.LayoutParams centerLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        centerLp.gravity = Gravity.CENTER;
        bar.addView(pill, centerLp);

        // Right: Search + Settings Gear + Profile Circle (identical size) + Frosted Glass Time/Date Card
        LinearLayout rightGroup = new LinearLayout(this);
        rightGroup.setOrientation(LinearLayout.HORIZONTAL);
        rightGroup.setGravity(Gravity.CENTER_VERTICAL);
        rightGroup.setClipChildren(false);

        int btnSz = Math.round(screenH * 0.048f);
        int btnGap = Math.round(screenW * 0.008f);

        ImageView searchBtn = makeCircleIconButton(R.drawable.ic_search, btnSz, 0x88121A2B);
        searchBtn.setOnClickListener(v -> showInteractiveSearchDialog());
        LinearLayout.LayoutParams srLp = new LinearLayout.LayoutParams(btnSz, btnSz);
        srLp.setMarginEnd(btnGap);
        rightGroup.addView(searchBtn, srLp);

        ImageView devBtn = makeCircleIconButton(R.drawable.ic_settings, btnSz, 0x88121A2B);
        devBtn.setOnClickListener(v -> showDeviceSettingsDialog());
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(btnSz, btnSz);
        dLp.setMarginEnd(btnGap);
        rightGroup.addView(devBtn, dLp);

        FrameLayout pBtn = buildProfileButton(btnSz);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(btnSz, btnSz);
        pLp.setMarginEnd(Math.round(screenW * 0.011f));
        rightGroup.addView(pBtn, pLp);

        LinearLayout clockCard = new LinearLayout(this);
        clockCard.setOrientation(LinearLayout.VERTICAL);
        clockCard.setGravity(Gravity.END);
        int ccPadX = Math.round(screenW * 0.014f);
        int ccPadY = Math.round(screenH * 0.011f);
        clockCard.setPadding(ccPadX, ccPadY, ccPadX, ccPadY);
        GradientDrawable ccBg = new GradientDrawable();
        ccBg.setColor(0x96111B2B);
        ccBg.setCornerRadius(screenH * 0.018f);
        ccBg.setStroke(Math.max(1, Math.round(screenH * 0.0016f)), 0x30FFFFFF);
        clockCard.setBackground(ccBg);

        TextClock bigClock = new TextClock(this);
        bigClock.setFormat12Hour("HH:mm");
        bigClock.setFormat24Hour("HH:mm");
        bigClock.setTextColor(Color.WHITE);
        bigClock.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        bigClock.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.035f);
        bigClock.setIncludeFontPadding(false);
        clockCard.addView(bigClock);

        TextView localLbl = new TextView(this);
        localLbl.setText("LOCAL TIME");
        localLbl.setTextColor(0x99B6C5DC);
        localLbl.setLetterSpacing(0.14f);
        localLbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0115f);
        clockCard.addView(localLbl);

        homeOsDateCardLine = new TextView(this);
        homeOsDateCardLine.setTextColor(0xFFD5E0F0);
        homeOsDateCardLine.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0135f);
        clockCard.addView(homeOsDateCardLine);

        rightGroup.addView(clockCard);

        FrameLayout.LayoutParams rLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        bar.addView(rightGroup, rLp);

        return bar;
    }

    // STYLE 3: Zen Minimal Top Bar (Pic 2: Crisp Clock Left | Minimalist Icon Controls Right)
    private View buildZenTopBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        bar.setPadding(Math.round(screenW * 0.045f), Math.round(screenH * 0.032f),
                Math.round(screenW * 0.045f), Math.round(screenH * 0.012f));

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("H:mm");
        clock.setTextColor(Color.WHITE);
        clock.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.038f);
        clock.setShadowLayer(8f, 0f, 2f, 0x80000000);
        bar.addView(clock);

        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        int iconSz = Math.round(screenH * 0.048f);
        int gap = Math.round(screenW * 0.010f);

        ImageView searchBtn = makeCircleIconButton(R.drawable.ic_search, iconSz, 0x00000000);
        searchBtn.setOnClickListener(v -> showInteractiveSearchDialog());
        LinearLayout.LayoutParams lp0 = new LinearLayout.LayoutParams(iconSz, iconSz);
        lp0.setMarginEnd(gap);
        bar.addView(searchBtn, lp0);

        ImageView homeBtn = makeZenNavIconButton(R.drawable.ic_avatar_tv, iconSz, TAB_HOME);
        LinearLayout.LayoutParams lpHome = new LinearLayout.LayoutParams(iconSz, iconSz);
        lpHome.setMarginEnd(gap);
        bar.addView(homeBtn, lpHome);
        navAnchorViews[TAB_HOME] = homeBtn;

        ImageView appsBtn = makeZenNavIconButton(R.drawable.ic_grid, iconSz, TAB_APPS);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(iconSz, iconSz);
        lp2.setMarginEnd(gap);
        bar.addView(appsBtn, lp2);
        navAnchorViews[TAB_APPS] = appsBtn;

        ImageView libBtn = makeZenNavIconButton(R.drawable.ic_avatar_film, iconSz, TAB_LIBRARY);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(iconSz, iconSz);
        lp3.setMarginEnd(gap);
        bar.addView(libBtn, lp3);
        navAnchorViews[TAB_LIBRARY] = libBtn;

        ImageView customBtn = makeZenNavIconButton(R.drawable.ic_sparkle, iconSz, TAB_SETTINGS);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(iconSz, iconSz);
        lp1.setMarginEnd(gap);
        bar.addView(customBtn, lp1);
        navAnchorViews[TAB_SETTINGS] = customBtn;

        ImageView devBtn = makeCircleIconButton(R.drawable.ic_settings, iconSz, 0x00000000);
        devBtn.setOnClickListener(v -> showDeviceSettingsDialog());
        LinearLayout.LayoutParams lp4 = new LinearLayout.LayoutParams(iconSz, iconSz);
        lp4.setMarginEnd(gap);
        bar.addView(devBtn, lp4);

        bar.addView(buildProfileButton(iconSz), new LinearLayout.LayoutParams(iconSz, iconSz));
        return bar;
    }

    private ImageView makeZenNavIconButton(int iconRes, int sizePx, int tabIdx) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(iconRes);
        int pad = Math.round(sizePx * 0.24f);
        iv.setPadding(pad, pad, pad, pad);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        iv.setFocusable(true);
        iv.setFocusableInTouchMode(true);
        styleCircleIcon(iv, tabIdx == activeTab ? 0x44FFFFFF : 0x00000000, false);
        iv.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && tabIdx != activeTab) {
                selectTab(tabIdx, false);
            }
            styleCircleIcon(iv, tabIdx == activeTab ? 0x44FFFFFF : 0x00000000, hasFocus);
            animateFocusScale(v, hasFocus, 1.12f);
            if (hasFocus) ambientGlow.animateToColor(0xFF3E6AE1);
        });
        iv.setOnClickListener(v -> selectTab(tabIdx, true));
        return iv;
    }

    private TextView makeNavTab(int tabIdx, String label, boolean glassPillStyle) {
        TextView tab = new TextView(this);
        tab.setId(View.generateViewId());
        tab.setText(label);
        tab.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tab.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * (glassPillStyle ? 0.0195f : 0.021f));
        tab.setGravity(Gravity.CENTER);
        int hPad = Math.round(screenW * (glassPillStyle ? 0.014f : 0.0135f));
        int vPad = Math.round(screenH * (glassPillStyle ? 0.0075f : 0.0085f));
        tab.setPadding(hPad, vPad, hPad, vPad);
        tab.setFocusable(true);
        tab.setFocusableInTouchMode(true);
        // Pressing OK on a tab enters that section's content directly; navigating Left/Right switches live on focus!
        tab.setOnClickListener(v -> selectTab(tabIdx, true));
        tab.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && tabIdx != activeTab) {
                selectTab(tabIdx, false);
            }
            styleTab(tab, tabIdx == activeTab, hasFocus, glassPillStyle);
            animateFocusScale(v, hasFocus, 1.06f);
            if (hasFocus) {
                ambientGlow.animateToColor(0xFF2B4685);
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

        profileIconView = new ImageView(this);
        int pPad = Math.round(avatarSize * 0.24f);
        profileIconView.setPadding(pPad, pPad, pPad, pPad);
        profileIconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        profileBtn.addView(profileIconView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        profileInitialView = new TextView(this);
        profileInitialView.setTextColor(0xFFF0F5FF);
        profileInitialView.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        profileInitialView.setTextSize(TypedValue.COMPLEX_UNIT_PX, avatarSize * 0.46f);
        profileInitialView.setGravity(Gravity.CENTER);
        profileBtn.addView(profileInitialView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        profileBtn.setOnFocusChangeListener((v, hasFocus) -> {
            styleAvatar(profileBtn, hasFocus);
            animateFocusScale(v, hasFocus, 1.12f);
            if (hasFocus) ambientGlow.animateToColor(LauncherPrefs.getProfileColor(this));
        });
        profileBtn.setOnClickListener(v -> showProfileDialog());
        refreshProfileAvatar();
        return profileBtn;
    }

    private void refreshProfileAvatar() {
        if (profileBtn == null) return;
        String avatar = LauncherPrefs.getProfileAvatar(this);
        String name = LauncherPrefs.getProfileName(this);
        if (LauncherPrefs.AVATAR_INITIAL.equals(avatar)) {
            profileIconView.setVisibility(View.GONE);
            profileInitialView.setVisibility(View.VISIBLE);
            String letter = (!name.isEmpty()) ? name.substring(0, 1).toUpperCase(Locale.US) : "G";
            profileInitialView.setText(letter);
        } else {
            profileInitialView.setVisibility(View.GONE);
            profileIconView.setVisibility(View.VISIBLE);
            profileIconView.setImageResource(LauncherPrefs.avatarIconRes(avatar));
        }
        styleAvatar(profileBtn, profileBtn.hasFocus());
    }

    private void updateWifiBadge() {
        if (wifiBtn == null) return;
        wifiBtn.setColorFilter(isOnline() ? 0xFFEAF2FF : 0xFFFFAA55);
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
        if (focused) {
            d.setColor(glassPill ? 0x55FFFFFF : (selected ? 0xFF334366 : 0xFF222D45));
            d.setStroke(Math.max(2, Math.round(screenH * 0.0030f)), Color.WHITE);
            tv.setTextColor(Color.WHITE);
        } else if (selected) {
            d.setColor(glassPill ? 0x38FFFFFF : 0xFF252F45);
            tv.setTextColor(Color.WHITE);
        } else {
            d.setColor(Color.TRANSPARENT);
            tv.setTextColor(glassPill ? 0xCCD0DBEC : 0xFFB4BED4);
        }
        tv.setBackground(d);
    }

    private void selectTab(int tab, boolean moveFocusToContent) {
        boolean changed = (tab != activeTab);
        activeTab = tab;
        boolean glass = LauncherPrefs.STYLE_HOMEOS.equals(LauncherPrefs.getLauncherStyle(this));
        for (int i = 0; i < tabViews.length; i++) {
            if (tabViews[i] != null) styleTab(tabViews[i], i == activeTab, tabViews[i].hasFocus(), glass);
            else if (navAnchorViews[i] != null) {
                styleCircleIcon(navAnchorViews[i], i == activeTab ? 0x44FFFFFF : 0x00000000,
                        navAnchorViews[i].hasFocus());
            }
        }

        View targetView = (tab == TAB_HOME) ? homeScrollView
                : (tab == TAB_APPS) ? appsTabView
                : (tab == TAB_LIBRARY) ? libraryTabView
                : settingsTabView;

        homeScrollView.setVisibility(tab == TAB_HOME ? View.VISIBLE : View.GONE);
        appsTabView.setVisibility(tab == TAB_APPS ? View.VISIBLE : View.GONE);
        libraryTabView.setVisibility(tab == TAB_LIBRARY ? View.VISIBLE : View.GONE);
        settingsTabView.setVisibility(tab == TAB_SETTINGS ? View.VISIBLE : View.GONE);

        if (changed && targetView != null) {
            targetView.animate().cancel();
            targetView.setAlpha(0f);
            targetView.setTranslationY(screenH * 0.010f);
            targetView.animate().alpha(1f).translationY(0f)
                    .setDuration(140).setInterpolator(smoothOut).start();
        }
        if (tab == TAB_HOME && homeScrollView != null) {
            homeScrollView.smoothScrollTo(0, 0);
        } else if (tab == TAB_LIBRARY) {
            rebuildLibraryPerAppRows();
        } else if (tab == TAB_SETTINGS) {
            refreshSettingsSummary();
        }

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
    // HOME VIEW BUILDER FOR ALL 3 LAUNCHER STYLES
    // =========================================================================
    private ScrollView buildHomeScrollViewForStyle(String style) {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);

        homeColumn = new LinearLayout(this);
        homeColumn.setOrientation(LinearLayout.VERTICAL);
        homeColumn.setClipChildren(false);
        homeColumn.setClipToPadding(false);

        int hPad = LauncherPrefs.STYLE_ZEN.equals(style) ? Math.round(screenW * 0.045f) : outerPad;
        boolean fullBleedCinemaHero = LauncherPrefs.STYLE_CINEMA.equals(style)
                && LauncherPrefs.showHeroSuggestions(this);
        homeColumn.setPadding(
                fullBleedCinemaHero ? 0 : hPad,
                fullBleedCinemaHero ? 0 : Math.round(screenH * 0.005f),
                fullBleedCinemaHero ? 0 : hPad,
                Math.round(screenH * 0.055f));

        // Reset style-specific view references
        heroCardView = null;
        heroBackdropImage = null;
        heroBackdropBitmap = null;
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
        heroPlayText = null;
        heroPlayBtnView = null;
        heroTrailerBtn = null;
        heroPauseBtn = null;
        heroDotsRow = null;
        homeOsGreetingTitle = null;
        homeOsDateUpper = null;
        homeOsBadgeText = null;
        homeOsPickPill = null;
        cinemaGreetingTitle = null;
        zenFocusIndicator = null;
        zenTrackContainer = null;

        int contentW = screenW - 2 * hPad;
        LinearLayout bodyParent = homeColumn;

        if (LauncherPrefs.STYLE_HOMEOS.equals(style)) {
            buildHomeOsHeroSection(homeColumn);
            buildYourAppsSection(homeColumn, contentW, style);
        } else if (LauncherPrefs.STYLE_ZEN.equals(style)) {
            buildZenHeroAndDockSection(homeColumn, contentW);
        } else {
            buildCinemaHeroSection(homeColumn);
            if (fullBleedCinemaHero) {
                LinearLayout paddedBody = new LinearLayout(this);
                paddedBody.setOrientation(LinearLayout.VERTICAL);
                paddedBody.setClipChildren(false);
                paddedBody.setClipToPadding(false);
                paddedBody.setPadding(hPad, 0, hPad, 0);
                homeColumn.addView(paddedBody, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                bodyParent = paddedBody;
            }
            buildYourAppsSection(bodyParent, contentW, style);
        }

        // Featured Suggestions Row (respects user toggle to add/remove suggestions!)
        buildFeaturedSuggestionsSection(bodyParent, contentW);

        // Continue Watching Row (strictly hidden when zero unfinished videos exist!)
        buildContinueWatchingSection(bodyParent, contentW);

        // Online System Updates Footer Button (visible below Home in all styles!)
        buildHomeUpdateFooterSection(bodyParent);

        scroll.addView(homeColumn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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

            View searchPill = makeOutlinePillButton("Search Apps & Movies", false);
            searchPill.setOnClickListener(v -> showInteractiveSearchDialog());
            LinearLayout.LayoutParams b1 = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            b1.setMarginEnd(Math.round(screenW * 0.010f));
            btns.addView(searchPill, b1);

            View customPill = makeOutlinePillButton("Customize Launcher", false);
            customPill.setOnClickListener(v -> selectTab(TAB_SETTINGS, true));
            btns.addView(customPill);

            greetCard.addView(btns);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Math.round(screenH * 0.022f);
            parent.addView(greetCard, lp);
            return;
        }

        // Full-bleed edge-to-edge cinema stage matching the atmospheric reference banner!
        int heroH = Math.round(screenH * 0.495f);

        heroCardView = new FrameLayout(this);
        heroCardView.setClipChildren(false);
        heroCardView.setClipToPadding(false);

        // Strictly clipped backdrop layer so the HD movie artwork NEVER bleeds behind Your apps!
        FrameLayout backdropClip = new FrameLayout(this);
        backdropClip.setBackground(new HeroBackdropDrawable(0f));
        backdropClip.setClipChildren(true);
        backdropClip.setClipToPadding(true);
        backdropClip.setClipToOutline(true);
        backdropClip.setOutlineProvider(android.view.ViewOutlineProvider.BOUNDS);

        heroBackdropImage = new ImageView(this);
        heroBackdropImage.setScaleType(ImageView.ScaleType.MATRIX);
        heroBackdropImage.setAlpha(0f);
        heroBackdropImage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or2, ob) ->
                applyHeroBackdropMatrix(heroBackdropBitmap));
        backdropClip.addView(heroBackdropImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Gentle left readability gradient — keeps right 65% of the HD movie picture vivid & crisp!
        View leftScrim = new View(this);
        leftScrim.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{0xE00A0F1A, 0xA60B111E, 0x300B111E, 0x00000000}));
        backdropClip.addView(leftScrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Seamless bottom feather fade melting smoothly into the dark canvas below (zero bleed, zero hard seam!)
        View bottomVignette = new View(this);
        bottomVignette.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x380A0F1A, 0x00000000, 0x00000000, 0x990A0F1A, 0xFF0A0F1A}));
        backdropClip.addView(bottomVignette, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        heroCardView.addView(backdropClip, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout heroText = new LinearLayout(this);
        heroContentGroup = heroText;
        heroText.setOrientation(LinearLayout.VERTICAL);
        heroText.setGravity(Gravity.BOTTOM);
        heroText.setClipChildren(false);
        heroText.setClipToPadding(false);
        heroText.setPadding(outerPad, Math.round(screenH * 0.018f), outerPad, Math.round(screenH * 0.026f));

        // Subtle source switcher pill at top-left of cinema stage
        heroSourcePill = new TextView(this);
        heroSourcePill.setText("★ Trending · Movies  ▾");
        heroSourcePill.setTextColor(0xE8F0F5FF);
        heroSourcePill.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        heroSourcePill.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0155f);
        heroSourcePill.setPadding(Math.round(screenW * 0.011f), Math.round(screenH * 0.0055f),
                Math.round(screenW * 0.011f), Math.round(screenH * 0.0055f));
        heroSourcePill.setFocusable(true);
        heroSourcePill.setFocusableInTouchMode(true);
        styleHeroSourcePill(heroSourcePill, false);
        heroSourcePill.setOnFocusChangeListener((v, hasFocus) -> {
            heroFocused = hasFocus;
            styleHeroSourcePill(heroSourcePill, hasFocus);
            animateFocusScale(v, hasFocus, 1.07f);
            if (hasFocus) {
                ambientGlow.animateToColor(0xFF4B6EDB);
                smoothScrollHomeTo(heroCardView);
            }
        });
        heroSourcePill.setOnClickListener(v -> showHighlightSourcePicker());
        LinearLayout.LayoutParams srcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srcLp.bottomMargin = Math.round(screenH * 0.018f);
        heroText.addView(heroSourcePill, srcLp);

        // Official transparent movie title logo PNG (e.g., Dune logo!) with bold text fallback
        heroLogoImage = new ImageView(this);
        heroLogoImage.setScaleType(ImageView.ScaleType.FIT_START);
        heroLogoImage.setAdjustViewBounds(true);
        heroLogoImage.setVisibility(View.GONE);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(
                Math.round(screenW * 0.34f), Math.round(screenH * 0.125f));
        logoLp.bottomMargin = Math.round(screenH * 0.014f);
        heroText.addView(heroLogoImage, logoLp);

        heroTitle = new TextView(this);
        heroTitle.setText("Evening Highlights");
        heroTitle.setTextColor(Color.WHITE);
        heroTitle.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        heroTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.056f);
        heroTitle.setShadowLayer(12f, 0f, 3f, 0x99000000);
        heroTitle.setMaxLines(1);
        heroTitle.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                Math.round(screenW * 0.48f), ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.bottomMargin = Math.round(screenH * 0.010f);
        heroText.addView(heroTitle, titleLp);

        // Authentic metadata row: 2021   155 min   8.0 [IMDb]   Action, Adventure, Drama
        heroMetaRow = new LinearLayout(this);
        heroMetaRow.setOrientation(LinearLayout.HORIZONTAL);
        heroMetaRow.setGravity(Gravity.CENTER_VERTICAL);

        int metaGap = Math.round(screenW * 0.012f);

        heroYearText = makeHeroMetaLabel(true);
        LinearLayout.LayoutParams yLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        yLp.setMarginEnd(metaGap);
        heroMetaRow.addView(heroYearText, yLp);

        heroRuntimeText = makeHeroMetaLabel(true);
        LinearLayout.LayoutParams rtLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rtLp.setMarginEnd(metaGap);
        heroMetaRow.addView(heroRuntimeText, rtLp);

        heroRatingText = makeHeroMetaLabel(true);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rLp.setMarginEnd(Math.round(screenW * 0.005f));
        heroMetaRow.addView(heroRatingText, rLp);

        heroImdbBadge = new TextView(this);
        heroImdbBadge.setText("IMDb");
        heroImdbBadge.setTextColor(0xFF0A0C10);
        heroImdbBadge.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        heroImdbBadge.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0145f);
        int imPadX = Math.round(screenW * 0.0055f);
        int imPadY = Math.round(screenH * 0.0022f);
        heroImdbBadge.setPadding(imPadX, imPadY, imPadX, imPadY);
        GradientDrawable imdbBg = new GradientDrawable();
        imdbBg.setColor(0xFFF5C518);
        imdbBg.setCornerRadius(screenH * 0.0045f);
        heroImdbBadge.setBackground(imdbBg);
        LinearLayout.LayoutParams imLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        imLp.setMarginEnd(metaGap);
        heroMetaRow.addView(heroImdbBadge, imLp);

        heroGenresText = makeHeroMetaLabel(false);
        heroGenresText.setSingleLine(true);
        heroGenresText.setEllipsize(TextUtils.TruncateAt.END);
        heroMetaRow.addView(heroGenresText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams metaRowLp = new LinearLayout.LayoutParams(
                Math.round(screenW * 0.56f), ViewGroup.LayoutParams.WRAP_CONTENT);
        metaRowLp.bottomMargin = Math.round(screenH * 0.012f);
        heroText.addView(heroMetaRow, metaRowLp);

        heroSubtitle = new TextView(this);
        heroSubtitle.setText("Loading live highlights...");
        heroSubtitle.setTextColor(0xE8E6EEF8);
        heroSubtitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0195f);
        heroSubtitle.setLineSpacing(0f, 1.24f);
        heroSubtitle.setMaxLines(3);
        heroSubtitle.setEllipsize(TextUtils.TruncateAt.END);
        heroSubtitle.setShadowLayer(6f, 0f, 1f, 0x80000000);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                Math.round(screenW * 0.43f), ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.bottomMargin = Math.round(screenH * 0.022f);
        heroText.addView(heroSubtitle, subLp);

        // Bottom Controls Bar: Left (Golden Watch + Info circle + Clapperboard circle) | Right (< --- > ||)
        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        btnRow.setClipChildren(false);
        btnRow.setClipToPadding(false);

        heroPlayBtnView = makeHeroPlayButton();
        LinearLayout.LayoutParams playLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        playLp.setMarginEnd(Math.round(screenW * 0.010f));
        btnRow.addView(heroPlayBtnView, playLp);

        int actionCircleSz = Math.round(screenH * 0.056f);
        ImageView infoCircleBtn = makeHeroNavArrow(R.drawable.ic_hero_info, actionCircleSz);
        infoCircleBtn.setOnClickListener(v -> showHighlightDetailDialog());
        LinearLayout.LayoutParams infLp = new LinearLayout.LayoutParams(actionCircleSz, actionCircleSz);
        infLp.setMarginEnd(Math.round(screenW * 0.008f));
        btnRow.addView(infoCircleBtn, infLp);

        ImageView trailerCircleBtn = makeHeroNavArrow(R.drawable.ic_clapperboard, actionCircleSz);
        trailerCircleBtn.setOnClickListener(v -> playCurrentHighlightTrailer());
        heroTrailerBtn = trailerCircleBtn;
        LinearLayout.LayoutParams trLp = new LinearLayout.LayoutParams(actionCircleSz, actionCircleSz);
        trLp.setMarginEnd(Math.round(screenW * 0.010f));
        btnRow.addView(trailerCircleBtn, trLp);

        // Push carousel indicators & controls smoothly to the bottom-right corner
        btnRow.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));

        int navBtnSz = Math.round(screenH * 0.044f);
        ImageView prevBtn = makeHeroNavArrow(R.drawable.ic_chevron_left, navBtnSz);
        prevBtn.setOnClickListener(v -> stepHighlight(-1, true));
        LinearLayout.LayoutParams prevLp = new LinearLayout.LayoutParams(navBtnSz, navBtnSz);
        prevLp.setMarginEnd(Math.round(screenW * 0.008f));
        btnRow.addView(prevBtn, prevLp);

        heroDotsRow = new LinearLayout(this);
        heroDotsRow.setOrientation(LinearLayout.HORIZONTAL);
        heroDotsRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams dotsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dotsLp.setMarginEnd(Math.round(screenW * 0.008f));
        btnRow.addView(heroDotsRow, dotsLp);

        ImageView nextBtn = makeHeroNavArrow(R.drawable.ic_chevron_right, navBtnSz);
        nextBtn.setOnClickListener(v -> stepHighlight(1, true));
        LinearLayout.LayoutParams nextLp = new LinearLayout.LayoutParams(navBtnSz, navBtnSz);
        nextLp.setMarginEnd(Math.round(screenW * 0.007f));
        btnRow.addView(nextBtn, nextLp);

        heroPauseBtn = makeHeroNavArrow(
                HighlightsRepository.isAutoRotate(this) ? R.drawable.ic_pause : R.drawable.ic_play, navBtnSz);
        heroPauseBtn.setOnClickListener(v -> {
            boolean next = !HighlightsRepository.isAutoRotate(this);
            HighlightsRepository.setAutoRotate(this, next);
            heroPauseBtn.setImageResource(next ? R.drawable.ic_pause : R.drawable.ic_play);
            refreshSettingsSummary();
            showFeedback(next ? "Highlight slideshow resumed" : "Highlight slideshow paused");
        });
        btnRow.addView(heroPauseBtn, new LinearLayout.LayoutParams(navBtnSz, navBtnSz));

        heroText.addView(btnRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        heroCardView.addView(heroText, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, heroH);
        heroLp.bottomMargin = Math.round(screenH * 0.012f);
        parent.addView(heroCardView, heroLp);
    }

    private TextView makeHeroMetaLabel(boolean bold) {
        TextView tv = new TextView(this);
        tv.setTextColor(bold ? Color.WHITE : 0xFFDDE6F2);
        tv.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif",
                bold ? Typeface.BOLD : Typeface.NORMAL));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0195f);
        tv.setShadowLayer(6f, 0f, 1f, 0x80000000);
        return tv;
    }

    private void applyHeroBackdropMatrix(Bitmap bmp) {
        if (heroBackdropImage == null || bmp == null || bmp.isRecycled()) return;
        int vw = heroBackdropImage.getWidth();
        int vh = heroBackdropImage.getHeight();
        int bw = bmp.getWidth();
        int bh = bmp.getHeight();
        if (vw <= 0 || vh <= 0 || bw <= 0 || bh <= 0) return;

        float scale = Math.max((float) vw / bw, (float) vh / bh);
        float dx = (vw - bw * scale) * 0.5f;
        // Top-weighted crop (18% from top) preserves character heads & eyes cleanly!
        float dy = (vh - bh * scale) * 0.18f;
        Matrix m = new Matrix();
        m.setScale(scale, scale);
        m.postTranslate(dx, dy);
        heroBackdropImage.setImageMatrix(m);
    }

    // --- HOMEOS EDITORIAL HERO (Pic 1: Nordic Vista + Huge "Good morning." Greeting!) ---
    private void buildHomeOsHeroSection(LinearLayout parent) {
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setGravity(Gravity.BOTTOM);
        hero.setClipChildren(false);
        hero.setPadding(0, Math.round(screenH * 0.055f), 0, Math.round(screenH * 0.048f));

        homeOsDateUpper = new TextView(this);
        homeOsDateUpper.setTextColor(0xB8DDE8F8);
        homeOsDateUpper.setLetterSpacing(0.16f);
        homeOsDateUpper.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        homeOsDateUpper.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.016f);
        hero.addView(homeOsDateUpper);

        // Sleek glowing dot status pill (just like Pic 1!)
        LinearLayout badgePill = new LinearLayout(this);
        badgePill.setOrientation(LinearLayout.HORIZONTAL);
        badgePill.setGravity(Gravity.CENTER_VERTICAL);
        badgePill.setPadding(Math.round(screenW * 0.012f), Math.round(screenH * 0.007f),
                Math.round(screenW * 0.014f), Math.round(screenH * 0.007f));
        GradientDrawable bpBg = new GradientDrawable();
        bpBg.setColor(0x80101826);
        bpBg.setCornerRadius(screenH * 0.04f);
        bpBg.setStroke(1, 0x33FFFFFF);
        badgePill.setBackground(bpBg);

        View dot = new View(this);
        int dotSz = Math.max(8, Math.round(screenH * 0.009f));
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(0xFFE5B55A);
        dot.setBackground(dotBg);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dotSz, dotSz);
        dLp.setMarginEnd(Math.round(screenW * 0.007f));
        badgePill.addView(dot, dLp);

        homeOsBadgeText = new TextView(this);
        homeOsBadgeText.setTextColor(0xE8EAF2FF);
        homeOsBadgeText.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0165f);
        badgePill.addView(homeOsBadgeText);

        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = Math.round(screenH * 0.018f);
        bLp.bottomMargin = Math.round(screenH * 0.014f);
        hero.addView(badgePill, bLp);

        homeOsGreetingTitle = new TextView(this);
        homeOsGreetingTitle.setTextColor(Color.WHITE);
        homeOsGreetingTitle.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        homeOsGreetingTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.088f);
        homeOsGreetingTitle.setLetterSpacing(-0.025f);
        homeOsGreetingTitle.setIncludeFontPadding(false);
        homeOsGreetingTitle.setShadowLayer(16f, 0f, 4f, 0x80000000);
        hero.addView(homeOsGreetingTitle);

        TextView sub = new TextView(this);
        sub.setText("Everything worth watching, in one place.");
        sub.setTextColor(0xD8E2EBF8);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.023f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Math.round(screenH * 0.010f);
        hero.addView(sub, subLp);

        // Optional non-intrusive interactive Featured pick pill if user has Hero Suggestions ON
        homeOsPickPill = new TextView(this);
        homeOsPickPill.setTextColor(0xFFF0F6FF);
        homeOsPickPill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        homeOsPickPill.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0175f);
        homeOsPickPill.setPadding(Math.round(screenW * 0.014f), Math.round(screenH * 0.008f),
                Math.round(screenW * 0.014f), Math.round(screenH * 0.008f));
        homeOsPickPill.setFocusable(true);
        homeOsPickPill.setFocusableInTouchMode(true);
        styleHeroSourcePill(homeOsPickPill, false);
        homeOsPickPill.setOnFocusChangeListener((v, hasFocus) -> {
            styleHeroSourcePill(homeOsPickPill, hasFocus);
            animateFocusScale(v, hasFocus, 1.05f);
            if (hasFocus && homeScrollView != null) homeScrollView.smoothScrollTo(0, 0);
        });
        homeOsPickPill.setOnClickListener(v -> playCurrentHighlight());
        homeOsPickPill.setOnLongClickListener(v -> {
            showHighlightSourcePicker();
            return true;
        });
        homeOsPickPill.setVisibility(View.GONE);
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pLp.topMargin = Math.round(screenH * 0.018f);
        hero.addView(homeOsPickPill, pLp);

        LinearLayout.LayoutParams heroLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(screenH * 0.545f));
        parent.addView(hero, heroLp);
    }

    // --- ZEN MINIMAL STAGE + ANIMATED HAIRLINE + FLOATING SPOTLIGHT DOCK (Pic 2!) ---
    private void buildZenHeroAndDockSection(LinearLayout parent, int contentW) {
        // Open artistic sky & mountain stage
        parent.addView(new View(this), new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(screenH * 0.555f)));

        LinearLayout dockWrap = new LinearLayout(this);
        yourAppsSection = dockWrap;
        dockWrap.setOrientation(LinearLayout.VERTICAL);
        dockWrap.setClipChildren(false);
        dockWrap.setClipToPadding(false);

        // Full-width thin hairline with sliding white focus highlight (just like Pic 2!)
        FrameLayout trackHost = new FrameLayout(this);
        zenTrackContainer = trackHost;
        int trackH = Math.max(8, Math.round(screenH * 0.012f));

        View hairline = new View(this);
        hairline.setBackgroundColor(0x62FFFFFF);
        FrameLayout.LayoutParams hlLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(2, Math.round(screenH * 0.002f)));
        hlLp.gravity = Gravity.CENTER_VERTICAL;
        trackHost.addView(hairline, hlLp);

        int appGap = Math.round(screenW * 0.012f);
        int appCardW = (contentW - 7 * appGap) / 8;
        int appCardH = Math.round(appCardW * 0.78f);

        zenFocusIndicator = new View(this);
        GradientDrawable indBg = new GradientDrawable();
        indBg.setColor(Color.WHITE);
        indBg.setCornerRadius(trackH);
        zenFocusIndicator.setBackground(indBg);
        int indW = Math.round(appCardW * 0.52f);
        FrameLayout.LayoutParams indLp = new FrameLayout.LayoutParams(
                indW, Math.max(4, Math.round(screenH * 0.0055f)));
        indLp.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
        trackHost.addView(zenFocusIndicator, indLp);

        LinearLayout.LayoutParams thLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, trackH);
        thLp.bottomMargin = Math.round(screenH * 0.026f);
        dockWrap.addView(trackHost, thLp);

        yourAppsRv = makeHorizontalRow();
        yourAppsAdapter = new TileAdapter(appCardW, appCardH, appGap, false, yourAppsRv, dockWrap, true);
        yourAppsRv.setAdapter(yourAppsAdapter);
        dockWrap.addView(yourAppsRv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.bottomMargin = Math.round(screenH * 0.040f);
        parent.addView(dockWrap, dLp);
    }

    private void moveZenIndicatorTo(View focusedItem) {
        if (zenFocusIndicator == null || zenTrackContainer == null || focusedItem == null) return;
        zenTrackContainer.post(() -> {
            int[] itemLoc = new int[2];
            int[] trackLoc = new int[2];
            focusedItem.getLocationOnScreen(itemLoc);
            zenTrackContainer.getLocationOnScreen(trackLoc);
            float centerX = (itemLoc[0] - trackLoc[0]) + focusedItem.getWidth() * 0.5f;
            float targetX = centerX - zenFocusIndicator.getWidth() * 0.5f;
            float maxX = Math.max(0f, zenTrackContainer.getWidth() - zenFocusIndicator.getWidth());
            targetX = Math.max(0f, Math.min(maxX, targetX));
            zenFocusIndicator.animate().translationX(targetX).setDuration(170)
                    .setInterpolator(smoothOut).start();
        });
    }

    // --- YOUR APPS ROW (Cinema = 7 cards, HomeOS = 6 wider cards matching Pic 1!) ---
    private void buildYourAppsSection(LinearLayout parent, int contentW, String style) {
        boolean isHomeOs = LauncherPrefs.STYLE_HOMEOS.equals(style);

        LinearLayout appsSec = new LinearLayout(this);
        yourAppsSection = appsSec;
        appsSec.setOrientation(LinearLayout.VERTICAL);
        appsSec.setClipChildren(false);
        appsSec.setClipToPadding(false);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.addView(makeSectionHeading("Your apps"));
        hdr.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        if (isHomeOs) {
            TextView rightTag = new TextView(this);
            rightTag.setText("Installed on your TV");
            rightTag.setTextColor(0x88B8C6DC);
            rightTag.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0165f);
            hdr.addView(rightTag);
        }
        appsSec.addView(hdr);

        int cols = isHomeOs ? 6 : 7;
        int appGap = Math.round(screenW * (isHomeOs ? 0.015f : 0.013f));
        int appCardW = (contentW - (cols - 1) * appGap) / cols;
        int appCardH = Math.round(appCardW * (isHomeOs ? 0.63f : 0.59f));

        yourAppsRv = makeHorizontalRow();
        yourAppsAdapter = new TileAdapter(appCardW, appCardH, appGap, false, yourAppsRv, appsSec, false);
        yourAppsRv.setAdapter(yourAppsAdapter);
        LinearLayout.LayoutParams appsRvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        appsRvLp.topMargin = Math.round(screenH * 0.009f);
        appsSec.addView(yourAppsRv, appsRvLp);

        LinearLayout.LayoutParams appsSecLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        appsSecLp.bottomMargin = Math.round(screenH * 0.022f);
        parent.addView(appsSec, appsSecLp);
    }

    // --- FEATURED SUGGESTIONS ROW (Respects User Add/Remove Suggestions Preference!) ---
    private void buildFeaturedSuggestionsSection(LinearLayout parent, int contentW) {
        trendingSectionContainer = new LinearLayout(this);
        trendingSectionContainer.setOrientation(LinearLayout.VERTICAL);
        trendingSectionContainer.setClipChildren(false);
        trendingSectionContainer.setClipToPadding(false);

        LinearLayout trendHdr = new LinearLayout(this);
        trendHdr.setOrientation(LinearLayout.HORIZONTAL);
        trendHdr.setGravity(Gravity.CENTER_VERTICAL);
        trendingHeading = makeSectionHeading("Featured  •  Trending Movies");
        trendHdr.addView(trendingHeading);
        trendingSectionContainer.addView(trendHdr);

        int trendGap = Math.round(screenW * 0.014f);
        int trendCardW = (contentW - 4 * trendGap) / 5;
        int trendCardH = Math.round(trendCardW * 0.57f);

        trendingRv = makeHorizontalRow();
        trendingAdapter = new HighlightRowAdapter(trendCardW, trendCardH, trendGap, trendingRv, trendingSectionContainer);
        trendingRv.setAdapter(trendingAdapter);
        LinearLayout.LayoutParams trRvLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trRvLp.topMargin = Math.round(screenH * 0.008f);
        trendingSectionContainer.addView(trendingRv, trRvLp);

        LinearLayout.LayoutParams trSecLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trSecLp.bottomMargin = Math.round(screenH * 0.026f);
        parent.addView(trendingSectionContainer, trSecLp);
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

        cwFilterBar = new LinearLayout(this);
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

        parent.addView(cwSectionContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    // --- ONLINE UPDATES FOOTER BAR (Below Home Content in All 3 Styles) ---
    private void buildHomeUpdateFooterSection(LinearLayout parent) {
        homeUpdateFooter = new LinearLayout(this);
        homeUpdateFooter.setOrientation(LinearLayout.HORIZONTAL);
        homeUpdateFooter.setGravity(Gravity.CENTER_VERTICAL);
        homeUpdateFooter.setClipChildren(false);
        homeUpdateFooter.setClipToPadding(false);

        int padX = Math.round(screenW * 0.020f);
        int padY = Math.round(screenH * 0.018f);
        homeUpdateFooter.setPadding(padX, padY, padX, padY);

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(0xC8121B2E);
        cardBg.setCornerRadius(screenH * 0.018f);
        cardBg.setStroke(Math.max(1, Math.round(screenH * 0.0018f)), 0x2AFFFFFF);
        homeUpdateFooter.setBackground(cardBg);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);

        String verName = UpdateManager.getInstalledVersionName(this, getPackageName());
        TextView title = new TextView(this);
        title.setText("System Updates  •  MN TV v" + (verName != null ? verName : "3.4"));
        title.setTextColor(Color.WHITE);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0205f);
        infoCol.addView(title);

        homeUpdateStatusText = new TextView(this);
        homeUpdateStatusText.setText(lastOtaStatusText);
        homeUpdateStatusText.setTextColor(0xFFAFC0DC);
        homeUpdateStatusText.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0165f);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = Math.round(screenH * 0.004f);
        infoCol.addView(homeUpdateStatusText, stLp);

        homeUpdateFooter.addView(infoCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView checkBtn = new TextView(this);
        checkBtn.setText("Check for Updates");
        checkBtn.setTextColor(0xFF0A101E);
        checkBtn.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        checkBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0195f);
        checkBtn.setGravity(Gravity.CENTER);
        int bPadX = Math.round(screenW * 0.018f);
        int bPadY = Math.round(screenH * 0.011f);
        checkBtn.setPadding(bPadX, bPadY, bPadX, bPadY);
        checkBtn.setFocusable(true);
        checkBtn.setFocusableInTouchMode(true);
        stylePlayButton(checkBtn, false);
        checkBtn.setOnFocusChangeListener((v, hasFocus) -> {
            stylePlayButton(checkBtn, hasFocus);
            animateFocusScale(v, hasFocus, 1.07f);
            if (hasFocus) {
                ambientGlow.animateToColor(0xFF3E6AE1);
                smoothScrollHomeTo(homeUpdateFooter);
            }
        });
        checkBtn.setOnClickListener(v -> runManualUpdateCheck());
        homeUpdateFooter.addView(checkBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams fLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fLp.topMargin = Math.round(screenH * 0.022f);
        parent.addView(homeUpdateFooter, fLp);
    }

    private void runManualUpdateCheck() {
        UpdateManager.checkNow(this, false, this::showFeedback, this::updateOtaStatusText);
    }

    private void updateOtaStatusText(String status) {
        if (status == null || status.isEmpty()) return;
        lastOtaStatusText = status;
        if (homeUpdateStatusText != null) homeUpdateStatusText.setText(status);
        if (settingsUpdateSub != null) settingsUpdateSub.setText(status);
    }

    private void refreshDateAndGreeting() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String greet = (hour < 12) ? "Good morning"
                : (hour < 18) ? "Good afternoon" : "Good evening";
        String name = LauncherPrefs.getProfileName(this);
        Date now = new Date();

        if (homeOsGreetingTitle != null) {
            homeOsGreetingTitle.setText(greet + ".");
        }
        if (homeOsDateUpper != null) {
            homeOsDateUpper.setText(new SimpleDateFormat("EEEE d MMMM", Locale.US)
                    .format(now).toUpperCase(Locale.US));
        }
        if (homeOsDateCardLine != null) {
            homeOsDateCardLine.setText(new SimpleDateFormat("EEE  •  d MMM", Locale.US).format(now));
        }
        if (homeOsBadgeText != null) {
            homeOsBadgeText.setText("Guest".equalsIgnoreCase(name) ? ("MN TV  •  " + greet) : ("Welcome back, " + name));
        }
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
            heroFocused = hasFocus;
            styleWatchButton(btn, hasFocus);
            animateFocusScale(v, hasFocus, 1.08f);
            if (hasFocus) {
                ambientGlow.animateToColor(0xFF7D6538);
                smoothScrollHomeTo(heroCardView);
            }
        });
        btn.setOnClickListener(v -> playCurrentHighlight());
        return btn;
    }

    private void styleWatchButton(View v, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.05f);
        d.setColor(focused ? 0xFFFFE19C : 0xFFF7CF79);
        if (focused) d.setStroke(Math.max(2, Math.round(screenH * 0.0036f)), Color.WHITE);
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
        btn.setTextColor(0xFFF0F5FF);
        btn.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        btn.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.020f);
        btn.setGravity(Gravity.CENTER);
        int hPad = Math.round(screenW * 0.016f);
        int vPad = Math.round(screenH * 0.011f);
        btn.setPadding(hPad, vPad, hPad, vPad);
        btn.setFocusable(true);
        btn.setFocusableInTouchMode(true);
        styleOutlineButton(btn, false);
        btn.setOnFocusChangeListener((v, hasFocus) -> {
            if (partOfHero) heroFocused = hasFocus;
            styleOutlineButton(btn, hasFocus);
            animateFocusScale(v, hasFocus, 1.08f);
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
        d.setColor(focused ? 0x55FFFFFF : 0x3310182B);
        d.setStroke(Math.max(2, Math.round(screenH * (focused ? 0.0036f : 0.0020f))),
                focused ? Color.WHITE : 0x77FFFFFF);
        v.setBackground(d);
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
            heroFocused = hasFocus;
            styleHeroArrow(iv, hasFocus);
            animateFocusScale(v, hasFocus, 1.12f);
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
        tv.setTextColor(0xFFF2F5FC);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.023f);
        return tv;
    }

    // STRICTLY LOCKED HORIZONTAL ROW — LEFT/RIGHT NEVER ESCAPES UPWARD!
    private RecyclerView makeHorizontalRow() {
        LockedHorizontalRecyclerView rv = new LockedHorizontalRecyclerView(this);
        int extra = Math.round(screenH * 0.010f);
        rv.setPadding(0, extra, 0, extra);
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
    }

    private void applyHighlightsToViews() {
        renderCurrentHighlight(false);
        if (trendingSectionContainer == null || trendingAdapter == null) return;

        if (!LauncherPrefs.showSuggestionsRow(this)) {
            trendingSectionContainer.setVisibility(View.GONE);
            return;
        }
        List<HighlightsRepository.Highlight> realHl = new ArrayList<>();
        for (HighlightsRepository.Highlight h : highlights) {
            if (!"fallback".equals(h.type)) realHl.add(h);
        }
        if (realHl.isEmpty()) {
            trendingSectionContainer.setVisibility(View.GONE);
        } else {
            trendingSectionContainer.setVisibility(View.VISIBLE);
            trendingHeading.setText("Featured  •  " + lastSourceLabel);
            trendingAdapter.setItems(realHl);
        }
    }

    private void stepHighlight(int delta, boolean userInitiated) {
        if (highlights.isEmpty()) return;
        highlightIndex = (highlightIndex + delta + highlights.size()) % highlights.size();
        renderCurrentHighlight(true);
        if (userInitiated) {
            HighlightsRepository.Highlight cur = highlights.get(highlightIndex);
            showFeedback((highlightIndex + 1) + "/" + highlights.size() + "  •  " + cur.title);
        }
    }

    private void renderCurrentHighlight(boolean animate) {
        if (highlights.isEmpty()) return;
        HighlightsRepository.Highlight h = highlights.get(highlightIndex);

        // HomeOS subtle interactive featured pick pill
        if (homeOsPickPill != null) {
            if (LauncherPrefs.showHeroSuggestions(this) && !"fallback".equals(h.type)) {
                String meta = (h.metaLine != null && !h.metaLine.isEmpty()) ? ("  •  " + h.metaLine) : "";
                homeOsPickPill.setText("▶  Featured: " + h.title + meta);
                homeOsPickPill.setVisibility(View.VISIBLE);
            } else {
                homeOsPickPill.setVisibility(View.GONE);
            }
        }

        if (heroTitle == null || heroSourcePill == null) return;

        Runnable applyText = () -> {
            heroSourcePill.setText("★ " + h.badge + "  ▾");
            heroTitle.setText(h.title);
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
                heroYearText.setText(hasYear ? h.year : "");
                heroRuntimeText.setVisibility(hasRun ? View.VISIBLE : View.GONE);
                heroRuntimeText.setText(hasRun ? h.runtime : "");
                heroRatingText.setVisibility(hasRate ? View.VISIBLE : View.GONE);
                heroRatingText.setText(hasRate ? h.imdbRating : "");
                heroImdbBadge.setVisibility(hasRate ? View.VISIBLE : View.GONE);
                heroGenresText.setVisibility(hasGen ? View.VISIBLE : View.GONE);
                heroGenresText.setText(hasGen ? h.genresLine : "");

                heroMetaRow.setVisibility((hasYear || hasRun || hasRate || hasGen)
                        ? View.VISIBLE : View.GONE);
            }
            heroSubtitle.setText(h.description);

            String selectedSrc = HighlightsRepository.getSelectedSource(this);
            if (HighlightsRepository.SRC_SMARTTUBE_TRAILERS.equals(selectedSrc)) {
                heroPlayText.setText("Trailer");
                if (heroTrailerBtn != null) heroTrailerBtn.setVisibility(View.GONE);
            } else if ("continue".equals(h.type)) {
                heroPlayText.setText("Resume");
                if (heroTrailerBtn != null) heroTrailerBtn.setVisibility(View.GONE);
            } else {
                heroPlayText.setText("Watch");
                if (heroTrailerBtn != null) {
                    heroTrailerBtn.setVisibility((h.trailerYtId != null && !h.trailerYtId.isEmpty())
                            ? View.VISIBLE : View.GONE);
                }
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

        // Load official transparent movie title logo PNG (falls back cleanly to bold title text)
        if (heroLogoImage != null && h.logoUrl != null && !h.logoUrl.isEmpty()) {
            ImageLoader.loadFileOrUrl(null, h.logoUrl, null, 720, 220, logoBmp -> {
                if (heroLogoImage == null || highlights.isEmpty()
                        || !loadId.equals(highlights.get(highlightIndex).id)) return;
                if (logoBmp != null) {
                    heroLogoImage.setImageBitmap(logoBmp);
                    heroLogoImage.setVisibility(View.VISIBLE);
                    heroTitle.setVisibility(View.GONE);
                }
            });
        }

        // Load crisp full-HD 1920px hero backdrop with top-weighted framing (never crops heads!)
        boolean hasImg = (h.thumbPath != null && !h.thumbPath.isEmpty())
                || (h.backgroundUrl != null && !h.backgroundUrl.isEmpty())
                || (h.posterUrl != null && !h.posterUrl.isEmpty());
        if (heroBackdropImage != null && hasImg) {
            ImageLoader.loadFileOrUrl(h.thumbPath, h.backgroundUrl, h.posterUrl,
                    screenW, Math.round(screenH * 0.65f), bmp -> {
                if (heroBackdropImage == null || highlights.isEmpty()
                        || !loadId.equals(highlights.get(highlightIndex).id)) return;
                if (bmp != null) {
                    heroBackdropBitmap = bmp;
                    heroBackdropImage.setImageBitmap(bmp);
                    applyHeroBackdropMatrix(bmp);
                    heroBackdropImage.setAlpha(0f);
                    heroBackdropImage.animate().alpha(1.0f)
                            .setDuration(360).setInterpolator(smoothOut).start();
                } else {
                    heroBackdropBitmap = null;
                    heroBackdropImage.animate().alpha(0f).setDuration(200).start();
                }
            });
        } else if (heroBackdropImage != null) {
            heroBackdropBitmap = null;
            heroBackdropImage.animate().alpha(0f).setDuration(200).start();
        }
    }

    private void rebuildHeroDots() {
        if (heroDotsRow == null) return;
        heroDotsRow.removeAllViews();
        int count = Math.min(highlights.size(), 10);
        if (count <= 1) return;
        int barH = Math.max(4, Math.round(screenH * 0.0052f));
        int activeW = Math.round(screenW * 0.020f);
        int idleW = Math.round(screenW * 0.011f);
        int gap = Math.round(screenW * 0.0035f);
        for (int i = 0; i < count; i++) {
            boolean active = (i == (highlightIndex % count));
            View bar = new View(this);
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(barH);
            bg.setColor(active ? 0xFFFFFFFF : 0x52FFFFFF);
            bar.setBackground(bg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    active ? activeW : idleW, barH);
            if (i > 0) lp.setMarginStart(gap);
            heroDotsRow.addView(bar, lp);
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

    private void openHighlight(HighlightsRepository.Highlight h) {
        if (h == null) return;
        String src = HighlightsRepository.getSelectedSource(this);

        if (HighlightsRepository.SRC_SMARTTUBE_TRAILERS.equals(src)
                && h.trailerYtId != null && !h.trailerYtId.isEmpty()) {
            openTrailer(h);
            return;
        }

        if ("com.stremio.one".equals(h.targetPackage)
                && h.stremioUri != null && h.stremioUri.startsWith("stremio://")) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(h.stremioUri));
                i.setPackage("com.stremio.one");
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                AppCatalog.recordLaunch(this, "com.stremio.one");
                startActivity(i);
                showFeedback("Opening " + h.title + " in Stremio");
                return;
            } catch (RuntimeException ignored) {
            }
        }

        if (h.stremioUri != null && !h.stremioUri.isEmpty()) {
            try {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(h.stremioUri));
                if (h.targetPackage != null && !h.targetPackage.isEmpty()) i.setPackage(h.targetPackage);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                showFeedback("Resuming " + h.title);
                return;
            } catch (RuntimeException ignored) {
            }
        }

        if (h.targetPackage != null && !h.targetPackage.isEmpty() && isPackageInstalled(h.targetPackage)) {
            launchPackage(h.targetPackage, h.title);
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

        AlertDialog.Builder b = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(h.title)
                .setMessage(body.toString())
                .setPositiveButton("Play / Open", (d, w) -> openHighlight(h))
                .setNegativeButton("Add to Continue", (d, w) -> {
                    String pkg = (h.targetPackage != null && !h.targetPackage.isEmpty())
                            ? h.targetPackage : "com.stremio.one";
                    ContinueWatchingStore.upsert(this, new ContinueWatchingStore.Item(
                            ContinueWatchingStore.makeId(pkg, h.title),
                            pkg, AppCatalog.resolveAppName(this, pkg),
                            h.title, h.metaLine, 0L, 0L, 0.15f,
                            h.thumbPath, h.backgroundUrl, h.stremioUri, System.currentTimeMillis()));
                    showFeedback("Added " + h.title + " to Continue watching");
                });
        if (h.trailerYtId != null && !h.trailerYtId.isEmpty()) {
            b.setNeutralButton("Watch Trailer", (d, w) -> openTrailer(h));
        } else {
            b.setNeutralButton("Switch Source", (d, w) -> showHighlightSourcePicker());
        }
        b.show();
    }

    // =========================================================================
    // CONTINUE WATCHING (ONLY SHOWN WHEN AN APP ACTUALLY HAS AN UNFINISHED VIDEO!)
    // =========================================================================
    private void reloadAppsAndContinueWatching() {
        allApps = AppCatalog.loadAllApps(this);
        yourAppsRow = AppCatalog.buildYourAppsRow(this, allApps);

        if (yourAppsAdapter != null) yourAppsAdapter.setItems(yourAppsRow);
        if (allAppsAdapter != null) allAppsAdapter.setItems(allApps);
        refreshContinueWatchingViews();
    }

    private void refreshContinueWatchingViews() {
        if (cwSectionContainer == null) return;
        List<ContinueWatchingStore.Item> allCw = ContinueWatchingStore.getAll(this);

        if (allCw.isEmpty()) {
            selectedCwFilter = "all";
            cwSectionContainer.setVisibility(View.GONE);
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

        cwFilterBar.removeAllViews();
        addCwChip("all", "All");
        for (Map.Entry<String, String> e : activeApps.entrySet()) {
            addCwChip(e.getKey(), e.getValue());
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
    // APPS TAB (Full Grid)
    // =========================================================================
    private LinearLayout buildAppsTabView() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);
        wrap.setPadding(outerPad, Math.round(screenH * 0.012f), outerPad, Math.round(screenH * 0.020f));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(makeSectionHeading("All installed apps"));

        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = Math.round(screenH * 0.018f);
        wrap.addView(header, hLp);

        int cols = 5;
        int contentW = screenW - 2 * outerPad;
        int gap = Math.round(screenW * 0.016f);
        int cardW = (contentW - (cols - 1) * gap) / cols;
        int cardH = Math.round(cardW * 0.58f);

        allAppsGridRv = new RecyclerView(this);
        allAppsGridRv.setLayoutManager(new GridLayoutManager(this, cols));
        allAppsGridRv.setClipChildren(false);
        allAppsGridRv.setClipToPadding(false);
        allAppsGridRv.setItemAnimator(null);
        allAppsAdapter = new TileAdapter(cardW, cardH, gap, true, allAppsGridRv, null, false);
        allAppsGridRv.setAdapter(allAppsAdapter);

        wrap.addView(allAppsGridRv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        return wrap;
    }

    // =========================================================================
    // LIBRARY TAB: ONLY APPS WITH ACTIVE UNFINISHED VIDEOS
    // =========================================================================
    private ScrollView buildLibraryTabView() {
        ScrollView scroll = new ScrollView(this);
        scroll.setClipChildren(false);
        scroll.setClipToPadding(false);

        libraryRowsContainer = new LinearLayout(this);
        libraryRowsContainer.setOrientation(LinearLayout.VERTICAL);
        libraryRowsContainer.setClipChildren(false);
        libraryRowsContainer.setClipToPadding(false);
        libraryRowsContainer.setPadding(outerPad, Math.round(screenH * 0.014f),
                outerPad, Math.round(screenH * 0.045f));

        scroll.addView(libraryRowsContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void rebuildLibraryPerAppRows() {
        if (libraryRowsContainer == null) return;
        libraryRowsContainer.removeAllViews();

        List<ContinueWatchingStore.Item> allCw = ContinueWatchingStore.getAll(this);

        TextView pageTitle = makeSectionHeading("Continue watching");
        LinearLayout.LayoutParams ptLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ptLp.bottomMargin = Math.round(screenH * 0.014f);
        libraryRowsContainer.addView(pageTitle, ptLp);

        if (allCw.isEmpty()) {
            LinearLayout emptyCard = new LinearLayout(this);
            emptyCard.setOrientation(LinearLayout.VERTICAL);
            int pad = Math.round(screenW * 0.026f);
            emptyCard.setPadding(pad, Math.round(screenH * 0.032f), pad, Math.round(screenH * 0.032f));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xD8131B2E);
            bg.setCornerRadius(screenH * 0.022f);
            bg.setStroke(2, 0x26FFFFFF);
            emptyCard.setBackground(bg);

            TextView t = new TextView(this);
            t.setText("No unfinished movies or videos yet");
            t.setTextColor(Color.WHITE);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.026f);
            emptyCard.addView(t);

            TextView sub = new TextView(this);
            sub.setText("Start watching a movie or video in any media app installed on your TV. When you pause or exit before finishing, it automatically appears here grouped by app.");
            sub.setTextColor(0xFFB5C2DC);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.019f);
            sub.setLineSpacing(0f, 1.25f);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                    Math.round(screenW * 0.65f), ViewGroup.LayoutParams.WRAP_CONTENT);
            sLp.topMargin = Math.round(screenH * 0.010f);
            sLp.bottomMargin = Math.round(screenH * 0.024f);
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
            return;
        }

        Map<String, List<ContinueWatchingStore.Item>> byApp = new LinkedHashMap<>();
        for (ContinueWatchingStore.Item it : allCw) {
            List<ContinueWatchingStore.Item> bucket = byApp.get(it.packageName);
            if (bucket == null) {
                bucket = new ArrayList<>();
                byApp.put(it.packageName, bucket);
            }
            bucket.add(it);
        }

        int contentW = screenW - 2 * outerPad;
        int gap = Math.round(screenW * 0.014f);
        int cardW = (contentW - 4 * gap) / 5;
        int cardH = Math.round(cardW * 0.56f);

        for (Map.Entry<String, List<ContinueWatchingStore.Item>> entry : byApp.entrySet()) {
            List<ContinueWatchingStore.Item> items = entry.getValue();
            String appName = items.get(0).appName;

            TextView rTitle = new TextView(this);
            rTitle.setText(appName + "  •  " + items.size()
                    + (items.size() == 1 ? " video" : " videos"));
            rTitle.setTextColor(Color.WHITE);
            rTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            rTitle.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.021f);
            LinearLayout.LayoutParams rhLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rhLp.topMargin = Math.round(screenH * 0.008f);
            rhLp.bottomMargin = Math.round(screenH * 0.008f);
            libraryRowsContainer.addView(rTitle, rhLp);

            RecyclerView rv = makeHorizontalRow();
            ContinueAdapter adapter = new ContinueAdapter(cardW, cardH, gap, rv, null);
            adapter.setItems(items);
            rv.setAdapter(adapter);

            LinearLayout.LayoutParams rvLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rvLp.bottomMargin = Math.round(screenH * 0.020f);
            libraryRowsContainer.addView(rv, rvLp);
        }
    }

    // =========================================================================
    // SETTINGS TAB (Beside Library) — LAUNCHER CUSTOMIZATION & SUGGESTIONS HUB
    // =========================================================================
    private ScrollView buildSettingsTabView() {
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setClipChildren(false);
        wrap.setClipToPadding(false);
        wrap.setPadding(outerPad, Math.round(screenH * 0.010f), outerPad, Math.round(screenH * 0.036f));

        int gap = Math.round(screenW * 0.013f);
        int cardW = (screenW - 2 * outerPad - 3 * gap) / 4;
        int cardH = Math.round(screenH * 0.145f);

        // --- SECTION 1: LAUNCHER CUSTOMIZATION ---
        TextView sec1 = makeSectionHeading("Launcher Customization");
        LinearLayout.LayoutParams s1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        s1Lp.bottomMargin = Math.round(screenH * 0.012f);
        wrap.addView(sec1, s1Lp);

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setClipChildren(false);

        TextView[] styleRef = new TextView[1];
        row1.addView(makeSettingsActionCard("Launcher Style", "MN TV Cinema",
                0xD81D3158, cardW, cardH, gap, styleRef, this::showLauncherStylePicker));
        settingsStyleSub = styleRef[0];

        TextView[] iconRef = new TextView[1];
        row1.addView(makeSettingsActionCard("Icon Style", "Brand Cards",
                0xD8292452, cardW, cardH, gap, iconRef, this::showIconStylePicker));
        settingsIconSub = iconRef[0];

        TextView[] bgRef = new TextView[1];
        row1.addView(makeSettingsActionCard("Backdrop & Art", "Dynamic Glow",
                0xD8183747, cardW, cardH, gap, bgRef, this::showBackdropPicker));
        settingsBackdropSub = bgRef[0];

        TextView[] profRef = new TextView[1];
        row1.addView(makeSettingsActionCard("Profile & Sign-In", "Guest  •  Icon & Google",
                0xD8242E44, cardW, cardH, 0, profRef, this::showProfileDialog));
        settingsProfileSub = profRef[0];

        LinearLayout.LayoutParams r1Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r1Lp.bottomMargin = Math.round(screenH * 0.022f);
        wrap.addView(row1, r1Lp);

        // --- SECTION 2: SUGGESTIONS & CONTENT PREFERENCES ---
        TextView sec2 = makeSectionHeading("Suggestions & Preferences");
        LinearLayout.LayoutParams s2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        s2Lp.bottomMargin = Math.round(screenH * 0.012f);
        wrap.addView(sec2, s2Lp);

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setClipChildren(false);

        TextView[] sugRowRef = new TextView[1];
        row2.addView(makeSettingsActionCard("Featured Suggestions", "Shown on Home",
                0xD81C3A4E, cardW, cardH, gap, sugRowRef, () -> {
                    boolean next = !LauncherPrefs.showSuggestionsRow(this);
                    LauncherPrefs.setShowSuggestionsRow(this, next);
                    applyHighlightsToViews();
                    refreshSettingsSummary();
                    showFeedback(next ? "Featured suggestions added to Home" : "Featured suggestions removed from Home");
                }));
        settingsSuggestRowSub = sugRowRef[0];

        TextView[] heroSugRef = new TextView[1];
        row2.addView(makeSettingsActionCard("Hero Suggestions", "Shown in top banner",
                0xD82B2B54, cardW, cardH, gap, heroSugRef, () -> {
                    boolean next = !LauncherPrefs.showHeroSuggestions(this);
                    LauncherPrefs.setShowHeroSuggestions(this, next);
                    applyStyleAndRebuild(true, next ? "Hero suggestions enabled" : "Hero suggestions hidden");
                }));
        settingsHeroSuggestSub = heroSugRef[0];

        TextView[] hlRef = new TextView[1];
        row2.addView(makeSettingsActionCard("Suggestion Source", "Stremio Movies",
                0xD821345C, cardW, cardH, gap, hlRef, this::showHighlightSourcePicker));
        settingsHighlightSubtitle = hlRef[0];

        TextView[] rotRef = new TextView[1];
        row2.addView(makeSettingsActionCard("Auto-Rotate", "On (every 14s)",
                0xD81C363C, cardW, cardH, 0, rotRef, () -> {
                    boolean next = !HighlightsRepository.isAutoRotate(this);
                    HighlightsRepository.setAutoRotate(this, next);
                    refreshSettingsSummary();
                    showFeedback("Auto-rotate " + (next ? "enabled" : "paused"));
                }));
        settingsRotateSubtitle = rotRef[0];

        LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2Lp.bottomMargin = Math.round(screenH * 0.022f);
        wrap.addView(row2, r2Lp);

        // --- SECTION 3: ACTIONS & DEVICE SHORTCUTS ---
        LinearLayout row3 = new LinearLayout(this);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        row3.setClipChildren(false);

        row3.addView(makeSettingsActionCard("Refresh Suggestions", "Reload movies & posters now",
                0xD8242D45, cardW, cardH, gap, null, () -> {
                    showFeedback("Refreshing live movies & posters...");
                    loadHighlights(true);
                }));
        row3.addView(makeSettingsActionCard("Device Settings & Apps", "TV Settings, Wi-Fi, Display & Apps",
                0xD81E2B42, cardW, cardH, gap, null, this::showDeviceSettingsDialog));
        row3.addView(makeSettingsActionCard("Open CleanFrame", "Launch your backup gallery home",
                0xD8312338, cardW, cardH, gap, null, this::openCleanFrame));
        row3.addView(makeSettingsActionCard("Reset Customization", "Restore default style, pins & history",
                0xD8422634, cardW, cardH, 0, null, this::showResetConfirmationDialog));

        LinearLayout.LayoutParams r3Lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r3Lp.bottomMargin = Math.round(screenH * 0.018f);
        wrap.addView(row3, r3Lp);

        int halfW = (screenW - 2 * outerPad - gap) / 2;
        int utilH = Math.round(screenH * 0.118f);
        LinearLayout row4 = new LinearLayout(this);
        row4.setOrientation(LinearLayout.HORIZONTAL);
        row4.setClipChildren(false);
        TextView[] updRef = new TextView[1];
        row4.addView(makeSettingsActionCard("Check for Updates",
                lastOtaStatusText,
                0xD81B3850, halfW, utilH, gap, updRef,
                this::runManualUpdateCheck));
        settingsUpdateSub = updRef[0];
        row4.addView(makeSettingsActionCard("System Overview & Free RAM",
                "Inspect device model, real available memory, storage & version",
                0xD81D273B, halfW, utilH, 0, null, this::showSystemInfoDialog));
        wrap.addView(row4);

        settingsSystemSummary = new TextView(this);
        settingsSystemSummary.setTextColor(0xFFC8D3E8);
        settingsSystemSummary.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0185f);
        settingsSystemSummary.setLineSpacing(0f, 1.32f);
        int pad = Math.round(screenW * 0.018f);
        settingsSystemSummary.setPadding(pad, Math.round(screenH * 0.016f), pad, Math.round(screenH * 0.016f));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xD8131B2E);
        bg.setCornerRadius(screenH * 0.018f);
        bg.setStroke(2, 0x22FFFFFF);
        settingsSystemSummary.setBackground(bg);
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sLp.topMargin = Math.round(screenH * 0.020f);
        wrap.addView(settingsSystemSummary, sLp);

        scroll.addView(wrap, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refreshSettingsSummary();
        return scroll;
    }

    private View makeSettingsActionCard(String title, String desc, int color,
                                        int w, int h, int marginEnd,
                                        TextView[] descOut, Runnable action) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Math.min(Math.round(w * 0.070f), Math.round(screenW * 0.018f));
        card.setPadding(pad, Math.round(h * 0.14f), pad, Math.round(h * 0.14f));
        card.setFocusable(true);
        card.setFocusableInTouchMode(true);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextColor(Color.WHITE);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.021f);
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
        card.addView(t);

        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextColor(0xFFB8C4DC);
        d.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0155f);
        d.setMaxLines(2);
        d.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dLp.topMargin = Math.round(screenH * 0.006f);
        card.addView(d, dLp);
        if (descOut != null && descOut.length > 0) descOut[0] = d;

        styleSettingsCard(card, color, false);
        card.setOnFocusChangeListener((v, hasFocus) -> {
            styleSettingsCard(card, color, hasFocus);
            animateFocusScale(v, hasFocus, 1.05f);
            if (hasFocus) ambientGlow.animateToColor(color);
        });
        card.setOnClickListener(v -> action.run());

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
        lp.setMarginEnd(marginEnd);
        card.setLayoutParams(lp);
        return card;
    }

    private void styleSettingsCard(View v, int fillColor, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.018f);
        d.setColor(fillColor);
        d.setStroke(Math.max(2, Math.round(screenH * (focused ? 0.004f : 0.0018f))),
                focused ? Color.WHITE : 0x26FFFFFF);
        v.setBackground(d);
    }

    private void refreshSettingsSummary() {
        if (settingsStyleSub != null) {
            settingsStyleSub.setText("Active: " + LauncherPrefs.launcherStyleName(LauncherPrefs.getLauncherStyle(this)));
        }
        if (settingsIconSub != null) {
            settingsIconSub.setText("Active: " + LauncherPrefs.iconStyleName(LauncherPrefs.getIconStyle(this)));
        }
        if (settingsBackdropSub != null) {
            settingsBackdropSub.setText("Active: " + LauncherPrefs.backdropName(LauncherPrefs.getBackdrop(this)));
        }
        if (settingsProfileSub != null) {
            settingsProfileSub.setText(LauncherPrefs.getProfileName(this) + "  •  Avatar & Google Sign-In");
        }
        if (settingsSuggestRowSub != null) {
            settingsSuggestRowSub.setText(LauncherPrefs.showSuggestionsRow(this)
                    ? "Shown on Home (click to remove)"
                    : "Hidden from Home (click to add)");
        }
        if (settingsHeroSuggestSub != null) {
            settingsHeroSuggestSub.setText(LauncherPrefs.showHeroSuggestions(this)
                    ? "Shown in Hero (click to hide)"
                    : "Hidden — clean personal greeting");
        }
        if (settingsHighlightSubtitle != null) {
            String name = HighlightsRepository.getSourceDisplayName(
                    this, HighlightsRepository.getSelectedSource(this));
            settingsHighlightSubtitle.setText("Active: " + name);
        }
        if (settingsRotateSubtitle != null) {
            settingsRotateSubtitle.setText(HighlightsRepository.isAutoRotate(this)
                    ? "On (rotates every 14s when idle)"
                    : "Paused (manual ◀ / ▶ only)");
        }
        if (settingsSystemSummary != null) {
            settingsSystemSummary.setText(buildSystemSummary());
        }
    }

    // =========================================================================
    // CUSTOMIZATION PICKERS (Launcher Style, Icon Style, Backdrop, Profile)
    // =========================================================================
    private void showLauncherStylePicker() {
        String[] keys = {
                LauncherPrefs.STYLE_CINEMA,
                LauncherPrefs.STYLE_HOMEOS,
                LauncherPrefs.STYLE_ZEN
        };
        String[] labels = {
                "MN TV Cinema\nHero movie banner + Your apps + Featured + Continue watching",
                "HomeOS Editorial\nNordic fjord mountain dusk, centered glass tabs, bold greeting & 6 dark-glass tiles",
                "Zen Minimal\nRed Fuji art backdrop, minimal clock, sliding hairline & glowing white circle dock"
        };
        String cur = LauncherPrefs.getLauncherStyle(this);
        int checked = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(cur)) checked = i;

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Choose Launcher Style")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    String chosen = keys[which];
                    LauncherPrefs.setLauncherStyle(this, chosen);
                    // Apply each style's signature matching backdrop & icon style automatically
                    if (LauncherPrefs.STYLE_HOMEOS.equals(chosen)) {
                        LauncherPrefs.setBackdrop(this, LauncherPrefs.BG_NORDIC);
                        LauncherPrefs.setIconStyle(this, LauncherPrefs.ICON_DARK_GLASS);
                    } else if (LauncherPrefs.STYLE_ZEN.equals(chosen)) {
                        LauncherPrefs.setBackdrop(this, LauncherPrefs.BG_ZEN_ART);
                        LauncherPrefs.setIconStyle(this, LauncherPrefs.ICON_MINIMAL);
                    } else {
                        LauncherPrefs.setBackdrop(this, LauncherPrefs.BG_DYNAMIC);
                        LauncherPrefs.setIconStyle(this, LauncherPrefs.ICON_BRAND);
                    }
                    dialog.dismiss();
                    applyStyleAndRebuild(false, "Switched to " + LauncherPrefs.launcherStyleName(chosen));
                })
                .setNegativeButton("Cancel", null)
                .show();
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
                "Dark Glass — Sleek obsidian glass tiles (HomeOS style)",
                "Zen Spotlight — Floating icons popping into a white circle (Zen style)",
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
                LauncherPrefs.BG_DYNAMIC,
                LauncherPrefs.BG_NORDIC,
                LauncherPrefs.BG_ZEN_ART,
                LauncherPrefs.BG_OLED
        };
        String[] labels = {
                "Dynamic Glow — Shifts smoothly with focused app color",
                "Nordic Mountains — Misty alpine fjord at golden dusk",
                "Red Fuji Art — Woodblock clouds & terracotta mountain",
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
    // TOP-RIGHT DEVICE SETTINGS DIALOG (Universal TV System Controls)
    // =========================================================================
    private void showDeviceSettingsDialog() {
        List<String> labels = new ArrayList<>();
        List<Runnable> runners = new ArrayList<>();

        labels.add("Android TV System Settings");
        runners.add(this::openTvSettings);

        labels.add("Wi-Fi & Network Settings");
        runners.add(this::openWifiSettings);

        labels.add("Display & Sound Settings");
        runners.add(this::openDisplaySettings);

        labels.add("Manage Installed Apps & Storage");
        runners.add(this::openManageApps);

        if (isPackageInstalled("com.android.vending")) {
            labels.add("Open Google Play Store");
            runners.add(() -> launchPackage("com.android.vending", "Google Play Store"));
        }

        labels.add("Check for Online Updates");
        runners.add(this::runManualUpdateCheck);

        labels.add("System Overview & Free RAM");
        runners.add(this::showSystemInfoDialog);

        if (isPackageInstalled("com.cleanframe.tv")) {
            labels.add("Open CleanFrame (Backup Launcher)");
            runners.add(this::openCleanFrame);
        }

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Device Settings")
                .setItems(labels.toArray(new String[0]), (d, which) -> runners.get(which).run())
                .setNegativeButton("Close", null)
                .show();
    }

    // =========================================================================
    // PROFILE DIALOG (Non-Orange! Sign-In + Change Profile Icon Picture + Color)
    // =========================================================================
    private void showProfileDialog() {
        String name = LauncherPrefs.getProfileName(this);
        String[] actions = {
                "Sign in to Google Account",
                "Change Profile Name (" + name + ")",
                "Change Profile Icon Picture",
                "Change Profile Badge Color",
                "Customize Launcher & Suggestions"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("MN TV  •  " + name)
                .setItems(actions, (d, which) -> {
                    switch (which) {
                        case 0: openGoogleAccountSignIn(); break;
                        case 1: showEditProfileNameDialog(); break;
                        case 2: showAvatarPicturePicker(); break;
                        case 3: showAvatarColorPicker(); break;
                        case 4: selectTab(TAB_SETTINGS, true); break;
                    }
                })
                .setNegativeButton("Close", null)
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

    private void showAvatarPicturePicker() {
        String[] keys = {
                LauncherPrefs.AVATAR_PERSON,
                LauncherPrefs.AVATAR_STAR,
                LauncherPrefs.AVATAR_FILM,
                LauncherPrefs.AVATAR_TV,
                LauncherPrefs.AVATAR_CROWN,
                LauncherPrefs.AVATAR_INITIAL
        };
        String[] labels = {
                "Guest Silhouette",
                "Star Emblem",
                "Cinema Film",
                "Smart TV Screen",
                "VIP Crown",
                "Profile Initial Letter (" + LauncherPrefs.getProfileName(this).substring(0, 1).toUpperCase(Locale.US) + ")"
        };
        String cur = LauncherPrefs.getProfileAvatar(this);
        int checked = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(cur)) checked = i;

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Choose Profile Icon Picture")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    LauncherPrefs.setProfileAvatar(this, keys[which]);
                    refreshProfileAvatar();
                    d.dismiss();
                    showFeedback("Profile icon changed to " + labels[which]);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAvatarColorPicker() {
        int[] colors = {
                0xFF1F2A40, // Dark Glass (Default)
                0xFF1D4ED8, // Midnight Blue
                0xFF5B3CE0, // Royal Indigo
                0xFF0E7C66, // Emerald Teal
                0xFF3A4861, // Steel Slate
                0xFF111520  // Pure Obsidian
        };
        String[] names = {
                "Dark Glass (Default)",
                "Midnight Blue",
                "Royal Indigo",
                "Emerald Teal",
                "Steel Slate",
                "Pure Obsidian"
        };
        int cur = LauncherPrefs.getProfileColor(this);
        int checked = 0;
        for (int i = 0; i < colors.length; i++) if (colors[i] == cur) checked = i;

        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Choose Profile Badge Color")
                .setSingleChoiceItems(names, checked, (d, which) -> {
                    LauncherPrefs.setProfileColor(this, colors[which]);
                    refreshProfileAvatar();
                    d.dismiss();
                    showFeedback("Profile badge: " + names[which]);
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
    // INTERACTIVE SEARCH, APP OPTIONS, CONTINUE OPTIONS, RESET
    // =========================================================================
    private void showInteractiveSearchDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(screenW * 0.020f);
        box.setPadding(pad, pad / 2, pad, pad / 2);

        EditText input = new EditText(this);
        input.setHint("Type app, movie, or show name...");
        input.setSingleLine(true);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(0x88FFFFFF);
        box.addView(input);

        LinearLayout resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        ScrollView sv = new ScrollView(this);
        sv.addView(resultsBox);
        box.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.round(screenH * 0.34f)));

        AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Search MN TV")
                .setView(box)
                .setNeutralButton("Voice Search", (d, w) -> launchSystemVoiceSearch())
                .setNegativeButton("Close", null)
                .create();

        Runnable updateResults = () -> {
            resultsBox.removeAllViews();
            String q = input.getText().toString().trim().toLowerCase(Locale.US);
            int added = 0;

            for (AppCatalog.Entry app : allApps) {
                if (q.isEmpty() || app.label.toLowerCase(Locale.US).contains(q)) {
                    TextView row = makeSearchResultRow("App  •  " + app.label);
                    row.setOnClickListener(v -> {
                        dialog.dismiss();
                        launchEntry(app);
                    });
                    resultsBox.addView(row);
                    if (++added >= 10) break;
                }
            }
            for (int i = 0; i < highlights.size(); i++) {
                HighlightsRepository.Highlight h = highlights.get(i);
                if (!q.isEmpty() && h.title.toLowerCase(Locale.US).contains(q)) {
                    final int idx = i;
                    TextView row = makeSearchResultRow("Featured  •  " + h.title);
                    row.setOnClickListener(v -> {
                        dialog.dismiss();
                        highlightIndex = idx;
                        selectTab(TAB_HOME, false);
                        renderCurrentHighlight(true);
                        showHighlightDetailDialog();
                    });
                    resultsBox.addView(row);
                    if (++added >= 15) break;
                }
            }
            for (ContinueWatchingStore.Item cw : ContinueWatchingStore.getAll(this)) {
                if (!q.isEmpty() && cw.title.toLowerCase(Locale.US).contains(q)) {
                    TextView row = makeSearchResultRow("Continue (" + cw.appName + ")  •  " + cw.title);
                    row.setOnClickListener(v -> {
                        dialog.dismiss();
                        resumeContinueItem(cw);
                    });
                    resultsBox.addView(row);
                    if (++added >= 20) break;
                }
            }
            if (q.length() >= 2) {
                ContinueWatchingStore.searchCinemetaAsync(q, hits -> {
                    if (!q.equals(input.getText().toString().trim().toLowerCase(Locale.US))) return;
                    for (ContinueWatchingStore.SearchHit hit : hits) {
                        String kind = "series".equals(hit.type) ? "TV Show" : "Movie";
                        String yr = !hit.year.isEmpty() ? (" (" + hit.year + ")") : "";
                        TextView row = makeSearchResultRow("+ " + kind + "  •  " + hit.name + yr + "  [Open / Add]");
                        row.setOnClickListener(v -> {
                            dialog.dismiss();
                            new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                                    .setTitle(hit.name + yr)
                                    .setPositiveButton("Open in Stremio", (d2, w2) -> {
                                        try {
                                            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(hit.stremioUri));
                                            i.setPackage("com.stremio.one");
                                            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                            startActivity(i);
                                        } catch (RuntimeException ignored) {
                                            launchPackage("com.stremio.one", hit.name);
                                        }
                                    })
                                    .setNeutralButton("Add to Continue Watching", (d2, w2) -> {
                                        ContinueWatchingStore.upsert(this, new ContinueWatchingStore.Item(
                                                ContinueWatchingStore.makeId("com.stremio.one", hit.name),
                                                "com.stremio.one", "Stremio", hit.name,
                                                kind + yr, 0L, 0L, 0.25f,
                                                "", hit.backgroundUrl, hit.stremioUri, System.currentTimeMillis()));
                                        showFeedback("Added " + hit.name + " to Continue watching");
                                    })
                                    .setNegativeButton("Cancel", null)
                                    .show();
                        });
                        resultsBox.addView(row);
                    }
                });
            }
        };

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { updateResults.run(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        updateResults.run();
        dialog.show();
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
                "Move / Sort " + entry.label + " (◀ / ▶)",
                "Move " + entry.label + " to First Position",
                "Sort All Apps (A–Z / Recent / Default)",
                "Open " + entry.label,
                "Use " + entry.label + " for Suggestions",
                "App Info & Permissions"
        };
        new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(entry.label)
                .setItems(options, (d, which) -> {
                    switch (which) {
                        case 0:
                            startSortingMode(entry);
                            break;
                        case 1:
                            AppCatalog.moveAppToFirst(this, allApps, entry.packageName);
                            reloadAppsAndContinueWatching();
                            if (activeTab == TAB_HOME) focusAppInYourApps(entry.packageName);
                            showFeedback("Moved " + entry.label + " to first position");
                            break;
                        case 2:
                            showSortAllAppsDialog();
                            break;
                        case 3:
                            launchEntry(entry);
                            break;
                        case 4:
                            String key = "com.stremio.one".equals(entry.packageName)
                                    ? HighlightsRepository.SRC_STREMIO_MOVIES
                                    : "org.smarttube.stable".equals(entry.packageName)
                                    ? HighlightsRepository.SRC_SMARTTUBE_TRAILERS
                                    : ("app:" + entry.packageName);
                            HighlightsRepository.setSelectedSource(this, key);
                            loadHighlights(false);
                            showFeedback("Suggestions set to " + entry.label);
                            break;
                        case 5:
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
        if (item.deepLinkUri != null && !item.deepLinkUri.isEmpty()) {
            try {
                Intent i = Intent.parseUri(item.deepLinkUri, Intent.URI_INTENT_SCHEME);
                if (item.packageName != null && !item.packageName.isEmpty() && i.getPackage() == null) {
                    i.setPackage(item.packageName);
                }
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                AppCatalog.recordLaunch(this, item.packageName);
                showFeedback("Resuming " + item.title + "...");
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
        try {
            startActivity(new Intent(Settings.ACTION_DISPLAY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) {
            openTvSettings();
        }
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

    private void openCleanFrame() {
        try {
            Intent i = new Intent(Intent.ACTION_MAIN);
            i.setClassName("com.cleanframe.tv", "com.cleanframe.tv.MainActivity");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (RuntimeException e) {
            showFeedback("CleanFrame is not installed");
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
        String styleName = LauncherPrefs.launcherStyleName(LauncherPrefs.getLauncherStyle(this));
        String iconName = LauncherPrefs.iconStyleName(LauncherPrefs.getIconStyle(this));

        String verName = UpdateManager.getInstalledVersionName(this, getPackageName());
        return String.format(Locale.US,
                "MN TV v%s  •  Style: %s (%s)\nDevice: %s (%s)  •  Android %s  •  Network: %s\nMemory: %d MB available / %d MB total  •  Storage: %.1f GB free / %.1f GB\nApps: %d installed  •  Unfinished videos tracked: %d",
                verName != null ? verName : "3.4", styleName, iconName, Build.MODEL, Build.HARDWARE, Build.VERSION.RELEASE,
                isOnline() ? "Online" : "Offline", availMb, totalMb, freeGb, totalGb,
                allApps.size(), cwCount);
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
        float s = focused ? target : 1.0f;
        v.animate().scaleX(s).scaleY(s).setDuration(focused ? 170 : 120)
                .setInterpolator(focused ? focusSpring : smoothOut).start();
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
        private final RecyclerView hostRv;
        private final View scrollSection;
        private List<AppCatalog.Entry> items = new ArrayList<>();

        TileAdapter(int cardW, int cardH, int gap, boolean gridMode,
                    RecyclerView hostRv, View scrollSection, boolean zenDock) {
            this.cardW = cardW;
            this.cardH = cardH;
            this.gap = gap;
            this.gridMode = gridMode;
            this.hostRv = hostRv;
            this.scrollSection = scrollSection;
            this.zenDock = zenDock;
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

            FrameLayout card = new FrameLayout(parent.getContext());
            card.setClipChildren(false);
            item.addView(card, new LinearLayout.LayoutParams(cardW, cardH));

            FrameLayout iconBadge = new FrameLayout(parent.getContext());
            int badgeSz = Math.round(cardH * 0.62f);
            int badgePad = Math.round(badgeSz * 0.14f);
            iconBadge.setPadding(badgePad, badgePad, badgePad, badgePad);
            FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(badgeSz, badgeSz);
            badgeLp.gravity = Gravity.CENTER;

            ImageView iconView = new ImageView(parent.getContext());
            iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconBadge.addView(iconView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            card.addView(iconBadge, badgeLp);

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

            return new VH(item, card, iconBadge, iconView, sortPill, label);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            AppCatalog.Entry entry = items.get(pos);
            String rawStyle = LauncherPrefs.getIconStyle(MainActivity.this);
            // Keep grid labels clean if user chose Zen Spotlight
            String iconStyle = (gridMode && LauncherPrefs.ICON_MINIMAL.equals(rawStyle))
                    ? LauncherPrefs.ICON_DARK_GLASS : rawStyle;

            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (gridMode) {
                lp.rightMargin = gap;
                lp.bottomMargin = Math.round(screenH * 0.022f);
            } else {
                lp.rightMargin = (pos == items.size() - 1) ? 0 : gap;
            }
            h.itemView.setLayoutParams(lp);
            h.label.setText(entry.label);

            // Resize card to square/circle for Circle or Zen Spotlight styles
            boolean circular = LauncherPrefs.ICON_MINIMAL.equals(iconStyle)
                    || LauncherPrefs.ICON_CIRCLE.equals(iconStyle);
            ViewGroup.LayoutParams clp = h.card.getLayoutParams();
            int targetW = circular ? Math.min(cardW, cardH) : cardW;
            if (clp.width != targetW || clp.height != cardH) {
                clp.width = targetW;
                clp.height = cardH;
                h.card.setLayoutParams(clp);
            }

            if (entry.specialIconRes != 0) {
                h.iconView.setImageResource(entry.specialIconRes);
            } else if (entry.icon != null) {
                h.iconView.setImageDrawable(entry.icon);
            } else {
                h.iconView.setImageResource(R.drawable.ic_grid);
            }

            boolean isSorting = (!gridMode && sortingPackage != null
                    && sortingPackage.equals(entry.packageName));
            applyTileVisuals(h, entry, iconStyle, h.itemView.hasFocus() || isSorting, isSorting);
            h.card.setScaleX(isSorting ? 1.10f : (h.itemView.hasFocus() ? (circular ? 1.12f : 1.07f) : 1.0f));
            h.card.setScaleY(isSorting ? 1.10f : (h.itemView.hasFocus() ? (circular ? 1.12f : 1.07f) : 1.0f));
            h.card.setTranslationY(isSorting ? -Math.round(screenH * 0.008f) : 0f);
            h.itemView.setZ(isSorting ? 24f : (h.itemView.hasFocus() ? 16f : 0f));

            h.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                boolean sortingThis = (!gridMode && sortingPackage != null
                        && sortingPackage.equals(entry.packageName));
                applyTileVisuals(h, entry, iconStyle, hasFocus || sortingThis, sortingThis);
                animateFocusScale(h.card, hasFocus || sortingThis,
                        sortingThis ? 1.10f : (circular ? 1.12f : 1.07f));
                h.card.animate().translationY(sortingThis ? -Math.round(screenH * 0.008f) : 0f)
                        .setDuration(140).start();
                h.iconBadge.animate()
                        .scaleX((hasFocus || sortingThis) ? 1.08f : 1.0f)
                        .scaleY((hasFocus || sortingThis) ? 1.08f : 1.0f)
                        .translationY((hasFocus || sortingThis) ? -2f : 0f)
                        .setDuration(170).setInterpolator(hasFocus ? focusSpring : smoothOut).start();
                v.setZ(sortingThis ? 24f : (hasFocus ? 16f : 0f));
                if (hasFocus) {
                    ambientGlow.animateToColor(entry.gradient[0]);
                    if (zenDock) moveZenIndicatorTo(v);
                    if (!gridMode && hostRv != null) {
                        int adapterPos = h.getBindingAdapterPosition();
                        if (adapterPos != RecyclerView.NO_POSITION) hostRv.smoothScrollToPosition(adapterPos);
                    }
                    if (scrollSection != null) smoothScrollHomeTo(scrollSection);
                }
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
                    Math.round(screenH * (isSorting ? 0.0055f : 0.0044f)));

            if (LauncherPrefs.ICON_MINIMAL.equals(iconStyle)) {
                // Pic 2 Zen Spotlight: transparent floating icon -> bright white circle on focus!
                h.iconBadge.setBackground(null);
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
                if (zenDock) {
                    h.label.setAlpha(focused ? 1.0f : 0.0f);
                } else {
                    h.label.setAlpha(1.0f);
                }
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

            if (LauncherPrefs.ICON_DARK_GLASS.equals(iconStyle)) {
                int top = blendColor(0xDC131A28, entry.gradient[0], 0.24f);
                int bot = blendColor(0xDC0B101A, entry.gradient[1], 0.16f);
                GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{top, bot});
                bg.setCornerRadius(screenH * 0.022f);
                bg.setStroke(focused ? focusStrokeWidth : Math.max(1, Math.round(screenH * 0.0016f)),
                        focused ? focusStrokeColor : 0x2EFFFFFF);
                h.card.setBackground(bg);
                h.card.setElevation(focused ? 18f : 4f);

                if (entry.specialIconRes != 0) {
                    h.iconBadge.setBackground(null);
                } else {
                    GradientDrawable padBg = new GradientDrawable();
                    padBg.setColor(0x30FFFFFF);
                    padBg.setCornerRadius(screenH * 0.016f);
                    padBg.setStroke(1, 0x24FFFFFF);
                    h.iconBadge.setBackground(padBg);
                }
                return;
            }

            if (LauncherPrefs.ICON_CIRCLE.equals(iconStyle)) {
                GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, entry.gradient);
                bg.setShape(GradientDrawable.OVAL);
                bg.setStroke(focused ? focusStrokeWidth : Math.max(1, Math.round(screenH * 0.0016f)),
                        focused ? focusStrokeColor : 0x33FFFFFF);
                h.card.setBackground(bg);
                h.card.setElevation(focused ? 16f : 3f);

                if (entry.specialIconRes != 0) {
                    h.iconBadge.setBackground(null);
                } else {
                    GradientDrawable padBg = new GradientDrawable();
                    padBg.setShape(GradientDrawable.OVAL);
                    padBg.setColor(0x45090E1B);
                    h.iconBadge.setBackground(padBg);
                }
                return;
            }

            // Default: Brand Cards (vivid true-to-brand gradient tiles)
            GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, entry.gradient);
            bg.setCornerRadius(screenH * 0.020f);
            bg.setStroke(focused ? focusStrokeWidth : Math.max(1, Math.round(screenH * 0.0014f)),
                    focused ? focusStrokeColor : 0x26FFFFFF);
            h.card.setBackground(bg);
            h.card.setElevation(focused ? 16f : 2f);

            if (entry.specialIconRes != 0) {
                h.iconBadge.setBackground(null);
            } else {
                GradientDrawable padBg = new GradientDrawable();
                padBg.setColor(0x45090E1B);
                padBg.setCornerRadius(screenH * 0.015f);
                padBg.setStroke(Math.max(1, Math.round(screenH * 0.0012f)), 0x2EFFFFFF);
                h.iconBadge.setBackground(padBg);
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final FrameLayout card;
            final FrameLayout iconBadge;
            final ImageView iconView;
            final TextView sortPill;
            final TextView label;

            VH(View itemView, FrameLayout card, FrameLayout iconBadge,
               ImageView iconView, TextView sortPill, TextView label) {
                super(itemView);
                this.card = card;
                this.iconBadge = iconBadge;
                this.iconView = iconView;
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

            ImageView posterView = new ImageView(parent.getContext());
            posterView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(posterView, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            View bottomScrim = new View(parent.getContext());
            bottomScrim.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x18000000, 0x35000000, 0xCC070B14}));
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

            View focusRing = new View(parent.getContext());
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

            return new VH(item, card, posterView, iconView, appChip, statusBadge, fill, focusRing, label);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int pos) {
            ContinueWatchingStore.Item cw = items.get(pos);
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

            int usableW = cardW - Math.round(cardW * 0.09f);
            int fillW = Math.max(8, Math.round(usableW * Math.max(0.05f, Math.min(0.98f, cw.progress))));
            ViewGroup.LayoutParams flp = h.progressFill.getLayoutParams();
            flp.width = fillW;
            h.progressFill.setLayoutParams(flp);

            h.posterView.animate().cancel();
            h.posterView.setImageDrawable(null);
            h.posterView.setVisibility(View.GONE);
            h.iconView.setVisibility(View.VISIBLE);
            Drawable appIcon = findIconForPackage(cw.packageName);
            if (appIcon != null) h.iconView.setImageDrawable(appIcon);
            else h.iconView.setImageResource(R.drawable.ic_play);

            if ((cw.thumbPath != null && !cw.thumbPath.isEmpty())
                    || (cw.posterUrl != null && !cw.posterUrl.isEmpty())) {
                final String tag = cw.id;
                h.posterView.setTag(tag);
                ImageLoader.loadFileOrUrl(cw.thumbPath, cw.posterUrl, null, 480, 270, bmp -> {
                    if (bmp != null && tag.equals(h.posterView.getTag())) {
                        h.posterView.setImageBitmap(bmp);
                        h.posterView.setVisibility(View.VISIBLE);
                        h.iconView.setVisibility(View.GONE);
                    }
                });
            }

            styleFocusRing(h.focusRing, h.itemView.hasFocus());
            h.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                styleFocusRing(h.focusRing, hasFocus);
                h.label.setTextColor(hasFocus ? Color.WHITE : 0xFFD5DDF0);
                h.label.setTypeface(Typeface.create(hasFocus ? "sans-serif-medium" : "sans-serif",
                        hasFocus ? Typeface.BOLD : Typeface.NORMAL));
                animateFocusScale(h.card, hasFocus, 1.07f);
                v.setZ(hasFocus ? 16f : 0f);
                if (hasFocus) {
                    ambientGlow.animateToColor(grad[0]);
                    int adapterPos = h.getBindingAdapterPosition();
                    if (adapterPos != RecyclerView.NO_POSITION && hostRv != null) {
                        hostRv.smoothScrollToPosition(adapterPos);
                    }
                    if (scrollSection != null) smoothScrollHomeTo(scrollSection);
                }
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
            if (focused) d.setStroke(Math.max(3, Math.round(screenH * 0.0044f)), Color.WHITE);
            else d.setStroke(Math.max(1, Math.round(screenH * 0.0014f)), 0x26FFFFFF);
            ring.setBackground(d);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final FrameLayout card;
            final ImageView posterView;
            final ImageView iconView;
            final TextView appChip;
            final TextView statusBadge;
            final View progressFill;
            final View focusRing;
            final TextView label;

            VH(View itemView, FrameLayout card, ImageView posterView, ImageView iconView,
               TextView appChip, TextView statusBadge, View progressFill,
               View focusRing, TextView label) {
                super(itemView);
                this.card = card;
                this.posterView = posterView;
                this.iconView = iconView;
                this.appChip = appChip;
                this.statusBadge = statusBadge;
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
        private List<HighlightsRepository.Highlight> items = new ArrayList<>();

        HighlightRowAdapter(int cardW, int cardH, int gap, RecyclerView hostRv, View scrollSection) {
            this.cardW = cardW;
            this.cardH = cardH;
            this.gap = gap;
            this.hostRv = hostRv;
            this.scrollSection = scrollSection;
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

            ImageView poster = new ImageView(parent.getContext());
            poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(poster, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            View scrim = new View(parent.getContext());
            scrim.setBackground(new GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x10000000, 0x20000000, 0xCC080C17}));
            card.addView(scrim, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            TextView badge = new TextView(parent.getContext());
            badge.setTextColor(0xFF9BC0FF);
            badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            badge.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0135f);
            badge.setSingleLine(true);
            badge.setEllipsize(TextUtils.TruncateAt.END);
            FrameLayout.LayoutParams bLp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.gravity = Gravity.BOTTOM | Gravity.START;
            bLp.setMargins(Math.round(cardW * 0.045f), 0, Math.round(cardW * 0.045f), Math.round(cardH * 0.06f));
            card.addView(badge, bLp);

            View focusRing = new View(parent.getContext());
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
            h.poster.setImageDrawable(null);
            final String tag = hl.id + "_" + pos;
            h.poster.setTag(tag);
            ImageLoader.loadFileOrUrl(hl.thumbPath, hl.backgroundUrl, hl.posterUrl, 520, 292, bmp -> {
                if (bmp != null && tag.equals(h.poster.getTag())) {
                    h.poster.setAlpha(0f);
                    h.poster.setImageBitmap(bmp);
                    h.poster.animate().alpha(1f).setDuration(220).start();
                }
            });

            styleFocusRing(h.focusRing, h.itemView.hasFocus());
            h.itemView.setOnFocusChangeListener((v, hasFocus) -> {
                styleFocusRing(h.focusRing, hasFocus);
                h.label.setTextColor(hasFocus ? Color.WHITE : 0xFFD5DDF0);
                h.label.setTypeface(Typeface.create(hasFocus ? "sans-serif-medium" : "sans-serif",
                        hasFocus ? Typeface.BOLD : Typeface.NORMAL));
                animateFocusScale(h.card, hasFocus, 1.07f);
                v.setZ(hasFocus ? 16f : 0f);
                if (hasFocus) {
                    ambientGlow.animateToColor(grad[0]);
                    int adapterPos = h.getBindingAdapterPosition();
                    if (adapterPos != RecyclerView.NO_POSITION) {
                        if (hostRv != null) hostRv.smoothScrollToPosition(adapterPos);
                        if (adapterPos < highlights.size() && adapterPos != highlightIndex) {
                            highlightIndex = adapterPos;
                            renderCurrentHighlight(true);
                        }
                    }
                    if (scrollSection != null) smoothScrollHomeTo(scrollSection);
                }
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
            if (focused) d.setStroke(Math.max(3, Math.round(screenH * 0.0044f)), Color.WHITE);
            else d.setStroke(Math.max(1, Math.round(screenH * 0.0014f)), 0x26FFFFFF);
            ring.setBackground(d);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        final class VH extends RecyclerView.ViewHolder {
            final FrameLayout card;
            final ImageView poster;
            final TextView badge;
            final View focusRing;
            final TextView label;

            VH(View itemView, FrameLayout card, ImageView poster, TextView badge, View focusRing, TextView label) {
                super(itemView);
                this.card = card;
                this.poster = poster;
                this.badge = badge;
                this.focusRing = focusRing;
                this.label = label;
            }
        }
    }
}
