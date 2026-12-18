package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

public class HolidayThemeTest {

    private static JSONArray catalogue() throws Exception {
        return new JSONArray()
                .put(new JSONObject().put("_id", "bottle").put("name", "Water Bottle"))
                .put(new JSONObject().put("_id", "globe").put("name", "Snow Globe")
                        .put("specialevent", true).put("event", "Christmas"))
                .put(new JSONObject().put("_id", "noevent").put("specialevent", true).put("event", ""));
    }

    private static JSONArray active(String... ids) throws Exception {
        JSONArray a = new JSONArray();
        for (String id : ids) a.put(new JSONObject().put("gadget", id).put("status", "active"));
        return a;
    }

    @Test
    public void festiveWhenASeasonalGadgetIsActive() throws Exception {
        assertTrue(HolidayTheme.isFestive(active("bottle", "globe"), catalogue()));
    }

    @Test
    public void notFestiveWithOnlyRegularGadgets() throws Exception {
        assertFalse(HolidayTheme.isFestive(active("bottle"), catalogue()));
    }

    @Test
    public void anySeasonCountsNotJustTheHolidayEvent() throws Exception {
        JSONArray products = new JSONArray().put(new JSONObject()
                .put("_id", "skis").put("specialevent", true).put("event_id", "winter_2026"));
        assertTrue(HolidayTheme.isFestive(active("skis"), products));
    }

    @Test
    public void specialEventWithoutAnEventNameDoesNotCount() throws Exception {
        assertFalse(HolidayTheme.isFestive(active("noevent"), catalogue()));
    }

    @Test
    public void unknownGadgetOrMissingDataIsNotFestive() throws Exception {
        assertFalse(HolidayTheme.isFestive(active("gone"), catalogue()));
        assertFalse(HolidayTheme.isFestive(null, catalogue()));
        assertFalse(HolidayTheme.isFestive(active("globe"), null));
        assertFalse(HolidayTheme.isFestive(new JSONArray().put(new JSONObject()), catalogue()));
    }

    @Test
    public void snowGlobeFrameOnlyWhileTheCosmeticIsUnexpired() throws Exception {
        long now = SaleWindow.parseMs("2026-12-25T00:00:00Z");
        JSONArray list = new JSONArray()
                .put(new JSONObject().put("id", "snow_globe").put("kind", "frame").put("until", "2026-12-28T00:00:00Z"));
        assertTrue(HolidayTheme.hasCosmetic(list, HolidayTheme.SNOW_GLOBE, now));
        assertFalse(HolidayTheme.hasCosmetic(list, HolidayTheme.SNOW_GLOBE, SaleWindow.parseMs("2026-12-28T00:00:00Z")));
        assertFalse(HolidayTheme.hasCosmetic(list, "other", now));
    }

    @Test
    public void cosmeticWithoutAReadableUntilDoesNotShow() throws Exception {
        long now = SaleWindow.parseMs("2026-12-25T00:00:00Z");
        assertFalse(HolidayTheme.hasCosmetic(new JSONArray().put(new JSONObject().put("id", "snow_globe")),
                HolidayTheme.SNOW_GLOBE, now));
        assertFalse(HolidayTheme.hasCosmetic(null, HolidayTheme.SNOW_GLOBE, now));
    }
}
