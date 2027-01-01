package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/** One login however many callers ask (#243), and never for another account (#226). */
public class SessionTokenTest {
    private final FakePrefs prefs = new FakePrefs();
    /** Logins sent and not answered yet. */
    private final List<Consumer<String>> logins = new ArrayList<>();
    private final List<String> results = new ArrayList<>();

    private long now = 1_000_000;

    @Before
    public void signIn() {
        SessionToken.clock = () -> now;
        store("alice");
        LoginActivity.accessToken = "";
    }

    @After
    public void reset() {
        for (Consumer<String> l : new ArrayList<>(logins)) l.accept("");   // also ends any pause
        LoginActivity.accessToken = "";
    }

    private void store(String user) {
        prefs.edit().putString("actifitUser", user).apply();
    }

    private void refresh(String user, String refused, String name) {
        SessionToken.refresh(prefs, user, refused, logins::add, ok -> results.add(name + ":" + ok));
    }

    private void answer(int login, String token) {
        logins.get(login).accept(token);
    }

    @Test
    public void callersAtTheSameTimeShareOneLogin() {
        refresh("alice", "", "a");
        refresh("@Alice ", "", "b");
        assertEquals(1, logins.size());
        assertTrue(results.isEmpty());
        answer(0, "t1");
        assertEquals("t1", LoginActivity.accessToken);
        assertEquals(Arrays.asList("a:true", "b:true"), results);
        // finished: the next refusal logs in again
        refresh("alice", "t1", "c");
        assertEquals(2, logins.size());
    }

    @Test
    public void aTokenThatWasAlreadyReplacedIsUsedWithoutALogin() {
        LoginActivity.accessToken = "t2";
        refresh("alice", "t1", "a");
        assertEquals(0, logins.size());
        assertEquals("t2", LoginActivity.accessToken);
        assertEquals(Arrays.asList("a:true"), results);
    }

    @Test
    public void aFailedLoginIsNotASession() {
        LoginActivity.accessToken = "t1";
        refresh("alice", "t1", "a");
        answer(0, "");
        assertEquals("t1", LoginActivity.accessToken);
        assertEquals(Arrays.asList("a:false"), results);
        refresh("alice", "t1", "b");
        assertEquals("the failed one is over", 2, logins.size());
    }

    @Test
    public void aLoginTheServerTurnedDownIsNotRepeatedForAMinute() {
        LoginActivity.accessToken = "t1";
        refresh("alice", "t1", "a");
        answer(0, null);
        assertEquals("t1", LoginActivity.accessToken);
        assertEquals(60_000, SessionToken.PAUSE_MS);
        now += SessionToken.PAUSE_MS - 1;
        refresh("alice", "t1", "b");
        assertEquals("paused", 1, logins.size());
        assertEquals(Arrays.asList("a:false", "b:false"), results);
        now += 1;
        refresh("alice", "t1", "c");
        assertEquals(2, logins.size());
    }

    @Test
    public void thePauseEndsWithANewTokenOrAnotherAccount() {
        refresh("alice", "", "a");
        answer(0, null);
        refresh("alice", "", "b");
        assertEquals(1, logins.size());
        LoginActivity.accessToken = "fromLoginScreen";
        refresh("alice", "fromLoginScreen", "c");
        assertEquals("the user logged in since", 2, logins.size());
        answer(1, null);
        LoginActivity.accessToken = "";
        store("bob");
        refresh("bob", "", "d");
        assertEquals("another account", 3, logins.size());
    }

    @Test
    public void onlyTheServersOwnNoPausesLogins() throws Exception {
        assertTrue(SessionToken.turnedDown(403));
        assertTrue(SessionToken.turnedDown(429));
        assertFalse("no reply", SessionToken.turnedDown(0));
        assertFalse(SessionToken.turnedDown(500));
        assertFalse(SessionToken.turnedDown(503));
        has("SessionToken.java", "reply.accept(turnedDown(error.networkResponse == null ? 0"
                + " : error.networkResponse.statusCode) ? null : \"\");");
    }

