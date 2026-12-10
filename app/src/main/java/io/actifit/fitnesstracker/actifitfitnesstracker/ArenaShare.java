package io.actifit.fitnesstracker.actifitfitnesstracker;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * "Share your check-in": an optional short post (a reply under the current ecency.waves or
 * peak.snaps container) after an Arena check-in. The arena marker lets the bot find a
 * finisher's share of this round (it matches on arena.round_id).
 */
public final class ArenaShare {
    private ArenaShare() {}

    public static final String LINK = "actifit.io/arena";
    public static final String TAGS = "#actifit #actifitarena";

    /** The series a round belongs to: its parent_id, else the part of its id before "@". */
    public static String seriesId(String parentId, String roundId) {
        if (parentId != null && !parentId.isEmpty()) return parentId;
        if (roundId == null) return "";
        int at = roundId.indexOf('@');
        return at > 0 ? roundId.substring(0, at) : roundId;
    }

    /**
     * {@code head}: the localized "Day n/total of the title ✅" (or "Session n/total"); {@code detail}: today's
     * routine and level, may be empty; {@code joinMe}: the localized "join me".
     */
    public static String body(String head, String detail, String joinMe) {
        StringBuilder sb = new StringBuilder(head);
        if (detail != null && !detail.trim().isEmpty()) sb.append(' ').append(detail.trim());
        return sb.append(" — ").append(joinMe).append(": ").append(LINK).append(' ').append(TAGS).toString();
    }

    public static JSONObject metadata(String seriesId, String roundId, int day, String appVersion) throws JSONException {
        JSONObject meta = new JSONObject();
        JSONArray tags = new JSONArray();
        tags.put("hive-193552");
        tags.put("actifit");
        tags.put("actifitarena");
        meta.put("tags", tags);
        meta.put("app", "actifit");
        if (appVersion != null) meta.put("appVersion", appVersion);
        JSONObject arena = new JSONObject();
        arena.put("challenge_id", seriesId);
        arena.put("round_id", roundId);
        arena.put("day", day);
        meta.put("arena", arena);
        return meta;
    }

    /** A permlink in the same shape the Waves dialog uses ("wave-actifit-user-<utc stamp>"). */
    public static String permlink(boolean waves, String user, long nowMs) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMddHHmmssSSS'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        String p = (waves ? "wave-" : "snap-") + "actifit-" + user.replace(".", "-") + f.format(new java.util.Date(nowMs));
        return p.replaceAll("[^a-zA-Z0-9-]", "").toLowerCase(java.util.Locale.US);
    }

    /** Key for "this user already shared this round's day", so the button hides after a share. */
    public static String sharedKey(String user, String roundId, String day) {
        return "arena_shared_" + user + "_" + roundId + "_" + day;
    }
}
