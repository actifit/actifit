package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.SharedPreferences;

/**
 * The post composer's unsent text and attached video, kept per account (#234): one shared copy
 * showed the last account's draft and video to the next one, ready to post under the new name.
 */
final class ComposerDraft {

    /** Before #234 the draft had no owner: these keys held whoever wrote last. */
    static final String LEGACY_TEXT = "steemPostContent";
    static final String LEGACY_VIDEO = "selVidEntry";

    private ComposerDraft() { }

    static String textKey(String user) {
        return LEGACY_TEXT + "@" + CompanionApi.normalize(user);
    }

    static String videoKey(String user) {
        return LEGACY_VIDEO + "@" + CompanionApi.normalize(user);
    }

    /** Whether the fields Android saved for {@code saved} may be put back for {@code user}. */
    static boolean sameAccount(String saved, String user) {
        return saved != null && CompanionApi.normalize(saved).equals(CompanionApi.normalize(user));
    }

    /**
     * Hands a pre-#234 draft to the account opening the composer, which is almost always the one
     * that wrote it (one account per phone), unless that account already has its own draft.
     * The shared copy is removed either way, so no other account ever sees it.
     */
    static void adoptLegacy(SharedPreferences p, String user) {
        if (!p.contains(LEGACY_TEXT) && !p.contains(LEGACY_VIDEO)) return;
        SharedPreferences.Editor e = p.edit();
        String text = p.getString(LEGACY_TEXT, "");
        if (!text.trim().isEmpty() && p.getString(textKey(user), "").trim().isEmpty()) {
            e.putString(textKey(user), text);
        }
        String video = p.getString(LEGACY_VIDEO, "");
        if (!video.isEmpty() && !p.contains(videoKey(user))) e.putString(videoKey(user), video);
        e.remove(LEGACY_TEXT).remove(LEGACY_VIDEO).apply();
    }
}
