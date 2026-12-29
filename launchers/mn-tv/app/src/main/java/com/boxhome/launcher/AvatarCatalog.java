package com.boxhome.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Registry and memory-cached loader for the 56 circular profile avatars bundled in assets/avatars/,
 * organized into the exact 7 groups from the user's avatar gallery.
 */
final class AvatarCatalog {

    static final class AvatarItem {
        final String id;        // e.g. "av_01_animals_flat_bram.png"
        final String name;      // e.g. "Bram"
        final String category;  // e.g. "Animals (Flat Vector)"

        AvatarItem(String id, String name, String category) {
            this.id = id;
            this.name = name;
            this.category = category;
        }
    }

    static final class CategoryGroup {
        final String title;
        final List<AvatarItem> items;

        CategoryGroup(String title, List<AvatarItem> items) {
            this.title = title;
            this.items = items;
        }
    }

    static final String DEFAULT_AVATAR_ID = "av_19_hipster_hats_felix.png";

    private static final String[] CATEGORIES = {
            "Animals (Flat Vector)",
            "Animals (Clothed Mascots)",
            "Modern Hipster (Hats)",
            "Modern Hipster (Casual)",
            "Linear Line-Art",
            "Minimalist Portraits",
            "Minimalist Characters"
    };

    private static final String[] CAT_SLUGS = {
            "animals_flat",
            "animals_clothed",
            "hipster_hats",
            "hipster_casual",
            "line_art",
            "minimal_portraits",
            "minimal_chars"
    };

    private static final String[][] NAMES = {
            {"Bram", "Clover", "Pip", "Otto", "Milo", "Miso", "Elio", "Finn"},
            {"Max", "Bruno", "Leo", "Rajah", "Spots", "Hoot", "King", "Buddy"},
            {"Chloe", "Hugo", "Felix", "Gavin", "Nora", "Jasper", "Maya", "Oscar"},
            {"Jared", "Oliver", "Vince", "Alex", "Simon", "Leo", "Elena", "Ray"},
            {"Sarah", "Leo", "Maya", "Arthur", "Zoe", "Sam", "Emma", "David"},
            {"Malik", "Liam", "Arthur", "Andre", "Noah", "Owen", "Tariq", "Lucas"},
            {"Chloe", "Ruby", "Sofia", "Zara", "Spot", "Mittens", "Bot", "Jack"}
    };

    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(24) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return 1;
        }
    };

    private static final java.util.concurrent.ExecutorService EXEC =
            java.util.concurrent.Executors.newFixedThreadPool(2);
    private static final android.os.Handler MAIN =
            new android.os.Handler(android.os.Looper.getMainLooper());

    interface BitmapCallback {
        void onLoaded(Bitmap bitmap);
    }

    static void clearCache() {
        CACHE.evictAll();
    }

    static void loadBitmapAsync(Context ctx, String avatarId, BitmapCallback cb) {
        if (ctx == null || cb == null) return;
        String key = isBundledAvatar(avatarId) ? avatarId : DEFAULT_AVATAR_ID;
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) {
            cb.onLoaded(cached);
            return;
        }
        final Context appCtx = ctx.getApplicationContext();
        EXEC.execute(() -> {
            Bitmap bmp = loadBitmap(appCtx, key);
            MAIN.post(() -> cb.onLoaded(bmp));
        });
    }

    private static List<CategoryGroup> cachedGroups;

    private AvatarCatalog() {}

    static List<CategoryGroup> getGroups() {
        if (cachedGroups != null) return cachedGroups;
        List<CategoryGroup> groups = new ArrayList<>(CATEGORIES.length);
        int idx = 1;
        for (int r = 0; r < CATEGORIES.length; r++) {
            List<AvatarItem> items = new ArrayList<>(8);
            for (int c = 0; c < NAMES[r].length; c++) {
                String name = NAMES[r][c];
                String id = String.format(java.util.Locale.US, "av_%02d_%s_%s.png",
                        idx, CAT_SLUGS[r], name.toLowerCase(java.util.Locale.US));
                items.add(new AvatarItem(id, name, CATEGORIES[r]));
                idx++;
            }
            groups.add(new CategoryGroup(CATEGORIES[r], items));
        }
        cachedGroups = groups;
        return groups;
    }

    static boolean isBundledAvatar(String id) {
        return id != null && id.startsWith("av_") && id.endsWith(".png");
    }

    static Bitmap loadBitmap(Context ctx, String avatarId) {
        if (ctx == null) return null;
        String key = isBundledAvatar(avatarId) ? avatarId : DEFAULT_AVATAR_ID;
        Bitmap cached = CACHE.get(key);
        if (cached != null && !cached.isRecycled()) return cached;
        try (InputStream is = ctx.getAssets().open("avatars/" + key)) {
            Bitmap bmp = BitmapFactory.decodeStream(is);
            if (bmp != null) {
                CACHE.put(key, bmp);
                return bmp;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
