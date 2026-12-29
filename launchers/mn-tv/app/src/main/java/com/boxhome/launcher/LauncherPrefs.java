package com.boxhome.launcher;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Stores all user customization & preference choices for MN TV v4.5:
 * Launcher Style (MN TV Cinema + secondary tvOS Launcher), Icon Style, Backdrop Style,
 * Voice Search Accent Mode, Suggestion Toggles, and Profile Avatar settings.
 */
final class LauncherPrefs {

    private static final String PREFS = "mntv_custom";

    // Launcher Styles
    static final String STYLE_CINEMA = "cinema";        // MN TV Cinema (Liquid Glass + 3D Tilt + Hero)
    static final String STYLE_TVOS = "tvos";            // Secondary tvOS Launcher (com.sid.tvos)
    static final String PKG_TVOS = "com.sid.tvos";

    // Icon Styles
    static final String ICON_BRAND = "brand";           // Vibrant brand-colored cards + glass icon badge
    static final String ICON_DARK_GLASS = "dark_glass"; // Sleek obsidian glass cards
    static final String ICON_MINIMAL = "minimal";       // Floating transparent icons -> white circle spotlight
    static final String ICON_CIRCLE = "circle";         // Brand circular badges

    // Backdrops
    static final String BG_POSTER_AMBIENT = "poster_ambient"; // Adaptive color extracted live from movie/series poster
    static final String BG_DYNAMIC = "dynamic";               // Ambient glow following focused icon
    static final String BG_OLED = "oled";                     // Pure midnight OLED black

    // Legacy avatar constants kept for migration compatibility
    static final String AVATAR_PERSON = "person";
    static final String AVATAR_STAR = "star";
    static final String AVATAR_FILM = "film";
    static final String AVATAR_TV = "tv";
    static final String AVATAR_CROWN = "crown";
    static final String AVATAR_INITIAL = "initial";

    // Voice Search accent modes
    static final String VOICE_AUTO = "auto";
    static final String VOICE_EN = "en";
    static final String VOICE_AR_EN = "ar_en";

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String getLauncherStyle(Context c) {
        String v = sp(c).getString("launcher_style", STYLE_CINEMA);
        return STYLE_TVOS.equals(v) ? STYLE_TVOS : STYLE_CINEMA;
    }

    static void setLauncherStyle(Context c, String v) {
        sp(c).edit().putString("launcher_style", STYLE_TVOS.equals(v) ? STYLE_TVOS : STYLE_CINEMA).apply();
    }

    static String getIconStyle(Context c) { return sp(c).getString("icon_style", ICON_BRAND); }
    static void setIconStyle(Context c, String v) { sp(c).edit().putString("icon_style", v).apply(); }

    static String getBackdrop(Context c) {
        String v = sp(c).getString("backdrop", BG_POSTER_AMBIENT);
        if ("nordic".equals(v) || "zen_art".equals(v)) {
            setBackdrop(c, BG_POSTER_AMBIENT);
            return BG_POSTER_AMBIENT;
        }
        return v;
    }
    static void setBackdrop(Context c, String v) { sp(c).edit().putString("backdrop", v).apply(); }

    static String getBrowsedGenreHistory(Context c) {
        return sp(c).getString("browsed_genres_history", "");
    }

    static void recordBrowsedGenres(Context c, String genresText) {
        if (genresText == null || genresText.trim().isEmpty()) return;
        String prev = sp(c).getString("browsed_genres_history", "");
        String merged = genresText.trim() + (prev.isEmpty() ? "" : (" | " + prev));
        if (merged.length() > 600) merged = merged.substring(0, 600);
        sp(c).edit().putString("browsed_genres_history", merged).apply();
    }

    static boolean showSuggestionsRow(Context c) { return sp(c).getBoolean("show_suggestions", true); }
    static void setShowSuggestionsRow(Context c, boolean v) { sp(c).edit().putBoolean("show_suggestions", v).apply(); }

    static boolean showHeroSuggestions(Context c) { return sp(c).getBoolean("show_hero_suggestions", true); }
    static void setShowHeroSuggestions(Context c, boolean v) { sp(c).edit().putBoolean("show_hero_suggestions", v).apply(); }

    static String getProfileName(Context c) { return sp(c).getString("profile_name", "Guest"); }
    static void setProfileName(Context c, String v) {
        String clean = (v == null || v.trim().isEmpty()) ? "Guest" : v.trim();
        sp(c).edit().putString("profile_name", clean).apply();
    }

    static String getProfileAvatar(Context c) {
        String saved = sp(c).getString("profile_avatar", AvatarCatalog.DEFAULT_AVATAR_ID);
        if (!AvatarCatalog.isBundledAvatar(saved)) {
            return AvatarCatalog.DEFAULT_AVATAR_ID;
        }
        return saved;
    }

    static void setProfileAvatar(Context c, String v) {
        sp(c).edit().putString("profile_avatar", v).apply();
    }

    static int getProfileColor(Context c) { return 0xFF1A2438; }

    static String getVoiceAccentMode(Context c) {
        return sp(c).getString("voice_accent_mode", VOICE_AUTO);
    }

    static void setVoiceAccentMode(Context c, String mode) {
        sp(c).edit().putString("voice_accent_mode", mode).apply();
    }

    static String launcherStyleName(String k) {
        if (STYLE_TVOS.equals(k)) return "tvOS Launcher (v4.1)";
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
        if (BG_POSTER_AMBIENT.equals(k) || "nordic".equals(k) || "zen_art".equals(k)) return "Poster Ambient";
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
