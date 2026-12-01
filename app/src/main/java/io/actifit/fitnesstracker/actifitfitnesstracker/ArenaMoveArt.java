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

    /** Show the move in {@code view}: the animated loop, or the still on reduced motion / any error. */
    static void show(ImageView view, String key) {
        Context ctx = view.getContext();
        int still = ArenaRoutinePlayerActivity.artRes(key);
        int loop = loopRes(key);
        if (loop != 0 && !reduceMotion(ctx)) {
            try {
                Drawable d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ctx.getResources(), loop));
                view.setImageDrawable(d);
                if (d instanceof AnimatedImageDrawable) {
                    AnimatedImageDrawable a = (AnimatedImageDrawable) d;
                    a.setRepeatCount(AnimatedImageDrawable.REPEAT_INFINITE);
                    a.start();
                }
                return;
            } catch (Exception ignored) {
                // fall back to the still frame
            }
        }
        if (still != 0) view.setImageResource(still);
        else view.setImageDrawable(null);
    }
}