    @Test
    public void signedInMeansTheStoredAccount() throws Exception {
        assertTrue(SessionToken.isSignedIn(prefs, "alice"));
        assertTrue(SessionToken.isSignedIn(prefs, " @Alice"));
        assertFalse(SessionToken.isSignedIn(prefs, "bob"));
        assertFalse(SessionToken.isSignedIn(prefs, ""));
        prefs.edit().remove("actifitUser").apply();
        assertFalse("signed out", SessionToken.isSignedIn(prefs, "alice"));
        assertFalse("signed out", SessionToken.isSignedIn(prefs, ""));
        has("SessionToken.java", "return isSignedIn(prefs(ctx), user);");
    }

    @Test
    public void noTokenIsNeverAnAlreadyReplacedOne() {
        refresh("alice", "t1", "a");
        assertEquals("nothing to use: log in", 1, logins.size());
        assertTrue(results.isEmpty());
    }

    @Test
    public void aTokenBlankedByTheLoginScreenIsNotASession() {
        LoginActivity.accessToken = "t1";
        refresh("alice", "t1", "a");
        LoginActivity.accessToken = "";
        answer(0, "late");
        assertEquals("", LoginActivity.accessToken);
        assertEquals(Arrays.asList("a:false"), results);
    }

    @Test
    public void openingAScreenLogsInOnlyWithoutAToken() {
        List<String> sent = new ArrayList<>();
        LoginActivity.accessToken = "t1";
        SessionToken.ensure(() -> sent.add("login"));
        assertEquals(0, sent.size());
        LoginActivity.accessToken = "";
        SessionToken.ensure(() -> sent.add("login"));
        assertEquals(1, sent.size());
    }

    private static String source(String file) throws Exception {
        return new String(Files.readAllBytes(new File("src/main/java/io/actifit/fitnesstracker/"
                + "actifitfitnesstracker/" + file).toPath()), StandardCharsets.UTF_8).replaceAll("\\s+", " ");
    }

    private static void has(String file, String code) throws Exception {
        assertTrue(file + " lost: " + code, source(file).contains(code));
    }

    @Test
    public void theLoginKeepsTheAgeCheckAndAlwaysAnswers() throws Exception {
        has("SessionToken.java", "} AgeGate.putBracket(body); JsonObjectRequest");
        has("SessionToken.java", "error -> { AgeGate.blockIfRestricted(app, user, error); reply.accept(");
    }

    /** The screens no longer log in on open, so every session call must notice the refusal. */
    @Test
    public void everySessionCallHandlesTheAgeRefusal() throws Exception {
        has("SessionRequest.java", "{ AgeGate.blockIfRestricted(app, user, error); super.deliverError(error); }");
        has("AdRewardApi.java", "err -> { AgeGate.blockIfRestricted(app, user, err);");
        has("BadgesApi.java", "err -> { AgeGate.blockIfRestricted(app, user, err);");
        has("CompanionApi.java", "err -> { AgeGate.blockIfRestricted(app, user, err);");
        has("ApiManager.java", "error -> { AgeGate.blockIfRestricted(app, user, error);");
        assertFalse("only through onFail", source("ApiManager.java").contains("token, onOk, onError)"));
        assertFalse("only through onFail", source("ApiManager.java").contains("accessToken, onOk, onError)"));
        has("AiService.java", "AgeGate.blockIfRestricted(app, user, new JSONObject(body));");
        has("GadgetApi.java", "} AgeGate.blockIfRestricted(ctx, user, reply); Object err");
        has("VideoUploadFragment.java", "} AgeGate.blockIfRestricted(ctx, user, reply); return reply;");
    }

    /** A late refusal must not sign out the account that signed in since. */
    @Test
    public void theAgeRefusalIsOnlyForTheAccountThatSentTheCall() throws Exception {
        has("AgeGate.java", "return SessionToken.isSignedIn(ctx, user) && blockIfRestricted(ctx, error);");
        has("AgeGate.java", "if (SessionToken.isSignedIn(app, user)) refuse(app);");
        has("AgeGate.java", "if (SessionToken.isRefused(reply)) return;");
        has("AgeGate.java", "if (!blockIfRestricted(app, user, error)) Log.w(");
        assertEquals("the user is read once, when the call is made", 3,
                source("AiService.java").split("body, username\\(\\), true,", -1).length - 1);
        assertFalse(source("AiService.java").contains("(app, username()"));
    }

