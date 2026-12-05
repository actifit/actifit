package io.actifit.fitnesstracker.actifitfitnesstracker;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Routine content for routine (check-in) Arena challenges — Trello #184/#189/#203.
 *
 * Two sources: the bundled 14-Day Mobility routine ({@link #MOBILITY}, copied word for word
 * from actifit-landingpage utils/arenaRoutine.js), and routines served by the bot at
 * {@code arena/routines/:id} ({@link #fromJson}), picked by the challenge's routine_id.
 * No Android imports: the activities map moves onto drawables or art URLs.
 */
public final class ArenaRoutine {

    public static final String LEVEL_EASY = "easy";
    public static final String LEVEL_STANDARD = "standard";
    public static final String LEVEL_HARD = "hard";
    /** Picker order; a routine offers any subset of these. */
    public static final List<String> LEVEL_ORDER =
            Collections.unmodifiableList(Arrays.asList(LEVEL_EASY, LEVEL_STANDARD, LEVEL_HARD));

    /** How much of a move: {@code value} reps, or a {@code value}-second hold. */
    public static final class Dose {
        public static final String REPS = "reps";
        public static final String HOLD = "hold";

        public final String type;
        public final int value;
        public final boolean perSide;
        public final int sets;
        public final int restS;

        public Dose(String type, int value, boolean perSide, int sets, int restS) {
            this.type = type;
            this.value = value;
            this.perSide = perSide;
            this.sets = sets;
            this.restS = restS;
        }

        public boolean isHold() {
            return HOLD.equals(type);
        }
    }

    /** Art for one move: absolute URLs, any of them may be null. */
    public static final class Art {
        public final String still;
        public final String loop;
        public final String loopSmall;

        Art(String still, String loop, String loopSmall) {
            this.still = still;
            this.loop = loop;
            this.loopSmall = loopSmall;
        }
    }

    public static final class Move {
        public final String key;
        public final String name;
        public final String focus;
        /** Ready-made dose text (bundled routine only); null when {@link #dose} describes it. */
        public final String reps;
        /** Structured dose (served routines); null for the bundled routine. */
        public final Dose dose;
        public final List<String> cues;

        Move(String key, String name, String focus, String reps, String... cues) {
            this(key, name, focus, reps, null, Arrays.asList(cues));
        }

        Move(String key, String name, String focus, String reps, Dose dose, List<String> cues) {
            this.key = key;
            this.name = name;
            this.focus = focus;
            this.reps = reps;
            this.dose = dose;
            this.cues = Collections.unmodifiableList(new ArrayList<>(cues));
        }
    }

    /** Empty for the bundled routine. */
    public final String id;
    public final int version;
    public final int minutes;
    /** English base text; use {@link #title(String)} / {@link #safety(String)} to show it. */
    public final String title;
    public final String safety;
    /** Level → moves as shown, in {@link #LEVEL_ORDER}; only the levels the routine offers. */
    public final Map<String, List<Move>> levels;
    /** Levels whose text is the translation (it covers every field shown); the rest are English. */
    private final java.util.Set<String> localized;
    private final String titleTr;
    private final String safetyTr;
    public final String defaultLevel;
    /** The default level's moves. */
    public final List<Move> moves;
    private final Map<String, Art> art;

    private ArenaRoutine(String id, int version, int minutes, String title, String safety,
                         Map<String, List<Move>> levels, String defaultLevel, Map<String, Art> art,
                         java.util.Set<String> localized, String titleTr, String safetyTr) {
        this.id = id;
        this.version = version;
        this.minutes = minutes;
        this.title = title;
        this.safety = safety;
        this.localized = Collections.unmodifiableSet(localized);
        this.titleTr = titleTr;
        this.safetyTr = safetyTr;
        this.levels = Collections.unmodifiableMap(levels);
        this.defaultLevel = defaultLevel;
        this.moves = levels.get(defaultLevel);
        this.art = Collections.unmodifiableMap(art);
    }

    private ArenaRoutine(int minutes, String safety, Move... moves) {
        this("", 1, minutes, "", safety, single(Arrays.asList(moves)), LEVEL_STANDARD, new LinkedHashMap<>(),
                new java.util.HashSet<>(), "", "");
    }

    private static Map<String, List<Move>> single(List<Move> moves) {
        Map<String, List<Move>> m = new LinkedHashMap<>();
        m.put(LEVEL_STANDARD, Collections.unmodifiableList(moves));
        return m;
    }

    /** True when the routine offers a choice of level. */
    public boolean hasLevels() {
        return levels.size() > 1;
    }

    /** The moves for {@code level}, or the default level's when it isn't offered. */
    public List<Move> moves(String level) {
        List<Move> l = level == null ? null : levels.get(level);
        return l != null ? l : moves;
    }

    /** A level this routine offers: {@code level} if it does, else the default. */
    public String resolveLevel(String level) {
        return level != null && levels.containsKey(level) ? level : defaultLevel;
    }

    /**
     * Whether {@code level} shows the translation. All or nothing, as on the web and iOS:
     * a translation is used only when it covers the title, the safety line and every
     * move's name, focus and cues for that level; otherwise the whole level is English
     * (and laid out left to right).
     */
    public boolean isLocalized(String level) {
        return localized.contains(resolveLevel(level));
    }

    public String title(String level) {
        return isLocalized(level) ? titleTr : title;
    }

    public String safety(String level) {
        return isLocalized(level) ? safetyTr : safety;
    }

    /** Served art for a move key, or null (the bundled routine uses drawables). */
    public Art art(String key) {
        return key == null ? null : art.get(key);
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

    /** The bundled routine for a challenge's metric: Mobility for routine_completion only. */
    public static ArenaRoutine forMetric(String metric) {
        return ArenaLogic.METRIC_ROUTINE.equals(metric) ? MOBILITY : null;
    }

    // ---- Served routines (GET arena/routines/:id) ------------------------------------

    private static final int MAX_MOVES = 30;
    private static final int MAX_CUES = 10;
    private static final int MAX_DOSE_VALUE = 3600;
    private static final int MAX_SETS = 20;
    private static final int MAX_MINUTES = 600;

    /**
     * Parses a served routine, with text in {@code locale} (a language tag such as "de" or
     * "pt-BR") where the routine's i18n block has it and English otherwise. Returns null when
     * the document has no id or no level with at least one usable move.
     */
    public static ArenaRoutine fromJson(JSONObject o, String locale) {
        if (o == null) return null;
        String id = str(o, "id");
        if (id.isEmpty()) return null;
        JSONObject tr = translation(o.optJSONObject("i18n"), locale);
        JSONObject trMoves = tr == null ? null : tr.optJSONObject("moves");

        String title = str(o, "title");
        String safety = str(o, "safety");
        String titleTr = tr == null ? "" : str(tr, "title");
        String safetyTr = tr == null ? "" : str(tr, "safety");
        boolean headerTr = !titleTr.isEmpty() && (safety.isEmpty() || !safetyTr.isEmpty());

        Map<String, List<Move>> levels = new LinkedHashMap<>();
        java.util.Set<String> localized = new java.util.HashSet<>();
        JSONObject lv = o.optJSONObject("levels");
        if (lv != null) {
            for (String level : LEVEL_ORDER) {
                JSONObject l = lv.optJSONObject(level);
                JSONArray arr = l == null ? null : l.optJSONArray("moves");
                if (arr == null) continue;
                List<Move> moves = new ArrayList<>();
                List<Move> translated = headerTr && trMoves != null ? new ArrayList<>() : null;
                for (int i = 0; i < arr.length() && moves.size() < MAX_MOVES; i++) {
                    Move m = moveFromJson(arr.optJSONObject(i));
                    if (m == null) continue;
                    moves.add(m);
                    if (translated != null) {
                        Move t = translate(m, trMoves.optJSONObject(m.key));
                        if (t == null) translated = null;
                        else translated.add(t);
                    }
                }
                if (moves.isEmpty()) continue;
                if (translated != null) {
                    levels.put(level, Collections.unmodifiableList(translated));
                    localized.add(level);
                } else {
                    levels.put(level, Collections.unmodifiableList(moves));
                }
            }
        }
        if (levels.isEmpty()) return null;
        String def = str(o, "default_level");
        if (!levels.containsKey(def)) def = levels.containsKey(LEVEL_STANDARD) ? LEVEL_STANDARD : levels.keySet().iterator().next();

        Map<String, Art> art = new LinkedHashMap<>();
        JSONObject a = o.optJSONObject("art");
        JSONObject am = a == null ? null : a.optJSONObject("moves");
        if (am != null) {
            String base = str(a, "base");
            java.util.Iterator<String> keys = am.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                JSONObject e = am.optJSONObject(k);
                if (e == null) continue;
                art.put(k, new Art(artUrl(base, str(e, "still")), artUrl(base, str(e, "loop")),
                        artUrl(base, str(e, "loop_sm"))));
            }
        }

        return new ArenaRoutine(id, o.optInt("version", 1), Math.max(1, Math.min(MAX_MINUTES, o.optInt("minutes", 1))),
                title, safety, levels, def, art, localized, titleTr, safetyTr);
    }

    /**
     * {@code m} in the translation {@code t}, or null unless {@code t} covers every field
     * the English move shows: name, focus (when it has one) and cues (when it has any).
     */
    private static Move translate(Move m, JSONObject t) {
        if (t == null) return null;
        String name = str(t, "name");
        String focus = str(t, "focus");
        List<String> cues = strings(t.optJSONArray("cues"));
        if (name.isEmpty() || (!m.focus.isEmpty() && focus.isEmpty()) || (!m.cues.isEmpty() && cues.isEmpty())) return null;
        return new Move(m.key, name, focus.isEmpty() ? m.focus : focus, null, m.dose, cues);
    }

    private static Move moveFromJson(JSONObject m) {
        if (m == null) return null;
        String key = str(m, "key");
        String name = str(m, "name");
        JSONObject d = m.optJSONObject("dose");
        if (key.isEmpty() || name.isEmpty() || d == null) return null;
        String type = str(d, "type");
        if (!Dose.REPS.equals(type) && !Dose.HOLD.equals(type)) return null;
        int value = d.optInt("value", 0);
        if (value <= 0 || value > MAX_DOSE_VALUE) return null;
        int sets = Math.max(1, Math.min(MAX_SETS, d.optInt("sets", 1)));
        int rest = Math.max(0, Math.min(MAX_DOSE_VALUE, d.optInt("rest_s", 0)));
        Dose dose = new Dose(type, value, d.optBoolean("per_side", false), sets, rest);

        return new Move(key, name, str(m, "focus"), null, dose, strings(m.optJSONArray("cues")));
    }

    /** The i18n entry for a locale: exact tag ("pt-BR"), then its language ("pt"); English is the base. */
    private static JSONObject translation(JSONObject i18n, String locale) {
        if (i18n == null || locale == null || locale.isEmpty()) return null;
        String tag = locale.replace('_', '-');
        String lang = tag.split("-")[0].toLowerCase(Locale.ROOT);
        if ("en".equals(lang)) return null;
        java.util.Iterator<String> keys = i18n.keys();
        String langMatch = null;
        while (keys.hasNext()) {
            String k = keys.next();
            if (k.replace('_', '-').equalsIgnoreCase(tag)) return i18n.optJSONObject(k);
            if (langMatch == null && k.equalsIgnoreCase(lang)) langMatch = k;
        }
        return langMatch == null ? null : i18n.optJSONObject(langMatch);
    }

    /** Only https art is used; a relative path is resolved against {@code base}. */
    static String artUrl(String base, String path) {
        if (path == null || path.isEmpty()) return null;
        String url = path.contains("://") ? path
                : base == null || base.isEmpty() ? null
                : (base.endsWith("/") ? base : base + "/") + (path.startsWith("/") ? path.substring(1) : path);
        return url != null && url.startsWith("https://") ? url : null;
    }

    private static List<String> strings(JSONArray arr) {
        List<String> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length() && out.size() < MAX_CUES; i++) {
            String s = arr.isNull(i) ? "" : arr.optString(i, "").trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    private static String str(JSONObject o, String key) {
        return o == null || o.isNull(key) ? "" : o.optString(key, "").trim();
    }
}
