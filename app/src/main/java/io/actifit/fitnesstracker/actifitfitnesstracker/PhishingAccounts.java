package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.toolbox.StringRequest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Accounts on @hiveio's public blacklist: phishing and fake-airdrop spreaders, mostly hacked
 * accounts that @hiveio removes once they are secured again. Their posts and comments are shown
 * behind a warning (PostAdapter) and left out of feeds, as on actifit.io.
 *
 * The list comes from actifit.io's /api/phishing-accounts, which reads Hive at most every 10
 * minutes. The last good list is kept on the phone, so it applies from the first screen after a
 * restart. Until a list is known, or when it cannot be read, nothing is flagged and content shows
 * as normal (fail open). The reply is data: only valid Hive account names are kept, and nothing
 * else from it is ever shown.
 */
final class PhishingAccounts {

    static final String URL = "https://actifit.io/api/phishing-accounts";
    static final long TTL_MS = 10 * 60 * 1000L;
    static final long RETRY_MS = 60 * 1000L;
    static final int MAX_ACCOUNTS = 2000;
    private static final int TIMEOUT_MS = 15000;
    private static final String PREFS = "phishingAccounts";
    private static final String PREF_LIST = "list";
    private static final Pattern NAME = Pattern.compile("^[a-z][a-z0-9.-]{1,14}[a-z0-9]$");

    private static volatile Set<String> accounts = Collections.emptySet();
    // guarded by the class lock; elapsedRealtime, 0 = never
    private static long loadedAt;
    private static long failedAt;
    private static boolean loading;
    private static boolean restored;

    private PhishingAccounts() {
    }

    static boolean isListed(String account) {
        return account != null && accounts.contains(account);
    }

    /** Cheap to call often (app start, every post list): asks the server only when the list is
     *  older than 10 minutes, and not within a minute of a failed try. */
    static synchronized void load(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (!restored) {
            restored = true;
            Set<String> saved = parse(prefs(app).getString(PREF_LIST, null));
            if (saved != null) accounts = saved;
        }
        if (loading) return;
        long now = SystemClock.elapsedRealtime();
        if (failedAt != 0 && now - failedAt < RETRY_MS) return;
        if (loadedAt != 0 && now - loadedAt < TTL_MS) return;
        loading = true;
        StringRequest req = new StringRequest(Request.Method.GET, URL,
                body -> done(app, body),
                error -> done(app, null));
        req.setShouldCache(false);
        req.setRetryPolicy(new DefaultRetryPolicy(TIMEOUT_MS, 0, 1f));
        ActifitQueue.scoped(app).add(req);
    }

    private static synchronized void done(Context app, String body) {
        loading = false;
        long now = SystemClock.elapsedRealtime();
        Set<String> list = parse(body);
        if (list == null) {
            // keep whatever list we had; the next load() a minute or more from now tries again
            failedAt = now;
            return;
        }
        failedAt = 0;
        loadedAt = now;
        if (!list.equals(accounts)) {
            accounts = list;
            prefs(app).edit().putString(PREF_LIST, body).apply();
        }
    }

