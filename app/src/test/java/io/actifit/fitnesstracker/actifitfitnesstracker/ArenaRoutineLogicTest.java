package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Routine (check-in) challenge rules, Trello #189. Mirrors the web's arenaRoutine.spec.js. */
public class ArenaRoutineLogicTest {

    private static long at(String iso) {
        return Instant.parse(iso).toEpochMilli();
    }

    private static final long START = at("2026-12-01T00:00:00Z");
    private static final long END = at("2026-12-15T00:00:00Z");

    private static int[] states(List<ArenaLogic.DayCell> cells, int n) {
        int[] out = new int[n];
        for (int i = 0; i < n; i++) out[i] = cells.get(i).state;
        return out;
    }

    @Test
    public void routineIsDetectedByExactMetric() {
        assertTrue(ArenaLogic.isRoutine("routine_completion"));
        assertFalse(ArenaLogic.isRoutine("Routine_Completion"));
        assertFalse(ArenaLogic.isRoutine("activity_count"));
        assertFalse(ArenaLogic.isRoutine(null));
        assertSame(ArenaRoutine.MOBILITY, ArenaRoutine.forMetric("routine_completion"));
        assertNull(ArenaRoutine.forMetric("steps"));
        assertEquals("checkin", ArenaLogic.OP_CHECKIN);
    }

    @Test
    public void mobilityRoutineIsTheApprovedFiveMoves() {
        List<String> names = new ArrayList<>();
        List<String> reps = new ArrayList<>();
        for (ArenaRoutine.Move m : ArenaRoutine.MOBILITY.moves) {
            names.add(m.name);
            reps.add(m.reps);
            assertEquals(3, m.cues.size());
            assertTrue(m.key.matches("[a-z0-9-]+"));
        }
        assertEquals(Arrays.asList("Couch knee drop", "Figure-4 hip thrust", "Seated windshield wipers",
                "Couch hip lift", "Tabletop kicks"), names);
        assertEquals(Arrays.asList("20 each side", "20 each side", "15 reps", "10 reps", "8 each side"), reps);
        assertTrue(ArenaRoutine.MOBILITY.safety.contains("comfortable range"));
        assertEquals(6, ArenaRoutine.MOBILITY.minutes);
    }

    @Test
    public void dayCellsMarkDoneTodayMissedFuture() {
        List<ArenaLogic.DayCell> cells = ArenaLogic.dayCells(START, END,
                Arrays.asList("2026-12-01", "2026-12-02", "2026-12-04"), at("2026-12-05T13:00:00Z"));
        assertEquals(14, cells.size());
        assertEquals("2026-12-01", cells.get(0).day);
        assertEquals(1, cells.get(0).n);
        assertArrayEquals(new int[]{ArenaLogic.DAY_DONE, ArenaLogic.DAY_DONE, ArenaLogic.DAY_MISSED,
                ArenaLogic.DAY_DONE, ArenaLogic.DAY_TODAY, ArenaLogic.DAY_FUTURE, ArenaLogic.DAY_FUTURE}, states(cells, 7));
        assertEquals("2026-12-14", cells.get(13).day);
        // a completed today is done
        assertEquals(ArenaLogic.DAY_DONE, ArenaLogic.dayCells(START, END,
                Collections.singletonList("2026-12-05"), at("2026-12-05T23:59:59Z")).get(4).state);
        assertTrue(ArenaLogic.dayCells(-1, END, null, START).isEmpty());
        assertTrue(ArenaLogic.dayCells(END, START, null, START).isEmpty());
    }

    @Test
    public void dayIndexIsZeroBeforeStartAndClampedAfterEnd() {
        assertEquals(0, ArenaLogic.dayIndex(START, END, at("2026-11-30T23:00:00Z")));
        assertEquals(1, ArenaLogic.dayIndex(START, END, START));
        assertEquals(6, ArenaLogic.dayIndex(START, END, at("2026-12-06T10:00:00Z")));
        assertEquals(14, ArenaLogic.dayIndex(START, END, at("2026-12-20T00:00:00Z")));
    }

    @Test
    public void daysLeftCountsTodayOnlyWhileNotDone() {
        long now = at("2026-12-06T10:00:00Z");
        assertEquals(9, ArenaLogic.daysLeft(ArenaLogic.dayCells(START, END, Collections.singletonList("2026-12-05"), now)));
        assertEquals(8, ArenaLogic.daysLeft(ArenaLogic.dayCells(START, END, Collections.singletonList("2026-12-06"), now)));
    }

    @Test
    public void checkedInTodayComesFromTheDayListAndResetsAtUtcMidnight() {
        List<String> done = Collections.singletonList("2026-12-05");
        assertTrue(ArenaLogic.checkedInToday(done, at("2026-12-05T23:59:59Z")));
        assertFalse(ArenaLogic.checkedInToday(done, at("2026-12-06T00:30:00Z")));
        assertFalse(ArenaLogic.checkedInToday(null, at("2026-12-06T00:30:00Z")));
    }

