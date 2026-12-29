package com.boxhome.launcher;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;

/**
 * Apple tvOS motion & 3D physics engine modeled directly on tvOS Launcher 4.1's exact curves:
 * - Focus scale: 1.0x -> 1.08x over 260ms (PathInterpolator(0.2, 0.0, 0.1, 1.0)) on gain,
 *   180ms (PathInterpolator(0.2, 0.0, 0.0, 1.0)) on loss.
 * - 3D Perspective: cameraDistance = 2240 * density (14 * 160 * density) with subtle
 *   directional 3D tilt impulse on D-pad focus arrival.
 * - 3D Boundary Nudge Bounce: +/-10dp translate + +/-5 deg 3D rotationX/Y over 90ms
 *   (DecelerateInterpolator), followed by 340ms elastic OvershootInterpolator(3.2f) snap-back!
 */
final class MotionEngine {

    static final float TILE_FOCUS_SCALE = 1.08f;
    static final long FOCUS_IN_MS = 260L;
    static final long FOCUS_OUT_MS = 180L;

    static final PathInterpolator FOCUS_IN_EASE = new PathInterpolator(0.2f, 0.0f, 0.1f, 1.0f);
    static final PathInterpolator FOCUS_OUT_EASE = new PathInterpolator(0.2f, 0.0f, 0.0f, 1.0f);
    static final PathInterpolator APPLE_GLIDE = new PathInterpolator(0.23f, 1.0f, 0.32f, 1.0f);
    static final PathInterpolator APPLE_SHEET = new PathInterpolator(0.32f, 0.72f, 0.0f, 1.0f);
    static final PathInterpolator TVOS_EASE = new PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f);
    static final DecelerateInterpolator DECEL = new DecelerateInterpolator();
    static final OvershootInterpolator BOUNCE_BACK = new OvershootInterpolator(3.2f);
    static final OvershootInterpolator TILT_SETTLE = new OvershootInterpolator(1.6f);

    private static final int TAG_BOUNCE_ANIM = 0x7f0e9101;
    private static final int TAG_TILT_ANIM = 0x7f0e9102;

    // Tracks last directional D-pad press so newly focused cards receive subtle 3D entry tilt!
    private static volatile int lastDpadDirX = 0;
    private static volatile int lastDpadDirY = 0;
    private static volatile long lastDpadAtMs = 0L;

    private MotionEngine() {}

    static void recordDpadDirection(int dx, int dy) {
        lastDpadDirX = dx;
        lastDpadDirY = dy;
        lastDpadAtMs = android.os.SystemClock.uptimeMillis();
    }

    static void ensurePerspective(View v) {
        if (v == null) return;
        float d = v.getResources().getDisplayMetrics().density;
        v.setCameraDistance(14.0f * d * 160.0f);
    }

    /**
     * Exact Apple tvOS card focus transition:
     * 1.08x elevation scale (260ms in / 180ms out) + directional 3D parallax entry tilt.
     */
    static void animateCardFocus(View card, boolean focused, float focusScale) {
        if (card == null) return;
        ensurePerspective(card);

        Object prevTilt = card.getTag(TAG_TILT_ANIM);
        if (prevTilt instanceof Animator) {
            ((Animator) prevTilt).cancel();
            card.setTag(TAG_TILT_ANIM, null);
        }

        float target = focused ? focusScale : 1.0f;
        long dur = focused ? FOCUS_IN_MS : FOCUS_OUT_MS;
        PathInterpolator ease = focused ? FOCUS_IN_EASE : FOCUS_OUT_EASE;

        card.animate().cancel();
        if (!focused) {
            card.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .translationZ(0f)
                    .rotationX(0f)
                    .rotationY(0f)
                    .translationX(0f)
                    .translationY(0f)
                    .setDuration(dur)
                    .setInterpolator(ease)
                    .start();
            return;
        }

        card.animate()
                .scaleX(target)
                .scaleY(target)
                .translationZ(18f)
                .setDuration(dur)
                .setInterpolator(ease)
                .start();

        // Subtle 3D tilt impulse matching the direction focus entered from (recent D-pad move <= 260ms)
        long age = android.os.SystemClock.uptimeMillis() - lastDpadAtMs;
        if (age <= 260L && (lastDpadDirX != 0 || lastDpadDirY != 0)) {
            float rotY = lastDpadDirX * 3.4f;
            float rotX = -lastDpadDirY * 3.2f;
            AnimatorSet out = new AnimatorSet();
            out.playTogether(
                    ObjectAnimator.ofFloat(card, View.ROTATION_Y, card.getRotationY(), rotY),
                    ObjectAnimator.ofFloat(card, View.ROTATION_X, card.getRotationX(), rotX)
            );
            out.setDuration(85L);
            out.setInterpolator(DECEL);

            AnimatorSet settle = new AnimatorSet();
            settle.playTogether(
                    ObjectAnimator.ofFloat(card, View.ROTATION_Y, rotY, 0f),
                    ObjectAnimator.ofFloat(card, View.ROTATION_X, rotX, 0f)
            );
            settle.setDuration(260L);
            settle.setInterpolator(TILT_SETTLE);

            AnimatorSet seq = new AnimatorSet();
            seq.playSequentially(out, settle);
            card.setTag(TAG_TILT_ANIM, seq);
            seq.start();
        } else {
            card.setRotationX(0f);
            card.setRotationY(0f);
        }
    }

    /**
     * Exact Apple tvOS 3D Boundary Nudge Bounce:
     * - Nudge out (90ms, DecelerateInterpolator): +/-10dp translation + +/-5 deg 3D rotation
     * - Spring back (340ms, OvershootInterpolator(3.2f)): elastic snap back to rest!
     *
     * @param direction One of View.FOCUS_LEFT, View.FOCUS_RIGHT, View.FOCUS_UP, View.FOCUS_DOWN
     */
    static void triggerBoundaryBounce(View target, int direction) {
        if (target == null) return;
        ensurePerspective(target);

        Object prev = target.getTag(TAG_BOUNCE_ANIM);
        if (prev instanceof Animator) {
            ((Animator) prev).cancel();
        }

        float density = target.getResources().getDisplayMetrics().density;
        boolean vertical = (direction == View.FOCUS_UP || direction == View.FOCUS_DOWN);
        int sign = (direction == View.FOCUS_RIGHT || direction == View.FOCUS_DOWN) ? 1 : -1;

        android.util.Property<View, Float> transProp = vertical ? View.TRANSLATION_Y : View.TRANSLATION_X;
        android.util.Property<View, Float> rotProp = vertical ? View.ROTATION_X : View.ROTATION_Y;

        float nudgePx = sign * 10.0f * density;
        float tiltDeg = (vertical ? -sign : sign) * 5.0f;

        AnimatorSet push = new AnimatorSet();
        push.playTogether(
                ObjectAnimator.ofFloat(target, transProp, 0f, nudgePx),
                ObjectAnimator.ofFloat(target, rotProp, 0f, tiltDeg)
        );
        push.setDuration(90L);
        push.setInterpolator(DECEL);

        AnimatorSet springBack = new AnimatorSet();
        springBack.playTogether(
                ObjectAnimator.ofFloat(target, transProp, nudgePx, 0f),
                ObjectAnimator.ofFloat(target, rotProp, tiltDeg, 0f)
        );
        springBack.setDuration(340L);
        springBack.setInterpolator(BOUNCE_BACK);

        AnimatorSet full = new AnimatorSet();
        full.playSequentially(push, springBack);
        target.setTag(TAG_BOUNCE_ANIM, full);
        full.start();
    }
}