    /** Any other value than the token that was sent, and the dead one would be sent again. */
    @Test
    public void everyCallerNamesTheTokenThatWasRefused() throws Exception {
        has("SessionRequest.java", "(refused, cb) -> SessionToken.refresh(app, user, refused, cb),");
        has("AdRewardApi.java", "refreshThenSend(app, user, path, token, cb);");
        has("BadgesApi.java", "refreshThenSend(app, user, badge, token, finish);");
        has("CompanionApi.java", "refreshThenSave(app, user, companion, token, cb);");
        has("ApiManager.java", "SessionToken.refresh(app, user, token, ok -> {");
        has("AiService.java", "refreshThenPost(path, json, user, token, currentCall, canceled, callback);");
        for (String f : new String[]{"AdRewardApi", "BadgesApi", "CompanionApi"}) {
            has(f + ".java", "SessionToken.refresh(app, user, refused, ok -> {");
        }
        has("AiService.java", "SessionToken.refresh(app, user, refused, ok -> {");
        has("SessionToken.java", "TimeUnit.MILLISECONDS) && result[0];");
    }

    /** Saved as asked before the call: a fee counts as paid only if the server may have taken it. */
    @Test
    public void aWorkoutFeeTheServerNeverLookedAtIsNotPaid() throws Exception {
        has("GadgetApi.java", "signed.expiresAtMs - 120_000L, false, false)");
        has("GadgetApi.java", "final boolean askedBefore = p.asked; final String user = ");
        String code = DialogConsistencyTest.stripComments(new String(Files.readAllBytes(new File("src/main/java/io/"
                + "actifit/fitnesstracker/actifitfitnesstracker/GadgetApi.java").toPath()), StandardCharsets.UTF_8))
                .replaceAll("\\s+", " ");
        assertTrue(code.contains("retried = attempt > 0;"
                + " prefs(ctx).edit().putString(key, p.withAsked(true).serialize()).commit();"));
        String api = source("GadgetApi.java");
        assertTrue("saved before the call", api.indexOf("p.withAsked(true)") < api.indexOf("CONFIRM_HTTP.newCall("));
        assertEquals("set before the call and put back only for a session renewal", 3,
                api.split("withAsked\\(", -1).length - 1);
        has("GadgetApi.java", "switch (GadgetReply.outcome(kind, errText, askedBefore || retried)) {"
                + " case DONE: if (workout) { forgetAsPaid(ctx, key); // the wizard generates the workout return null; }"
                + " forget(ctx, key); return kind == GadgetReply.Kind.OK ? null"
                + " : ctx.getString(R.string.gadget_already_processed, p.signed.txId); case KEEP:");
        has("GadgetApi.java", "case KEEP: // the record stays as saved before the call if (!workout) return"
                + " ctx.getString(R.string.gadget_confirm_unknown, p.signed.txId); break; default: forget(ctx, key); }");
        GadgetApi.Pending p = new GadgetApi.Pending(new HiveBroadcaster.Signed("{}", "tx", 1, "[]", 5000L, 2, 5),
                "url", 9L, false, false);
        assertFalse(GadgetApi.Pending.parse(p.markSent().serialize()).asked);
        assertTrue(GadgetApi.Pending.parse(p.markSent().withAsked(true).serialize()).asked);
        assertTrue(GadgetApi.Pending.parse(p.withAsked(true).markSent().serialize()).asked);
        // records from before this field: a sent one may have been processed
        JSONObject old = new JSONObject(p.markSent().serialize());
        old.remove("asked");
        assertTrue(GadgetApi.Pending.parse(old.toString()).asked);
        assertFalse(GadgetApi.Pending.parse(old.put("sent", false).toString()).asked);
    }

