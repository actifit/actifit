package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.toolbox.StringRequest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Accounts on @hiveio's public blacklist: phishing and fake-airdrop spreaders, mostly hacked
 * accounts that @hiveio removes once they are secured again. Their posts and comments are shown
 * behind a warning (PostAdapter) and left out of feeds, as on actifit.io.
 *
 * The list comes from actifit.io's /api/phishing-accounts, which reads Hive at most every 10
 * minutes. Until it arrives, or when it cannot be read, nothing is flagged and content shows as
 * normal (fail open). The reply is data: only valid Hive account names are kept, and nothing else
 * from it is ever shown.
 */
final class PhishingAccounts {

    static final String URL = "https://actifit.io/api/phishing-accounts";
    static final long TTL_MS = 10 * 60 * 1000L;
    static final long RETRY_MS = 60 * 1000L;
    static final int MAX_ACCOUNTS = 2000;
    private static final int TIMEOUT_MS = 15000;
    private static final Pattern NAME = Pattern.compile("^[a-z][a-z0-9.-]{1,14}[a-z0-9]$");

    private static volatile Set<String> accounts = Collections.emptySet();
    // guarded by the class lock; elapsedRealtime, 0 = never
    private static long loadedAt;
    private static long failedAt;
    private static boolean loading;

    private PhishingAccounts() {
    }

    static boolean isListed(String account) {
        return account != null && accounts.contains(account);
    }

    /** Cheap to call often: asks the server only when the list is older than 10 minutes, and not
     *  within a minute of a failed try. */
    static synchronized void load(Context ctx) {
        if (loading) return;
        long now = SystemClock.elapsedRealtime();
        if (failedAt != 0 && now - failedAt < RETRY_MS) return;
        if (loadedAt != 0 && now - loadedAt < TTL_MS) return;
        loading = true;
        Context app = ctx.getApplicationContext();
        StringRequest req = new StringRequest(Request.Method.GET, URL,
                body -> done(app, parse(body)),
                error -> done(app, null));
        req.setShouldCache(false);
        req.setRetryPolicy(new DefaultRetryPolicy(TIMEOUT_MS, 0, 1f));
        ActifitQueue.scoped(app).add(req);
    }

    private static synchronized void done(Context app, Set<String> list) {
        loading = false;
        long now = SystemClock.elapsedRealtime();
        if (list == null) {
            // keep whatever list we had, and try again in a minute
            failedAt = now;
            new Handler(Looper.getMainLooper()).postDelayed(() -> load(app), RETRY_MS + 1000);
            return;
        }
        failedAt = 0;
        loadedAt = now;
        accounts = list;
    }

    /** The account names in a server reply, or null when the reply is not a list at all. */
    static Set<String> parse(String body) {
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

    /**
     * A flagged post's text, shown only on request: no HTML, and web addresses broken (hxxps://,
     * example[.]com) so they are neither links nor something to copy and open by mistake.
     */
    static String defang(String body) {
        if (body == null) return "";
        return body
                .replaceAll("<[^>]*>?", " ")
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
    }
}
