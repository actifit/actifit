package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CompanionApiTest {

    // ---- reconcile: which pick wins ----

    @Test
    public void serverPickReplacesAStalePhoneCopy() {
        assertEquals(CompanionApi.Action.ADOPT, CompanionApi.reconcile(9, 3, false));
        assertEquals("reinstall: nothing on the phone", CompanionApi.Action.ADOPT, CompanionApi.reconcile(9, null, false));
        assertEquals(CompanionApi.Action.NONE, CompanionApi.reconcile(9, 9, false));
    }

    @Test
    public void anUnsavedPickIsPushedNotOverwritten() {
        assertEquals(CompanionApi.Action.PUSH, CompanionApi.reconcile(9, 3, true));
        assertEquals(CompanionApi.Action.PUSH, CompanionApi.reconcile(null, 3, true));
        assertEquals("already there", CompanionApi.Action.NONE, CompanionApi.reconcile(3, 3, true));
    }

    @Test
    public void aPickMadeBeforeServerStorageIsPushedOnce() {
        assertEquals(CompanionApi.Action.PUSH, CompanionApi.reconcile(null, 3, false));
        assertEquals(CompanionApi.Action.NONE, CompanionApi.reconcile(null, null, false));
    }

    // ---- reading the bot's replies ----

    @Test
    public void readsOnlyAValidCompanionIndex() {
        assertEquals(Integer.valueOf(0), CompanionApi.parseCompanion("{\"user\":\"a\",\"companion\":0}"));
        assertEquals(Integer.valueOf(19), CompanionApi.parseCompanion("{\"user\":\"a\",\"companion\":19}"));
        assertNull("none stored", CompanionApi.parseCompanion("{\"user\":\"a\",\"companion\":null}"));
        assertNull("out of range", CompanionApi.parseCompanion("{\"companion\":" + AuraView.companionCount() + "}"));
        assertNull(CompanionApi.parseCompanion("{\"companion\":-1}"));
        assertNull("a string is not an index", CompanionApi.parseCompanion("{\"companion\":\"3\"}"));
        assertNull(CompanionApi.parseCompanion("{\"companion\":3.5}"));
        assertNull("proxy page", CompanionApi.parseCompanion("<html>502</html>"));
    }

    @Test
    public void aSaveCountsOnlyWhenTheBotEchoesThePick() {
        assertTrue(CompanionApi.isSaved("{\"user\":\"alice\",\"companion\":4}", "alice", 4));
        assertFalse(CompanionApi.isSaved("{\"user\":\"alice\",\"companion\":5}", "alice", 4));
        assertFalse("saved under another account's token",
                CompanionApi.isSaved("{\"user\":\"bob\",\"companion\":4}", "alice", 4));
        // checkHdrs refuses a session with HTTP 200
        assertFalse(CompanionApi.isSaved("{\"success\":false}", "alice", 4));
        assertFalse(CompanionApi.isSaved("{\"error\":\"Authentication failed. Key not found\"}", "alice", 4));
        assertFalse(CompanionApi.isSaved("{\"error\":\"invalid\"}", "alice", 4));
    }

    @Test
    public void appCountMatchesTheBotLimit() {
        // actifit-bot user_prefs.js COMPANION_COUNT: a new animal must be added there too
        assertEquals(20, AuraView.companionCount());
    }

    @Test
    public void namesCompareLikeTheBot() {
        // actifit-bot user_prefs.js normalizeUser: trim, lowercase, drop one leading '@'
        assertEquals("alice", CompanionApi.normalize("  @Alice "));
        assertEquals("a.b-c", CompanionApi.normalize("A.B-C"));
        assertEquals("", CompanionApi.normalize(null));
    }

    // ---- whose pick is on the phone ----

    @Test
    public void anotherAccountsPickIsDropped() {
        FakePrefs p = new FakePrefs();
        p.edit().putInt(CompanionUtil.PREF_COMPANION, 7).putInt(CompanionUtil.PREF_COMPANION_AUTO, 2)
                .putBoolean(CompanionApi.PREF_DIRTY, true).putString(CompanionApi.PREF_OWNER, "alice").apply();
        assertTrue(CompanionApi.claimFor(p, "bob"));
        assertFalse(p.contains(CompanionUtil.PREF_COMPANION));
        assertFalse(p.contains(CompanionUtil.PREF_COMPANION_AUTO));
        assertFalse(p.contains(CompanionApi.PREF_DIRTY));
        assertEquals("bob", p.getString(CompanionApi.PREF_OWNER, null));
    }

    @Test
    public void anUntaggedPickBelongsToTheLoggedInUser() {
        FakePrefs p = new FakePrefs();
        p.edit().putInt(CompanionUtil.PREF_COMPANION, 7).apply();
        assertFalse(CompanionApi.claimFor(p, "@Bob "));
        assertEquals(7, p.getInt(CompanionUtil.PREF_COMPANION, -1));
        assertEquals("bob", p.getString(CompanionApi.PREF_OWNER, null));
        assertFalse("same account, other spelling", CompanionApi.claimFor(p, "BOB"));
        assertEquals(7, p.getInt(CompanionUtil.PREF_COMPANION, -1));
    }

    @Test
    public void logoutForgetsTheSyncedAccount() throws Exception {
        java.lang.reflect.Field f = CompanionApi.class.getDeclaredField("syncedUser");
        f.setAccessible(true);
        f.set(null, "alice");
        CompanionApi.onLogout();
        assertNull("the same account logging back in must sync again", f.get(null));
    }
}
