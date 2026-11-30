package io.actifit.fitnesstracker.actifitfitnesstracker;

import java.time.Instant;

/**
 * Pure Arena rules — no Android or JSON imports, so it is unit-testable on the JVM and
 * doubles as the reference for the iOS port. Anything user-facing is returned as a kind
 * or a number; the activities map those onto string resources.
 */
public final class ArenaLogic {

    private ArenaLogic() {}

    public static final String ART_BASE_URL = "https://actifit.io/img/arena/";

    /** How long an un-indexed join/leave stays optimistic before we stop trusting it. */
    public static final long PENDING_TTL_MS = 5 * 60 * 1000L;

    // Fallback copy buckets for challenges that carry no tagline/how-it-works of their own.
    public static final int KIND_LEAGUE = 0;
    public static final int KIND_DAILY = 1;
    public static final int KIND_EVENT = 2;
    public static final int KIND_DEFAULT = 3;

    public static final int UNIT_DAYS = 0;
    public static final int UNIT_WEEKS = 1;
    public static final int UNIT_MONTHS = 2;

    public enum Membership { NOT_JOINED, JOINED, PENDING_JOIN, PENDING_LEAVE }

    public static final String OP_JOIN = "join";
    public static final String OP_LEAVE = "leave";
    /** Daily routine check-in (Trello #187/#189). Never stored in ArenaPendingStore. */
    public static final String OP_CHECKIN = "checkin";

    /** Only open/active challenges accept a join or leave; any unknown state is closed. */
    public static boolean isJoinable(String state) {
        return "open".equals(state) || "active".equals(state);
    }

    public static int catalogKind(String type) {
        if ("league_fixture".equals(type)) return KIND_LEAGUE;
        if ("daily_focus".equals(type)) return KIND_DAILY;
        if ("liveops".equals(type)) return KIND_EVENT;
        return KIND_DEFAULT;
    }

    /** The banner key: the challenge's own art, else a per-type default. */
    public static String artKey(String art, String type) {
        if (art != null && art.matches("[a-z0-9-]{1,40}")) return art;
        switch (catalogKind(type)) {
            case KIND_DAILY: return "daily-focus";
            case KIND_EVENT: return "monthly-event";
            default: return "step-league";
        }
    }

    public static String artUrl(String art, String type) {
        return ART_BASE_URL + artKey(art, type) + ".webp";
    }

    /**
     * Epoch millis for an API timestamp, or -1 if it can't be read. The API sends both
     * "2026-09-23T13:06:26.509Z" and a zone-less "2026-09-23T13:06:30" (UTC).
     */
    public static long parseIsoMs(String iso) {
        if (iso == null || iso.isEmpty()) return -1;
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (Exception e) {
            try {
                return Instant.parse(iso + "Z").toEpochMilli();
            } catch (Exception e2) {
                return -1;
            }
        }
    }

    /**
     * Window length as {unit, count} (e.g. {UNIT_WEEKS, 2}), or null for a missing or
     * inverted window. Mirrors the web's formatDuration thresholds.
     */
    public static int[] duration(long startMs, long endMs) {
        if (startMs < 0 || endMs < 0 || endMs <= startMs) return null;
        long days = Math.round((endMs - startMs) / 86400000.0);
        if (days <= 1) return new int[]{UNIT_DAYS, 1};
        if (days < 14) return new int[]{UNIT_DAYS, (int) days};
        if (days < 28) return new int[]{UNIT_WEEKS, (int) Math.round(days / 7.0)};
        return new int[]{UNIT_MONTHS, (int) Math.max(1, Math.round(days / 30.0))};
    }

    /** Time left as {days, hours, minutes}; all zero once the window has closed. */
    public static int[] remaining(long endMs, long nowMs) {
        long left = endMs - nowMs;
        if (endMs < 0 || left <= 0) return new int[]{0, 0, 0};
        long minutes = left / 60000L;
        return new int[]{(int) (minutes / 1440), (int) ((minutes % 1440) / 60), (int) (minutes % 60)};
    }

    /** Time left as {days, hours, minutes, seconds} for a live countdown; zeros once closed. */
    public static int[] countdown(long endMs, long nowMs) {
        long left = endMs - nowMs;
        if (endMs < 0 || left <= 0) return new int[]{0, 0, 0, 0};
        long s = left / 1000L;
        return new int[]{(int) (s / 86400), (int) ((s % 86400) / 3600), (int) ((s % 3600) / 60), (int) (s % 60)};
    }

