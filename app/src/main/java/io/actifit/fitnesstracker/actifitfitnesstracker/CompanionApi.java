package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.toolbox.StringRequest;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Keeps the chosen spirit animal on the bot (/userCompanion), so it follows the account to a new
 * phone or a reinstall, and other users see the animal the owner picked.
 *
 * The phone keeps its copy in {@link CompanionUtil#PREF_COMPANION} and renders from it; this class
 * only reconciles that copy with the server. A pick that has not reached the server yet is marked
 * dirty and pushed on the next sync, so a failed save is never lost and never overwritten by an
 * older server value.
 */
final class CompanionApi {

    private static final String TAG = "CompanionApi";
    static final String PREF_OWNER = "auraCompanionUser";  // account the stored pick belongs to
    static final String PREF_DIRTY = "auraCompanionDirty"; // pick not saved on the server yet
    private static final int TIMEOUT_MS = 15000;

    // the account whose pick was reconciled in this process (one sync per app start)
    private static String syncedUser;
    // all of this runs on the main thread (UI and Volley callbacks), so plain statics suffice:
    // picks made in this process, to spot a pick made while a sync's read was in flight
    private static int pickCount;
    // one save at a time, so two quick picks can't land on the bot out of order
    private static boolean saving;

    private CompanionApi() {
    }

    /** On logout: the stored pick is wiped, so the next login (same account included) must sync again. */
    static void onLogout() {
        syncedUser = null;
    }

    enum Action { NONE, ADOPT, PUSH }

    interface FetchCallback {
        /** ok=false: the server could not be read; companion is null when none is stored. */
        void onResult(boolean ok, Integer companion);
    }

    interface SaveCallback {
        void onDone(boolean saved);
    }

    /**
     * What to do with the server's pick (null: none stored) against the phone's (null: none).
     * A pick still waiting to be saved wins; otherwise the server's is the truth; a pick only the
     * phone knows (made before the server stored them) is pushed once.
     */
    static Action reconcile(Integer server, Integer local, boolean localDirty) {
        if (local != null && localDirty) return server != null && server.equals(local) ? Action.NONE : Action.PUSH;
        if (server != null) return server.equals(local) ? Action.NONE : Action.ADOPT;
        return local != null ? Action.PUSH : Action.NONE;
    }

    /** The companion in a /userCompanion reply: null when absent, null or out of range. */
    static Integer parseCompanion(String body) {
        try {
            JSONObject o = new JSONObject(body);
            Object c = o.opt("companion");
            if (c instanceof Integer && (Integer) c >= 0 && (Integer) c < AuraView.companionCount()) {
                return (Integer) c;
            }
        } catch (Exception ignored) {
            // not JSON (proxy page etc.)
        }
        return null;
    }

    /**
     * checkHdrs answers auth failures with HTTP 200, so a save counts only when it echoes the pick,
     * under this account (the token is the app-wide one, which a login can swap mid-request).
     */
    static boolean isSaved(String body, String user, int companion) {
        Integer c = parseCompanion(body);
        if (c == null || c != companion) return false;
        try {
            return user.equals(new JSONObject(body).optString("user"));
        } catch (Exception e) {
            return false;
        }
    }

    /** Anyone's pick; no session needed. */
    static void fetch(Context ctx, String user, FetchCallback cb) {
        Context app = ctx.getApplicationContext();
        StringRequest req = new StringRequest(Request.Method.GET,
                Utils.apiUrl(app) + "userCompanion/" + android.net.Uri.encode(user),
                body -> {
                    try {
                        new JSONObject(body).get("user"); // a real reply, not a proxy page
                        cb.onResult(true, parseCompanion(body));
                    } catch (Exception e) {
                        cb.onResult(false, null);
                    }
                },
                err -> cb.onResult(false, null));
        req.setRetryPolicy(new DefaultRetryPolicy(TIMEOUT_MS, 0, 1f));
        req.setShouldCache(false);
        BadgesApi.claimQueue(app).add(req);
    }

    /**
     * The logged-in user picked an animal: it shows right away and is kept on the phone, then saved
     * on the server; a failed save stays dirty and is retried on the next sync.
     */
    static void pick(Context ctx, String user, int companion) {
        Context app = ctx.getApplicationContext();
        user = normalize(user);
        pickCount++;
        prefs(app).edit()
                .putInt(CompanionUtil.PREF_COMPANION, companion)
                .putString(PREF_OWNER, user)
                .putBoolean(PREF_DIRTY, true)
                .apply();
        push(app, user, companion);
    }

    /**
     * Reconciles the logged-in user's pick with the server, once per app start unless forced.
     * onChanged runs (on the main thread) when the shown animal changed.
     */
    static void syncSelf(Context ctx, String rawUser, boolean force, Runnable onChanged) {
        String user = normalize(rawUser);
        if (user.isEmpty()) return;
        Context app = ctx.getApplicationContext();
        if (claimFor(prefs(app), user) && onChanged != null) onChanged.run();
        if (!force && user.equals(syncedUser)) return;
        final int picksBefore = pickCount;
        fetch(app, user, (ok, server) -> {
            if (!ok) return; // try again on the next resume
            SharedPreferences p = prefs(app);
            if (!user.equals(normalize(p.getString("actifitUser", "")))) return; // switched account meanwhile
            if (pickCount != picksBefore) return; // the read predates a new pick, which saves itself
            Integer local = p.contains(CompanionUtil.PREF_COMPANION) ? p.getInt(CompanionUtil.PREF_COMPANION, 0) : null;
            switch (reconcile(server, local, p.getBoolean(PREF_DIRTY, false))) {
                case ADOPT:
                    p.edit().putInt(CompanionUtil.PREF_COMPANION, server).putString(PREF_OWNER, user)
                            .putBoolean(PREF_DIRTY, false).apply();
                    if (onChanged != null) onChanged.run();
                    break;
                case PUSH:
                    // syncedUser stays unset: an unsaved pick is retried on the next resume
                    p.edit().putBoolean(PREF_DIRTY, true).apply();
                    push(app, user, local);
                    return;
                default:
                    p.edit().putBoolean(PREF_DIRTY, false).apply();
            }
            syncedUser = user;
        });
    }

    /**
     * Makes the stored pick belong to `user`: a pick another account made on this phone is
     * dropped (it would otherwise show, and be pushed, as this user's). A pick with no owner
     * predates this tag and belongs to whoever is logged in. Returns true when a pick was dropped.
     */
    static boolean claimFor(SharedPreferences p, String rawUser) {
        String user = normalize(rawUser);
        String owner = p.getString(PREF_OWNER, null);
        if (user.equals(owner)) return false;
        SharedPreferences.Editor e = p.edit().putString(PREF_OWNER, user);
        boolean dropped = owner != null;
        if (dropped) {
            e.remove(CompanionUtil.PREF_COMPANION).remove(CompanionUtil.PREF_COMPANION_AUTO).remove(PREF_DIRTY);
        }
        e.apply();
        return dropped;
    }

    /** Saves the pick; one save in flight at a time, and a pick made meanwhile is sent after it. */
    private static void push(Context app, String user, int companion) {
        if (saving) return; // the save in flight re-sends the newest pick when it ends
        saving = true;
        save(app, user, companion, saved -> {
            saving = false;
            SharedPreferences p = prefs(app);
            if (!user.equals(p.getString(PREF_OWNER, ""))) return; // switched account meanwhile
            int now = p.getInt(CompanionUtil.PREF_COMPANION, -1);
            if (now != companion && now >= 0 && p.getBoolean(PREF_DIRTY, false)) {
                push(app, user, now); // a newer pick arrived while this one was in flight
            } else if (saved) {
                p.edit().putBoolean(PREF_DIRTY, false).apply();
            } else {
                Log.w(TAG, "companion not saved; retried on the next sync");
            }
        });
    }

    /** POST /userCompanion with the session token; an expired token is refreshed once. */
    private static void save(Context app, String user, int companion, SaveCallback cb) {
        String token = LoginActivity.accessToken;
        if (token == null || token.isEmpty()) {
            refreshThenSave(app, user, companion, "", cb);
        } else {
            sendSave(app, user, companion, true, cb);
        }
    }

    private static void refreshThenSave(Context app, String user, int companion, String refused, SaveCallback cb) {
        SessionToken.refresh(app, user, refused, ok -> {
            if (ok) sendSave(app, user, companion, false, cb);
            else cb.onDone(false);
        });
    }

    private static void sendSave(Context app, String user, int companion, boolean mayRefresh, SaveCallback cb) {
        final String header = app.getString(R.string.validation_header);
        final String token = LoginActivity.accessToken;
        final String headerValue = app.getString(R.string.validation_pre_data) + " " + token;
        final byte[] payload = ("{\"companion\":" + companion + "}").getBytes(StandardCharsets.UTF_8);
        StringRequest req = new StringRequest(Request.Method.POST, Utils.apiUrl(app) + "userCompanion",
                body -> {
                    if (isSaved(body, user, companion)) {
                        cb.onDone(true);
                        return;
                    }
                    boolean session = false;
                    try {
                        session = BadgesApi.isSessionError(new JSONObject(body));
                    } catch (Exception ignored) {
                        // not JSON
                    }
                    if (session && mayRefresh) refreshThenSave(app, user, companion, token, cb);
                    else cb.onDone(false);
                },
                err -> {
                    AgeGate.blockIfRestricted(app, user, err);
                    cb.onDone(false);
                }) {
            @Override
            public Map<String, String> getHeaders() {
                Map<String, String> h = new HashMap<>();
                h.put(header, headerValue);
                return h;
            }

            @Override
            public String getBodyContentType() {
                return "application/json; charset=utf-8";
            }

            @Override
            public byte[] getBody() {
                return payload;
            }
        };
        req.setRetryPolicy(new DefaultRetryPolicy(TIMEOUT_MS, 0, 1f));
        req.setShouldCache(false);
        BadgesApi.claimQueue(app).add(req);
    }

    /** Account names compare the way the bot stores them: trimmed, lowercase, no '@'. */
    static String normalize(String user) {
        return user == null ? "" : user.trim().toLowerCase(Locale.ROOT).replaceFirst("^@", "");
    }

    private static SharedPreferences prefs(Context app) {
        return app.getSharedPreferences("actifitSets", Context.MODE_PRIVATE);
    }
}
