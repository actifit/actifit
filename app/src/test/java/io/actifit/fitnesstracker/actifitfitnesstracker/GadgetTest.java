package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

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

    /** #246: a sale can end while the Pay dialog is open. Settling an earlier payment isn't checked. */
    @Test
    public void hiveIsOnlyPaidAfterASecondBuyCheck() throws Exception {
        String src = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("src/main/java/io/actifit/"
                + "fitnesstracker/actifitfitnesstracker/GadgetApi.java")), java.nio.charset.StandardCharsets.UTF_8)
                .replaceAll("\\s+", " ");
        assertTrue(src.contains("quote == null ? null : quote.apiBase, cb);"));
        assertTrue(src.contains("} else { msg = checkBase == null ? null : refusalBeforePaying(app, checkBase, user,"
                + " gadgetId); if (msg == null) { msg = signSendConfirm("));
        assertTrue("no answer: don't pay", src.contains("return buyRefusal(app, base, user, gadgetId);"
                + " } catch (Exception e) { return app.getString(R.string.signing_error_network); }"));
        assertEquals("signed in one place only", 2, src.split("signSendConfirm\\(", -1).length - 1);
    }

    @Test
    public void noErrorTextMeansTheGenericMessage() throws Exception {
        assertEquals("", GadgetReply.errorText(new org.json.JSONObject("{\"ok\":false,\"reason\":\"ended\"}")));
        assertEquals("", GadgetReply.errorText(new org.json.JSONObject("{\"error\":true}")));
        assertEquals("", GadgetReply.errorText(null));
    }
}