    public static boolean hasEnded(long endMs, long nowMs) {
        return endMs >= 0 && nowMs >= endMs;
    }

    /** A pending op the server now agrees with is confirmed and can be dropped. */
    public static boolean pendingConfirmed(boolean serverJoined, String pendingOp) {
        return (OP_JOIN.equals(pendingOp) && serverJoined)
                || (OP_LEAVE.equals(pendingOp) && !serverJoined);
    }

    /** A pending op the server still hasn't applied after the TTL — treat it as not landed. */
    public static boolean pendingExpired(boolean serverJoined, String pendingOp, long pendingAtMs, long nowMs) {
        if (pendingOp == null || pendingConfirmed(serverJoined, pendingOp)) return false;
        return nowMs - pendingAtMs >= PENDING_TTL_MS;
    }

    /**
     * What to show for the viewer. The backend indexes a broadcast a few seconds later, so
     * until then a fresh local join/leave overrides the server's (stale) answer.
     */
    public static Membership membership(boolean serverJoined, String pendingOp, long pendingAtMs, long nowMs) {
        boolean live = pendingOp != null
                && !pendingConfirmed(serverJoined, pendingOp)
                && !pendingExpired(serverJoined, pendingOp, pendingAtMs, nowMs);
        if (live && OP_JOIN.equals(pendingOp)) return Membership.PENDING_JOIN;
        if (live && OP_LEAVE.equals(pendingOp)) return Membership.PENDING_LEAVE;
        return serverJoined ? Membership.JOINED : Membership.NOT_JOINED;
    }

    private static final java.util.regex.Pattern CHALLENGE_URL = java.util.regex.Pattern.compile(
            "^https?://(?:www\\.)?actifit\\.io/arena/([^/?#]+)/?(?:[?#].*)?$");

    /**
     * The challenge id in an Arena link (https://actifit.io/arena/<id>), as sent in Arena
     * notifications; null for any other URL, including the create page.
     */
    public static String challengeIdFromUrl(String url) {
        if (url == null) return null;
        java.util.regex.Matcher m = CHALLENGE_URL.matcher(url.trim());
        if (!m.matches()) return null;
        String id;
        try {
            id = java.net.URLDecoder.decode(m.group(1), "UTF-8");
        } catch (Exception e) {
            return null;
        }
        return (id.isEmpty() || "create".equals(id)) ? null : id;
    }

    /** Machine enum → readable label ("league_fixture" → "league fixture"). */
    public static String humanize(String s) {
        return s == null ? "" : s.replace('_', ' ');
    }

    // ---- Routine challenges (Trello #184/#189) -------------------------------------
    // Scored by self-reported daily check-ins (metric routine_completion), badge-only.
    // Mirrors actifit-landingpage utils/arenaRoutine.js so web and app agree.

    public static final String METRIC_ROUTINE = "routine_completion";
    private static final long DAY_MS = 86400000L;
    private static final int MAX_DAYS = 366;

    /** Check-in confirmation: poll the status route this often, give up after the limit. */
    public static final long CHECKIN_POLL_MS = 3000L;
    public static final long CHECKIN_POLL_LIMIT_MS = 60000L;

    public static final int DAY_DONE = 0;
    public static final int DAY_TODAY = 1;
    public static final int DAY_MISSED = 2;
    public static final int DAY_FUTURE = 3;

    /** One calendar cell: 1-based day number, its UTC date and its state. */
    public static final class DayCell {
        public final int n;
        public final String day;
        public final int state;

        DayCell(int n, String day, int state) {
            this.n = n;
            this.day = day;
            this.state = state;
        }
    }

    public static boolean isRoutine(String metric) {
        return METRIC_ROUTINE.equals(metric);
    }

    /** UTC date key (YYYY-MM-DD) for an instant. */
    public static String utcDay(long ms) {
        return Instant.ofEpochMilli(ms).toString().substring(0, 10);
    }

    private static long dayStart(long ms) {
        return Math.floorDiv(ms, DAY_MS) * DAY_MS;
    }

