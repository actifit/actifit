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
        String composer = code(new File(dir, "PostSteemitActivity.java"));
        int user = composer.indexOf("accountUsername = sharedPreferences.getString(\"actifitUser\"");
        int yesterday = composer.indexOf("LastPostDate.hasPostedSince(sharedPreferences, accountUsername, currentDate)");
        assertTrue("Yesterday option, once the account is known", user >= 0 && yesterday > user);
        assertTrue("one post per day",
                composer.contains("LastPostDate.hasPostedSince(sharedPreferences[0], accountUsername, targetDate)"));
        assertTrue("saved after posting",
                composer.contains("LastPostDate.record(editor[0], accountUsername, targetDate)"));
        assertTrue("reminder", code(new File(dir, "ReminderNotificationService.java")).replaceAll("\\s+", "")
                .contains("LastPostDate.hasPostedSince(sharedPreferences,sharedPreferences.getString(\"actifitUser\",\"\"),currentDate)"));
        String reset = code(new File(dir, "SessionReset.java"));
        int adopt = reset.indexOf("LastPostDate.adoptLegacy(prefs, prefs.getString(\"actifitUser\"");
        assertTrue("sign-out hands the old date over while the account is known",
                adopt >= 0 && adopt < reset.indexOf("editor.remove(\"actifitUser\")"));
    }

    private static String code(File f) throws Exception {
        return DialogConsistencyTest.stripComments(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
    }
}
