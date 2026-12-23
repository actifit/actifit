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
    public void boughtCopiesNeedAFriendGiftCopiesActivateAlone() throws Exception {
        SingleProductModel p = frostyFriend();
        p.recountCopies(new org.json.JSONArray());                       // nothing owned yet
        assertTrue(p.isFriendRewarding);
        p.recountCopies(new org.json.JSONArray().put(copy("bought", "gift")));
        assertFalse(p.isFriendRewarding);                                // only a gift copy waits
        p.recountCopies(new org.json.JSONArray().put(copy("bought", "gift")).put(copy("bought", null)));
        assertTrue(p.isFriendRewarding);                                 // an own copy waits too
        p.recountCopies(new org.json.JSONArray().put(copy("active", null)).put(copy("bought", "gift")));
        assertFalse(p.isFriendRewarding);                                // the active own copy isn't waiting
    }

    @Test
    public void buyingAnOwnCopyAsksForAFriendAgain() throws Exception {
        SingleProductModel p = frostyFriend();
        p.recountCopies(new org.json.JSONArray().put(copy("bought", "gift")));
        p.ownUnusedCopies += 1;
        p.applyGiftRule();
        assertTrue(p.isFriendRewarding);
    }

    @Test
    public void recountKeepsTheOwnCopyCountForTheLostReplySettle() throws Exception {
        SingleProductModel p = frostyFriend();
        p.ownCopies = 2;                                                 // stale: one own copy was used up
        p.recountCopies(new org.json.JSONArray().put(copy("active", null)).put(copy("bought", "gift")));
        org.junit.Assert.assertEquals(1, p.ownCopies);                   // gift copies never count
    }

    @Test
    public void rewardCopiesCountLikeGiftsAndRewardOnlyIsRead() throws Exception {
        SingleProductModel p = frostyFriend();
        p.recountCopies(new org.json.JSONArray().put(copy("bought", "reward")).put(copy("active", null)));
        org.junit.Assert.assertEquals(1, p.ownCopies);                   // the Sleigh Bell copy wasn't bought
        org.junit.Assert.assertEquals(1, p.giftUnusedCopies);
        org.junit.Assert.assertEquals(0, p.ownUnusedCopies);
        assertTrue(new SingleProductModel(new org.json.JSONObject(
                "{\"_id\":\"sb\",\"reward_only\":true}"), null).rewardOnly);
        assertFalse(new SingleProductModel(new org.json.JSONObject("{\"_id\":\"x\"}"), null).rewardOnly);
    }

    @Test
    public void aRewardOnlyItemIsNeverOnSaleWhateverItsDates() {
        long now = 1798000000000L; // Dec 2026
        assertFalse(SingleProductModel.onSale(true, true, "", "", now));
        assertFalse(SingleProductModel.onSale(true, false, "", "", now));
        assertFalse(SingleProductModel.onSale(true, true, "2026-12-01T00:00:00Z", "2027-01-01T00:00:00Z", now));
        assertTrue(SingleProductModel.onSale(false, true, "2026-12-01T00:00:00Z", "2027-01-01T00:00:00Z", now));
        assertTrue(SingleProductModel.onSale(false, false, "", "", now));
    }

    @Test
    public void aMalformedRewardItemStaysRewardOnlyAndSeasonal() throws Exception {
        // time_span without time_unit throws inside the constructor's strict reads
        SingleProductModel p = new SingleProductModel(new org.json.JSONObject("{\"_id\":\"sb\",\"reward_only\":true,"
                + "\"specialevent\":true,\"benefits\":{\"time_span\":\"5\"}}"), null);
        assertTrue(p.rewardOnly);
        assertTrue(p.specialevent);
    }
}
