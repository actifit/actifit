package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** The composer keeps one draft and one attached video per account (#234). */
public class ComposerDraftTest {

    @Test
    public void eachAccountHasItsOwnKeys() {
        assertNotEquals(ComposerDraft.textKey("alice"), ComposerDraft.textKey("bob"));
        assertNotEquals(ComposerDraft.videoKey("alice"), ComposerDraft.videoKey("bob"));
        assertNotEquals("a per-account key must not be the old shared one",
                ComposerDraft.LEGACY_TEXT, ComposerDraft.textKey(""));
        assertEquals("same account, other spelling", ComposerDraft.textKey("alice"), ComposerDraft.textKey(" @Alice"));
    }

    /** Older versions shared one draft, so the hand-over can bring another account's video. */
    @Test
    public void anotherAccountsVideoIsNotOurs() {
        String alices = ThreeSpeakVideo.embedUrl("alice", "abc123");
        assertTrue(ThreeSpeakVideo.isOwnedBy(alices, "@Alice"));
        assertFalse(ThreeSpeakVideo.isOwnedBy(alices, "bob"));
        assertFalse("not just a shared start", ThreeSpeakVideo.isOwnedBy(alices, "ali"));
        assertFalse(ThreeSpeakVideo.isOwnedBy(alices, ""));
        assertFalse("no player link", ThreeSpeakVideo.isOwnedBy(null, "alice"));
        assertFalse(ThreeSpeakVideo.isOwnedBy("", "alice"));
    }

    @Test
    public void savedFieldsComeBackOnlyForTheSameAccount() {
        assertTrue(ComposerDraft.sameAccount("alice", "@Alice"));
        assertFalse(ComposerDraft.sameAccount("alice", "bob"));
        assertFalse(ComposerDraft.sameAccount("alice", ""));
        assertFalse(ComposerDraft.sameAccount(null, "alice"));
        assertTrue("signed out both times", ComposerDraft.sameAccount("", ""));
    }

    @Test
    public void aLegacyDraftGoesToTheAccountOpeningTheComposer() {
        FakePrefs p = new FakePrefs();
        p.edit().putString(ComposerDraft.LEGACY_TEXT, "my run").putString(ComposerDraft.LEGACY_VIDEO, "{\"v\":1}").apply();
        ComposerDraft.adoptLegacy(p, "alice");
        assertEquals("my run", p.getString(ComposerDraft.textKey("alice"), ""));
        assertEquals("{\"v\":1}", p.getString(ComposerDraft.videoKey("alice"), ""));
        assertFalse(p.contains(ComposerDraft.LEGACY_TEXT));
        assertFalse(p.contains(ComposerDraft.LEGACY_VIDEO));
        // the next account finds nothing of alice's
        ComposerDraft.adoptLegacy(p, "bob");
        assertEquals("", p.getString(ComposerDraft.textKey("bob"), ""));
        assertFalse(p.contains(ComposerDraft.videoKey("bob")));
    }

    @Test
    public void aLegacyDraftNeverOverwritesTheAccountsOwn() {
        FakePrefs p = new FakePrefs();
        p.edit().putString(ComposerDraft.textKey("alice"), "mine").putString(ComposerDraft.videoKey("alice"), "mine-vid")
                .putString(ComposerDraft.LEGACY_TEXT, "older").putString(ComposerDraft.LEGACY_VIDEO, "older-vid").apply();
        ComposerDraft.adoptLegacy(p, "alice");
        assertEquals("mine", p.getString(ComposerDraft.textKey("alice"), ""));
        assertEquals("mine-vid", p.getString(ComposerDraft.videoKey("alice"), ""));
        assertFalse("the shared copy is gone either way", p.contains(ComposerDraft.LEGACY_TEXT));
    }

    @Test
    public void anEmptyLegacyDraftIsJustRemoved() {
        FakePrefs p = new FakePrefs();
        p.edit().putString(ComposerDraft.LEGACY_TEXT, "  ").apply();
        ComposerDraft.adoptLegacy(p, "alice");
        assertFalse(p.contains(ComposerDraft.LEGACY_TEXT));
        assertFalse(p.contains(ComposerDraft.textKey("alice")));
    }

    /** No code may read or write the old shared keys except the hand-over above. */
    @Test
    public void onlyTheHandOverTouchesTheSharedKeys() throws Exception {
        File dir = new File("src/main");
        if (!dir.isDirectory()) dir = new File("app/src/main");
        dir = new File(dir, "java/io/actifit/fitnesstracker/actifitfitnesstracker");
        File[] files = dir.listFiles((d, n) -> n.endsWith(".java") && !n.equals("ComposerDraft.java"));
        assertTrue(files != null && files.length > 50);
        StringBuilder bad = new StringBuilder();
        for (File f : files) {
            String code = DialogConsistencyTest.stripComments(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            if (code.contains("\"steemPostContent\"") || code.contains("\"selVidEntry\"")) bad.append(f.getName()).append(' ');
        }
        assertEquals("shared draft keys used in: " + bad, "", bad.toString());
        String composer = DialogConsistencyTest.stripComments(new String(Files.readAllBytes(
                new File(dir, "PostSteemitActivity.java").toPath()), StandardCharsets.UTF_8));
        int adopt = composer.indexOf("ComposerDraft.adoptLegacy(");
        int read = composer.indexOf("ComposerDraft.textKey(");
        assertTrue("the composer hands over a legacy draft before it reads one", adopt >= 0 && adopt < read);
        int account = composer.indexOf("accountUsername = sharedPreferences.getString(\"actifitUser\"");
        assertTrue("and after it knows the account", account >= 0 && account < adopt);
        assertFalse("the composer's own account, not the dashboard's", composer.contains("MainActivity.username"));
        String flat = composer.replaceAll("\\s+", " ");
        assertTrue(flat.contains("if (ComposerDraft.sameAccount(state.getString(STATE_ACCOUNT), accountUsername)) {"
                + " super.onRestoreInstanceState(state); } }"));
        assertTrue(flat.contains("outState.putString(STATE_ACCOUNT, accountUsername);"));
        assertTrue(flat.contains("if (selVidEntry != null && !ThreeSpeakVideo.isOwnedBy(selVidEntry.embed_url,"
                + " accountUsername)) { clearMainVid(); }"));
        // every save, load and clear uses the signed-in account's key: a wrong key at the
        // clear after posting would leave the posted text in the composer
        assertEquals("draft text: save, load, clear after posting", 3,
                composer.split("ComposerDraft\\.textKey\\(accountUsername\\)", -1).length - 1);
        assertEquals("attached video: detach, load, attach, already posted, clear after posting", 5,
                composer.split("ComposerDraft\\.videoKey\\(accountUsername\\)", -1).length - 1);
    }
}