    private static SharedPreferences prefs(Context app) {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The account names in a server reply, or null when the reply is not a list at all. */
    static Set<String> parse(String body) {
        if (body == null) return null;
        try {
            JSONArray arr = new JSONObject(body).optJSONArray("accounts");
            if (arr == null) return null;
            Set<String> out = new HashSet<>();
            for (int i = 0; i < arr.length() && out.size() < MAX_ACCOUNTS; i++) {
                Object v = arr.opt(i);
                if (v instanceof String && isValidName((String) v)) out.add((String) v);
            }
            return Collections.unmodifiableSet(out);
        } catch (Exception e) {
            return null; // not JSON (proxy or error page)
        }
    }

    static boolean isValidName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    private static final Pattern ENTITY = Pattern.compile("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,6});");

    /**
     * A flagged post's text, shown only on request, as clean plain text: images dropped, HTML
     * tags and markdown syntax removed, HTML entities decoded, then {@link #defang}ed.
     */
    static String plainText(String body) {
        if (body == null) return "";
        String s = body
                .replace("\r\n", "\n")
                // images go entirely: markdown, HTML, and bare image addresses
                .replaceAll("!\\[[^\\]\\n]*\\]\\([^)\\s]*(\\s+\"[^\"]*\")?\\)", " ")
                .replaceAll("(?i)<img\\b[^<>]*>", " ")
                .replaceAll("(?i)https?://\\S+?\\.(jpe?g|png|gif|webp)(\\?\\S*)?(?=[\\s)\\]]|$)", " ")
                // block-level tags end a line; the rest just go
                .replaceAll("(?i)<\\s*(br|/p|/div|/h[1-6]|/li|/blockquote|hr)\\b[^<>]*>", "\n")
                .replaceAll("<[^<>]*>", " ");
        s = decodeEntities(s)
                // links: keep the visible text and the address (defanged below)
                .replaceAll("\\[([^\\]\\n]*)\\]\\(([^)\\s]*)(\\s+\"[^\"]*\")?\\)", "$1 ($2)")
                .replaceAll("(?m)^[ \\t]{0,3}#{1,6}[ \\t]+", "")                  // headings
                .replaceAll("(?m)^[ \\t]*(>[ \\t]?)+", "")                        // blockquotes
                .replaceAll("(?m)^[ \\t]*([-*_][ \\t]*){3,}$", "")                // rules
                .replaceAll("(?m)^[ \\t]*(```|~~~).*$", "")                       // code fences
                .replaceAll("(\\*\\*|__|~~)(?=\\S)(.+?)(?<=\\S)\\1", "$2")        // bold, strike
                .replaceAll("(?<![\\w*])\\*(?=\\S)([^*\\n]+?)(?<=\\S)\\*(?![\\w*])", "$1") // *italic*
                .replaceAll("(?<![\\w_])_(?=\\S)([^_\\n]+?)(?<=\\S)_(?![\\w_])", "$1")       // _italic_, not snake_case
                .replaceAll("`([^`\\n]+)`", "$1")
                .replaceAll("(?m)^[ \\t]+|[ \\t]+$", "")
                .replaceAll("\\n{3,}", "\n\n");
        return defang(s);
    }

    /** &amp;amp; &amp;lt; &amp;#46; &amp;#x2F; and the like, so they read as text (and an encoded dot can't
     *  hide an address from defang). Unknown names are left as they are. */
    static String decodeEntities(String s) {
        Matcher m = ENTITY.matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String e = m.group(1);
            String rep = null;
            try {
                if (e.startsWith("#x") || e.startsWith("#X")) rep = codePoint(Integer.parseInt(e.substring(2), 16));
                else if (e.startsWith("#")) rep = codePoint(Integer.parseInt(e.substring(1)));
                else switch (e) {
                    case "amp": rep = "&"; break;
                    case "lt": rep = "<"; break;
                    case "gt": rep = ">"; break;
                    case "quot": rep = "\""; break;
                    case "apos": rep = "'"; break;
                    case "nbsp": rep = " "; break;
                    default: break;
                }
            } catch (NumberFormatException ignored) {
                // leave it as written
            }
            m.appendReplacement(out, Matcher.quoteReplacement(rep != null ? rep : m.group()));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String codePoint(int cp) {
        return Character.isValidCodePoint(cp) && cp != 0 ? new String(Character.toChars(cp)) : "";
    }

    /**
     * Web addresses broken (hxxps://, example[.]com) so they are neither links nor something to
     * copy and open by mistake, and any HTML left removed.
     */
    static String defang(String body) {
        if (body == null) return "";
        return body
                // a tag ends at its '>'; a lone '<' (I <3 Hive) stays, and ends nothing
                .replaceAll("<[^<>]*>", " ")
                .replaceAll("(?i)(h)tt(ps?)://", "$1xx$2://")
                // bare addresses too (hive-claim.net/airdrop, www.x.com): the dot before each part
                .replaceAll("(?i)([a-z0-9-])\\.(?=[a-z]{2,24}\\b)", "$1[.]")
                .replaceAll("[ \\t]{2,}", " ")
                .trim();
    }

    // tests only
    static synchronized void setForTest(Set<String> list) {
        accounts = list == null ? Collections.emptySet() : list;
        loadedAt = 0;
        failedAt = 0;
        loading = false;
        restored = true;
    }
}
