package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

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

    /** In-memory SharedPreferences (Android's is a stub off-device). */
    private static final class FakePrefs implements SharedPreferences {
        final Map<String, Object> m = new HashMap<>();

        @Override public Map<String, ?> getAll() { return m; }
        @Override public String getString(String k, String d) { return m.containsKey(k) ? (String) m.get(k) : d; }
        @Override public Set<String> getStringSet(String k, Set<String> d) { return d; }
        @Override public int getInt(String k, int d) { return m.containsKey(k) ? (Integer) m.get(k) : d; }
        @Override public long getLong(String k, long d) { return m.containsKey(k) ? (Long) m.get(k) : d; }
        @Override public float getFloat(String k, float d) { return m.containsKey(k) ? (Float) m.get(k) : d; }
        @Override public boolean getBoolean(String k, boolean d) { return m.containsKey(k) ? (Boolean) m.get(k) : d; }
        @Override public boolean contains(String k) { return m.containsKey(k); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) { }

        @Override
        public Editor edit() {
            Map<String, Object> put = new HashMap<>();
            Set<String> del = new java.util.HashSet<>();
            return new Editor() {
                @Override public Editor putString(String k, String v) { put.put(k, v); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { put.put(k, v); return this; }
                @Override public Editor putInt(String k, int v) { put.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { put.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { put.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { put.put(k, v); return this; }
                @Override public Editor remove(String k) { del.add(k); return this; }
                @Override public Editor clear() { m.clear(); return this; }
                @Override public boolean commit() { apply(); return true; }
                @Override public void apply() { for (String k : del) m.remove(k); m.putAll(put); }
            };
        }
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
