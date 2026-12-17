package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class ProductRequirementTest {

    @Test
    public void arenaChallengeRequirementIsLeftToTheServer() throws Exception {
        assertTrue(SingleProductModel.isServerChecked(
                new JSONObject("{\"item\":\"Arena Challenge\",\"count\":1}")));
        // live record carries level:1 only so v0.18.0 doesn't fail on it
        assertTrue(SingleProductModel.isServerChecked(
                new JSONObject("{\"item\":\"Arena Challenge\",\"level\":1,\"count\":1}")));
    }

    @Test
    public void gadgetAndRankRequirementsAreStillCheckedInTheApp() throws Exception {
        assertFalse(SingleProductModel.isServerChecked(
                new JSONObject("{\"item\":\"Countdown Candle\",\"level\":1,\"count\":1}")));
        assertFalse(SingleProductModel.isServerChecked(
                new JSONObject("{\"item\":\"User Rank\",\"level\":30}")));
        assertFalse(SingleProductModel.isServerChecked(null));
    }

    @Test
    public void imageFieldMayBeAFileNameOrAFullUrl() {
        String base = "https://actifit.io/img/gadgets/";
        assertEquals(base + "double-deer.png", SingleProductModel.imageUrl(base, "double-deer.png"));
        String full = "https://actifit.io/img/gadgets/holiday-2026/skis.png";
        assertEquals(full, SingleProductModel.imageUrl(base, full));
    }
}
