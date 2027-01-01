package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.Collections;

/** Gadget operations (must stay what the web signs) and the confirm-reply rules. */
public class GadgetTest {

    private static String opsJson(HiveTx.Op op) {
        return new HiveTx.Transaction(1, 1, 0, Collections.singletonList(op)).operationsJson();
    }

    @Test
    public void buyMatchesTheWebOperation() {
        assertEquals("[[\"custom_json\",{\"required_auths\":[],\"required_posting_auths\":[\"alice\"],\"id\":\"actifit\","
                        + "\"json\":\"{\\\"transaction\\\": \\\"buy-gadget\\\", \\\"gadget\\\": \\\"g1\\\"}\"}]]",
                opsJson(GadgetOps.buy("alice", "g1")));
    }

    @Test
    public void activateCarriesTheBeneficiaryOnlyWhenGiven() {
        assertEquals("{\"transaction\": \"activate-gadget\" , \"gadget\": \"g1\"}",
                ((HiveTx.CustomJson) GadgetOps.activate("alice", "g1", null)).json);
        assertEquals("{\"transaction\": \"activate-gadget\" , \"gadget\": \"g1\", \"benefic\": \"bob\"}",
                ((HiveTx.CustomJson) GadgetOps.activate("alice", "g1", "bob")).json);
    }

    @Test
    public void deactivateMatchesTheWebOperation() {
        assertEquals("{\"transaction\": \"deactivate-gadget\" , \"gadget\": \"g1\"}",
                ((HiveTx.CustomJson) GadgetOps.deactivate("alice", "g1")).json);
    }

    @Test
    public void hiveBuyIsATransferToTheMarketWithTheGadgetMemo() {
        assertEquals("[[\"transfer\",{\"from\":\"alice\",\"to\":\"actifit.market\",\"amount\":\"12.346 HIVE\","
                        + "\"memo\":\"buy-gadget:g1\"}]]",
                opsJson(GadgetOps.buyWithHive("alice", "actifit.market", "g1", HiveTx.formatAmount(12.3456, "HIVE"))));
    }

    @Test
    public void successfulRepliesAreOk() {
        assertEquals(GadgetReply.Kind.OK, GadgetReply.classify(false, "", "success", null, ""));
        assertEquals(GadgetReply.Kind.OK, GadgetReply.classify(false, "", "", true, ""));
    }

    @Test
    public void onlyAnExplicitSuccessCounts() {
        assertEquals(GadgetReply.Kind.OK, GadgetReply.classify(false, "", "Success", null, ""));
        assertEquals(GadgetReply.Kind.FAILED, GadgetReply.classify(false, "", "", null, ""));       // {}
        assertEquals(GadgetReply.Kind.FAILED, GadgetReply.classify(false, "", "failed", null, ""));
    }

    @Test
    public void alreadyProcessedIsRecognised() {
        assertEquals(true, GadgetReply.alreadyProcessed("trx already exists"));
        assertEquals(true, GadgetReply.alreadyProcessed("Transaction already verified"));
        assertEquals(false, GadgetReply.alreadyProcessed("Product not found"));
    }

    @Test
    public void statusErrorIsAFailureEvenWithoutAnErrorField() {
        // what the routes answer when on-chain verification fails
        assertEquals(GadgetReply.Kind.FAILED, GadgetReply.classify(false, "", "error", null, ""));
    }

    @Test
    public void successFalseWithoutDetailIsAnExpiredSession() {
        // checkHdrs answers HTTP 200 {success:false}; it used to be read as success
        assertEquals(GadgetReply.Kind.SESSION, GadgetReply.classify(false, "", "", false, ""));
        // a session replaced elsewhere: as FAILED, a re-sent workout fee would count as paid
        assertEquals(GadgetReply.Kind.SESSION,
                GadgetReply.classify(true, "Authentication failed. Key not found", "", null, ""));
        assertEquals(GadgetReply.Kind.SESSION, GadgetReply.classify(true, "Invalid token payload", "", null, ""));
        assertEquals(GadgetReply.Kind.SESSION, GadgetReply.classify(true, "User mismatch", "", null, ""));
        // the bot's other answers from before the route
        assertEquals(GadgetReply.Kind.GATE, GadgetReply.classify(true, "Please try again shortly", "", null, ""));
        assertEquals(GadgetReply.Kind.GATE, GadgetReply.classify(true, "account_suspended", "", false, ""));
        assertEquals(GadgetReply.Kind.GATE, GadgetReply.classify(true, "age_restricted", "", null, ""));
    }

