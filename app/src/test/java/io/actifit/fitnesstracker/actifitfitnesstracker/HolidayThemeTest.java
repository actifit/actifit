package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    public void eventNameWithoutSpecialEventDoesNotCount() throws Exception {
        // only specialevent products are seasonal; an event name alone is not enough
        JSONArray products = new JSONArray()
                .put(new JSONObject().put("_id", "mug").put("specialevent", false).put("event", "Christmas"))
                .put(new JSONObject().put("_id", "cap").put("event_id", "winter_2026"));
        assertFalse(HolidayTheme.isFestive(active("mug", "cap"), products));
    }

    @Test
    public void noCosmeticsRequestWithoutAUser() {
        // the queue is never touched (null would throw): the frame just stays off
        Boolean[] got = {null, null};
        HolidayTheme.checkCosmetic(null, null, "", HolidayTheme.SNOW_GLOBE, on -> got[0] = on);
        HolidayTheme.checkCosmetic(null, null, null, HolidayTheme.SNOW_GLOBE, on -> got[1] = on);
        assertFalse(got[0]);
        assertFalse(got[1]);
    }

    @Test
    public void readsTheBotsActiveCosmeticsReply() throws Exception {
        // the shape /activeCosmetics sends (bot #299): an extra "kind", an ISO time with millis
        JSONArray reply = new JSONArray("[{\"id\":\"snow_globe\",\"kind\":\"frame\","
                + "\"until\":\"2027-01-06T00:00:00.000Z\"}]");
        assertTrue(HolidayTheme.hasCosmetic(reply, HolidayTheme.SNOW_GLOBE, SaleWindow.parseMs("2027-01-05T23:59:59Z")));
        assertFalse(HolidayTheme.hasCosmetic(reply, HolidayTheme.SNOW_GLOBE, SaleWindow.parseMs("2027-01-06T00:00:00Z")));
        assertFalse(HolidayTheme.hasCosmetic(new JSONArray("[]"), HolidayTheme.SNOW_GLOBE, 0L));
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

    /**
     * The profile hero frame sits in a scroll view, so it has no height to hand down: a
     * match_parent snow view there measured 0 and never drew. It takes the aura's height instead.
     */
    @Test
    public void profileSnowHasTheAurasHeight() throws Exception {
        File main = new File("src/main");
        if (!main.isDirectory()) main = new File("app/src/main"); // run from the project root
        String xml = new String(Files.readAllBytes(new File(main, "res/layout/activity_profile.xml").toPath()),
                StandardCharsets.UTF_8);
        String snow = heightOf(xml, "profile_snowfall");
        assertTrue("snow height must be fixed, was " + snow, snow.endsWith("dp"));
        assertEquals(heightOf(xml, "aura_view"), snow);
    }

    private static String heightOf(String xml, String id) {
        Matcher m = Pattern.compile("android:id=\"@\\+id/" + id + "\"[^>]*?android:layout_height=\"([^\"]+)\"",
                Pattern.DOTALL).matcher(xml);
        assertTrue(id + " not found", m.find());
        return m.group(1);
    }
}
