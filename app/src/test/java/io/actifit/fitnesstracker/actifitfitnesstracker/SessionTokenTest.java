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

    @Before
    public void signIn() {
        store("alice");
        LoginActivity.accessToken = "";
    }

    @After
    public void reset() {
        for (Consumer<String> l : new ArrayList<>(logins)) l.accept("");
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

    @Test
    public void theLoginKeepsTheAgeCheckAndAlwaysAnswers() throws Exception {
        String code = new String(Files.readAllBytes(new File("src/main/java/io/actifit/fitnesstracker/"
                + "actifitfitnesstracker/SessionToken.java").toPath()), StandardCharsets.UTF_8).replace("\r", "");
        assertTrue(code.contains("\n        AgeGate.putBracket(body);\n"));
        assertTrue(code.contains("error -> {\n                    AgeGate.blockIfRestricted(app, error);\n"
                + "                    reply.accept(\"\");\n"));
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
