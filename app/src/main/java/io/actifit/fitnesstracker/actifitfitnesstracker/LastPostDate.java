package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.SharedPreferences;

/**
 * The day (yyyyMMdd) of each account's last activity report (#240). One shared date blocked the
 * next account on the phone from posting, and silenced its reminder, because of someone else's report.
 */
final class LastPostDate {

    /** Before #240 this one key held the date of whoever posted last. */
    static final String LEGACY = "actifitLastPostDate";

    private LastPostDate() { }

    static String key(String user) {
        return LEGACY + "@" + CompanionApi.normalize(user);
    }

    /** Whether the account already has a report for this day or a later one. */
    static boolean hasPostedSince(SharedPreferences p, String user, String day) {
        adoptLegacy(p, user);
        String last = p.getString(key(user), "");
        return !last.isEmpty() && Integer.parseInt(last) >= Integer.parseInt(day);
    }

    static void record(SharedPreferences.Editor e, String user, String day) {
        e.putString(key(user), day);
    }

    /**
     * Hands the pre-#240 date to the signed-in account, which is almost always the one that posted
     * (one account per phone). Signed out, it waits for the next account.
     */
    static void adoptLegacy(SharedPreferences p, String user) {
        if (!p.contains(LEGACY) || CompanionApi.normalize(user).isEmpty()) return;
        String legacy = p.getString(LEGACY, "");
        String own = p.getString(key(user), "");
        SharedPreferences.Editor e = p.edit().remove(LEGACY);
        // both exist after going back to an older version and updating again: the later day counts
        if (!legacy.isEmpty() && (own.isEmpty() || Integer.parseInt(legacy) > Integer.parseInt(own))) {
            record(e, user, legacy);
        }
        e.apply();
    }
}
