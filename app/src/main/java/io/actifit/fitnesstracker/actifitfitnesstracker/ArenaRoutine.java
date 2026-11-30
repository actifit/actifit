package io.actifit.fitnesstracker.actifitfitnesstracker;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Routine content for routine (check-in) Arena challenges — Trello #184/#189.
 *
 * Copied word for word from actifit-landingpage utils/arenaRoutine.js (MOBILITY_ROUTINE)
 * so the app and the web say the same thing. English only for now; translating it is a
 * follow-up card (#199). No Android imports: the activities map {@link Move#key} onto a
 * drawable.
 */
public final class ArenaRoutine {

    public static final class Move {
        public final String key;
        public final String name;
        public final String focus;
        public final String reps;
        public final List<String> cues;

        Move(String key, String name, String focus, String reps, String... cues) {
            this.key = key;
            this.name = name;
            this.focus = focus;
            this.reps = reps;
            this.cues = Collections.unmodifiableList(Arrays.asList(cues));
        }
    }

    public final int minutes;
    public final String safety;
    public final List<Move> moves;

    private ArenaRoutine(int minutes, String safety, Move... moves) {
        this.minutes = minutes;
        this.safety = safety;
        this.moves = Collections.unmodifiableList(Arrays.asList(moves));
    }

    // The 14-Day Mobility routine (approved 2026-11-28). Source: @markus.moves,
    // re-described in our own words; illustrations are our own placeholder line art.
    public static final ArenaRoutine MOBILITY = new ArenaRoutine(
            6,
            "Stay in a comfortable range. Stop if anything pinches in the hip.",
            new Move("couch-knee-drop", "Couch knee drop", "Hip flexors", "20 each side",
                    "Sit on the couch with one leg folded on the seat beside you",
                    "Lower that knee to the floor into a half-kneel, then come back up",
                    "Put a cushion under the knee if the floor is hard"),
            new Move("figure4-hip-thrust", "Figure-4 hip thrust", "Glutes and outer hip", "20 each side",
                    "Hands on the seat behind you, one ankle resting on the other knee",
                    "Keep the ankle on the knee the whole time",
                    "Dip your hips low in front of the couch, then thrust them up and forward"),
            new Move("seated-windshield-wipers", "Seated windshield wipers", "Hip rotation", "15 reps",
                    "Sit on the couch edge, feet planted wide",
                    "Lean back slightly, hands on the seat behind you",
                    "Let both knees sway to one side, then the other"),
            new Move("couch-hip-lift", "Couch hip lift", "Glutes", "10 reps",
                    "Sit on the floor in front of the couch, hands on the seat behind you",
                    "Press through your heels and lift your hips",
                    "Lower slowly and repeat"),
            new Move("tabletop-kicks", "Tabletop kicks", "Hip control", "8 each side",
                    "Hands on the seat behind you, hips lifted forward into a tabletop",
                    "Drive one knee up, then kick that leg straight forward",
                    "Pull it back, plant the foot, and switch sides")
    );

    /** The routine for a challenge's metric (only the mobility routine exists today). */
    public static ArenaRoutine forMetric(String metric) {
        return ArenaLogic.isRoutine(metric) ? MOBILITY : null;
    }
}
