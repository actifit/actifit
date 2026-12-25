package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** The Market's "Available to me" filter: an owned copy to switch on or off, or buyable now. */
public class MarketAvailableTest {

    /** A gadget the app would offer: on sale, in stock, requirements met, nothing owned. */
    private static SingleProductModel buyable(String json) throws Exception {
        SingleProductModel p = new SingleProductModel(new JSONObject(json), null);
        p.onSale = true;
        p.allReqtsMet = true;
        p.nonConsumedCopy = SingleProductModel.NOCOPY;
        p.limitCopies = 0;
        return p;
    }

    private static SingleProductModel plain() throws Exception {
        return buyable("{\"_id\":\"g1\",\"count\":5,\"price\":[{\"currency\":\"AFIT\",\"price\":\"100\"}]}");
    }

    @Test
    public void showsAGadgetTheUserCanBuyNow() throws Exception {
        assertTrue(plain().availableToMe());
    }

    @Test
    public void hidesWhatCanNotBeBoughtAndIsNotOwned() throws Exception {
        SingleProductModel off = plain();
        off.onSale = false;
        assertFalse(off.availableToMe());

        SingleProductModel reward = buyable("{\"_id\":\"g1\",\"count\":5,\"reward_only\":true}");
        assertFalse(reward.availableToMe());

        SingleProductModel soldOut = buyable("{\"_id\":\"g1\",\"count\":0}");
        assertFalse(soldOut.availableToMe());

        SingleProductModel unmet = plain();
        unmet.allReqtsMet = false; // a rank, gadget or AFIT requirement the app counted
        assertFalse(unmet.availableToMe());
    }

    @Test
    public void aMissingStockCountIsNotSoldOutAsOnTheWebsite() throws Exception {
        assertTrue(buyable("{\"_id\":\"g1\"}").availableToMe());
        assertTrue(buyable("{\"_id\":\"g1\",\"count\":null}").availableToMe());
    }

    @Test
    public void anOwnedCopyIsAlwaysShownSoItCanBeSwitchedOnOrOff() throws Exception {
        for (int copy : new int[]{SingleProductModel.BOUGHTCOPY, SingleProductModel.ACTIVECOPY}) {
            SingleProductModel p = buyable("{\"_id\":\"g1\",\"count\":0,\"reward_only\":true,\"max_per_user\":1}");
            p.onSale = false;
            p.allReqtsMet = false;
            p.limitCopies = 3;
            p.serverBuyable = Boolean.FALSE;
            p.nonConsumedCopy = copy;
            assertTrue(p.availableToMe());
        }
    }

    @Test
    public void afitAndArenaRequirementsAreReadAsTheBotDoes() throws Exception {
        // the bot and website use {item:"AFIT", count}; trimmed, case-blind item names
        assertTrue(SingleProductModel.isAfitReqt(new JSONObject("{\"item\":\"AFIT\",\"count\":1000}")));
        assertTrue(SingleProductModel.isAfitReqt(new JSONObject("{\"item\":\" afit \",\"count\":1}")));
        assertTrue(SingleProductModel.isAfitReqt(new JSONObject("{\"AFIT\":1,\"count\":1}")));
        assertFalse(SingleProductModel.isAfitReqt(new JSONObject("{\"item\":\"User Rank\",\"level\":30}")));
        assertFalse(SingleProductModel.isAfitReqt(null));
        assertTrue(SingleProductModel.isServerChecked(new JSONObject("{\"item\":\" arena challenge \"}")));
    }

    @Test
    public void reachingMaxPerUserHidesIt() throws Exception {
        SingleProductModel p = buyable("{\"_id\":\"g1\",\"count\":5,\"max_per_user\":2}");
        p.limitCopies = 1;
        assertTrue(p.availableToMe());
        p.limitCopies = 2;
        assertFalse(p.availableToMe());
        p.limitCopies = -1; // the copy lists didn't load: the server decides
        assertTrue(p.availableToMe());
    }

    @Test
    public void maxPerUserCountsEveryCopyButGiftsAsTheBotDoes() throws Exception {
        JSONArray nonConsumed = new JSONArray("["
                + "{\"gadget\":\"g1\",\"status\":\"active\"},"                  // bought, no source
                + "{\"gadget\":\"g1\",\"status\":\"bought\",\"source\":\"gift\"},"
                + "{\"gadget\":\"g1\",\"status\":\"bought\",\"source\":\"reward\"},"
                + "{\"gadget\":\"g2\",\"status\":\"bought\"}]");
        JSONArray consumed = new JSONArray("["
                + "{\"gadget\":\"g1\",\"status\":\"consumed\"},"
                + "{\"gadget\":\"g1\",\"status\":\"consumed\",\"source\":\"gift\"}]");
        assertEquals(3, SingleProductModel.limitCopies("g1", nonConsumed, consumed));
        assertEquals(1, SingleProductModel.limitCopies("g2", nonConsumed, consumed));
        assertEquals(0, SingleProductModel.limitCopies("g3", nonConsumed, consumed));
        assertEquals(-1, SingleProductModel.limitCopies("g1", null, consumed));
        assertEquals(-1, SingleProductModel.limitCopies("g1", nonConsumed, null));
    }

    @Test
    public void anArenaRequirementHidesItOnlyOnceTheServerSaysNo() throws Exception {
        SingleProductModel p = buyable("{\"_id\":\"belt\",\"count\":5}");
        // set directly: the JVM's org.json won't read an array through getString as Android does
        p.requirements = new JSONArray("[{\"item\":\"Arena Challenge\",\"level\":1,\"count\":1}]");
        assertTrue(p.needsServerCheck());
        assertTrue(p.availableToMe()); // not asked yet
        p.serverBuyable = Boolean.TRUE;
        assertTrue(p.availableToMe());
        p.serverBuyable = Boolean.FALSE;
        assertFalse(p.availableToMe());
    }

    @Test
    public void onlyArenaRequirementsNeedTheServer() throws Exception {
        assertFalse(plain().needsServerCheck());
        SingleProductModel rank = plain();
        rank.requirements = new JSONArray("[{\"item\":\"User Rank\",\"level\":30}]");
        assertFalse(rank.needsServerCheck());
        assertFalse(buyable("{\"_id\":\"g1\",\"requirements\":\"\"}").needsServerCheck());
    }

    @Test
    public void buyCheckVerdicts() throws Exception {
        assertEquals(Boolean.TRUE, SingleProductModel.buyCheckAnswer(new JSONObject("{\"ok\":true}")));
        assertEquals(Boolean.FALSE, SingleProductModel.buyCheckAnswer(
                new JSONObject("{\"ok\":false,\"reason\":\"requirements\"}")));
        assertEquals(Boolean.FALSE, SingleProductModel.buyCheckAnswer(
                new JSONObject("{\"ok\":false,\"reason\":\"sold_out\"}")));
        assertNull(SingleProductModel.buyCheckAnswer(
                new JSONObject("{\"ok\":false,\"reason\":\"requirements_unavailable\"}")));
        assertNull(SingleProductModel.buyCheckAnswer(new JSONObject("{\"error\":\"rate limited\"}")));
    }
}