    @Test
    public void keyRotationGatesWin() {
        assertEquals(GadgetReply.Kind.GATE, GadgetReply.classify(false, "", "", false, "KEY_ROTATION_HOLD"));
        assertEquals(GadgetReply.Kind.GATE, GadgetReply.classify(true, "x", "", null, "KEY_ROTATION_RECOMMENDED"));
    }

    @Test
    public void knownRefusalsAreNamed() {
        assertEquals(GadgetReply.Kind.INSUFFICIENT_AFIT, GadgetReply.classify(true,
                "User does not have enough AFIT funds to buy this gadget", "", null, ""));
        assertEquals(GadgetReply.Kind.BUSY, GadgetReply.classify(true,
                "Another AFIT transaction for this account is being processed. Please try again in a moment.", "", null, ""));
        assertEquals(GadgetReply.Kind.UNAVAILABLE, GadgetReply.classify(true, "Product not found", "", null, ""));
        assertEquals(GadgetReply.Kind.FAILED, GadgetReply.classify(true, "Error performing buy action", "", null, ""));
        assertEquals(GadgetReply.Kind.FAILED, GadgetReply.classify(true, "trx already exists", "", null, ""));
    }

    @Test
    public void workoutFeeMatchesWhatTheBackendVerifies() {
        // utils.verifyWorkoutTransaction: posting auth = user, json.transaction = generate-workout-wizard
        assertEquals("[[\"custom_json\",{\"required_auths\":[],\"required_posting_auths\":[\"alice\"],\"id\":\"actifit\","
                        + "\"json\":\"{\\\"transaction\\\": \\\"generate-workout-wizard\\\"}\"}]]",
                opsJson(GadgetOps.generateWorkout("alice")));
    }

    @Test
    public void workoutFeeRepliesAreRead() {
        // performBuyWorkout's replies
        assertEquals(GadgetReply.Kind.OK, GadgetReply.classify(false, "", "Success", null, ""));
        assertEquals(GadgetReply.Kind.INSUFFICIENT_AFIT, GadgetReply.classify(true,
                "Account does not have enough AFIT funds", "", null, ""));
        assertEquals(GadgetReply.Kind.UNAVAILABLE, GadgetReply.classify(true,
                "Workout generation is temporarily unavailable", "", null, ""));
        assertEquals(GadgetReply.Kind.FAILED, GadgetReply.classify(true, "error verifying trx", "", null, ""));
    }

    // actifit-bot #285 refusals: {error: human text, reason: code}; the app shows error as is.
    @Test
    public void refusalsFromBot285ShowTheirErrorText() throws Exception {
        org.json.JSONObject active = new org.json.JSONObject(
                "{\"error\":\"This gadget is already active\",\"reason\":\"already_active\"}");
        assertEquals(GadgetReply.Kind.FAILED, GadgetReply.classify(true, GadgetReply.errorText(active), "", null, ""));
        assertEquals("This gadget is already active", GadgetReply.errorText(active));
        assertEquals("A gadget you were given cannot be gifted on", GadgetReply.errorText(new org.json.JSONObject(
                "{\"error\":\" A gadget you were given cannot be gifted on \",\"reason\":\"invalid\"}")));
        assertEquals("Product not found", GadgetReply.errorText(new org.json.JSONObject(
                "{\"ok\":false,\"reason\":\"not_found\",\"error\":\"Product not found\"}")));
    }

    @Test
    public void aBareCodeIsNeverShown() throws Exception {
        assertEquals("", readable("{\"error\":\"age_restricted\"}"));
        assertEquals("", readable("{\"error\":\"account_suspended\"}"));
        assertEquals("", readable("{\"message\":\"KEY_ROTATION_HOLD\"}"));
        assertEquals("Rotate your key", readable("{\"message\":\" Rotate your key \",\"error\":\"x_y\"}"));
        assertEquals("Please try again shortly", readable("{\"message\":\"\",\"error\":\"Please try again shortly\"}"));
        assertEquals("", readable("{\"error\":true}"));
        assertEquals("", GadgetReply.readable(null));
    }

