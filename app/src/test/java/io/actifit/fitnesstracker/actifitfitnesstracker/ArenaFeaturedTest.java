package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Arena's featured pick, the website's featuredEvent rule, on the live open list of 25 Dec 2026. */
public class ArenaFeaturedTest {

    private static ArenaChallenge ch(String id, String recurrence, String metric, String start, String end) {
        ArenaChallenge c = new ArenaChallenge();
        c.id = id;
        c.state = "open";
        c.originTier = "official";
        c.recurrence = recurrence;
        c.metric = metric;
        c.startMs = ArenaLogic.parseIsoMs(start);
        c.endMs = ArenaLogic.parseIsoMs(end);
        return c;
    }

    /** GET /arena/challenges?state=open on 25 Dec 2026 (state=active was empty). */
    private static List<ArenaChallenge> live() {
        return new ArrayList<>(Arrays.asList(
                ch("def_hold_strong", "Series", "routine_sessions", "2027-01-04T00:00:00.000Z", "2027-02-01T00:00:00.000Z"),
                ch("def_mobility_14d@2026-12-21", "Seasonal", "routine_completion", "2026-12-21T00:00:00.000Z", "2027-01-04T00:00:00.000Z"),
                ch("def_hops_28d", "Series", "routine_sessions", "2027-02-01T00:00:00.000Z", "2027-03-01T00:00:00.000Z"),
                ch("def_daily_focus@2026-12-25", "Daily", "goal_hit", "2026-12-25T13:06:26.509Z", "2026-12-26T13:06:26.509Z"),
                ch("def_season_ladder@2026-12-16", "Seasonal", "activity_count", "2026-12-16T13:06:26.509Z", "2026-12-30T13:06:26.509Z"),
                ch("def_weekly_step_league@2026-12-23", "Weekly", "activity_count", "2026-12-23T13:06:26.509Z", "2026-12-30T13:06:26.509Z"),
                ch("def_weekend_warrior@2026-12-25", "Weekly", "activity_count", "2026-12-25T13:06:26.509Z", "2026-12-27T13:06:26.509Z"),
                ch("def_monthly_liveops@2026-12-22", "Monthly", "activity_count", "2026-12-22T13:06:26.509Z", "2027-01-21T13:06:26.509Z"),
                ch("def_weekly_top_n@2026-12-23", "Weekly", "activity_count", "2026-12-23T13:06:26.509Z", "2026-12-30T13:06:26.509Z")));
    }

    private static String pickAt(List<ArenaChallenge> list, String iso) {
        ArenaChallenge c = ArenaLogic.featured(list, ArenaLogic.parseIsoMs(iso));
        return c == null ? null : c.id;
    }

    @Test
    public void todayAndNewYearsDayFeatureTheMobilityRoutine() {
        assertEquals("def_mobility_14d@2026-12-21", pickAt(live(), "2026-12-25T18:00:00Z"));
        assertEquals("def_mobility_14d@2026-12-21", pickAt(live(), "2027-01-01T12:00:00Z"));
    }

    @Test
    public void holdStrongTakesOverTheMomentMobilityEnds() {
        assertEquals("def_mobility_14d@2026-12-21", pickAt(live(), "2027-01-03T23:59:59Z"));
        assertEquals("def_hold_strong", pickAt(live(), "2027-01-04T00:00:00Z"));
    }

    @Test
    public void seriesBeatsRoutineBeatsLongestWindow() {
        List<ArenaChallenge> l = Arrays.asList(
                ch("monthly", "Monthly", "activity_count", "2027-01-01T00:00:00Z", "2027-02-01T00:00:00Z"),
                ch("routine", "Seasonal", "routine_completion", "2027-01-01T00:00:00Z", "2027-01-15T00:00:00Z"),
                ch("series", "Series", "activity_count", "2027-01-01T00:00:00Z", "2027-01-08T00:00:00Z"));
        assertEquals("series", pickAt(l, "2027-01-02T00:00:00Z"));
        assertEquals("routine", pickAt(l.subList(0, 2), "2027-01-02T00:00:00Z"));
        // same rank: longest window, then latest start
        List<ArenaChallenge> leagues = Arrays.asList(
                ch("week", "Weekly", "activity_count", "2027-01-01T00:00:00Z", "2027-01-08T00:00:00Z"),
                ch("month", "Monthly", "activity_count", "2027-01-01T00:00:00Z", "2027-02-01T00:00:00Z"),
                ch("month_later", "Monthly", "activity_count", "2027-01-02T00:00:00Z", "2027-02-02T00:00:00Z"));
        assertEquals("month_later", pickAt(leagues, "2027-01-03T00:00:00Z"));
    }

    @Test
    public void withNothingRunningTheNextToStartIsFeatured() {
        List<ArenaChallenge> l = Arrays.asList(
                ch("later_series", "Series", "routine_sessions", "2027-03-01T00:00:00Z", "2027-04-01T00:00:00Z"),
                ch("sooner", "Weekly", "activity_count", "2027-02-01T00:00:00Z", "2027-02-08T00:00:00Z"));
        assertEquals("sooner", pickAt(l, "2027-01-15T00:00:00Z"));
    }

    @Test
    public void communityFinishedAndWindowlessChallengesAreNeverFeatured() {
        ArenaChallenge community = ch("community", "Series", "routine_sessions", "2027-01-01T00:00:00Z", "2027-02-01T00:00:00Z");
        community.originTier = "community";
        ArenaChallenge settled = ch("settled", "Series", "routine_sessions", "2027-01-01T00:00:00Z", "2027-02-01T00:00:00Z");
        settled.state = "settled";
        ArenaChallenge noEnd = ch("no_end", "Series", "routine_sessions", "2027-01-01T00:00:00Z", "");
        assertNull(pickAt(Arrays.asList(community, settled, noEnd), "2027-01-02T00:00:00Z"));
        assertNull(pickAt(new ArrayList<>(), "2027-01-02T00:00:00Z"));
    }

    @Test
    public void anInvertedWindowIsNeverFeatured() {
        // ends before it starts: as upcoming it would look ended on every tick and reload the list
        ArenaChallenge inverted = ch("inverted", "Series", "routine_sessions", "2027-02-01T00:00:00Z", "2027-01-01T00:00:00Z");
        ArenaChallenge later = ch("later", "", "steps", "2027-03-01T00:00:00Z", "2027-03-08T00:00:00Z");
        assertEquals("later", pickAt(Arrays.asList(inverted, later), "2026-12-25T00:00:00Z"));
    }
}
