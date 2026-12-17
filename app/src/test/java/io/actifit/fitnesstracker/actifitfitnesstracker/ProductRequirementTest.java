package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class ProductRequirementTest {

    @Test
    public void arenaChallengeRequirementIsLeftToTheServer() throws Exception {
        assertTrue(SingleProductModel.isServerChecked(
                new JSONObject("{\"item\":\"Arena Challenge\",\"count\":1}")));
    }

    @Test
    public void gadgetAndRankRequirementsAreStillCheckedInTheApp() throws Exception {
        assertFalse(SingleProductModel.isServerChecked(
                new JSONObject("{\"item\":\"Countdown Candle\",\"level\":1,\"count\":1}")));
        assertFalse(SingleProductModel.isServerChecked(
                new JSONObject("{\"item\":\"User Rank\",\"level\":30}")));
        assertFalse(SingleProductModel.isServerChecked(null));
    }
}