    /** The session belongs to Actifit's server: only these files may send it. */
    @Test
    public void theSessionOnlyGoesToOurOwnServer() throws Exception {
        File dir = new File("src/main/java/io/actifit/fitnesstracker/actifitfitnesstracker");
        List<String> senders = new ArrayList<>();
        File[] files = dir.listFiles((d, n) -> n.endsWith(".java"));
        Arrays.sort(files);
        for (File f : files) {
            String code = DialogConsistencyTest.stripComments(new String(
                    Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)).replaceAll("\\s+", " ");
            assertFalse(f.getName(), code.matches(".*\"Authorization\"[^;]*accessToken.*"));
            if (code.contains("R.string.validation_header") || code.contains("\"x-acti-token\"")) {
                senders.add(f.getName());
            }
        }
        // a new sender: check that its address comes from Utils.apiUrl, then add it
        assertEquals(Arrays.asList("AdRewardApi.java", "AgeGate.java", "AiService.java", "ApiManager.java",
                "BadgesApi.java", "CompanionApi.java", "GadgetApi.java", "MainActivity.java",
                "SessionRequest.java", "VideoUploadFragment.java"), senders);
    }

    /** The calls renew the session themselves, so having no token must not stop these screens. */
    @Test
    public void theWorkoutScreensDontNeedATokenUpFront() throws Exception {
        for (String f : new String[]{"WorkoutWizardActivity", "EditWorkoutActivity", "ExerciseSearchActivity"}) {
            assertFalse(f, source(f + ".java").contains("accessToken"));
            // empty when Android restores this screen in a new process
            assertFalse(f, source(f + ".java").contains("MainActivity.username"));
            has(f + ".java", "username = SessionToken.storedUser(this);");
        }
        has("SessionToken.java", "return prefs(ctx).getString(\"actifitUser\", \"\");");
        has("WorkoutWizardActivity.java", "SessionToken.refresh(this, username, \"\", signedIn -> {"
                + " if (isFinishing() || isDestroyed()) return; if (signedIn) { payFee(workoutName); return; }");
    }

    @Test
    public void theScreensStillGetASessionWhenThereIsNone() throws Exception {
        for (String f : new String[]{"MarketActivity", "SettingsActivity", "SocialActivity", "WalletActivity",
                "WavesDialogFragment"}) {
            has(f + ".java", "SessionToken.ensure(");
        }
    }

    @Test
    public void aCallIsRenewedAndSentAgainOnlyOnce() throws Exception {
        has("SessionRequest.java", "getMethod(), getUrl(), body, onOk, getErrorListener(), false);");
        has("SessionRequest.java", "SessionToken.answer(response, token, mayRenew,");
        has("GadgetApi.java", "if (!renewed && SessionToken.isRefused(reply)) { renewed = true;"
                + " prefs(ctx).edit().putString(key, p.withAsked(askedBefore || retried).serialize()).commit();");
        has("GadgetApi.java", "if (SessionToken.refreshBlocking(ctx, user, token)) { reply = null; attempt--; }");
        has("VideoUploadFragment.java",
                "if (SessionToken.isRefused(reply) && SessionToken.refreshBlocking(ctx, user, token)) {");
        has("SettingsActivity.java", "if (SessionToken.isRefused(response)) { Toast.makeText(");
    }

    @Test
    public void aLateReplyNeverReachesAnotherAccount() {
        refresh("alice", "", "a");
        store("bob");
        LoginActivity.accessToken = "bobs";
        answer(0, "alices");
        assertEquals("bobs", LoginActivity.accessToken);
        assertEquals(Arrays.asList("a:false"), results);
    }

    @Test
    public void aLateReplyBeforeBobsTokenArrivesIsDroppedToo() {
        refresh("alice", "", "a");
        store("bob");
        answer(0, "alices");
        assertEquals("", LoginActivity.accessToken);
        assertEquals(Arrays.asList("a:false"), results);
    }

    @Test
    public void aLateReplyAfterSignOutIsDropped() {
        LoginActivity.accessToken = "t1";
        refresh("alice", "t1", "a");
        prefs.edit().remove("actifitUser").apply();
        LoginActivity.accessToken = "";
        answer(0, "t2");
        assertEquals("", LoginActivity.accessToken);
        assertEquals(Arrays.asList("a:false"), results);
    }