    /**
     * One cell per UTC day of the window: done / today / missed / future. A completed today
     * is done. Empty for a missing or inverted window; capped at a year of days.
     */
    public static java.util.List<DayCell> dayCells(long startMs, long endMs, java.util.Collection<String> done, long nowMs) {
        java.util.List<DayCell> out = new java.util.ArrayList<>();
        if (startMs < 0 || endMs < 0 || endMs <= startMs) return out;
        java.util.Set<String> set = done == null ? java.util.Collections.emptySet() : new java.util.HashSet<>(done);
        String today = utcDay(nowMs);
        int n = 1;
        for (long t = dayStart(startMs); t < endMs && n <= MAX_DAYS; t += DAY_MS, n++) {
            String day = utcDay(t);
            int state;
            if (set.contains(day)) state = DAY_DONE;
            else if (day.equals(today)) state = DAY_TODAY;
            else if (day.compareTo(today) < 0) state = DAY_MISSED;
            else state = DAY_FUTURE;
            out.add(new DayCell(n, day, state));
        }
        return out;
    }

    /** 1-based index of today in the window; 0 before it starts; the last day after it ends. */
    public static int dayIndex(long startMs, long endMs, long nowMs) {
        java.util.List<DayCell> cells = dayCells(startMs, endMs, null, nowMs);
        if (cells.isEmpty()) return 0;
        String today = utcDay(nowMs);
        if (today.compareTo(cells.get(0).day) < 0) return 0;
        for (DayCell c : cells) if (c.day.equals(today)) return c.n;
        return cells.size();
    }

    /** Days still to do: the rest of the window, plus today while it is not done. */
    /**
     * A check-in sent at {@code sentMs} is confirmed once the status shows that UTC day
     * (or today). Matching the send day, not only today, keeps a check-in signed seconds
     * before 00:00 UTC from reading as "couldn't record" once the poll crosses midnight.
     */
    public static boolean checkinConfirmed(boolean checkedInToday, java.util.Collection<String> completedDays, long sentMs) {
        return checkedInToday || (completedDays != null && completedDays.contains(utcDay(sentMs)));
    }

    public static int daysLeft(java.util.List<DayCell> cells) {
        int left = 0;
        for (DayCell c : cells) if (c.state == DAY_TODAY || c.state == DAY_FUTURE) left++;
        return left;
    }

    /** Derived from the day list, never from a stored flag, so it resets at 00:00 UTC. */
    public static boolean checkedInToday(java.util.Collection<String> done, long nowMs) {
        return done != null && done.contains(utcDay(nowMs));
    }

    /**
     * Consecutive completed days ending today, or ending yesterday while today is still
     * open (the streak is alive until the day ends).
     */
    public static int currentStreak(java.util.Collection<String> done, long nowMs) {
        if (done == null || done.isEmpty()) return 0;
        java.util.Set<String> set = new java.util.HashSet<>(done);
        long t = dayStart(nowMs);
        if (!set.contains(utcDay(t))) t -= DAY_MS;
        int n = 0;
        while (set.contains(utcDay(t))) {
            n++;
            t -= DAY_MS;
        }
        return n;
    }

    /** Streaks are measured at min(now, window end) so finished challenges keep them. */
    public static long streakClock(long endMs, long nowMs) {
        return endMs >= 0 ? Math.min(nowMs, endMs - 1) : nowMs;
    }

    /**
     * Competition ranks where ties share a rank (1, 1, 3), in input order.
     * O(n log n): one sort, then a lookup per score.
     */
    public static int[] sharedRanks(double[] scores) {
        int n = scores == null ? 0 : scores.length;
        int[] out = new int[n];
        if (n == 0) return out;
        double[] sorted = scores.clone();
        java.util.Arrays.sort(sorted);
        java.util.Map<Double, Integer> rankOf = new java.util.HashMap<>();
        for (int i = n - 1, rank = 1; i >= 0; i--, rank++) {
            if (!rankOf.containsKey(sorted[i])) rankOf.put(sorted[i], rank);
        }
        for (int i = 0; i < n; i++) out[i] = rankOf.get(scores[i]);
        return out;
    }

    /** Check-ins count only inside the window of a live (open/active) challenge. */
    public static boolean checkinOpen(String state, long startMs, long endMs, long nowMs) {
        return isJoinable(state) && startMs >= 0 && endMs > startMs && nowMs >= startMs && nowMs < endMs;
    }

    /** "mobility_14d" → "Mobility 14". */
    public static String badgeLabel(String badge) {
        if (badge == null) return "";
        String s = badge.replaceAll("_?(\\d+)d$", " $1").replace('_', ' ').trim();
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
