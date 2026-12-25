package com.cleanframe.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.io.InputStream;

/**
 * Native Android TV Ambient Art Screensaver (DreamService) powered by CleanFrame's
 * curated gallery artworks. Displays full-bleed art with gentle crossfades and a
 * minimal Smart TV clock when the TV sits idle.
 */
public class AmbientDreamService extends DreamService {

    private static final String[][] GALLERY = {
            {"fuji.jpg", "Red Fuji  •  Katsushika Hokusai"},
            {"aurora.jpg", "Northern Lights"},
            {"misty.jpg", "Misty Coast"},
            {"alpine.jpg", "Alpine Dawn"},
            {"peaks.jpg", "High Peaks"},
            {"dunes.jpg", "Desert Dunes"},
            {"composition.jpg", "Composition VIII  •  Wassily Kandinsky"},
            {"night.jpg", "Night Horizon"},
            {"winter.jpg", "Winter Stillness"},
            {"valley.jpg", "Quiet Valley"},
            {"forest.jpg", "Deep Forest"},
            {"bridge.jpg", "Misty Bridge"}
    };

    private static final long ROTATE_MS = 25_000L;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private ImageView frontImg;
    private ImageView backImg;
    private TextView captionView;
    private Bitmap currentBmp;
    private int index = 0;

    private final Runnable rotateTask = new Runnable() {
        @Override
        public void run() {
            index = (index + 1) % GALLERY.length;
            showArtwork(index, true);
            handler.postDelayed(this, ROTATE_MS);
        }
    };

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(true);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int screenW = Math.max(dm.widthPixels, dm.heightPixels);
        int screenH = Math.min(dm.widthPixels, dm.heightPixels);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF070A10);

        backImg = new ImageView(this);
        backImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(backImg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        frontImg = new ImageView(this);
        frontImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(frontImg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View scrim = new View(this);
        scrim.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x22000000, 0x00000000, 0x00000000, 0xB805080F}));
        root.addView(scrim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        int padX = Math.round(screenW * 0.045f);
        int padY = Math.round(screenH * 0.055f);
        info.setPadding(padX, 0, padX, padY);

        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("H:mm");
        clock.setTextColor(Color.WHITE);
        clock.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.082f);
        clock.setShadowLayer(14f, 0f, 3f, 0x90000000);
        info.addView(clock);

        captionView = new TextView(this);
        captionView.setTextColor(0xD8E8EEF8);
        captionView.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        captionView.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.020f);
        captionView.setShadowLayer(8f, 0f, 2f, 0x90000000);
        info.addView(captionView);

        FrameLayout.LayoutParams iLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        iLp.gravity = Gravity.BOTTOM | Gravity.START;
        root.addView(info, iLp);

        setContentView(root);
        showArtwork(0, false);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        handler.removeCallbacks(rotateTask);
        handler.postDelayed(rotateTask, ROTATE_MS);
    }

    @Override
    public void onDreamingStopped() {
        handler.removeCallbacks(rotateTask);
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    private void showArtwork(int idx, boolean crossfade) {
        String file = GALLERY[idx][0];
        String caption = GALLERY[idx][1];
        Bitmap next = loadAssetBitmap("cleanframe/assets/wallpapers/" + file);
        if (next == null) return;

        final Bitmap prev = currentBmp;
        if (crossfade && prev != null && !prev.isRecycled()) {
            backImg.setImageBitmap(prev);
            frontImg.setAlpha(0f);
            frontImg.setImageBitmap(next);
            frontImg.animate().alpha(1f).setDuration(900).withEndAction(() -> {
                if (backImg != null) backImg.setImageDrawable(null);
                if (!prev.isRecycled()) prev.recycle();
            }).start();
        } else {
            frontImg.setImageBitmap(next);
            frontImg.setAlpha(1f);
            if (prev != null && prev != next && !prev.isRecycled()) prev.recycle();
        }
        currentBmp = next;
        if (captionView != null) captionView.setText(caption);
    }

    private Bitmap loadAssetBitmap(String path) {
        try {
            DisplayMetrics dm = getResources().getDisplayMetrics();
            int reqW = Math.max(dm.widthPixels, dm.heightPixels);
            int reqH = Math.min(dm.widthPixels, dm.heightPixels);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is1 = getAssets().open(path)) {
                BitmapFactory.decodeStream(is1, null, bounds);
            }
            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= reqW && bounds.outHeight / (sample * 2) >= reqH) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            try (InputStream is2 = getAssets().open(path)) {
                return BitmapFactory.decodeStream(is2, null, opts);
            }
        } catch (Throwable t) {
            return null;
        }
    }
}
