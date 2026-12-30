package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** One account's report must not block another account's post or reminder (#240). */
public class LastPostDateTest {

    private static FakePrefs prefs(String key, String value) {
        FakePrefs p = new FakePrefs();
        p.edit().putString(key, value).apply();
        return p;
    }

    @Test
    public void onlyTheAccountThatPostedIsBlocked() {
        FakePrefs p = new FakePrefs();
        assertFalse(LastPostDate.hasPostedSince(p, "alice", "20261230"));
        android.content.SharedPreferences.Editor e = p.edit();
        LastPostDate.record(e, "alice", "20261230");
        e.apply();
        assertTrue("same day", LastPostDate.hasPostedSince(p, "alice", "20261230"));
        assertTrue("yesterday, after today's", LastPostDate.hasPostedSince(p, "alice", "20261229"));
        assertTrue("same account, other spelling", LastPostDate.hasPostedSince(p, " @Alice", "20261230"));
        assertFalse("next day", LastPostDate.hasPostedSince(p, "alice", "20261231"));
        assertFalse("other account, today", LastPostDate.hasPostedSince(p, "bob", "20261230"));
        assertFalse("other account, yesterday", LastPostDate.hasPostedSince(p, "bob", "20261229"));
    }

    @Test
    public void theOldSharedDateGoesToTheFirstSignedInAccountOnly() {
        FakePrefs p = prefs(LastPostDate.LEGACY, "20261230");
        assertFalse("signed out: nobody's", LastPostDate.hasPostedSince(p, "", "20261230"));
        assertTrue("signed out keeps it for the owner", p.contains(LastPostDate.LEGACY));
        assertTrue(LastPostDate.hasPostedSince(p, "alice", "20261230"));
        assertFalse(p.contains(LastPostDate.LEGACY));
        assertFalse(LastPostDate.hasPostedSince(p, "bob", "20261230"));
        assertTrue("still alice's after bob looked", LastPostDate.hasPostedSince(p, "alice", "20261230"));
    }

    @Test
    public void theLaterOfOldAndOwnDateCounts() {
        FakePrefs p = prefs(LastPostDate.LEGACY, "20261228");
        p.edit().putString(LastPostDate.key("alice"), "20261230").apply();
        LastPostDate.adoptLegacy(p, "alice");
        assertEquals("20261230", p.getString(LastPostDate.key("alice"), ""));
        p.edit().putString(LastPostDate.LEGACY, "20261231").apply();
        LastPostDate.adoptLegacy(p, "alice");
        assertEquals("20261231", p.getString(LastPostDate.key("alice"), ""));
        assertFalse(p.contains(LastPostDate.LEGACY));
    }

    /** Every use goes through the helper, with the account it is about. */
    @Test
    public void theCallersPassTheRightAccount() throws Exception {
        File dir = new File("src/main");
        if (!dir.isDirectory()) dir = new File("app/src/main");
        dir = new File(dir, "java/io/actifit/fitnesstracker/actifitfitnesstracker");
        File[] files = dir.listFiles((d, n) -> n.endsWith(".java") && !n.equals("LastPostDate.java"));
        assertTrue(files != null && files.length > 50);
        for (File f : files) {
            assertFalse("shared date used in " + f.getName(), code(f).contains("\"actifitLastPostDate\""));
        }
        String composer = flat(new File(dir, "PostSteemitActivity.java"));
        assertInOrder("Yesterday option, once the account is known", composer,
                "accountUsername=sharedPreferences.getString(\"actifitUser\"",
                "if(LastPostDate.hasPostedSince(sharedPreferences,accountUsername,currentDate)){"
                        + "findViewById(R.id.report_yesterday_option).setEnabled(false);");
        assertInOrder("one post per day", composer,
                "if(LastPostDate.hasPostedSince(sharedPreferences[0],accountUsername,targetDate)){"
                        + "notification=getString(R.string.one_post_per_day_error);"
                        + "displayNotification(notification,progress,context,currentActivity,\"\",\"\");returnnull;}");
        assertInOrder("saved after posting", composer,
                "LastPostDate.record(editor[0],accountUsername,targetDate);"
                        + "editor[0].remove(ComposerDraft.textKey(accountUsername));"
                        + "editor[0].remove(ComposerDraft.videoKey(accountUsername));editor[0].apply();");
        assertInOrder("reminder", flat(new File(dir, "ReminderNotificationService.java")),
                "if(LastPostDate.hasPostedSince(sharedPreferences,"
                        + "sharedPreferences.getString(\"actifitUser\",\"\"),currentDate)){return;}");
        assertInOrder("sign-out hands the old date over while the account is known",
                flat(new File(dir, "SessionReset.java")),
                "LastPostDate.adoptLegacy(prefs,prefs.getString(\"actifitUser\",\"\"));",
                "editor.remove(\"actifitUser\");");
        assertInOrder("so does signing in over another stored account",
                flat(new File(dir, "LoginActivity.java")),
                "LastPostDate.adoptLegacy(sharedPreferences,sharedPreferences.getString(\"actifitUser\",\"\"));",
                "editor.putString(\"actifitUser\",");
    }

    private static void assertInOrder(String what, String code, String... parts) {
        int at = -1;
        for (String part : parts) {
            at = code.indexOf(part, at + 1);
            assertTrue(what + ": " + part, at >= 0);
        }
    }

    private static String flat(File f) throws Exception {
        return code(f).replaceAll("\\s+", "");
    }

    private static String code(File f) throws Exception {
        return DialogConsistencyTest.stripComments(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
    }
}
