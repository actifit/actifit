package io.actifit.fitnesstracker.actifitfitnesstracker;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.regex.Pattern;

/**
 * "Join me in this challenge": the link a joined athlete shares to an open Arena challenge,
 * carrying their account as the referrer. Same format as the website (utils/arenaInvite.js),
 * with utm_source=android because the share sheet hides which app the user picked:
 *
 * https://actifit.io/arena/&lt;id&gt;?referrer=&lt;user&gt;&amp;utm_source=android&amp;utm_medium=social
 * &amp;utm_campaign=arena_invite&amp;utm_content=&lt;id&gt;
 *
 * The id is the series id for a recurring challenge, so the link opens whatever round is
 * current when a friend taps it; a one-off challenge uses its own id.
 */
public final class ArenaInvite {
    private ArenaInvite() {}

    static final String BASE = "https://actifit.io/arena/";

    // Challenge ids are slugs, optionally a round: "hold-strong@2026-01-04" (website pattern).
    private static final Pattern CHALLENGE_ID =
            Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,95}(@[0-9]{4}-[0-9]{2}-[0-9]{2})?$");
    // Hive account names: 3-16 chars; each dot-separated part 3+ chars, starts with a letter,
    // ends with a letter or digit, no "--".
    private static final Pattern HIVE_PART = Pattern.compile("^[a-z][a-z0-9-]+[a-z0-9]$");

    static boolean isChallengeId(String id) {
        return id != null && CHALLENGE_ID.matcher(id).matches();
    }

    static boolean isHiveName(String name) {
        if (name == null || name.length() < 3 || name.length() > 16) return false;
        for (String part : name.split("\\.", -1)) {
            if (!HIVE_PART.matcher(part).matches() || part.contains("--")) return false;
        }
        return true;
    }

    /**
     * The id an invite points at, as the website picks it: a recurring challenge (it has a
     * parent_id or a recurrence) links to its series, the parent's or its own id before "@";
     * a one-off links to its own id, even if that contains "@".
     */
    public static String inviteId(String parentId, String recurrence, String id) {
        boolean series = !isEmpty(parentId) || !isEmpty(recurrence);
        if (!series) return id == null ? "" : id;
        String base = isEmpty(parentId) ? (id == null ? "" : id) : parentId;
        int at = base.indexOf('@');
        return at >= 0 ? base.substring(0, at) : base;
    }

    private static boolean isEmpty(String s) {
        return s == null || s.isEmpty();
    }

    /** The invite link, or "" when the id or the sharer is not valid (no broken link is offered). */
    public static String url(String challengeId, String sharer) {
        String ref = sharer == null ? "" : sharer.trim().toLowerCase(java.util.Locale.ROOT);
        if (!isChallengeId(challengeId) || !isHiveName(ref)) return "";
        String id = encode(challengeId);
        return BASE + id
                + "?referrer=" + ref
                + "&utm_source=android"
                + "&utm_medium=social"
                + "&utm_campaign=arena_invite"
                + "&utm_content=" + id;
    }

    // Ids only hold letters, digits, '.', '_', '-' and '@', so this matches the website's encodeURIComponent ("@" -> %40).
    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