    @Test
    public void currentStreakRunsBackFromTodayOrFromYesterdayWhileTodayIsOpen() {
        List<String> done = Arrays.asList("2026-12-01", "2026-12-02", "2026-12-04", "2026-12-05");
        assertEquals(2, ArenaLogic.currentStreak(done, at("2026-12-05T10:00:00Z")));
        assertEquals(2, ArenaLogic.currentStreak(done, at("2026-12-06T10:00:00Z")));
        assertEquals(0, ArenaLogic.currentStreak(done, at("2026-12-07T10:00:00Z")));
        assertEquals(0, ArenaLogic.currentStreak(null, NOW_ANY));
    }

    private static final long NOW_ANY = at("2026-12-07T10:00:00Z");

    @Test
    public void streakIsCappedAtTheWindowEndSoFinishedChallengesKeepIt() {
        List<String> all = new ArrayList<>();
        for (int d = 1; d <= 14; d++) all.add(String.format("2026-12-%02d", d));
        long later = at("2026-12-20T12:00:00Z");
        assertEquals(0, ArenaLogic.currentStreak(all, later));
        assertEquals(14, ArenaLogic.currentStreak(all, ArenaLogic.streakClock(END, later)));
        assertEquals(END - 1, ArenaLogic.streakClock(END, later));
        assertEquals(START, ArenaLogic.streakClock(END, START));
        assertEquals(5L, ArenaLogic.streakClock(-1, 5L));
    }

    @Test
    public void sharedRanksTieAndKeepInputOrder() {
        assertArrayEquals(new int[]{1, 1, 3, 4}, ArenaLogic.sharedRanks(new double[]{6, 6, 5, 0}));
        assertArrayEquals(new int[]{3, 1, 1}, ArenaLogic.sharedRanks(new double[]{1, 9, 9}));
        assertArrayEquals(new int[0], ArenaLogic.sharedRanks(null));
    }

    @Test
    public void sharedRanksIsFastOnBigBoards() {
        double[] big = new double[200_000];
        for (int i = 0; i < big.length; i++) big[i] = i % 15;
        long t0 = System.nanoTime();
        int[] r = ArenaLogic.sharedRanks(big);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue("took " + ms + " ms", ms < 1500);
        assertEquals(1, r[14]);
    }

    @Test
    public void checkinOpenOnlyInsideTheWindowOfALiveChallenge() {
        long midStart = at("2026-12-01T18:00:00Z");
        long midEnd = at("2026-12-15T18:00:00Z");
        assertTrue(ArenaLogic.checkinOpen("open", midStart, midEnd, at("2026-12-01T20:00:00Z")));
        assertFalse(ArenaLogic.checkinOpen("open", midStart, midEnd, at("2026-12-01T17:59:00Z")));
        assertFalse(ArenaLogic.checkinOpen("open", midStart, midEnd, midEnd));
        assertFalse(ArenaLogic.checkinOpen("settled", midStart, midEnd, at("2026-12-05T00:00:00Z")));
    }

    @Test
    public void badgeLabelIsReadable() {
        assertEquals("Mobility 14", ArenaLogic.badgeLabel("mobility_14d"));
        assertEquals("Early bird", ArenaLogic.badgeLabel("early_bird"));
        assertEquals("", ArenaLogic.badgeLabel(null));
    }

    @Test
    public void utcDayIsTheIsoDate() {
        // review: must hold whatever the device timezone is, not just on a UTC machine
        java.util.TimeZone saved = java.util.TimeZone.getDefault();
        try {
            for (String tz : new String[] {"Asia/Beirut", "America/Los_Angeles", "Pacific/Kiritimati", "UTC"}) {
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(tz));
                assertEquals(tz, "2026-12-05", ArenaLogic.utcDay(at("2026-12-05T23:59:59Z")));
                assertEquals(tz, "2026-12-06", ArenaLogic.utcDay(at("2026-12-06T00:00:00Z")));
                assertEquals(tz, 1, ArenaLogic.dayIndex(START, END, at("2026-12-01T00:30:00Z")));
            }
        } finally {
            java.util.TimeZone.setDefault(saved);
        }
    }

    @Test
    public void midDayWindowCountsEveryUtcDayItTouches() {
        // review: a window 12-01T18:00 .. 12-15T18:00 touches 15 UTC days; the last day
        // still has 1 day left (matches the backend's days_remaining)
        long s = at("2026-12-01T18:00:00Z"), e = at("2026-12-15T18:00:00Z");
        List<ArenaLogic.DayCell> cells = ArenaLogic.dayCells(s, e, null, at("2026-12-15T10:00:00Z"));
        assertEquals(15, cells.size());
        assertEquals("2026-12-15", cells.get(14).day);
        assertEquals(1, ArenaLogic.daysLeft(cells));
    }

    @Test
    public void checkinSentBeforeMidnightConfirmsAfterIt() {
        long sent = at("2026-12-05T23:59:55Z");
        assertTrue(ArenaLogic.checkinConfirmed(false, Arrays.asList("2026-12-04", "2026-12-05"), sent));
        assertFalse(ArenaLogic.checkinConfirmed(false, Arrays.asList("2026-12-04"), sent));
        assertTrue(ArenaLogic.checkinConfirmed(true, null, sent));
        assertFalse(ArenaLogic.checkinConfirmed(false, null, sent));
    }
}
