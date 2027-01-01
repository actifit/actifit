package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.toolbox.JsonObjectRequest;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Renews {@link LoginActivity#accessToken} from the stored posting key. An account has one
 * session at a time, so every login replaces the one before it: log in only when there is no
 * token or the server refused it, and only once however many callers ask (#243). A reply that
 * arrives after the account changed is dropped (#226). Main thread only, except
 * {@link #refreshBlocking}.
 */
final class SessionToken {
    private static final int LOGIN_TIMEOUT_MS = 20000;

    interface Callback {
        void onDone(boolean ok);
    }

    /**
     * Sends the login; answers once with the new token, "" when it failed, or null when the
     * server turned it down (wrong key, too many logins).
     */
    interface Login {
        void send(Consumer<String> reply);
    }

    /** Callers waiting for the login in progress, by account. */
    private static final Map<String, List<Callback>> IN_FLIGHT = new HashMap<>();

    /**
     * After a login the server turned down, the same one isn't sent again for a while: each try
     * counts towards the login limit, which would then block the user's own login too.
     */
    static final long PAUSE_MS = 60_000;
    static LongSupplier clock = SystemClock::elapsedRealtime;
    private static String pausedUser = "";
    private static String pausedToken = "";
    private static long pausedAt;

    private SessionToken() {}

    /** For a screen that will need the session: logs in only when there is no token yet. */
    static void ensure(Context ctx, String user) {
        ensure(() -> refresh(ctx, user, "", ok -> { }));
    }

    static void ensure(Runnable logIn) {
        if (LoginActivity.accessToken.isEmpty()) logIn.run();
    }

    /**
     * @param refused the token the server refused, or "" when there was none. If it has been
     *                replaced since, the new one is used and nothing is sent.
     */
    static void refresh(Context ctx, String user, String refused, Callback cb) {
        final Context app = ctx.getApplicationContext();
        refresh(prefs(app), user, refused,
                reply -> login(app, CompanionApi.normalize(user), reply), cb);
    }

    static void refresh(SharedPreferences prefs, String user, String refused, Login login, Callback cb) {
        final String who = CompanionApi.normalize(user);
        // the stored key belongs to the stored account: never log another one in with it
        if (!isStored(prefs, who)) {
            cb.onDone(false);
            return;
        }
        List<Callback> waiting = IN_FLIGHT.get(who);
        if (waiting != null) {
            waiting.add(cb);
            return;
        }
        final String before = LoginActivity.accessToken;
        if (!before.isEmpty() && !before.equals(refused)) {
            cb.onDone(true);
            return;
        }
        // a token set since (the user logged in) ends the pause
        if (who.equals(pausedUser) && before.equals(pausedToken) && clock.getAsLong() - pausedAt < PAUSE_MS) {
            cb.onDone(false);
            return;
        }
        waiting = new ArrayList<>();
        waiting.add(cb);
        IN_FLIGHT.put(who, waiting);
        login.send(reply -> {
            String token = reply == null ? "" : reply;
            List<Callback> all = IN_FLIGHT.remove(who);
            boolean sameUser = isStored(prefs, who);
            pausedUser = reply == null ? who : "";
            pausedToken = before;
            pausedAt = clock.getAsLong();
            // changed meanwhile: signed out, or a login on the login screen already set a newer one
            if (sameUser && !token.isEmpty() && before.equals(LoginActivity.accessToken)) {
                LoginActivity.accessToken = token;
            }
            boolean ok = sameUser && !LoginActivity.accessToken.isEmpty()
                    && !LoginActivity.accessToken.equals(before);
            if (all != null) for (Callback c : all) c.onDone(ok);
        });
    }

    /** {@link #refresh} for code already off the main thread (never call it on the main thread). */
    static boolean refreshBlocking(Context ctx, String user, String refused) {
        final boolean[] result = {false};
        final CountDownLatch done = new CountDownLatch(1);
        new Handler(Looper.getMainLooper()).post(() -> refresh(ctx, user, refused, ok -> {
            result[0] = ok;
            done.countDown();
        }));
        try {
            return done.await(LOGIN_TIMEOUT_MS + 5000, TimeUnit.MILLISECONDS) && result[0];
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * The bot's session check (checkHdrs) refused the call, so the route never ran and sending it
     * again is safe. Only its own answers: a route's {success: false} is a real result.
     */
    static boolean isRefused(JSONObject reply) {
        if (reply == null) return false;
        String message = reply.optString("message");
        return (!reply.optBoolean("success", true)
                        && ("Token is not valid".equals(message) || "Auth token is not provided".equals(message)))
                || isRefusedError(reply.optString("error"));
    }

    /** The two refusals that come as an "error" text: a valid token whose session was replaced. */
    static boolean isRefusedError(String error) {
        return "Authentication failed. Key not found".equals(error) || "Invalid token payload".equals(error);
    }

    /** Renews the session after {@code refused} was refused. */
    interface Renewal {
        void renew(String refused, Callback cb);
    }

    /**
     * What to do with the answer to a call sent with {@code token}: a refused session is renewed
     * and the call sent again, anything else (or a failed renewal) goes to the caller.
     */
    static void answer(JSONObject reply, String token, boolean mayRenew, Renewal renewal,
                       BooleanSupplier canceled, Consumer<JSONObject> deliver, Runnable resend) {
        if (!mayRenew || !isRefused(reply)) {
            deliver.accept(reply);
            return;
        }
        renewal.renew(token, ok -> {
            if (canceled.getAsBoolean()) return;
            if (ok) resend.run();
            else deliver.accept(reply);
        });
    }

    /** The signed-in account, or "". MainActivity.username is empty when Android restores another screen. */
    static String storedUser(Context ctx) {
        return prefs(ctx).getString("actifitUser", "");
    }

    static boolean isSignedIn(Context ctx, String user) {
        return isSignedIn(prefs(ctx), user);
    }

    static boolean isSignedIn(SharedPreferences prefs, String user) {
        return isStored(prefs, CompanionApi.normalize(user));
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences("actifitSets", Context.MODE_PRIVATE);
    }

    private static boolean isStored(SharedPreferences prefs, String who) {
        return !who.isEmpty() && who.equals(CompanionApi.normalize(prefs.getString("actifitUser", "")));
    }

    /** A 4xx is the server's answer, which a repeat won't change soon; no reply or a 5xx may pass. */
    static boolean turnedDown(int status) {
        return status >= 400 && status < 500;
    }

    private static void login(Context app, String user, Consumer<String> reply) {
        String pkey = HiveBroadcaster.storedKey(app, HiveBroadcaster.KeyRole.POSTING);
        if (pkey.isEmpty()) {
            reply.accept("");
            return;
        }
        JSONObject body = new JSONObject();
        try {
            body.put(app.getString(R.string.username_param), user);
            body.put(app.getString(R.string.pkey_param), pkey);
            body.put(app.getString(R.string.bchain_param), "HIVE");
            body.put(app.getString(R.string.keeploggedin_param), false);
            body.put(app.getString(R.string.login_source),
                    app.getString(R.string.android) + BuildConfig.VERSION_NAME);
        } catch (JSONException e) {
            reply.accept("");
            return;
        }
        AgeGate.putBracket(body);
        JsonObjectRequest req = new JsonObjectRequest(Request.Method.POST,
                Utils.apiUrl(app) + app.getString(R.string.login_auth), body,
                response -> reply.accept(response.has("success")
                        ? response.optString(app.getString(R.string.login_token), "") : ""),
                error -> {
                    AgeGate.blockIfRestricted(app, user, error);
                    reply.accept(turnedDown(error.networkResponse == null ? 0 : error.networkResponse.statusCode)
                            ? null : "");
                });
        req.setRetryPolicy(new DefaultRetryPolicy(LOGIN_TIMEOUT_MS, 0, 1f));
        req.setShouldCache(false);
        BadgesApi.claimQueue(app).add(req);
    }
}
