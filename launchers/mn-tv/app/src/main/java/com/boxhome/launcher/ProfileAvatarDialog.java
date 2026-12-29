package com.boxhome.launcher;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Liquid Glass Profile & 56-Avatar Picker Dialog (MN TV v4.5):
 * - Displays all 56 circular avatars organized in the exact 7 categories from the user's gallery.
 * - Removed "Nuvio Cloud Sync" and "Badge Color" buttons per user request.
 * - Includes crisp avatar preview, Edit Name, Google Account, and instant D-pad avatar selection
 *   with Apple tvOS 1.10x focus scale, 3D tilt, and 3D boundary bounce!
 */
final class ProfileAvatarDialog {

    interface Callback {
        void onAvatarSelected(String avatarId);
        void onEditNameClicked();
        void onGoogleAccountClicked();
    }

    private ProfileAvatarDialog() {}

    static void show(Activity activity, int screenW, int screenH, NavSoundPlayer navSounds, Callback cb) {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(true);

        float rootRad = screenH * 0.028f;
        FrameLayout outer = new FrameLayout(activity);
        outer.setClipChildren(false);
        outer.setClipToPadding(false);

        LiquidGlassView glassBg = new LiquidGlassView(activity, rootRad, 0xEA0A1120);
        glassBg.setSpecStrength(0.92f);
        outer.addView(glassBg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        int padX = Math.round(screenW * 0.028f);
        int padY = Math.round(screenH * 0.026f);
        root.setPadding(padX, padY, padX, padY);

        final String[] currentAvatar = {LauncherPrefs.getProfileAvatar(activity)};

        // --- TOP HEADER: Current Avatar Preview + Profile Name + Edit Name + Google Account + Done ---
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClipChildren(false);

        int previewSz = Math.round(screenH * 0.076f);
        ImageView previewImg = new ImageView(activity);
        previewImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        previewImg.setClipToOutline(true);
        previewImg.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setOval(0, 0, view.getWidth(), view.getHeight());
            }
        });
        Bitmap initBmp = AvatarCatalog.loadBitmap(activity, currentAvatar[0]);
        if (initBmp != null) previewImg.setImageBitmap(initBmp);

        FrameLayout previewWrap = new FrameLayout(activity);
        GradientDrawable pRing = new GradientDrawable();
        pRing.setShape(GradientDrawable.OVAL);
        pRing.setStroke(Math.max(2, Math.round(screenH * 0.0028f)), 0xCCFFFFFF);
        previewWrap.setBackground(pRing);
        int pInset = Math.max(2, Math.round(screenH * 0.0028f));
        previewWrap.setPadding(pInset, pInset, pInset, pInset);
        previewWrap.addView(previewImg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams pwLp = new LinearLayout.LayoutParams(previewSz, previewSz);
        pwLp.setMarginEnd(Math.round(screenW * 0.014f));
        header.addView(previewWrap, pwLp);

        LinearLayout nameCol = new LinearLayout(activity);
        nameCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(activity);
        titleTv.setText("Choose Your Avatar");
        titleTv.setTextColor(Color.WHITE);
        titleTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titleTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.028f);
        nameCol.addView(titleTv);

        TextView nameTv = new TextView(activity);
        nameTv.setText("Profile: " + LauncherPrefs.getProfileName(activity) + "  •  56 Avatars");
        nameTv.setTextColor(0xFFA2B6D6);
        nameTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0175f);
        nameCol.addView(nameTv);

        header.addView(nameCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView editNameBtn = makeHeaderPill(activity, screenW, screenH, navSounds, "Edit Name");
        editNameBtn.setId(View.generateViewId());
        editNameBtn.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            dialog.dismiss();
            if (cb != null) cb.onEditNameClicked();
        });
        LinearLayout.LayoutParams enLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        enLp.setMarginEnd(Math.round(screenW * 0.009f));
        header.addView(editNameBtn, enLp);

        TextView googleBtn = makeHeaderPill(activity, screenW, screenH, navSounds, "Google Account");
        googleBtn.setId(View.generateViewId());
        googleBtn.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            dialog.dismiss();
            if (cb != null) cb.onGoogleAccountClicked();
        });
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gLp.setMarginEnd(Math.round(screenW * 0.009f));
        header.addView(googleBtn, gLp);

        TextView doneBtn = makeHeaderPill(activity, screenW, screenH, navSounds, "Done");
        doneBtn.setId(View.generateViewId());
        doneBtn.setOnClickListener(v -> {
            if (navSounds != null) navSounds.playSelect();
            dialog.dismiss();
        });
        header.addView(doneBtn);

        editNameBtn.setNextFocusLeftId(editNameBtn.getId());
        editNameBtn.setNextFocusRightId(googleBtn.getId());
        editNameBtn.setNextFocusUpId(editNameBtn.getId());
        googleBtn.setNextFocusLeftId(editNameBtn.getId());
        googleBtn.setNextFocusRightId(doneBtn.getId());
        googleBtn.setNextFocusUpId(googleBtn.getId());
        doneBtn.setNextFocusLeftId(googleBtn.getId());
        doneBtn.setNextFocusRightId(doneBtn.getId());
        doneBtn.setNextFocusUpId(doneBtn.getId());

        LinearLayout.LayoutParams hLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hLp.bottomMargin = Math.round(screenH * 0.016f);
        root.addView(header, hLp);

        // --- CATEGORIZED 8-COLUMN SCROLLABLE 56-AVATAR GALLERY (Strictly Clipped Below Header!) ---
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setSmoothScrollingEnabled(true);
        scroll.setClipChildren(true);
        scroll.setClipToPadding(true);
        scroll.setClipToOutline(true);
        scroll.setOutlineProvider(ViewOutlineProvider.BOUNDS);

        LinearLayout galleryCol = new LinearLayout(activity);
        galleryCol.setOrientation(LinearLayout.VERTICAL);
        galleryCol.setClipChildren(false);
        galleryCol.setClipToPadding(false);
        int gPadX = Math.round(screenW * 0.012f);
        galleryCol.setPadding(gPadX, Math.round(screenH * 0.014f),
                gPadX, Math.round(screenH * 0.036f));

        List<AvatarCatalog.CategoryGroup> groups = AvatarCatalog.getGroups();
        int dialogInnerW = Math.round(screenW * 0.79f);
        int cols = 8;
        int cellGap = Math.round(screenW * 0.0095f);
        int cellW = (dialogInnerW - (cols - 1) * cellGap) / cols;
        int circleSz = Math.min(Math.round(cellW * 0.78f), Math.round(screenH * 0.102f));

        final List<FrameLayout> allCircles = new ArrayList<>(56);
        final List<String> allIds = new ArrayList<>(56);
        final View[][] gridCells = new View[groups.size()][cols];
        final View[] initialFocusRef = {null};

        Runnable refreshSelectionRings = () -> {
            for (int i = 0; i < allCircles.size(); i++) {
                FrameLayout c = allCircles.get(i);
                boolean selected = currentAvatar[0].equals(allIds.get(i));
                View parentCell = (View) c.getParent();
                boolean focused = parentCell != null && parentCell.hasFocus();
                styleAvatarRing(c, screenH, selected, focused);
            }
        };

        for (int gIdx = 0; gIdx < groups.size(); gIdx++) {
            AvatarCatalog.CategoryGroup group = groups.get(gIdx);

            TextView catTv = new TextView(activity);
            catTv.setText(group.title);
            catTv.setTextColor(0xFFD6E2F5);
            catTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            catTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.019f);
            LinearLayout.LayoutParams catLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            catLp.topMargin = (gIdx == 0) ? 0 : Math.round(screenH * 0.018f);
            catLp.bottomMargin = Math.round(screenH * 0.010f);
            galleryCol.addView(catTv, catLp);

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setClipChildren(false);
            row.setClipToPadding(false);

            for (int cIdx = 0; cIdx < group.items.size(); cIdx++) {
                final AvatarCatalog.AvatarItem item = group.items.get(cIdx);
                final int rowIdx = gIdx;
                final int colIdx = cIdx;
                final boolean isLeftEdge = (cIdx == 0);
                final boolean isRightEdge = (cIdx == group.items.size() - 1);
                final boolean isLastRow = (gIdx == groups.size() - 1);

                LinearLayout cell = new LinearLayout(activity);
                cell.setId(View.generateViewId());
                if (colIdx < cols) gridCells[rowIdx][colIdx] = cell;
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setClipChildren(false);
                cell.setClipToPadding(false);
                cell.setFocusable(true);
                cell.setFocusableInTouchMode(true);
                cell.setClickable(true);
                cell.setSoundEffectsEnabled(false);

                int padV = Math.round(screenH * 0.008f);
                cell.setPadding(0, padV, 0, padV);

                FrameLayout circleWrap = new FrameLayout(activity);
                int ringInset = Math.max(3, Math.round(screenH * 0.0038f));
                circleWrap.setPadding(ringInset, ringInset, ringInset, ringInset);

                ImageView avImg = new ImageView(activity);
                avImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
                avImg.setClipToOutline(true);
                avImg.setOutlineProvider(new ViewOutlineProvider() {
                    @Override
                    public void getOutline(View view, Outline outline) {
                        outline.setOval(0, 0, view.getWidth(), view.getHeight());
                    }
                });
                avImg.setTag(item.id);
                AvatarCatalog.loadBitmapAsync(activity, item.id, bmp -> {
                    if (bmp != null && item.id.equals(avImg.getTag())) {
                        avImg.setImageBitmap(bmp);
                    }
                });
                circleWrap.addView(avImg, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                cell.addView(circleWrap, new LinearLayout.LayoutParams(circleSz, circleSz));

                TextView lbl = new TextView(activity);
                lbl.setText(item.name);
                lbl.setTextColor(0xFFB6C6DF);
                lbl.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0155f);
                lbl.setGravity(Gravity.CENTER);
                lbl.setSingleLine(true);
                lbl.setEllipsize(TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams lLp = new LinearLayout.LayoutParams(
                        cellW, ViewGroup.LayoutParams.WRAP_CONTENT);
                lLp.topMargin = Math.round(screenH * 0.006f);
                cell.addView(lbl, lLp);

                allCircles.add(circleWrap);
                allIds.add(item.id);
                boolean isSel = currentAvatar[0].equals(item.id);
                styleAvatarRing(circleWrap, screenH, isSel, false);
                if (isSel && initialFocusRef[0] == null) {
                    initialFocusRef[0] = cell;
                }

                final View rowRef = row;
                final View catRef = catTv;
                cell.setOnFocusChangeListener((v, hasFocus) -> {
                    if (hasFocus && navSounds != null) navSounds.playMove();
                    boolean sel = currentAvatar[0].equals(item.id);
                    styleAvatarRing(circleWrap, screenH, sel, hasFocus);
                    lbl.setTextColor(hasFocus ? Color.WHITE : 0xFFB6C6DF);
                    lbl.setTypeface(Typeface.create(hasFocus ? "sans-serif-medium" : "sans-serif",
                            hasFocus ? Typeface.BOLD : Typeface.NORMAL));
                    MotionEngine.animateCardFocus(circleWrap, hasFocus, 1.10f);
                    v.setZ(hasFocus ? 20f : 0f);
                    if (hasFocus) {
                        scrollAvatarRowIntoView(scroll, galleryCol, rowRef, catRef, rowIdx == 0, screenH);
                    }
                });

                cell.setOnKeyListener((v, keyCode, event) -> {
                    if (event.getAction() == KeyEvent.ACTION_DOWN) {
                        if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                            MotionEngine.recordDpadDirection(-1, 0);
                            if (isLeftEdge) {
                                MotionEngine.triggerBoundaryBounce(circleWrap, View.FOCUS_LEFT);
                                if (navSounds != null) navSounds.playLimit();
                                return true;
                            }
                        } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                            MotionEngine.recordDpadDirection(1, 0);
                            if (isRightEdge) {
                                MotionEngine.triggerBoundaryBounce(circleWrap, View.FOCUS_RIGHT);
                                if (navSounds != null) navSounds.playLimit();
                                return true;
                            }
                        } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                            MotionEngine.recordDpadDirection(0, -1);
                        } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                            MotionEngine.recordDpadDirection(0, 1);
                            if (isLastRow) {
                                MotionEngine.triggerBoundaryBounce(circleWrap, View.FOCUS_DOWN);
                                if (navSounds != null) navSounds.playLimit();
                                return true;
                            }
                        }
                    }
                    return false;
                });

                cell.setOnClickListener(v -> {
                    if (navSounds != null) navSounds.playSelect();
                    currentAvatar[0] = item.id;
                    LauncherPrefs.setProfileAvatar(activity, item.id);
                    Bitmap selBmp = AvatarCatalog.loadBitmap(activity, item.id);
                    if (selBmp != null) previewImg.setImageBitmap(selBmp);
                    refreshSelectionRings.run();
                    if (cb != null) cb.onAvatarSelected(item.id);
                });

                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        cellW, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (!isRightEdge) cellLp.setMarginEnd(cellGap);
                row.addView(cell, cellLp);
            }

            galleryCol.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // Wire exact 2D grid D-pad navigation across all 7 rows x 8 columns + header pills!
        for (int r = 0; r < groups.size(); r++) {
            for (int c = 0; c < cols; c++) {
                View cur = gridCells[r][c];
                if (cur == null) continue;
                cur.setNextFocusLeftId(c > 0 && gridCells[r][c - 1] != null ? gridCells[r][c - 1].getId() : cur.getId());
                cur.setNextFocusRightId(c < cols - 1 && gridCells[r][c + 1] != null ? gridCells[r][c + 1].getId() : cur.getId());
                if (r == 0) {
                    int upId = (c >= 7) ? doneBtn.getId() : (c >= 5 ? googleBtn.getId() : editNameBtn.getId());
                    cur.setNextFocusUpId(upId);
                } else if (gridCells[r - 1][c] != null) {
                    cur.setNextFocusUpId(gridCells[r - 1][c].getId());
                }
                if (r < groups.size() - 1 && gridCells[r + 1][c] != null) {
                    cur.setNextFocusDownId(gridCells[r + 1][c].getId());
                } else {
                    cur.setNextFocusDownId(cur.getId());
                }
            }
        }
        if (groups.size() > 0) {
            if (gridCells[0][4] != null) editNameBtn.setNextFocusDownId(gridCells[0][4].getId());
            if (gridCells[0][6] != null) googleBtn.setNextFocusDownId(gridCells[0][6].getId());
            if (gridCells[0][7] != null) doneBtn.setNextFocusDownId(gridCells[0][7].getId());
        }
        View.OnFocusChangeListener scrollTopOnHeader = (v, hasFocus) -> {
            if (hasFocus) scroll.smoothScrollTo(0, 0);
        };
        editNameBtn.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && navSounds != null) navSounds.playMove();
            stylePill(editNameBtn, screenH, hasFocus);
            MotionEngine.animateCardFocus(v, hasFocus, 1.05f);
            scrollTopOnHeader.onFocusChange(v, hasFocus);
        });
        googleBtn.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && navSounds != null) navSounds.playMove();
            stylePill(googleBtn, screenH, hasFocus);
            MotionEngine.animateCardFocus(v, hasFocus, 1.05f);
            scrollTopOnHeader.onFocusChange(v, hasFocus);
        });
        doneBtn.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && navSounds != null) navSounds.playMove();
            stylePill(doneBtn, screenH, hasFocus);
            MotionEngine.animateCardFocus(v, hasFocus, 1.05f);
            scrollTopOnHeader.onFocusChange(v, hasFocus);
        });

        scroll.addView(galleryCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        outer.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        dialog.setContentView(outer);
        Window win = dialog.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams wlp = win.getAttributes();
            wlp.width = Math.round(screenW * 0.88f);
            wlp.height = Math.round(screenH * 0.86f);
            wlp.dimAmount = 0.78f;
            wlp.gravity = Gravity.CENTER;
            win.setAttributes(wlp);
        }

        dialog.show();
        View targetFocus = (initialFocusRef[0] != null) ? initialFocusRef[0] : doneBtn;
        targetFocus.post(targetFocus::requestFocus);
    }

    private static void styleAvatarRing(FrameLayout circleWrap, int screenH, boolean selected, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        if (focused) {
            d.setColor(0x28FFFFFF);
            d.setStroke(Math.max(3, Math.round(screenH * 0.0042f)), Color.WHITE);
            circleWrap.setElevation(22f);
        } else if (selected) {
            d.setColor(0x2260A5FA);
            d.setStroke(Math.max(3, Math.round(screenH * 0.0036f)), 0xFF60A5FA);
            circleWrap.setElevation(8f);
        } else {
            d.setColor(Color.TRANSPARENT);
            d.setStroke(1, 0x26FFFFFF);
            circleWrap.setElevation(2f);
        }
        circleWrap.setBackground(d);
    }

    private static TextView makeHeaderPill(Activity act, int screenW, int screenH,
                                           NavSoundPlayer navSounds, String label) {
        TextView tv = new TextView(act);
        tv.setText(label);
        tv.setTextColor(0xFFE6EEFF);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, screenH * 0.0175f);
        tv.setGravity(Gravity.CENTER);
        tv.setFocusable(true);
        tv.setFocusableInTouchMode(true);
        tv.setClickable(true);
        tv.setSoundEffectsEnabled(false);
        int px = Math.round(screenW * 0.015f);
        int py = Math.round(screenH * 0.0095f);
        tv.setPadding(px, py, px, py);
        stylePill(tv, screenH, false);
        tv.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus && navSounds != null) navSounds.playMove();
            stylePill(tv, screenH, hasFocus);
            MotionEngine.animateCardFocus(v, hasFocus, 1.06f);
        });
        return tv;
    }

    private static void scrollAvatarRowIntoView(ScrollView scroll, LinearLayout galleryCol,
                                                View rowView, View catView, boolean isFirstRow, int screenH) {
        if (scroll == null || galleryCol == null || rowView == null) return;
        scroll.post(() -> {
            int viewH = scroll.getHeight();
            if (viewH <= 0) return;
            if (isFirstRow) {
                scroll.smoothScrollTo(0, 0);
                return;
            }
            int top = (catView != null) ? catView.getTop() : rowView.getTop();
            int bottom = rowView.getBottom();
            int curY = scroll.getScrollY();
            int padTop = Math.round(screenH * 0.018f);
            int padBot = Math.round(screenH * 0.030f);
            int maxY = Math.max(0, galleryCol.getHeight() - viewH);
            int targetY = curY;
            if (bottom + padBot > curY + viewH) {
                targetY = Math.min(maxY, bottom - viewH + padBot);
            } else if (top - padTop < curY) {
                targetY = Math.max(0, top - padTop);
            }
            if (targetY != curY) {
                scroll.smoothScrollTo(0, targetY);
            }
        });
    }

    private static void stylePill(TextView tv, int screenH, boolean focused) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(screenH * 0.05f);
        d.setColor(focused ? Color.WHITE : 0x6616233A);
        d.setStroke(focused ? 2 : 1, focused ? Color.WHITE : 0x4EFFFFFF);
        tv.setBackground(d);
        tv.setTextColor(focused ? 0xFF0A0F1A : 0xFFEBF2FF);
        tv.setTypeface(Typeface.create("sans-serif-medium", focused ? Typeface.BOLD : Typeface.NORMAL));
    }
}
