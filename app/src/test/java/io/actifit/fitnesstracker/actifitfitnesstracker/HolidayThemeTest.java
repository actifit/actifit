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

    /** iOS ProfileViewController: snow for a seasonal gadget OR the Snow Globe; the globe replaces the frame. */
    @Test
    public void holidayLookFollowsIos() {
        HolidayTheme.Look none = HolidayTheme.look(false, false);
        assertFalse(none.snow || none.frame || none.globe);

        HolidayTheme.Look seasonal = HolidayTheme.look(true, false);
        assertTrue(seasonal.snow);
        assertTrue(seasonal.frame);
        assertFalse(seasonal.globe);

        HolidayTheme.Look globeOnly = HolidayTheme.look(false, true);
        assertTrue("globe-only still snows, as on iOS", globeOnly.snow);
        assertFalse(globeOnly.frame);
        assertTrue(globeOnly.globe);

        HolidayTheme.Look both = HolidayTheme.look(true, true);
        assertTrue(both.snow);
        assertFalse("the globe replaces the seasonal frame", both.frame);
        assertTrue(both.globe);
    }

    /** iOS HolidaySnowView speeds and drift, in dp: 22-42 /s on screens, 10-18 /s in the globe. */
    @Test
    public void snowMovesAtIosSpeeds() {
        assertEquals(22f, SnowfallView.fallSpeedDp(false, 0f), 1e-4);
        assertEquals(42f, SnowfallView.fallSpeedDp(false, 1f), 1e-4);
        assertEquals(10f, SnowfallView.fallSpeedDp(true, 0f), 1e-4);
        assertEquals(18f, SnowfallView.fallSpeedDp(true, 1f), 1e-4);
        assertEquals(6f, SnowfallView.driftDp(false, 0f), 1e-4);
        assertEquals(18f, SnowfallView.driftDp(false, 1f), 1e-4);
        assertEquals(2.5f, SnowfallView.driftDp(true, 0f), 1e-4);
        assertEquals(7.5f, SnowfallView.driftDp(true, 1f), 1e-4);
        assertEquals(28, SnowfallView.FLAKES);
        assertEquals(14, SnowfallView.GLOBE_FLAKES);
        assertEquals(8f, SnowfallView.GLOBE_INSET_DP, 0f);
    }

    /** The card globe takes iOS's 600/1080 of the width, but never more than the card's height allows. */
    @Test
    public void cardGlobeKeepsIosProportions() {
        assertEquals(600f, SnowGlobeCardView.diameter(1080, 1080), 0.01);
        assertEquals(0.62f * 500, SnowGlobeCardView.diameter(1080, 500), 0.01);
    }

    @Test
    public void globeFlakesGetTheIosOutline() throws Exception {
        // holiday_snow_on_surface without its alpha, opaque
        String colors = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/main/res/values/colors.xml")), "UTF-8");
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("name=\"holiday_snow_on_surface\">#[0-9A-Fa-f]{2}([0-9A-Fa-f]{6})<").matcher(colors);
        org.junit.Assert.assertTrue(m.find());
        org.junit.Assert.assertEquals(0xFF000000 | Integer.parseInt(m.group(1), 16), SnowfallView.GLOBE_OUTLINE);
        // 1 dp wider than the white stroke on each side
        org.junit.Assert.assertEquals(5f, SnowfallView.outlineWidth(3f, 1f), 0f);
        org.junit.Assert.assertEquals(9f, SnowfallView.outlineWidth(3f, 3f), 0f);
    }
}