    private static String readable(String json) throws Exception {
        return GadgetReply.readable(new org.json.JSONObject(json));
    }

    @Test
    public void onlyAClearYesMayBeBought() throws Exception {
        assertTrue(mayBuy("{\"ok\":true}"));
        assertFalse(mayBuy("{\"ok\":false,\"reason\":\"ended\",\"error\":\"The sale has ended\"}"));
        assertFalse(mayBuy("{}"));
        assertFalse(mayBuy("{\"ok\":\"no\"}"));
        assertFalse(GadgetReply.mayBuy(null));
    }

    private static boolean mayBuy(String json) throws Exception {
        return GadgetReply.mayBuy(new org.json.JSONObject(json));
    }

    @Test
    public void aQuoteIsOnlyPaidWhileItCoversThePrice() {
        GadgetApi.HiveQuote q = new GadgetApi.HiveQuote("1.005 HIVE", "", 100);
        assertTrue(q.covers(new java.math.BigDecimal("1.0")));
        assertTrue(q.covers(new java.math.BigDecimal("1.005")));
        assertFalse(q.covers(new java.math.BigDecimal("1.0051")));
        assertFalse("no usable rate", q.covers(java.math.BigDecimal.ZERO));
    }

    /** The amount really paid: price x rate, 0.5% on top, rounded up to 3 decimals. */
    @Test
    public void theHiveAmountIsPricedFromTheServersRate() throws Exception {
        java.math.BigDecimal price = GadgetApi.HiveQuote.price(new org.json.JSONObject("{\"afitHiveLastPrice\":0.0123}"), 250);
        assertEquals(0, price.compareTo(new java.math.BigDecimal("3.075")));
        GadgetApi.HiveQuote q = GadgetApi.HiveQuote.of(price, "base/", 250);
        assertEquals("3.091 HIVE", q.amount); // 3.090375 rounded up
        assertEquals("base/", q.apiBase);
        assertEquals(250, q.priceAfit, 0);
        assertNull(GadgetApi.HiveQuote.of(java.math.BigDecimal.ZERO, "base/", 250));
        try {
            GadgetApi.HiveQuote.price(new org.json.JSONObject("{}"), 250);
            fail("a missing rate is not a price");
        } catch (org.json.JSONException expected) {
            // nothing is quoted or paid
        }
        String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/java/io/actifit/"
                + "fitnesstracker/actifitfitnesstracker/GadgetApi.java")), java.nio.charset.StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ");
        assertTrue(src.contains("refusal = buyRefusal(app, base, user, gadgetId); if (refusal == null)"
                + " q = HiveQuote.of(hivePrice(app, base, priceAfit), base, priceAfit);"));
    }

    /** The HIVE has moved: only a purchase or a logged refund ends it, anything else is asked again. */
    @Test
    public void aHivePaymentIsOnlyForgottenWhenSettled() throws Exception {
        for (GadgetReply.Kind kind : GadgetReply.Kind.values()) {
            assertEquals(kind.name(), kind == GadgetReply.Kind.OK, GadgetReply.hiveSettled(kind, false));
            assertEquals(kind.name(), kind != GadgetReply.Kind.GATE, GadgetReply.hiveSettled(kind, true));
        }
        String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/java/io/actifit/"
                + "fitnesstracker/actifitfitnesstracker/GadgetApi.java")), java.nio.charset.StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ");
        int from = src.indexOf("if (paidOnChain) {");
        String hive = src.substring(from, src.indexOf("switch (GadgetReply.outcome(", from));
        assertEquals("forgotten in one place", 2, hive.split("forget\\(", -1).length);
        assertTrue(hive.contains("if (GadgetReply.hiveSettled(kind, reply.optBoolean(\"refund_pending\", false)))"
                + " { forget(ctx, key); return kind == GadgetReply.Kind.OK ? null : errorText(ctx, reply); }"));
        assertTrue("the server didn't look: say not to pay again", hive.contains("(resumed || retried)"
                + " && kind != GadgetReply.Kind.GATE ? R.string.gadget_hive_needs_support"
                + " : R.string.gadget_hive_unconfirmed, p.signed.txId);"));
        assertTrue("read again under the lock", src.contains("String record = prefs(app).getString(key, null);"
                + " if (record == null) return; msg = settle(app, key, Pending.parse(record));"));
    }

    /** #246: the sale or price can change while the Pay dialog is open. Settling isn't checked. */
    @Test
    public void hiveIsOnlyPaidAfterASecondCheck() throws Exception {
        String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/java/io/actifit/"
                + "fitnesstracker/actifitfitnesstracker/GadgetApi.java")), java.nio.charset.StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ");
        assertTrue(src.contains("/{tx}/HIVE\", quote, cb);"));
        assertTrue(src.contains("} else { msg = quote == null ? null : refusalBeforePaying(app, quote, user,"
                + " gadgetId); if (msg == null) { msg = signSendConfirm("));
        assertTrue(src.contains("return GadgetReply.mayBuy(verdict) ? null : errorText(app, verdict);"));
        assertTrue("no answer: don't pay", src.contains("if (refusal != null) return refusal; return"
                + " quote.covers(hivePrice(app, quote.apiBase, quote.priceAfit)) ? null"
                + " : app.getString(R.string.gadget_price_changed);"
                + " } catch (Exception e) { return app.getString(R.string.signing_error_network); }"));
        assertEquals("signed in one place only", 2, src.split("signSendConfirm\\(", -1).length - 1);
    }

    /** An AFIT action must neither be charged twice nor be lost; the same for a workout fee. */
    @Test
    public void whatHappensToAnAfitAction() {
        for (boolean mayHaveRun : new boolean[]{false, true}) {
            assertEquals(GadgetReply.Outcome.DONE, GadgetReply.outcome(GadgetReply.Kind.OK, "", mayHaveRun));
            assertEquals(GadgetReply.Outcome.DONE,
                    GadgetReply.outcome(GadgetReply.Kind.FAILED, "trx already exists", mayHaveRun));
            GadgetReply.Outcome notLookedAt = mayHaveRun ? GadgetReply.Outcome.KEEP : GadgetReply.Outcome.FORGET;
            assertEquals(notLookedAt, GadgetReply.outcome(GadgetReply.Kind.SESSION, "", mayHaveRun));
            assertEquals(notLookedAt, GadgetReply.outcome(GadgetReply.Kind.GATE, "", mayHaveRun));
            assertEquals(GadgetReply.Outcome.FORGET,
                    GadgetReply.outcome(GadgetReply.Kind.INSUFFICIENT_AFIT, "", mayHaveRun));
            assertEquals(GadgetReply.Outcome.FORGET, GadgetReply.outcome(GadgetReply.Kind.UNAVAILABLE, "", mayHaveRun));
            assertEquals("used up without a charge", GadgetReply.Outcome.FORGET,
                    GadgetReply.outcome(GadgetReply.Kind.BUSY, "", mayHaveRun));
        }
        assertEquals("a lost reply was the charge", GadgetReply.Outcome.DONE,
                GadgetReply.outcome(GadgetReply.Kind.FAILED, "", true));
        assertEquals("never looked at before", GadgetReply.Outcome.FORGET,
                GadgetReply.outcome(GadgetReply.Kind.FAILED, "", false));
        assertEquals("the server's database is down: not looked at", GadgetReply.Kind.GATE, GadgetReply.classify(true,
                "Service temporarily unavailable, please retry shortly", "", null, ""));
    }

    @Test
    public void refusalsAreShownThroughReadable() throws Exception {
        for (String[] c : new String[][]{{"GadgetApi", "String m = GadgetReply.readable(reply);"},
                {"VideoUploadFragment", "String serverMsg = GadgetReply.readable(tk);"}}) {
            assertTrue(c[0], new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/java/io/"
                    + "actifit/fitnesstracker/actifitfitnesstracker/" + c[0] + ".java")),
                    java.nio.charset.StandardCharsets.UTF_8).contains(c[1]));
        }
    }

    @Test
    public void noErrorTextMeansTheGenericMessage() throws Exception {
        assertEquals("", GadgetReply.errorText(new org.json.JSONObject("{\"ok\":false,\"reason\":\"ended\"}")));
        assertEquals("", GadgetReply.errorText(new org.json.JSONObject("{\"error\":true}")));
        assertEquals("", GadgetReply.errorText(null));
    }
}
