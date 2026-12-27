package com.boxhome.launcher;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Interactive 5-step First-Run System Guide ("Welcome to MN TV v4.0").
 * Automatically introduces the user to every basic function after upgrading to the new Prototype C OS.
 */
final class OnboardingGuideDialog {

    private static final class Step {
        final String badge;
        final String title;
        final String body;
        final String tip;
        final int iconRes;
        final int accentColor;

        Step(String badge, String title, String body, String tip, int iconRes, int accentColor) {
            this.badge = badge;
            this.title = title;
            this.body = body;
            this.tip = tip;
            this.iconRes = iconRes;
            this.accentColor = accentColor;
        }
    }

    private static final Step[] STEPS = {
            new Step(
                    "STEP 1 OF 5  •  WHAT'S NEW",
                    "Welcome to MN TV v4.0",
                    "Your TV launcher has been upgraded to the new Prototype C interface — featuring crisp white-pill navigation, tactile focus zoom, smooth cross-dissolve transitions, and modern navigation sounds.",
                    "Tip: Use Left / Right on the top bar to switch sections instantly without pressing OK.",
                    R.drawable.ic_sparkle, 0xFF4F8DFF
            ),
            new Step(
                    "STEP 2 OF 5  •  TOP BAR & CONTROLS",
                    "Search, Settings & Live Status",
                    "Everything you need sits cleanly at the top: Search finds apps and movies in seconds, the Settings gear opens quick TV & device controls, and the live Wi-Fi / Ethernet icon & Clock keep you informed.",
                    "Tip: Select your Profile avatar on the top-right to customize your badge or sign into Nuvio Cloud.",
                    R.drawable.ic_search, 0xFF38BDF8
            ),
            new Step(
                    "STEP 3 OF 5  •  HOME & REAL-TIME SYNC",
                    "Cinema Hero & Live Progress",
                    "The Hero banner highlights your real-time Continue Watching or trending titles. Press Watch / Resume to jump straight in, or tap the Watch Later icon to save any movie or series directly into Library.",
                    "Tip: Your Nuvio progress and Watch Later list sync automatically in real time on-box.",
                    R.drawable.ic_play, 0xFFF7CF79
            ),
            new Step(
                    "STEP 4 OF 5  •  APPS & LIBRARY",
                    "Your Apps & Organized Library",
                    "Browse your favorite rectangular app cards on Home or view all installed apps in the 6-column Apps grid. Open Library anytime to see Watch Later, Continue Watching, and your synced Nuvio catalog.",
                    "Tip: Press and HOLD OK on any app card on Home to reorder or pin your favorite apps.",
                    R.drawable.ic_grid, 0xFFA78BFA
            ),
            new Step(
                    "STEP 5 OF 5  •  CUSTOMIZE & UPDATES",
                    "Personalize, Update & Send Feedback",
                    "Open Customize to change Icon Style, Backdrop, Hero Highlights, or Nuvio Cloud Sync. At the bottom of Home, use Check for Updates for future releases or Feedback to scan & send a quick email from your phone.",
                    "You're all set — press Start Using MN TV to explore your new system!",
                    R.drawable.ic_settings, 0xFF34D399
            )
    };

