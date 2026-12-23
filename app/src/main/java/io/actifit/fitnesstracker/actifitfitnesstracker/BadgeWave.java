package io.actifit.fitnesstracker.actifitfitnesstracker;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * The server-checked badges (actifit-bot badges.js, "wave 1"): families with ordered tiers plus
 * limited editions. The bot owns the catalog and the rules; the app only reads
 * GET /badgeCatalog and GET /badgeProgress/:user and claims through {@link BadgesApi#claim}.
 *
 * Pure parsing and rules, so it is unit-tested off-device. The web, Android and iOS apps all
 * read art from the catalog's paths on actifit.io.
 */
public final class BadgeWave {

    private BadgeWave() {}

    static final String SITE = "https://actifit.io";

    public static final class Tier {
        public final int level;
        public final String badge;
        public final long target;
        public final String tier; // bronze, silver, gold, platinum, diamond
        public final String art;

        Tier(int level, String badge, long target, String tier, String art) {
            this.level = level;
            this.badge = badge;
            this.target = target;
            this.tier = tier;
            this.art = art;
        }
    }

    public static final class Family {
        public final String id, name, desc, unit;
        public final List<Tier> tiers;

        Family(String id, String name, String desc, String unit, List<Tier> tiers) {
            this.id = id;
            this.name = name;
            this.desc = desc;
            this.unit = unit;
            this.tiers = tiers;
        }

        public Tier tier(int level) {
            return level >= 1 && level <= tiers.size() ? tiers.get(level - 1) : null;
        }
    }

    public static final class Limited {
        public final String id, badge, name, desc, unit, art;
        public final long target, fromMs, untilMs, claimUntilMs;
        /** Comes with a purchase (Yule Log, #78): no target, nothing to claim. */
        public final boolean purchased;

        Limited(String id, String badge, String name, String desc, String unit, String art,
                long target, long fromMs, long untilMs, long claimUntilMs, boolean purchased) {
            this.id = id;
            this.badge = badge;
            this.name = name;
            this.desc = desc;
            this.unit = unit;
            this.art = art;
            this.target = target;
            this.fromMs = fromMs;
            this.untilMs = untilMs;
            this.claimUntilMs = claimUntilMs;
            this.purchased = purchased;
        }
    }

    public static final class Catalog {
        public final List<Family> families;
        public final List<Limited> limited;

        Catalog(List<Family> families, List<Limited> limited) {
            this.families = families;
            this.limited = limited;
        }

        public Family family(String id) {
            for (Family f : families) if (f.id.equals(id)) return f;
            return null;
        }

        public Limited limited(String id) {
            for (Limited l : limited) if (l.id.equals(id) || l.badge.equals(id)) return l;
            return null;
        }

        /** Display name of any wave badge id ("Explorer II", "Endorphin Rush"); null if unknown. */
        public String nameOf(String badge) {
            Limited l = limited(badge);
            if (l != null) return l.name;
            String[] p = parseTiered(badge);
            Family f = p == null ? null : family(p[0]);
            return f == null || f.tier(Integer.parseInt(p[1])) == null ? null
                    : f.name + " " + roman(Integer.parseInt(p[1]));
        }

        /** Art path of any wave badge id; null if unknown. */
        public String artOf(String badge) {
            Limited l = limited(badge);
            if (l != null) return l.art;
            String[] p = parseTiered(badge);
            Family f = p == null ? null : family(p[0]);
            Tier t = f == null ? null : f.tier(Integer.parseInt(p[1]));
            return t == null ? null : t.art;
        }
    }

    /**
     * Levels of {@code f} reached but not held yet, counted as the bot's /badgeClaimable does
     * (badge_claims.js): from the next level up, stopping at the first one not reached. The
     * dashboard shows that count; the card claims them one at a time, lowest first.
     */
    public static int readyLevels(Family f, FamilyProgress fp) {
        if (f == null || fp == null || fp.next == null || !fp.next.claimable) return 0;
        int n = 0;
        for (int level = Math.max(1, fp.claimedLevel + 1); level <= f.tiers.size(); level++) {
            if (!(fp.value >= f.tier(level).target)) break;
            n++;
        }
        return Math.max(1, n); // the server said the next one is claimable
    }

    /** One family's state for a user. {@code next} is null once every tier is claimed. */
    public static final class FamilyProgress {
        public final String id;
        public final long value;
        public final int claimedLevel;
        public final Next next;

        FamilyProgress(String id, long value, int claimedLevel, Next next) {
            this.id = id;
            this.value = value;
            this.claimedLevel = claimedLevel;
            this.next = next;
        }
    }

    public static final class Next {
        public final int level;
        public final String badge;
        public final long target;
        public final boolean claimable;

        Next(int level, String badge, long target, boolean claimable) {
            this.level = level;
            this.badge = badge;
            this.target = target;
            this.claimable = claimable;
        }
    }

    public static final class LimitedProgress {
        public final String id;
        public final long value, target;
        public final boolean open, claimed, claimable;

        LimitedProgress(String id, long value, long target, boolean open, boolean claimed, boolean claimable) {
            this.id = id;
            this.value = value;
            this.target = target;
            this.open = open;
            this.claimed = claimed;
            this.claimable = claimable;
        }
    }

    public static final class Progress {
        public final Map<String, FamilyProgress> families;
        public final Map<String, LimitedProgress> limited;

        Progress(Map<String, FamilyProgress> families, Map<String, LimitedProgress> limited) {
            this.families = families;
            this.limited = limited;
        }

        /** How many badges can be claimed now (each family offers at most its next tier). */
        public int claimableCount() {
            int n = 0;
            for (FamilyProgress f : families.values()) if (f.next != null && f.next.claimable) n++;
            for (LimitedProgress l : limited.values()) if (l.claimable) n++;
            return n;
        }
    }

    // ── parsing ──────────────────────────────────────────────────────────────────

    /** The catalog, or null when the reply isn't one. Malformed entries are skipped. */
    public static Catalog parseCatalog(String body) {
        try {
            JSONObject o = new JSONObject(body);
            JSONArray fams = o.getJSONArray("families");
            List<Family> families = new ArrayList<>();
            for (int i = 0; i < fams.length(); i++) {
                JSONObject f = fams.optJSONObject(i);
                if (f == null || f.optString("id").isEmpty()) continue;
                JSONArray ts = f.optJSONArray("tiers");
                List<Tier> tiers = new ArrayList<>();
                for (int j = 0; ts != null && j < ts.length(); j++) {
                    JSONObject t = ts.optJSONObject(j);
                    if (t == null || t.optInt("level") != j + 1 || !isArtPath(t.optString("art"))) {
                        tiers = null; // tiers must be in order, or the levels can't be trusted
                        break;
                    }
                    tiers.add(new Tier(j + 1, t.optString("badge"), t.optLong("target"),
                            t.optString("tier"), t.optString("art")));
                }
                if (tiers == null || tiers.isEmpty()) continue;
                families.add(new Family(f.getString("id"), f.optString("name"), f.optString("desc"),
                        f.optString("unit"), Collections.unmodifiableList(tiers)));
            }
            List<Limited> limited = new ArrayList<>();
            JSONArray lims = o.optJSONArray("limited");
            for (int i = 0; lims != null && i < lims.length(); i++) {
                JSONObject l = lims.optJSONObject(i);
                if (l == null || l.optString("id").isEmpty() || !isArtPath(l.optString("art"))) continue;
                boolean purchased = "purchase".equals(l.optString("granted"));
                long from = parseIso(l.optString("from"));
                long until = parseIso(l.optString("until"));
                long claimUntil = parseIso(l.optString("claim_until"));
                if (from < 0 || until < 0 || claimUntil < 0) {
                    // a bought badge still has to show once held; without dates it just has no card
                    if (!purchased) continue;
                    from = until = claimUntil = 0;
                }
                limited.add(new Limited(l.getString("id"), l.optString("badge", l.getString("id")),
                        l.optString("name"), l.optString("desc"), l.optString("unit"), l.optString("art"),
                        l.optLong("target"), from, until, claimUntil, purchased));
            }
            if (families.isEmpty() && limited.isEmpty()) return null;
            return new Catalog(Collections.unmodifiableList(families), Collections.unmodifiableList(limited));
        } catch (Exception e) {
            return null;
        }
    }

    /** The bot's /badgeClaimable reply (#220): the one count every platform shows. */
    public static final class Claimable {
        public final int count;
        /** Badge ids and their (English) names, in the bot's order. */
        public final List<String> ids;
        public final List<String> names;

        Claimable(int count, List<String> ids, List<String> names) {
            this.count = count;
            this.ids = ids;
            this.names = names;
        }
    }

    private static final int MAX_CLAIMABLE = 200;

    /**
     * Parses /badgeClaimable. A reply whose status isn't "success" means nothing to claim
     * (count 0); null when the body isn't such a reply at all, so the caller may fall back.
     */
    public static Claimable parseClaimable(String body) {
        JSONObject o;
        try {
            o = new JSONObject(body == null ? "" : body);
        } catch (Exception e) {
            return null;
        }
        List<String> ids = new ArrayList<>();
        List<String> names = new ArrayList<>();
        if (!"success".equals(o.optString("status"))) return new Claimable(0, ids, names);
        JSONArray arr = o.optJSONArray("badges");
        for (int i = 0; arr != null && i < arr.length() && ids.size() < MAX_CLAIMABLE; i++) {
            JSONObject b = arr.optJSONObject(i);
            String id = b == null ? "" : b.optString("badge", "").trim();
            if (id.isEmpty() || id.length() > 80) continue;
            String name = b.optString("name", "").trim();
            ids.add(id);
            names.add(name.length() > 80 ? "" : name);
        }
        int count = o.optInt("count", ids.size());
        if (count < 0) count = 0;
        return new Claimable(Math.min(count, MAX_CLAIMABLE), ids, names);
    }

    /** A user's progress, or null when the reply isn't a successful one. */
    public static Progress parseProgress(String body) {
        try {
            JSONObject o = new JSONObject(body);
            if (!"success".equals(o.optString("status"))) return null;
            Map<String, FamilyProgress> fams = new HashMap<>();
            JSONArray fa = o.getJSONArray("families");
            for (int i = 0; i < fa.length(); i++) {
                JSONObject f = fa.optJSONObject(i);
                if (f == null) continue;
                JSONObject n = f.optJSONObject("next");
                Next next = n == null ? null : new Next(n.optInt("level"), n.optString("badge"),
                        n.optLong("target"), n.optBoolean("claimable"));
                fams.put(f.optString("id"), new FamilyProgress(f.optString("id"), f.optLong("value"),
                        Math.max(0, f.optInt("claimedLevel")), next)); // never below 0: the ready count and tiles agree
            }
            Map<String, LimitedProgress> lims = new HashMap<>();
            JSONArray la = o.optJSONArray("limited");
            for (int i = 0; la != null && i < la.length(); i++) {
                JSONObject l = la.optJSONObject(i);
                if (l == null) continue;
                lims.put(l.optString("id"), new LimitedProgress(l.optString("id"), l.optLong("value"),
                        l.optLong("target"), l.optBoolean("open"), l.optBoolean("claimed"),
                        l.optBoolean("claimable")));
            }
            return new Progress(fams, lims);
        } catch (Exception e) {
            return null;
        }
    }

    // ── rules the UI needs ───────────────────────────────────────────────────────

    /** {family, level} of a tiered id like "explorer_lev_2", else null. */
    static String[] parseTiered(String badge) {
        if (badge == null) return null;
        int i = badge.lastIndexOf("_lev_");
        if (i <= 0) return null;
        String lvl = badge.substring(i + 5);
        if (!lvl.matches("[1-9][0-9]?")) return null;
        return new String[]{badge.substring(0, i), lvl};
    }

    /** True for an id of this wave (tiered or limited) as the catalog lists it. */
    public static boolean isWaveBadge(Catalog cat, String badge) {
        return cat != null && cat.artOf(badge) != null;
    }

    /** Wave badges the user holds, in catalog order (families by tier, then limited). */
    public static List<String> heldInOrder(Catalog cat, Collection<String> held) {
        List<String> out = new ArrayList<>();
        if (cat == null || held == null) return out;
        for (Family f : cat.families) {
            for (Tier t : f.tiers) if (held.contains(t.badge)) out.add(t.badge);
        }
        for (Limited l : cat.limited) if (held.contains(l.badge)) out.add(l.badge);
        return out;
    }

    /**
     * Whether a limited card is shown: from its start while reports count, and afterwards only
     * until its claim window closes (claimed or not, so a claimed edition stays visible as
     * "Claimed" until then).
     */
    public static boolean showLimited(Limited l, long nowMs) {
        return nowMs >= l.fromMs && nowMs <= l.claimUntilMs;
    }

    /** Whether the user holds this wave badge according to their progress. */
    public static boolean isHeld(Progress p, String badge) {
        if (p == null || badge == null) return false;
        for (LimitedProgress l : p.limited.values()) if (badge.equals(l.id)) return l.claimed;
        String[] t = parseTiered(badge);
        FamilyProgress f = t == null ? null : p.families.get(t[0]);
        return f != null && f.claimedLevel >= Integer.parseInt(t[1]);
    }

    /** The server's refusal reason mapped to a message; generic for anything unknown. */
    public static int reasonMessage(String reason) {
        if ("requirements".equals(reason)) return R.string.badges_err_requirements;
        if ("previous_level".equals(reason)) return R.string.badges_err_previous_level;
        if ("closed".equals(reason)) return R.string.badges_err_closed;
        if ("already_claimed".equals(reason)) return R.string.badges_claimed;
        return R.string.badges_err_generic;
    }

    /** The translated unit of a family or limited edition; 0 for one this app doesn't know yet. */
    public static int unitRes(String id) {
        switch (id) {
            case "on_fire": return R.string.badges_unit_on_fire;
            case "million_stepper": return R.string.badges_unit_million_stepper;
            case "big_day": return R.string.badges_unit_big_day;
            case "director": return R.string.badges_unit_director;
            case "explorer": return R.string.badges_unit_explorer;
            case "contender": return R.string.badges_unit_contender;
            case "podium": return R.string.badges_unit_podium;
            case "champion": return R.string.badges_unit_champion;
            case "big_heart": return R.string.badges_unit_big_heart;
            case "endorphin_rush": return R.string.badges_unit_endorphin_rush;
            // same unit ("report days") as Endorphin Rush
            case "new_year_resolution_2027": return R.string.badges_unit_endorphin_rush;
            default: return 0;
        }
    }

    /** The translated description; 0 for one this app doesn't know yet (use the catalog's). */
    public static int descRes(String id) {
        switch (id) {
            case "on_fire": return R.string.badges_desc_on_fire;
            case "million_stepper": return R.string.badges_desc_million_stepper;
            case "big_day": return R.string.badges_desc_big_day;
            case "director": return R.string.badges_desc_director;
            case "explorer": return R.string.badges_desc_explorer;
            case "contender": return R.string.badges_desc_contender;
            case "podium": return R.string.badges_desc_podium;
            case "champion": return R.string.badges_desc_champion;
            case "big_heart": return R.string.badges_desc_big_heart;
            case "endorphin_rush": return R.string.badges_desc_endorphin_rush;
            case "new_year_resolution_2027": return R.string.badges_desc_new_year_resolution_2027;
            default: return 0;
        }
    }

    /** Full art URL for a catalog path; only paths under /img/badges/ are trusted. */
    public static String artUrl(String path) {
        return isArtPath(path) ? SITE + path : null;
    }

    static boolean isArtPath(String path) {
        return path != null && path.matches("/img/badges/[a-z0-9_]+\\.png");
    }

    /**
     * A day in UTC ("Dec 31"): the windows end at 23:59:59Z, which local time in UTC+ zones would
     * already show as the next day.
     */
    public static String utcDay(long ms, Locale locale) {
        SimpleDateFormat f = new SimpleDateFormat(android.text.format.DateFormat.getBestDateTimePattern(locale, "MMMd"), locale);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(ms));
    }

    static long parseIso(String iso) {
        if (iso == null || iso.isEmpty()) return -1;
        String[] patterns = {"yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'"};
        for (String p : patterns) {
            try {
                SimpleDateFormat f = new SimpleDateFormat(p, Locale.ROOT);
                f.setTimeZone(TimeZone.getTimeZone("UTC"));
                f.setLenient(false);
                return f.parse(iso).getTime();
            } catch (Exception ignored) {
                // next pattern
            }
        }
        return -1;
    }

    /** Fraction 0..1 of value toward target. */
    public static float fraction(long value, long target) {
        if (target <= 0) return 1f;
        return Math.max(0f, Math.min(1f, value / (float) target));
    }

    static String roman(int n) {
        String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
        return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
    }
}
