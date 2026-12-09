package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Served routines, hold timer plans and Mon/Wed/Fri schedules (Trello #203, Hold Strong). */
public class ArenaScheduledRoutineTest {

    private static long at(String iso) {
        return Instant.parse(iso).toEpochMilli();
    }

    // Hold Strong: Jan 4 (a Monday) to Jan 31 2027, Mon/Wed/Fri, 12 sessions.
    private static final long START = at("2027-01-04T00:00:00Z");
    private static final long END = at("2027-02-01T00:00:00Z");
    private static final List<Integer> MWF = ArenaLogic.scheduleWeekdays(Arrays.asList("mon", "wed", "fri"));

    private static final String ROUTINE = "{"
            + "\"id\":\"hold_strong_v1\",\"version\":2,\"minutes\":8,\"title\":\"Hold Strong\","
            + "\"safety\":\"Breathe steadily.\",\"default_level\":\"standard\","
            + "\"levels\":{"
            + "  \"hard\":{\"moves\":[{\"key\":\"plank\",\"name\":\"Plank\",\"focus\":\"Core\","
            + "     \"dose\":{\"type\":\"hold\",\"value\":60,\"sets\":3,\"rest_s\":30},\"cues\":[\"Straight line\"]}]},"
            + "  \"easy\":{\"moves\":[{\"key\":\"plank\",\"name\":\"Knee plank\",\"focus\":\"Core\","
            + "     \"dose\":{\"type\":\"hold\",\"value\":20,\"sets\":2,\"rest_s\":30},\"cues\":[]}]},"
            + "  \"standard\":{\"moves\":["
            + "     {\"key\":\"plank\",\"name\":\"Plank\",\"focus\":\"Core\","
            + "      \"dose\":{\"type\":\"hold\",\"value\":30,\"sets\":3,\"rest_s\":30},\"cues\":[\"Elbows under shoulders\",\"\",\"Squeeze glutes\"]},"
            + "     {\"key\":\"side-plank\",\"name\":\"Side plank\",\"focus\":\"Obliques\","
            + "      \"dose\":{\"type\":\"hold\",\"value\":20,\"per_side\":true,\"sets\":2,\"rest_s\":20},\"cues\":[]},"
            + "     {\"key\":\"squat\",\"name\":\"Squat\",\"focus\":\"Legs\",\"dose\":{\"type\":\"reps\",\"value\":12}},"
            + "     {\"key\":\"broken\",\"name\":\"No dose\"},"
            + "     {\"key\":\"weird\",\"name\":\"Weird\",\"dose\":{\"type\":\"jump\",\"value\":5}},"
            + "     {\"key\":\"zero\",\"name\":\"Zero\",\"dose\":{\"type\":\"hold\",\"value\":0}}"
            + "  ]}"
            + "},"
            + "\"art\":{\"base\":\"https://actifit.io/img/arena/moves/\",\"moves\":{"
            + "  \"plank\":{\"still\":\"plank.webp\",\"loop\":\"plank-loop.webp\",\"loop_sm\":\"plank-loop-sm.webp\"},"
            + "  \"squat\":{\"still\":\"http://evil.example/squat.webp\",\"loop\":\"https://cdn.actifit.io/squat.gif\"}"
            + "}},"
            + "\"i18n\":{"
            + "  \"de\":{\"title\":\"Halt durch\",\"moves\":{\"plank\":{\"name\":\"Unterarmstütz\",\"cues\":[\"Ellbogen unter die Schultern\"]}}},"
            + "  \"pt-BR\":{\"title\":\"Segure firme\"},"
            + "  \"pt\":{\"title\":\"Aguenta firme\"}"
            + "}}";

    private static ArenaRoutine parse(String locale) throws Exception {
        return ArenaRoutine.fromJson(new JSONObject(ROUTINE), locale);
    }

    @Test
    public void upcomingUntilTheStartThenRunning() {
        // the API says "open" before the start too: upcoming comes from window.start
        assertTrue(ArenaLogic.isUpcoming("open", START, at("2026-12-09T17:40:00Z")));
        assertTrue(ArenaLogic.isUpcoming("open", START, at("2027-01-03T23:59:59Z")));
        assertFalse(ArenaLogic.isUpcoming("open", START, START));               // starts at 00:00 UTC
        assertFalse(ArenaLogic.isUpcoming("active", START, at("2027-01-13T10:00:00Z")));
        assertFalse(ArenaLogic.isUpcoming("closed", START, at("2026-12-09T17:40:00Z")));
        assertFalse(ArenaLogic.isUpcoming("open", -1, at("2026-12-09T17:40:00Z"))); // no start known
        // upcoming takes joins but no check-ins
        assertTrue(ArenaLogic.isJoinable("open"));
        assertFalse(ArenaLogic.checkinOpen("open", START, END, at("2027-01-03T12:00:00Z")));
    }

    // ---- served routine parsing ---------------------------------------------------

    @Test
    public void parsesLevelsInPickerOrderWithTheDefaultLevel() throws Exception {
        ArenaRoutine r = parse("en");
        assertEquals("hold_strong_v1", r.id);
        assertEquals(2, r.version);
        assertEquals(8, r.minutes);
        assertEquals(600, ArenaRoutine.fromJson(new JSONObject(ROUTINE.replace("\"minutes\":8", "\"minutes\":2000000000")), "en").minutes);
        assertEquals(Arrays.asList("easy", "standard", "hard"), new java.util.ArrayList<>(r.levels.keySet()));
        assertEquals("standard", r.defaultLevel);
        assertTrue(r.hasLevels());
        assertSame(r.levels.get("standard"), r.moves);
        assertEquals("Knee plank", r.moves("easy").get(0).name);
        assertSame(r.moves, r.moves("extreme"));        // a level it doesn't offer → default
        assertEquals("hard", r.resolveLevel("hard"));
        assertEquals("standard", r.resolveLevel("extreme"));
        assertEquals("standard", r.resolveLevel(null));
    }

    @Test
    public void dropsMovesWithoutAUsableDose() throws Exception {
        List<ArenaRoutine.Move> m = parse("en").moves;
        assertEquals(3, m.size());
        assertEquals(Arrays.asList("plank", "side-plank", "squat"),
                Arrays.asList(m.get(0).key, m.get(1).key, m.get(2).key));
        ArenaRoutine.Dose side = m.get(1).dose;
        assertTrue(side.isHold());
        assertTrue(side.perSide);
        assertEquals(20, side.value);
        assertEquals(2, side.sets);
        assertEquals(20, side.restS);
        ArenaRoutine.Dose squat = m.get(2).dose;
        assertFalse(squat.isHold());
        assertEquals(1, squat.sets);                          // sets default to one
        assertNull(m.get(0).reps);                            // text comes from the dose
        assertEquals(Arrays.asList("Elbows under shoulders", "Squeeze glutes"), m.get(0).cues);   // blank cue dropped
    }

    @Test
    public void aPartialTranslationShowsTheWholeRoutineInEnglish() throws Exception {
        // "de" has a title and one move's name/cues, but no safety line and no other moves
        ArenaRoutine de = parse("de-DE");
        assertFalse(de.isLocalized("standard"));
        assertEquals("Hold Strong", de.title("standard"));
        assertEquals("Plank", de.moves.get(0).name);
        assertEquals("Elbows under shoulders", de.moves.get(0).cues.get(0));
        assertEquals("Breathe steadily.", de.safety("standard"));
        assertFalse(parse("pt-BR").isLocalized("standard"));   // title only
        assertFalse(parse("ko").isLocalized("standard"));
        assertFalse(parse(null).isLocalized("standard"));
    }

    private static final String FULL_DE = ",\"i18n\":{\"de\":{\"title\":\"Halt durch\",\"safety\":\"Ruhig atmen.\","
            + "\"moves\":{\"plank\":{\"name\":\"Unterarmstütz\",\"focus\":\"Rumpf\",\"cues\":[\"Ellbogen unter die Schultern\"]},"
            + "\"side-plank\":{\"name\":\"Seitstütz\",\"focus\":\"Seiten\"},"
            + "\"squat\":{\"name\":\"Kniebeuge\",\"focus\":\"Beine\"}}}}}";

    @Test
    public void oneMissingFieldKeepsThatLevelEnglishOnly() throws Exception {
        String base = ROUTINE.substring(0, ROUTINE.lastIndexOf(",\"i18n\""));
        // no safety translation while the English has one -> every level English
        String noSafety = base + FULL_DE.replace("\"safety\":\"Ruhig atmen.\",", "");
        assertFalse(ArenaRoutine.fromJson(new JSONObject(noSafety), "de").isLocalized("standard"));
        // squat's focus missing -> standard (which has squat) English; easy and hard still German
        String noFocus = base + FULL_DE.replace(",\"focus\":\"Beine\"", "");
        ArenaRoutine r = ArenaRoutine.fromJson(new JSONObject(noFocus), "de");
        assertFalse(r.isLocalized("standard"));
        assertEquals("Plank", r.moves("standard").get(0).name);
        assertEquals("Hold Strong", r.title("standard"));
        assertTrue(r.isLocalized("hard"));
        assertEquals("Unterarmstütz", r.moves("hard").get(0).name);
        assertEquals("Halt durch", r.title("hard"));
        assertEquals("Ruhig atmen.", r.safety("easy"));
    }

    @Test
    public void aCompleteTranslationIsUsedPerLevel() throws Exception {
        // covers every standard move; easy/hard "Knee plank"/"Plank" share key plank, but
        // hard's plank has cues and the translation's plank has cues too, so hard is covered
        String doc = ROUTINE.substring(0, ROUTINE.lastIndexOf(",\"i18n\"")) + FULL_DE;
        ArenaRoutine de = ArenaRoutine.fromJson(new JSONObject(doc), "de");
        assertTrue(de.isLocalized("standard"));
        assertEquals("Halt durch", de.title("standard"));
        assertEquals("Ruhig atmen.", de.safety("standard"));
        assertEquals("Unterarmstütz", de.moves("standard").get(0).name);
        assertEquals("Rumpf", de.moves("standard").get(0).focus);
        assertEquals(Collections.emptyList(), de.moves("standard").get(1).cues);   // English had no cues either
        assertEquals(30, de.moves("standard").get(0).dose.value);                 // dose is untouched
        assertTrue(de.isLocalized("hard"));
        assertTrue(de.isLocalized("easy"));                                        // easy's plank has no cues
        assertEquals("Hold Strong", de.title);                                     // base stays English
        assertFalse(ArenaRoutine.fromJson(new JSONObject(doc), "en").isLocalized("standard"));
    }

    @Test
    public void resolvesArtAgainstTheBaseAndKeepsHttpsOnly() throws Exception {
        ArenaRoutine r = parse("en");
        ArenaRoutine.Art plank = r.art("plank");
        assertEquals("https://actifit.io/img/arena/moves/plank.webp", plank.still);
        assertEquals("https://actifit.io/img/arena/moves/plank-loop.webp", plank.loop);
        assertEquals("https://actifit.io/img/arena/moves/plank-loop-sm.webp", plank.loopSmall);
        ArenaRoutine.Art squat = r.art("squat");
        assertNull(squat.still);                               // http refused
        assertEquals("https://cdn.actifit.io/squat.gif", squat.loop);
        assertNull(squat.loopSmall);
        assertNull(r.art("side-plank"));
        assertNull(ArenaRoutine.MOBILITY.art("couch-knee-drop"));
        assertEquals("https://a.io/x/y.webp", ArenaRoutine.artUrl("https://a.io/x", "/y.webp"));
        assertNull(ArenaRoutine.artUrl("", "y.webp"));
    }

    @Test
    public void refusesDocumentsWithoutAnIdOrMoves() throws Exception {
        assertNull(ArenaRoutine.fromJson(null, "en"));
        assertNull(ArenaRoutine.fromJson(new JSONObject("{\"levels\":{}}"), "en"));
        assertNull(ArenaRoutine.fromJson(new JSONObject("{\"id\":\"x\",\"levels\":{\"standard\":{\"moves\":[]}}}"), "en"));
        ArenaRoutine onlyHard = ArenaRoutine.fromJson(new JSONObject("{\"id\":\"x\",\"default_level\":\"easy\",\"levels\":"
                + "{\"hard\":{\"moves\":[{\"key\":\"a\",\"name\":\"A\",\"dose\":{\"type\":\"reps\",\"value\":5}}]}}}"), "en");
        assertNotNull(onlyHard);
        assertEquals("hard", onlyHard.defaultLevel);           // default falls to what exists
        String a = "{\"moves\":[{\"key\":\"a\",\"name\":\"A\",\"dose\":{\"type\":\"reps\",\"value\":5}}]}";
        ArenaRoutine easyFirst = ArenaRoutine.fromJson(new JSONObject("{\"id\":\"x\",\"default_level\":\"nope\",\"levels\":{"
                + "\"hard\":" + a + ",\"standard\":" + a + ",\"easy\":" + a + "}}"), "en");
        assertEquals("easy", easyFirst.defaultLevel);          // first available, not standard
        assertFalse(onlyHard.hasLevels());
    }

    @Test
    public void bundledMobilityIsUnchanged() {
        assertSame(ArenaRoutine.MOBILITY, ArenaRoutine.forMetric("routine_completion"));
        assertNull(ArenaRoutine.forMetric("routine_sessions"));  // served by routine_id only
        assertEquals("", ArenaRoutine.MOBILITY.id);
        assertFalse(ArenaRoutine.MOBILITY.hasLevels());
        assertEquals(5, ArenaRoutine.MOBILITY.moves.size());
        assertEquals("20 each side", ArenaRoutine.MOBILITY.moves.get(0).reps);
        assertNull(ArenaRoutine.MOBILITY.moves.get(0).dose);
    }

    // ---- hold timer plan ------------------------------------------------------------

    @Test
    public void holdPlanRunsSetsWithRestBetweenNotAfter() throws Exception {
        List<ArenaHoldPlan.Phase> p = ArenaHoldPlan.phases(parse("en").moves.get(0).dose);   // 3 × 30 s, 30 s rest
        assertEquals(5, p.size());
        int[] kinds = new int[p.size()];
        for (int i = 0; i < kinds.length; i++) kinds[i] = p.get(i).kind;
        assertTrue(Arrays.equals(new int[]{ArenaHoldPlan.HOLD, ArenaHoldPlan.REST, ArenaHoldPlan.HOLD,
                ArenaHoldPlan.REST, ArenaHoldPlan.HOLD}, kinds));
        assertEquals(3, p.get(4).set);
        assertEquals(150, ArenaHoldPlan.totalSeconds(p));
    }

    @Test
    public void perSideHoldsSwitchSidesInsideEachSet() throws Exception {
        List<ArenaHoldPlan.Phase> p = ArenaHoldPlan.phases(parse("en").moves.get(1).dose);   // 2 × 20 s each side
        assertEquals(7, p.size());   // hold, switch, hold, rest, hold, switch, hold
        assertEquals(1, p.get(0).side);
        assertEquals(ArenaHoldPlan.SWITCH, p.get(1).kind);
        assertEquals(ArenaHoldPlan.SWITCH_S, p.get(1).seconds);
        assertEquals(2, p.get(2).side);
        assertEquals(ArenaHoldPlan.REST, p.get(3).kind);
        assertEquals(20, p.get(3).seconds);
        assertEquals(2, p.get(6).set);
    }

    @Test
    public void repsMovesHaveNoTimer() throws Exception {
        assertTrue(ArenaHoldPlan.phases(parse("en").moves.get(2).dose).isEmpty());
        assertTrue(ArenaHoldPlan.phases(null).isEmpty());
        assertEquals(1, ArenaHoldPlan.phases(new ArenaRoutine.Dose("hold", 30, false, 1, 60)).size());   // no rest after the only set
    }

    @Test
    public void clockRoundsUp() {
        assertEquals("0:30", ArenaHoldPlan.clock(30000));
        assertEquals("0:30", ArenaHoldPlan.clock(29001));
        assertEquals("0:01", ArenaHoldPlan.clock(1));
        assertEquals("0:00", ArenaHoldPlan.clock(0));
        assertEquals("0:00", ArenaHoldPlan.clock(-500));
        assertEquals("1:05", ArenaHoldPlan.clock(65000));
        assertEquals("10:00", ArenaHoldPlan.clock(600000));
    }

    // ---- schedules ----------------------------------------------------------------

    @Test
    public void scheduleNamesBecomeIsoWeekdays() {
        assertEquals(Arrays.asList(1, 3, 5), MWF);
        assertEquals(Arrays.asList(1, 7), ArenaLogic.scheduleWeekdays(Arrays.asList("Sunday", "MON", "mon", "xyz", null, "")));
        assertTrue(ArenaLogic.scheduleWeekdays(null).isEmpty());
        assertEquals(Arrays.asList(1, 3, 5), ArenaLogic.scheduleWeekdays(Arrays.asList("1", "3", "5", "8", "0")));
        assertEquals(1, ArenaLogic.utcWeekday("2027-01-04"));
        assertTrue(ArenaLogic.isScheduledDay("2027-01-06", MWF));
        assertFalse(ArenaLogic.isScheduledDay("2027-01-05", MWF));
        assertTrue(ArenaLogic.isScheduledDay("2027-01-05", Collections.emptyList()));
    }

    @Test
    public void holdStrongHasTwelveSessionsMonWedFri() {
        List<ArenaLogic.DayCell> cells = ArenaLogic.sessionCells(START, END, null, at("2026-12-20T00:00:00Z"), MWF, 12);
        assertEquals(12, cells.size());
        assertEquals("2027-01-04", cells.get(0).day);
        assertEquals("2027-01-06", cells.get(1).day);
        assertEquals("2027-01-29", cells.get(11).day);
        assertEquals(12, cells.get(11).n);
        for (ArenaLogic.DayCell c : cells) assertEquals(ArenaLogic.DAY_FUTURE, c.state);
        assertEquals(4, ArenaLogic.weekCount(START, END));
        // a smaller session cap cuts the calendar
        assertEquals(5, ArenaLogic.sessionCells(START, END, null, START, MWF, 5).size());
        // no schedule → the plain daily calendar
        assertEquals(28, ArenaLogic.sessionCells(START, END, null, START, Collections.emptyList(), 12).size());
    }

    @Test
    public void sessionStatesNextSessionAndStreak() {
        long wedNoon = at("2027-01-13T12:00:00Z");   // week 2, Wednesday = session 5
        List<String> done = Arrays.asList("2027-01-04", "2027-01-08", "2027-01-11");   // missed Wed 6th
        List<ArenaLogic.DayCell> cells = ArenaLogic.sessionCells(START, END, done, wedNoon, MWF, 12);
        assertEquals(ArenaLogic.DAY_DONE, cells.get(0).state);
        assertEquals(ArenaLogic.DAY_MISSED, cells.get(1).state);
        assertEquals(ArenaLogic.DAY_DONE, cells.get(2).state);
        assertEquals(ArenaLogic.DAY_DONE, cells.get(3).state);
        assertEquals(ArenaLogic.DAY_TODAY, cells.get(4).state);
        assertEquals(ArenaLogic.DAY_FUTURE, cells.get(5).state);
        assertEquals(2, ArenaLogic.sessionStreak(cells));     // Fri + Mon; today's open session keeps it alive
        assertEquals("2027-01-13", ArenaLogic.nextSession(cells, true).day);
        assertEquals("2027-01-15", ArenaLogic.nextSession(cells, false).day);
        assertEquals(8, ArenaLogic.daysLeft(cells));          // today + 7 upcoming
        assertEquals(2, ArenaLogic.weekIndex(START, END, wedNoon));
    }

    @Test
    public void restDaysDontBreakTheStreak() {
        long tue = at("2027-01-12T09:00:00Z");
        List<String> done = Arrays.asList("2027-01-08", "2027-01-11");
        List<ArenaLogic.DayCell> cells = ArenaLogic.sessionCells(START, END, done, tue, MWF, 12);
        assertEquals(2, ArenaLogic.sessionStreak(cells));
        assertEquals("2027-01-13", ArenaLogic.nextSession(cells, true).day);   // no session today
    }

    @Test
    public void checkInsOpenOnlyOnSessionDaysInTheWindow() {
        assertTrue(ArenaLogic.sessionOpen("active", START, END, at("2027-01-13T23:58:59Z"), MWF, 12));
        // the last minute before 00:00 UTC is closed (a late check-in could land on the next day)
        assertFalse(ArenaLogic.sessionOpen("active", START, END, at("2027-01-13T23:59:00Z"), MWF, 12));
        assertFalse(ArenaLogic.sessionOpen("active", START, END, at("2027-01-13T23:59:59Z"), MWF, 12));
        assertTrue(ArenaLogic.sessionOpen("active", START, END, at("2027-01-15T00:00:00Z"), MWF, 12));
        assertTrue(ArenaLogic.inCheckinCutoff(at("2027-01-13T23:59:30Z")));
        // a daily challenge has no cutoff: a check-in at 23:59 just counts that day
        assertTrue(ArenaLogic.sessionOpen("active", START, END, at("2027-01-12T23:59:30Z"), Collections.emptyList(), 0));
        // a rest day is closed for being a rest day, cutoff or not
        assertFalse(ArenaLogic.isSessionDay(START, END, at("2027-01-12T23:59:30Z"), MWF, 12));
        assertTrue(ArenaLogic.isSessionDay(START, END, at("2027-01-13T23:59:30Z"), MWF, 12));
        assertFalse(ArenaLogic.inCheckinCutoff(at("2027-01-13T23:58:00Z")));
        assertFalse(ArenaLogic.sessionOpen("active", START, END, at("2027-01-12T10:00:00Z"), MWF, 12));   // Tuesday
        assertFalse(ArenaLogic.sessionOpen("active", START, END, at("2027-01-03T10:00:00Z"), MWF, 12));   // before start
        assertFalse(ArenaLogic.sessionOpen("ended", START, END, at("2027-01-13T10:00:00Z"), MWF, 12));
        assertTrue(ArenaLogic.sessionOpen("active", START, END, at("2027-01-12T10:00:00Z"), Collections.emptyList(), 12));
        // a window end one day loose: Mon 1 Feb would be a 13th session, so it stays closed
        long looseEnd = at("2027-02-02T00:00:00Z");
        assertFalse(ArenaLogic.sessionOpen("active", START, looseEnd, at("2027-02-01T10:00:00Z"), MWF, 12));
        assertTrue(ArenaLogic.sessionOpen("active", START, looseEnd, at("2027-02-01T10:00:00Z"), MWF, 0));   // no cap
        // an unreadable schedule opens no day at all
        assertFalse(ArenaLogic.sessionOpen("active", START, END, at("2027-01-13T10:00:00Z"),
                Collections.singletonList(ArenaLogic.NO_WEEKDAY), 12));
        assertTrue(ArenaLogic.isRoutine("routine_sessions"));
    }

    @Test
    public void lastSessionLeavesNoNextOne() {
        long sat = at("2027-01-30T10:00:00Z");
        List<ArenaLogic.DayCell> cells = ArenaLogic.sessionCells(START, END, Collections.singletonList("2027-01-29"), sat, MWF, 12);
        assertNull(ArenaLogic.nextSession(cells, true));
        assertEquals(0, ArenaLogic.daysLeft(cells));
        assertEquals(1, ArenaLogic.sessionStreak(cells));
    }

    // ---- challenge parsing --------------------------------------------------------

    @Test
    public void challengeCarriesRoutineIdAndScheduleTopLevelOrInScoring() throws Exception {
        ArenaChallenge top = ArenaChallenge.fromJson(new JSONObject("{\"id\":\"hs\",\"routine_id\":\"hold_strong_v1\","
                + "\"schedule\":{\"days\":[\"mon\",\"wed\",\"fri\"],\"sessions\":12},"
                + "\"scoring\":{\"metric\":\"routine_sessions\",\"threshold\":10}}"));
        assertEquals("hold_strong_v1", top.routineId);
        assertEquals(Arrays.asList(1, 3, 5), top.weekdays());
        assertEquals(12, top.sessions);
        assertTrue(top.isScheduled());
        assertTrue(top.isRoutine());
        assertEquals(10, top.threshold);

        ArenaChallenge nested = ArenaChallenge.fromJson(new JSONObject("{\"id\":\"hs\",\"scoring\":{\"metric\":\"routine_sessions\","
                + "\"routine_id\":\"hold_strong_v1\",\"schedule\":{\"days\":[\"mon\"],\"sessions\":4}}}"));
        assertEquals("hold_strong_v1", nested.routineId);
        assertEquals(4, nested.sessions);

        ArenaChallenge mobility = ArenaChallenge.fromJson(new JSONObject("{\"id\":\"def_mobility_14d\","
                + "\"scoring\":{\"metric\":\"routine_completion\",\"threshold\":10}}"));
        assertEquals("", mobility.routineId);
        assertFalse(mobility.isScheduled());
        assertTrue(mobility.isRoutine());

        // routine_sessions without a schedule takes no check-ins (iOS and the bot refuse them)
        ArenaChallenge unscheduled = ArenaChallenge.fromJson(new JSONObject(
                "{\"id\":\"u\",\"scoring\":{\"metric\":\"routine_sessions\"}}"));
        assertTrue(unscheduled.isScheduled());
        assertFalse(ArenaLogic.sessionOpen("active", START, END, at("2027-01-13T10:00:00Z"),
                unscheduled.weekdays(), unscheduled.sessions));

        ArenaChallenge numeric = ArenaChallenge.fromJson(new JSONObject("{\"id\":\"n\",\"schedule\":{\"days\":[1,3,5]}}"));
        assertEquals(Arrays.asList(1, 3, 5), numeric.weekdays());
        ArenaChallenge garbled = ArenaChallenge.fromJson(new JSONObject("{\"id\":\"g\",\"schedule\":{\"days\":[\"MO\",\"x\"]}}"));
        assertTrue(garbled.isScheduled());                       // not silently daily
        assertEquals(Collections.singletonList(ArenaLogic.NO_WEEKDAY), garbled.weekdays());
        assertTrue(ArenaLogic.sessionCells(START, END, null, START, garbled.weekdays(), 0).isEmpty());
    }
}