    @Test
    public void aNewerLoginOfTheSameAccountWins() {
        LoginActivity.accessToken = "t1";
        refresh("alice", "t1", "a");
        LoginActivity.accessToken = "fromLoginScreen";
        answer(0, "late");
        assertEquals("fromLoginScreen", LoginActivity.accessToken);
        assertEquals(Arrays.asList("a:true"), results);
    }

    @Test
    public void onlyTheStoredAccountLogsIn() {
        refresh("bob", "", "bob");
        refresh("", "", "empty");
        refresh(null, "", "null");
        prefs.edit().remove("actifitUser").apply();
        refresh("alice", "", "signedOut");
        refresh("", "", "bothEmpty");
        assertEquals(0, logins.size());
        assertEquals(Arrays.asList("bob:false", "empty:false", "null:false", "signedOut:false", "bothEmpty:false"),
                results);
    }

    @Test
    public void onlyTheSessionChecksOwnAnswersAreRefusals() throws Exception {
        assertTrue(refused("{'success':false,'message':'Token is not valid'}"));
        assertTrue(refused("{'success':false,'message':'Auth token is not provided'}"));
        assertTrue(refused("{'error':'Authentication failed. Key not found'}"));
        assertTrue(refused("{'error':'Invalid token payload'}"));
        assertFalse("a route's own failure", refused("{'success':false,'message':'Workout not found'}"));
        assertFalse(refused("{'success':false}"));
        assertFalse(refused("{'error':'User mismatch'}"));
        assertFalse(refused("{'success':true}"));
        assertFalse(refused("{}"));
        assertFalse(SessionToken.isRefused(null));
    }

    private static boolean refused(String json) throws Exception {
        return SessionToken.isRefused(new JSONObject(json.replace('\'', '"')));
    }

    /** Runs one answer: what was renewed, delivered or sent again. */
    private static String handle(String json, boolean mayRenew, boolean renewOk, boolean canceled) throws Exception {
        List<String> log = new ArrayList<>();
        SessionToken.answer(new JSONObject(json), "t1", mayRenew, (refused, cb) -> {
            log.add("renew " + refused);
            cb.onDone(renewOk);
        }, () -> canceled, reply -> log.add("deliver"), () -> log.add("resend"));
        return String.join(", ", log);
    }

    @Test
    public void aRefusedCallIsRenewedAndSentOnceMore() throws Exception {
        String refused = "{\"error\":\"Authentication failed. Key not found\"}";
        assertEquals("deliver", handle("{\"success\":true}", true, true, false));
        assertEquals("deliver", handle("{\"success\":false}", true, true, false));
        assertEquals("renew t1, resend", handle(refused, true, true, false));
        assertEquals("renew t1, deliver", handle(refused, true, false, false));
        assertEquals("the screen is gone", "renew t1", handle(refused, true, true, true));
        assertEquals("second refusal", "deliver", handle(refused, false, true, false));
    }

    /** No screen may log in or set the token on its own again. */
    @Test
    public void onlyTheseFilesLogInOrSetTheToken() throws Exception {
        File dir = new File("src/main/java/io/actifit/fitnesstracker/actifitfitnesstracker");
        List<String> logIn = new ArrayList<>();
        List<String> set = new ArrayList<>();
        File[] files = dir.listFiles((d, n) -> n.endsWith(".java"));
        Arrays.sort(files);
        for (File f : files) {
            String code = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)
                    .replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)^\\s*//.*$", "");
            if (code.contains("R.string.login_auth")) logIn.add(f.getName());
            if (code.matches("(?s).*\\baccessToken\\s*=[^=].*")) set.add(f.getName());
        }
        // AgeGate: tells the bot about an under-18 account just before signing it out
        assertEquals(Arrays.asList("AgeGate.java", "LoginActivity.java", "SessionToken.java"), logIn);
        assertEquals(Arrays.asList("LoginActivity.java", "SessionReset.java", "SessionToken.java"), set);
    }
}
