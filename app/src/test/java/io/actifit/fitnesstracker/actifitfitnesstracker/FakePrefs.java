package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.SharedPreferences;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** In-memory SharedPreferences (Android's is a stub off-device). */
final class FakePrefs implements SharedPreferences {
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