    static void show(Activity activity, int screenW, int screenH, NavSoundPlayer sfx, Runnable onComplete) {
        final int[] idx = {0};

        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        int padX = Math.round(screenW * 0.036f);
        int padY = Math.round(screenH * 0.038f);
        root.setPadding(padX, padY, padX, padY);
        GradientDrawable rootBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xF711192B, 0xF7090E1B});
        rootBg.setCornerRadius(screenH * 0.028f);
        rootBg.setStroke(Math.max(2, Math.round(screenH * 0.0022f)), 0x38FFFFFF);
        root.setBackground(rootBg);

        // Header row: [MN TV v4.0] ... [Step Dots]
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView brand = new TextView(activity);
        brand.setText("MN TV  •  Quick Start Guide");
        brand.setTextColor(0xFFDCE8FC);
        brand.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        brand.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.020f);
        header.addView(brand);

        header.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout dotsRow = new LinearLayout(activity);
        dotsRow.setOrientation(LinearLayout.HORIZONTAL);
        dotsRow.setGravity(Gravity.CENTER_VERTICAL);
        View[] dots = new View[STEPS.length];
        for (int i = 0; i < STEPS.length; i++) {
            View dot = new View(activity);
            dots[i] = dot;
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    Math.round(screenW * 0.010f), Math.round(screenH * 0.008f));
            if (i > 0) dlp.leftMargin = Math.round(screenW * 0.006f);
            dotsRow.addView(dot, dlp);
        }
        header.addView(dotsRow);
        root.addView(header, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Center content card: Circular Icon + Badge + Title + Description + Tip Box
        LinearLayout contentRow = new LinearLayout(activity);
        contentRow.setOrientation(LinearLayout.HORIZONTAL);
        contentRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams crLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crLp.topMargin = Math.round(screenH * 0.032f);
        crLp.bottomMargin = Math.round(screenH * 0.034f);

        int iconBoxSz = Math.round(screenH * 0.135f);
        ImageView iconView = new ImageView(activity);
        int ip = Math.round(iconBoxSz * 0.27f);
        iconView.setPadding(ip, ip, ip, ip);
        iconView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(iconBoxSz, iconBoxSz);
        ivLp.rightMargin = Math.round(screenW * 0.028f);
        contentRow.addView(iconView, ivLp);

        LinearLayout textCol = new LinearLayout(activity);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView badgeTv = new TextView(activity);
        badgeTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        badgeTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0155f);
        badgeTv.setLetterSpacing(0.08f);
        textCol.addView(badgeTv);

        TextView titleTv = new TextView(activity);
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.036f);
        titleTv.setLetterSpacing(-0.015f);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tLp.topMargin = Math.round(screenH * 0.008f);
        textCol.addView(titleTv, tLp);

        TextView bodyTv = new TextView(activity);
        bodyTv.setTextColor(0xFFC4D3EB);
        bodyTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0205f);
        bodyTv.setLineSpacing(screenH * 0.006f, 1f);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bLp.topMargin = Math.round(screenH * 0.014f);
        textCol.addView(bodyTv, bLp);

        TextView tipTv = new TextView(activity);
        tipTv.setTextColor(0xFFEAF3FF);
        tipTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tipTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0172f);
        int tipPadX = Math.round(screenW * 0.014f);
        int tipPadY = Math.round(screenH * 0.012f);
        tipTv.setPadding(tipPadX, tipPadY, tipPadX, tipPadY);
        GradientDrawable tipBg = new GradientDrawable();
        tipBg.setCornerRadius(screenH * 0.014f);
        tipBg.setColor(0x18FFFFFF);
        tipBg.setStroke(1, 0x2AFFFFFF);
        tipTv.setBackground(tipBg);
        LinearLayout.LayoutParams tipLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tipLp.topMargin = Math.round(screenH * 0.020f);
        textCol.addView(tipTv, tipLp);

        contentRow.addView(textCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(contentRow, crLp);

        // Footer buttons: [Skip] ... [← Back] [Next → / Start Using MN TV]
        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        btnRow.setClipChildren(false);

        TextView skipBtn = makeGuideBtn(activity, "Skip Guide", screenW, screenH, false);
        TextView backBtn = makeGuideBtn(activity, "Back", screenW, screenH, false);
        TextView nextBtn = makeGuideBtn(activity, "Next  →", screenW, screenH, true);

        btnRow.addView(skipBtn);
        btnRow.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));

        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        backLp.rightMargin = Math.round(screenW * 0.012f);
        btnRow.addView(backBtn, backLp);
        btnRow.addView(nextBtn);
        root.addView(btnRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final Runnable renderStep = () -> {
            Step s = STEPS[idx[0]];
            badgeTv.setText(s.badge);
            badgeTv.setTextColor(s.accentColor);
            titleTv.setText(s.title);
            bodyTv.setText(s.body);
            tipTv.setText(s.tip);

            iconView.setImageResource(s.iconRes);
            iconView.setColorFilter(Color.WHITE);
            GradientDrawable ibg = new GradientDrawable();
            ibg.setShape(GradientDrawable.OVAL);
            ibg.setColor((s.accentColor & 0x00FFFFFF) | 0x33000000);
            ibg.setStroke(Math.max(2, Math.round(screenH * 0.0028f)), s.accentColor);
            iconView.setBackground(ibg);

            for (int i = 0; i < STEPS.length; i++) {
                boolean active = (i == idx[0]);
                ViewGroup.LayoutParams lp = dots[i].getLayoutParams();
                lp.width = Math.round(screenW * (active ? 0.022f : 0.008f));
                dots[i].setLayoutParams(lp);
                GradientDrawable dbg = new GradientDrawable();
                dbg.setCornerRadius(screenH * 0.01f);
                dbg.setColor(active ? Color.WHITE : 0x44FFFFFF);
                dots[i].setBackground(dbg);
            }

            backBtn.setVisibility(idx[0] > 0 ? View.VISIBLE : View.INVISIBLE);
            boolean isLast = (idx[0] == STEPS.length - 1);
            nextBtn.setText(isLast ? "Start Using MN TV" : "Next  →");
            skipBtn.setVisibility(isLast ? View.INVISIBLE : View.VISIBLE);
        };

        View.OnFocusChangeListener focusStylist = (v, hasFocus) -> {
            boolean isPrimary = (v == nextBtn);
            styleGuideBtn((TextView) v, isPrimary, hasFocus, screenH);
            v.animate().scaleX(hasFocus ? 1.07f : 1f).scaleY(hasFocus ? 1.07f : 1f).setDuration(140).start();
            if (hasFocus && sfx != null) sfx.playMove();
        };
        skipBtn.setOnFocusChangeListener(focusStylist);
        backBtn.setOnFocusChangeListener(focusStylist);
        nextBtn.setOnFocusChangeListener(focusStylist);

        skipBtn.setOnClickListener(v -> {
            if (sfx != null) sfx.playSelect();
            dialog.dismiss();
        });
        backBtn.setOnClickListener(v -> {
            if (idx[0] > 0) {
                if (sfx != null) sfx.playTab();
                idx[0]--;
                renderStep.run();
            }
        });
        nextBtn.setOnClickListener(v -> {
            if (idx[0] < STEPS.length - 1) {
                if (sfx != null) sfx.playTab();
                idx[0]++;
                renderStep.run();
            } else {
                if (sfx != null) sfx.playSelect();
                dialog.dismiss();
            }
        });

        dialog.setOnDismissListener(d -> {
            LauncherPrefs.setV4OnboardingDone(activity, true);
            if (onComplete != null) onComplete.run();
        });

        dialog.setContentView(root);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams wlp = win.getAttributes();
            wlp.width = Math.round(screenW * 0.78f);
            wlp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            wlp.dimAmount = 0.78f;
            wlp.gravity = Gravity.CENTER;
            win.setAttributes(wlp);
        }

        renderStep.run();
        dialog.show();
        nextBtn.post(nextBtn::requestFocus);
    }

    private static TextView makeGuideBtn(Activity a, String text, int screenW, int screenH, boolean primary) {
        TextView tv = new TextView(a);
        tv.setText(text);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0195f);
        tv.setGravity(Gravity.CENTER);
        int px = Math.round(screenW * 0.022f);
        int py = Math.round(screenH * 0.0125f);
        tv.setPadding(px, py, px, py);
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        styleGuideBtn(tv, primary, false, screenH);
        return tv;
    }

    private static void styleGuideBtn(TextView tv, boolean primary, boolean focused, int screenH) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.05f);
        if (primary) {
            d.setColor(focused ? Color.WHITE : 0xFFE6EEFF);
            d.setStroke(Math.max(2, Math.round(screenH * (focused ? 0.0038f : 0.0018f))),
                    focused ? 0xFF7CB7FF : Color.WHITE);
            tv.setTextColor(0xFF0A101E);
        } else {
            d.setColor(focused ? 0x45FFFFFF : 0x1EFFFFFF);
            d.setStroke(Math.max(2, Math.round(screenH * (focused ? 0.0034f : 0.0016f))),
                    focused ? Color.WHITE : 0x44FFFFFF);
            tv.setTextColor(focused ? Color.WHITE : 0xFFD0DCF0);
        }
        tv.setBackground(d);
    }
}
