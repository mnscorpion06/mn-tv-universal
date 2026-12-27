package com.boxhome.launcher;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Stores all user customization & preference choices for MN TV v3.0:
 * Launcher Style, Icon Style, Backdrop Style, Suggestion Toggles, and Profile settings.
 */
final class LauncherPrefs {

    private static final String PREFS = "mntv_custom";

    // Launcher Styles
    static final String STYLE_CINEMA = "cinema";        // MN TV Cinema (Hero + Apps + Featured + CW)

    // Icon Styles
    static final String ICON_BRAND = "brand";           // Vibrant brand-colored cards + glass icon badge
    static final String ICON_DARK_GLASS = "dark_glass"; // Sleek obsidian glass cards (Pic 1)
    static final String ICON_MINIMAL = "minimal";       // Floating transparent icons -> white circle spotlight (Pic 2)
    static final String ICON_CIRCLE = "circle";         // Brand circular badges

    // Backdrops
    static final String BG_DYNAMIC = "dynamic";         // Ambient glow following focused icon
    static final String BG_NORDIC = "nordic";           // Pic 1: Misty alpine fjord mountains at dusk
    static final String BG_ZEN_ART = "zen_art";         // Pic 2: Stylized terracotta mountain & woodblock clouds
    static final String BG_OLED = "oled";               // Pure midnight OLED black

    // Profile Avatars
    static final String AVATAR_PERSON = "person";
    static final String AVATAR_STAR = "star";
    static final String AVATAR_FILM = "film";
    static final String AVATAR_TV = "tv";
    static final String AVATAR_CROWN = "crown";
    static final String AVATAR_INITIAL = "initial";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String getLauncherStyle(Context c) { return STYLE_CINEMA; }
    static void setLauncherStyle(Context c, String v) { sp(c).edit().putString("launcher_style", STYLE_CINEMA).apply(); }

    static String getIconStyle(Context c) { return sp(c).getString("icon_style", ICON_BRAND); }
    static void setIconStyle(Context c, String v) { sp(c).edit().putString("icon_style", v).apply(); }

    static String getBackdrop(Context c) { return sp(c).getString("backdrop", BG_DYNAMIC); }
    static void setBackdrop(Context c, String v) { sp(c).edit().putString("backdrop", v).apply(); }

    static boolean showSuggestionsRow(Context c) { return sp(c).getBoolean("show_suggestions", true); }
    static void setShowSuggestionsRow(Context c, boolean v) { sp(c).edit().putBoolean("show_suggestions", v).apply(); }

    static boolean showHeroSuggestions(Context c) { return sp(c).getBoolean("show_hero_suggestions", true); }
    static void setShowHeroSuggestions(Context c, boolean v) { sp(c).edit().putBoolean("show_hero_suggestions", v).apply(); }

    static String getProfileName(Context c) { return sp(c).getString("profile_name", "Guest"); }
    static void setProfileName(Context c, String v) {
        String clean = (v == null || v.trim().isEmpty()) ? "Guest" : v.trim();
        sp(c).edit().putString("profile_name", clean).apply();
    }

    static String getProfileAvatar(Context c) { return sp(c).getString("profile_avatar", AVATAR_PERSON); }
    static void setProfileAvatar(Context c, String v) { sp(c).edit().putString("profile_avatar", v).apply(); }

    // Default neutral dark glass — NO orange!
    static int getProfileColor(Context c) { return sp(c).getInt("profile_color", 0xFF1F2A40); }
    static void setProfileColor(Context c, int color) { sp(c).edit().putInt("profile_color", color).apply(); }

    static String launcherStyleName(String k) {
        return "MN TV Cinema";
    }

    static boolean isNavSoundsEnabled(Context c) { return sp(c).getBoolean("nav_sounds", true); }
    static void setNavSoundsEnabled(Context c, boolean v) { sp(c).edit().putBoolean("nav_sounds", v).apply(); }

    static boolean isV4OnboardingDone(Context c) { return sp(c).getBoolean("v4_onboarding_done", false); }
    static void setV4OnboardingDone(Context c, boolean v) { sp(c).edit().putBoolean("v4_onboarding_done", v).apply(); }

    static String iconStyleName(String k) {
        if (ICON_DARK_GLASS.equals(k)) return "Dark Glass";
        if (ICON_MINIMAL.equals(k)) return "Zen Spotlight";
        if (ICON_CIRCLE.equals(k)) return "Circle Badges";
        return "Brand Cards";
    }

    static String backdropName(String k) {
        if (BG_NORDIC.equals(k)) return "Nordic Mountains";
        if (BG_ZEN_ART.equals(k)) return "Red Fuji Art";
        if (BG_OLED.equals(k)) return "Pure Midnight";
        return "Dynamic Glow";
    }

    static int avatarIconRes(String k) {
        if (AVATAR_STAR.equals(k)) return R.drawable.ic_avatar_star;
        if (AVATAR_FILM.equals(k)) return R.drawable.ic_avatar_film;
        if (AVATAR_TV.equals(k)) return R.drawable.ic_avatar_tv;
        if (AVATAR_CROWN.equals(k)) return R.drawable.ic_avatar_crown;
        return R.drawable.ic_person;
    }

    static void resetAll(Context c) {
        sp(c).edit().clear().apply();
    }
}
