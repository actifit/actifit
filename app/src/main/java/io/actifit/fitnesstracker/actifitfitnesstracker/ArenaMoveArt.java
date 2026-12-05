package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.graphics.ImageDecoder;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.provider.Settings;
import android.widget.ImageView;

/**
 * Move pictures for routine challenges (#189): an animated loop of the move (animated
 * WebP in res/raw, ~4 s) so people see how it is done, or the still frame when the
 * user has turned animations off (Settings &gt; Accessibility, animator scale 0).
 */
final class ArenaMoveArt {
    private ArenaMoveArt() {}

    /** Raw resource of the animated loop for a move key, or 0. */
    static int loopRes(String key) {
        switch (key) {
            case "couch-knee-drop": return R.raw.arena_loop_couch_knee_drop;
            case "figure4-hip-thrust": return R.raw.arena_loop_figure4_hip_thrust;
            case "seated-windshield-wipers": return R.raw.arena_loop_seated_windshield_wipers;
            case "couch-hip-lift": return R.raw.arena_loop_couch_hip_lift;
            case "tabletop-kicks": return R.raw.arena_loop_tabletop_kicks;
            default: return 0;
        }
    }

    static boolean reduceMotion(Context ctx) {
        try {
            return Settings.Global.getFloat(ctx.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Show a move of {@code routine}: served art (URLs) when the routine has it, else the
     * bundled drawables for {@code key}. {@code small} picks the list-row loop (loop_sm).
     */
    static void show(ImageView view, ArenaRoutine routine, String key, boolean small) {
        ArenaRoutine.Art art = routine == null ? null : routine.art(key);
        if (art == null) {
            // the player reuses one view: a previous move's loop must not land on this one
            try {
                com.bumptech.glide.Glide.with(view).clear(view);
            } catch (Exception ignored) {
            }
            show(view, key);
            return;
        }
        stop(view);
        // The still is the loop's first frame, as on iOS (the served `still` is an .svg,
        // which is for the website only).
        String loop = small && art.loopSmall != null ? art.loopSmall : art.loop;
        com.bumptech.glide.RequestManager glide;
        try {
            glide = com.bumptech.glide.Glide.with(view);
        } catch (Exception e) {
            return;   // the screen is already gone
        }
        if (loop == null) {
            glide.clear(view);
            show(view, key);   // the bundled drawable, if this key has one
            return;
        }
        int fallback = ArenaRoutinePlayerActivity.artRes(key);
        if (reduceMotion(view.getContext())) {
            com.bumptech.glide.RequestBuilder<android.graphics.Bitmap> still = glide.asBitmap().load(loop);
            (fallback != 0 ? still.placeholder(fallback).error(fallback) : still).into(view);
        } else {
            com.bumptech.glide.RequestBuilder<android.graphics.drawable.Drawable> anim = glide.load(loop);
            (fallback != 0 ? anim.placeholder(fallback).error(fallback) : anim).into(view);
        }
    }

    private static final java.util.concurrent.ExecutorService DECODER =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    /**
     * Show the move in {@code view}: the animated loop, or the still frame on reduced
     * motion / any error. Decoding runs off the main thread at the view's size; the
     * still is shown meanwhile. A view that has been re-bound to another move, or
     * detached, ignores a late result.
     */
    static void show(ImageView view, String key) {
        Context ctx = view.getContext().getApplicationContext();
        int still = ArenaRoutinePlayerActivity.artRes(key);
        stop(view);
        if (still != 0) view.setImageResource(still);
        else view.setImageDrawable(null);
        int loop = loopRes(key);
        if (loop == 0 || reduceMotion(ctx)) return;
        view.setTag(R.id.arena_move_art_key, key);
        final int target = Math.max(view.getLayoutParams() != null && view.getLayoutParams().width > 0
                ? view.getLayoutParams().width : 0, 1);
        DECODER.execute(() -> {
            Drawable d;
            try {
                ImageDecoder.Source src = ImageDecoder.createSource(ctx.getResources(), loop);
                d = ImageDecoder.decodeDrawable(src, (decoder, info, s) -> {
                    int w = info.getSize().getWidth();
                    if (target > 1 && target < w) decoder.setTargetSize(target, target * info.getSize().getHeight() / w);
                });
            } catch (Exception e) {
                return;   // keep the still
            }
            final Drawable result = d;
            view.post(() -> {
                if (!key.equals(view.getTag(R.id.arena_move_art_key)) || !view.isAttachedToWindow()) return;
                view.setImageDrawable(result);
                if (result instanceof AnimatedImageDrawable) {
                    AnimatedImageDrawable a = (AnimatedImageDrawable) result;
                    a.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                    a.start();
                }
            });
        });
    }

    /** Stop a running loop in {@code view} (call before re-binding and when the screen closes). */
    static void stop(ImageView view) {
        if (view == null) return;
        view.setTag(R.id.arena_move_art_key, null);
        Drawable d = view.getDrawable();
        if (d instanceof AnimatedImageDrawable) ((AnimatedImageDrawable) d).stop();
    }
}
