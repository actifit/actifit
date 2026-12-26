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

    /**
     * Open but not started yet. The API says "open" before the start too, so like the web
     * and iOS the app works this out from window.start: it counts down to the start, takes
     * joins, not check-ins, and is never "ending soon".
     */
    public static boolean isUpcoming(String state, long startMs, long nowMs) {
        return isJoinable(state) && startMs >= 0 && nowMs < startMs;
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

    /** Scheduled routine challenges (#203): check-ins on set weekdays only, e.g. Hold Strong. */
    public static final String METRIC_ROUTINE_SESSIONS = "routine_sessions";

    public static boolean isRoutine(String metric) {
        return METRIC_ROUTINE.equals(metric) || METRIC_ROUTINE_SESSIONS.equals(metric);
    }

    /**
     * The challenge shown big at the top of the Arena, the website's featuredEvent (owner
     * rule, 22 Dec): an official one RUNNING now; only when none is, the next to start.
     * Among several: a Series first, then a routine challenge, then the longest window,
     * then the latest start (upcoming ones: earliest start first). Joined or not doesn't
     * change the pick. Needs a start and an end; null when nothing qualifies.
     */
    public static ArenaChallenge featured(java.util.List<ArenaChallenge> list, long nowMs) {
        ArenaChallenge live = null, next = null;
        for (ArenaChallenge c : list) {
            if (c == null || c.id.isEmpty() || !"official".equals(c.originTier)
                    || "cancelled".equals(c.state) || "settled".equals(c.state)
                    || c.startMs < 0 || c.endMs <= c.startMs) continue; // no window, or an inverted one
            if (c.startMs <= nowMs && c.endMs > nowMs) {
                if (live == null || featuredOrder(c, live) < 0) live = c;
            } else if (c.startMs > nowMs) {
                if (next == null || c.startMs < next.startMs
                        || (c.startMs == next.startMs && featuredOrder(c, next) < 0)) next = c;
            }
        }
        return live != null ? live : next;
    }

    private static int featuredRank(ArenaChallenge c) {
        return ("Series".equals(c.recurrence) ? 2 : 0) + (isRoutine(c.metric) ? 1 : 0);
    }

    /** Negative when a goes before b; ties keep list order, as the website's stable sort. */
    private static int featuredOrder(ArenaChallenge a, ArenaChallenge b) {
        int r = Integer.compare(featuredRank(b), featuredRank(a));
        if (r != 0) return r;
        r = Long.compare(b.endMs - b.startMs, a.endMs - a.startMs);
        return r != 0 ? r : Long.compare(b.startMs, a.startMs);
    }

    private static final java.util.List<String> WEEKDAYS =
            java.util.Arrays.asList("mon", "tue", "wed", "thu", "fri", "sat", "sun");

    /** Stands in for a schedule none of whose days could be read: no day is a session day. */
    public static final int NO_WEEKDAY = 0;

    /**
     * A challenge schedule's weekdays as ISO numbers (1 = Monday), sorted, from names such
     * as "mon" / "Wednesday" or ISO numbers "1".."7". Unknown entries are dropped; empty
     * means every day.
     */
    public static java.util.List<Integer> scheduleWeekdays(java.util.Collection<String> days) {
        java.util.TreeSet<Integer> out = new java.util.TreeSet<>();
        if (days != null) {
            for (String d : days) {
                if (d == null) continue;
                String s = d.trim().toLowerCase(java.util.Locale.ROOT);
                if (s.matches("[1-7]")) {
                    out.add(Integer.parseInt(s));
                    continue;
                }
                int i = s.length() >= 3 ? WEEKDAYS.indexOf(s.substring(0, 3)) : -1;
                if (i >= 0) out.add(i + 1);
            }
        }
        return new java.util.ArrayList<>(out);
    }

    /** ISO weekday (1 = Monday) of a UTC day key. */
    public static int utcWeekday(String day) {
        return java.time.LocalDate.parse(day).getDayOfWeek().getValue();
    }

    /** Whether a UTC day takes a check-in under {@code weekdays} (empty = every day). */
    public static boolean isScheduledDay(String day, java.util.Collection<Integer> weekdays) {
        return weekdays == null || weekdays.isEmpty() || weekdays.contains(utcWeekday(day));
    }

    /**
     * Calendar for a scheduled challenge: one cell per scheduled UTC day of the window,
     * numbered by session, capped at {@code sessions} when it is positive. With no weekdays
     * it is the plain daily calendar ({@link #dayCells(long, long, java.util.Collection, long)}).
     */
    public static java.util.List<DayCell> sessionCells(long startMs, long endMs, java.util.Collection<String> done,
                                                       long nowMs, java.util.Collection<Integer> weekdays, int sessions) {
        java.util.List<DayCell> all = dayCells(startMs, endMs, done, nowMs);
        if (weekdays == null || weekdays.isEmpty()) return all;
        java.util.List<DayCell> out = new java.util.ArrayList<>();
        for (DayCell c : all) {
            if (sessions > 0 && out.size() >= sessions) break;
            if (weekdays.contains(utcWeekday(c.day))) out.add(new DayCell(out.size() + 1, c.day, c.state));
        }
        return out;
    }

    /**
     * The next session still to do: today's when it is open (and {@code includeToday}),
     * otherwise the first upcoming one. Null when none is left.
     */
    public static DayCell nextSession(java.util.List<DayCell> cells, boolean includeToday) {
        for (DayCell c : cells) {
            if (c.state == DAY_FUTURE || (includeToday && c.state == DAY_TODAY)) return c;
        }
        return null;
    }

    /**
     * Consecutive completed sessions ending at the latest past one; today's open session
     * doesn't break it (it is alive until the day ends).
     */
    public static int sessionStreak(java.util.List<DayCell> cells) {
        int n = 0;
        for (int i = cells.size() - 1; i >= 0; i--) {
            int s = cells.get(i).state;
            if (s == DAY_FUTURE || s == DAY_TODAY) continue;
            if (s != DAY_DONE) break;
            n++;
        }
        return n;
    }

    /** 1-based week of the window for {@code nowMs}; 0 before it starts, the last week after it ends. */
    public static int weekIndex(long startMs, long endMs, long nowMs) {
        int day = dayIndex(startMs, endMs, nowMs);
        return day <= 0 ? 0 : (day - 1) / 7 + 1;
    }

    /** Weeks the window spans (a partial week counts). */
    public static int weekCount(long startMs, long endMs) {
        int days = dayCells(startMs, endMs, null, startMs).size();
        return (days + 6) / 7;
    }

    /**
     * Scheduled challenges close a session's check-in this long before 00:00 UTC (web,
     * Android and iOS alike): one sent in the last minute could be indexed after midnight,
     * on a day that may not be a session day. Daily challenges have no cutoff.
     */
    public static final long CHECKIN_CUTOFF_MS = 60000L;

    /** True in the last {@link #CHECKIN_CUTOFF_MS} of a UTC day. */
    public static boolean inCheckinCutoff(long nowMs) {
        return dayStart(nowMs) + DAY_MS - nowMs <= CHECKIN_CUTOFF_MS;
    }

    /**
     * {@link #checkinOpen}, and on a schedule: today is one of the challenge's sessions (a
     * scheduled weekday within the first {@code sessions} of them, so a loose window end
     * can't add a 13th) and it isn't the last minute of the UTC day.
     */
    public static boolean sessionOpen(String state, long startMs, long endMs, long nowMs,
                                      java.util.Collection<Integer> weekdays, int sessions) {
        if (!checkinOpen(state, startMs, endMs, nowMs)) return false;
        if (weekdays == null || weekdays.isEmpty()) return true;
        if (inCheckinCutoff(nowMs)) return false;
        return isSessionDay(startMs, endMs, nowMs, weekdays, sessions);
    }

    /** Whether today (UTC) is one of the challenge's counted sessions; always true with no schedule. */
    public static boolean isSessionDay(long startMs, long endMs, long nowMs,
                                       java.util.Collection<Integer> weekdays, int sessions) {
        if (weekdays == null || weekdays.isEmpty()) return true;
        String today = utcDay(nowMs);
        for (DayCell c : sessionCells(startMs, endMs, null, nowMs, weekdays, sessions)) {
            if (c.day.equals(today)) return true;
        }
        return false;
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

    /**
     * A check-in sent at {@code sentMs} is confirmed once the status shows that UTC day
     * (or today). Matching the send day, not only today, keeps a check-in signed seconds
     * before 00:00 UTC from reading as "couldn't record" once the poll crosses midnight.
     */
    public static boolean checkinConfirmed(boolean checkedInToday, java.util.Collection<String> completedDays, long sentMs) {
        return checkedInToday || (completedDays != null && completedDays.contains(utcDay(sentMs)));
    }

    /** Days still to do: the rest of the window, plus today while it is not done. */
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
