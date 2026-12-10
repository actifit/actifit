package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class ArenaShareTest {

    @Test
    public void seriesIdIsTheParentElseTheIdBeforeTheAt() {
        assertEquals("def_mobility_14d", ArenaShare.seriesId("def_mobility_14d", "def_mobility_14d@2026-12-07"));
        assertEquals("def_mobility_14d", ArenaShare.seriesId("", "def_mobility_14d@2026-12-07"));
        assertEquals("def_mobility_14d", ArenaShare.seriesId(null, "def_mobility_14d@2026-12-07"));
        assertEquals("one_off", ArenaShare.seriesId("", "one_off"));
    }

    @Test
    public void bodyIsTheSpecLineWithTheLinkAndTags() {
        assertEquals("Day 3/14 of the 14-Day Mobility Challenge \u2705 Couch Mobility \u00b7 Easy"
                        + " \u2014 join me: actifit.io/arena #actifit #actifitarena",
                ArenaShare.body("Day 3/14 of the 14-Day Mobility Challenge \u2705", "Couch Mobility \u00b7 Easy", "join me"));
    }

    @Test
    public void bodyWithoutARoutineSkipsTheDetail() {
        assertEquals("Day 1/7 of the Daily Focus Goal \u2705 \u2014 join me: actifit.io/arena #actifit #actifitarena",
                ArenaShare.body("Day 1/7 of the Daily Focus Goal \u2705", "  ", "join me"));
    }

    @Test
    public void metadataCarriesTheArenaMarkerTheBotMatchesOn() throws Exception {
        JSONObject m = new JSONObject(ArenaShare.metadata("def_mobility_14d", "def_mobility_14d@2026-12-07", 3, "0.17.2").toString());
        assertEquals("actifit", m.getString("app"));
        JSONObject arena = m.getJSONObject("arena");
        assertEquals("def_mobility_14d", arena.getString("challenge_id"));
        assertEquals("def_mobility_14d@2026-12-07", arena.getString("round_id"));
        assertEquals(3, arena.getInt("day"));
        assertTrue(m.getJSONArray("tags").toString().contains("actifitarena"));
    }

    @Test
    public void permlinkIsAValidHivePermlinkPerContainer() {
        long t = 1765411200123L; // 2025-12-11T00:00:00.123Z
        String w = ArenaShare.permlink(true, "my.test.user", t);
        String s = ArenaShare.permlink(false, "my.test.user", t);
        assertEquals("wave-actifit-my-test-user20251211000000123z", w);
        assertTrue(s.startsWith("snap-actifit-my-test-user"));
        assertTrue(w.matches("[a-z0-9-]+"));
        assertFalse(w.length() > 255);
    }

    @Test
    public void sharedKeyIsPerUserRoundAndDay() {
        String k = ArenaShare.sharedKey("ann", "a@1", "2026-12-10");
        assertFalse(k.equals(ArenaShare.sharedKey("ann", "a@1", "2026-12-11")));
        assertFalse(k.equals(ArenaShare.sharedKey("ann", "a@2", "2026-12-10")));
        assertFalse(k.equals(ArenaShare.sharedKey("bob", "a@1", "2026-12-10")));
    }
}
