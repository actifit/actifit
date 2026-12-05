package io.actifit.fitnesstracker.actifitfitnesstracker;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The timed steps of a hold move (#203): every set holds for {@code value} seconds (once
 * per side when the dose is per side), with {@code rest_s} between sets and a short pause
 * to switch sides. No Android imports; the player drives the clock.
 */
final class ArenaHoldPlan {
    private ArenaHoldPlan() {}

    /** Seconds given to change sides inside a set. */
    static final int SWITCH_S = 5;

    static final int HOLD = 0;
    static final int REST = 1;
    static final int SWITCH = 2;

    static final class Phase {
        final int kind;
        /** 1-based set this phase belongs to (a rest belongs to the set it follows). */
        final int set;
        /** 0 = not per side, 1 = first side, 2 = second side. */
        final int side;
        final int seconds;

        Phase(int kind, int set, int side, int seconds) {
            this.kind = kind;
            this.set = set;
            this.side = side;
            this.seconds = seconds;
        }
    }

    /** The phases of a hold dose in order; empty for a reps dose or no dose. */
    static List<Phase> phases(ArenaRoutine.Dose d) {
        if (d == null || !d.isHold() || d.value <= 0) return Collections.emptyList();
        List<Phase> out = new ArrayList<>();
        int sets = Math.max(1, d.sets);
        for (int set = 1; set <= sets; set++) {
            if (d.perSide) {
                out.add(new Phase(HOLD, set, 1, d.value));
                out.add(new Phase(SWITCH, set, 1, SWITCH_S));
                out.add(new Phase(HOLD, set, 2, d.value));
            } else {
                out.add(new Phase(HOLD, set, 0, d.value));
            }
            if (set < sets && d.restS > 0) out.add(new Phase(REST, set, 0, d.restS));
        }
        return Collections.unmodifiableList(out);
    }

    /** Total seconds of a plan (holds, switches and rests). */
    static int totalSeconds(List<Phase> phases) {
        int t = 0;
        for (Phase p : phases) t += p.seconds;
        return t;
    }

    /** "0:45", "1:05", "10:00" for a remaining time in ms, rounded up to the second. */
    static String clock(long remainingMs) {
        long s = Math.max(0, (remainingMs + 999) / 1000);
        return (s / 60) + ":" + (s % 60 < 10 ? "0" : "") + (s % 60);
    }
}
