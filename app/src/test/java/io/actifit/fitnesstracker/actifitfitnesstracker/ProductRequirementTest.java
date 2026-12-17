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

    private static SingleProductModel frostyFriend() throws Exception {
        return new SingleProductModel(new org.json.JSONObject("{\"_id\":\"ff\",\"gift_pair\":true}"), null);
    }

    private static org.json.JSONObject copy(String status, String source) throws Exception {
        org.json.JSONObject c = new org.json.JSONObject().put("gadget", "ff").put("status", status);
        return source == null ? c : c.put("source", source);
    }

    @Test
    public void frostyFriendAsksForAFriendUnlessOnlyGiftCopiesAreLeft() throws Exception {
        SingleProductModel p = frostyFriend();
        p.recountCopies(new org.json.JSONArray());                       // nothing owned yet
        assertTrue(p.isFriendRewarding);
        p.recountCopies(new org.json.JSONArray().put(copy("bought", "gift")));
        assertFalse(p.isFriendRewarding);                                // gift copy can't be gifted on
        p.recountCopies(new org.json.JSONArray().put(copy("bought", "gift")).put(copy("bought", null)));
        assertTrue(p.isFriendRewarding);                                 // own copy still unused
        // an active own copy is not "unused": only the gift copy is left to activate
        p.recountCopies(new org.json.JSONArray().put(copy("active", null)).put(copy("bought", "gift")));
        assertFalse(p.isFriendRewarding);
    }

    @Test
    public void buyingAnOwnCopyBringsTheFriendFieldBack() throws Exception {
        SingleProductModel p = frostyFriend();
        p.recountCopies(new org.json.JSONArray().put(copy("bought", "gift")));
        p.ownUnusedCopies += 1;
        p.applyGiftRule();
        assertTrue(p.isFriendRewarding);
    }
}
