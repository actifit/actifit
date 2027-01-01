package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonObjectRequest;
import com.google.android.play.agesignals.AgeSignalsAccessRequest;
import com.google.android.play.agesignals.AgeSignalsManager;
import com.google.android.play.agesignals.AgeSignalsManagerFactory;
import com.google.android.play.agesignals.AgeSignalsRequest;
import com.google.android.play.agesignals.ApplicableAgeFeaturesRequest;
import com.google.android.play.agesignals.model.AgeSignalsStatus;
import com.google.android.play.agesignals.model.ApplicableAgeFeature;

import org.json.JSONException;
import org.json.JSONObject;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Actifit is for users 18 and over. This asks Google Play for the OS age bracket, sends only
 * the bracket name to the bot ({@code age_bracket}), and shows {@link AgeBlockedActivity} when
 * the bracket, or the bot, says the user is under 18. No signal (older Play, declined, not
 * available, an error) means carry on as before.
 *
 * Kept on the device: an under-18 flag with the date it was first seen, and which kind of
 * bracket (adult / under 18) was last reported to the bot for which app version. The raw OS
 * values and the bracket itself are never stored or sent anywhere else.
 */
final class AgeGate {
    private static final String TAG = "AgeGate";

    /**
     * false: ask Play only where it says sharing is mandatory (California and Brazil from
     * January 2027). true: ask everywhere, which can show Play's own age-sharing prompt.
     * Pending Mohammad's decision.
     */
    static final boolean REQUEST_EVERYWHERE = false;

    static final String FIELD = "age_bracket";
    static final String RESTRICTED = "age_restricted";
    private static final String REPORT_PATH = "app/ageSignal";

    /** Asking whether sharing applies should be quick; it gates the splash screen. */
    private static final long FEATURES_TIMEOUT_MS = 4_000L;
    /** Play may show its own prompt in some regions, so the full check gets longer. */
    private static final long CHECK_TIMEOUT_MS = 30_000L;

    /** Its own file so backups can leave it out (res/xml backup rules). */
    private static final String PREFS = "actifitAge";
    private static final String P_UNDER18 = "ageUnder18";
    private static final String P_UNDER18_SEEN = "ageUnder18Seen";
    private static final String P_REPORTED_KIND = "ageReportedKind";
    private static final String P_REPORTED_VERSION = "ageReportedVersion";

    /** This process's bracket: memory only, so it is never written to disk. */
    private static volatile String current;
    private static volatile boolean checked;
    /** Callers of the check in flight (main thread only): one Play request per process. */
    private static final List<Done> waiting = new ArrayList<>();
    /** The newest caller, so Play's prompt opens on a screen that is still there. */
    private static WeakReference<Activity> latest = new WeakReference<>(null);
    /** The bot is told once per process even when several screens hear the same answer. */
    private static final AtomicBoolean underAgeHandled = new AtomicBoolean(false);

    interface Done {
        void onBracket(@Nullable String bracket);
    }

    private AgeGate() {}

    static boolean checkedThisRun() {
        return checked;
    }

    /** This run's bracket, or null for no signal (or not checked yet). */
    @Nullable
    static String bracket() {
        return current;
    }

    /**
     * Asks Play for the bracket and records it. {@code done} runs once on the main thread with
     * the bracket, or null for no signal. Called from the main thread; a call while a check is
     * in flight waits for that one instead of asking Play (and its prompt) again, and once this
     * run has an answer it is reused.
     */
    static void check(Activity activity, Done done) {
        latest = new WeakReference<>(activity);
        final Handler main = new Handler(Looper.getMainLooper());
        if (checked && waiting.isEmpty()) {
            final String known = current;
            main.post(() -> done.onBracket(known));
            return;
        }
        waiting.add(done);
        if (waiting.size() > 1) return;
        final Context app = activity.getApplicationContext();
        final AtomicBoolean finished = new AtomicBoolean(false);
        final Runnable[] timeout = new Runnable[1];
        final Done once = bracket -> {
            if (finished.compareAndSet(false, true)) {
                if (timeout[0] != null) main.removeCallbacks(timeout[0]);
                record(app, bracket);
                answer(bracket);
            } else if (bracket != null) {
                // Play answered after the timeout (its prompt stayed open): still act on it
                record(app, bracket);
                if (AgeBracket.isUnder18(bracket)) underAgeFound(app);
            }
        };
        timeout[0] = () -> {
            if (!finished.compareAndSet(false, true)) return;
            record(app, null);
            answer(null);
        };
        main.postDelayed(timeout[0], FEATURES_TIMEOUT_MS);
        try {
            AgeSignalsManager manager = AgeSignalsManagerFactory.create(app);
            manager.getApplicableAgeFeatures(ApplicableAgeFeaturesRequest.builder().build())
                    .addOnSuccessListener(features -> {
                        boolean mandatory = features != null && features.features() != null
                                && features.features().contains(ApplicableAgeFeature.MANDATORY_SHARING);
                        if (!mandatory && !REQUEST_EVERYWHERE) {
                            once.onBracket(null);
                            return;
                        }
                        if (!finished.get()) {
                            main.removeCallbacks(timeout[0]);
                            main.postDelayed(timeout[0], CHECK_TIMEOUT_MS);
                        }
                        requestAndRead(manager, activity, once);
                    })
                    .addOnFailureListener(e -> noSignal(once, e));
        } catch (Throwable e) {
            noSignal(once, e);
        }
    }

    /**
     * A screen came to the front: Play's prompt can open on it if the check is still asking
     * (e.g. Play was slow and the user is already past the splash).
     */
    static void noteScreen(Activity activity) {
        latest = new WeakReference<>(activity);
    }

    private static void answer(@Nullable String bracket) {
        List<Done> all = new ArrayList<>(waiting);
        waiting.clear();
        for (Done d : all) {
            try {
                d.onBracket(bracket);
            } catch (RuntimeException e) {
                // one screen failing must not keep the others waiting
                Log.e(TAG, "age check caller failed: " + e.getClass().getSimpleName());
            }
        }
    }

    /**
     * The newest caller if it is still on screen, else the one that started the check, else
     * null (no screen to show Play's prompt on: no signal).
     */
    @Nullable
    private static Activity promptHost(Activity first) {
        Activity a = latest.get();
        if (alive(a)) return a;
        return alive(first) ? first : null;
    }

    private static boolean alive(@Nullable Activity a) {
        return a != null && !a.isFinishing() && !a.isDestroyed();
    }

    private static void requestAndRead(AgeSignalsManager manager, Activity activity, Done once) {
        Activity host = promptHost(activity);
        if (host == null) {
            once.onBracket(null);
            return;
        }
        try {
            manager.requestAgeSignalsAccess(AgeSignalsAccessRequest.builder().setActivity(host).build())
                    .addOnSuccessListener(access -> {
                        Integer status = access == null ? null : access.ageSignalsStatus();
                        // NOT_SHARED, VERIFICATION_REQUIRED, UNSPECIFIED: no signal
                        if (status == null || status != AgeSignalsStatus.SHARED) {
                            once.onBracket(null);
                            return;
                        }
                        manager.checkAgeSignals(AgeSignalsRequest.builder().build())
                                .addOnSuccessListener(r -> once.onBracket(r == null ? null
                                        : AgeBracket.fromRange(r.ageLower(), r.ageUpper())))
                                .addOnFailureListener(e -> noSignal(once, e));
                    })
                    .addOnFailureListener(e -> noSignal(once, e));
        } catch (Throwable e) {
            noSignal(once, e);
        }
    }

    private static void noSignal(Done once, Throwable e) {
        Log.w(TAG, "no age signal: " + e.getClass().getSimpleName());
        once.onBracket(null);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /**
     * Under 18 sets the flag (keeping the first date seen); only a positive 18+ from Play
     * clears it. No signal leaves it as it is. The bot stays the authority for the account.
     */
    private static void record(Context ctx, @Nullable String bracket) {
        checked = true;
        // a later no-signal (timeout, error) never wipes a bracket already seen this run
        if (AgeBracket.isValid(bracket)) current = bracket;
        if (AgeBracket.isUnder18(bracket)) {
            markUnder18(ctx);
        } else if (AgeBracket.ADULT.equals(bracket) && isBlocked(ctx)) {
            prefs(ctx).edit().remove(P_UNDER18).remove(P_UNDER18_SEEN).apply();
        }
    }

    private static void markUnder18(Context ctx) {
        SharedPreferences p = prefs(ctx);
        if (p.getBoolean(P_UNDER18, false)) return;
        p.edit().putBoolean(P_UNDER18, true)
                .putString(P_UNDER18_SEEN, new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()))
                .apply();
    }

    static boolean isBlocked(Context ctx) {
        return prefs(ctx).getBoolean(P_UNDER18, false);
    }

    /** Adds this run's bracket to a signup or login body; leaves it out for no signal. */
    static void putBracket(JSONObject body) {
        String b = current;
        if (!AgeBracket.isValid(b)) return;
        try {
            body.put(FIELD, b);
        } catch (JSONException ignored) {
            // the request goes without it, as for no signal
        }
    }

    /** True when a bot reply refuses this account or signup for age. */
    static boolean isRestricted(@Nullable JSONObject reply) {
        return reply != null && (RESTRICTED.equals(reply.optString("error"))
                || RESTRICTED.equals(reply.optString("reason")));
    }

    static boolean isRestricted(@Nullable VolleyError error) {
        if (error == null || error.networkResponse == null || error.networkResponse.statusCode != 403
                || error.networkResponse.data == null) {
            return false;
        }
        try {
            return isRestricted(new JSONObject(new String(error.networkResponse.data, StandardCharsets.UTF_8)));
        } catch (JSONException e) {
            return false;
        }
    }

    /** Refuses when {@code error} is the bot's age refusal; true if it was. */
    static boolean blockIfRestricted(@Nullable Context ctx, @Nullable VolleyError error) {
        if (ctx == null || !isRestricted(error)) return false;
        refuse(ctx);
        return true;
    }

    /**
     * As above for a signed-in call, only while {@code user} is still the signed-in account: a
     * late answer must not sign out the next one. Any session call can bring the refusal, since
     * the screens no longer log in on every open.
     */
    static boolean blockIfRestricted(Context ctx, String user, @Nullable VolleyError error) {
        return SessionToken.isSignedIn(ctx, user) && blockIfRestricted(ctx, error);
    }

    /** The same for replies read off the main thread. */
    static boolean blockIfRestricted(Context ctx, String user, @Nullable JSONObject reply) {
        if (!isRestricted(reply)) return false;
        Context app = ctx.getApplicationContext();
        new Handler(Looper.getMainLooper()).post(() -> {
            if (SessionToken.isSignedIn(app, user)) refuse(app);
        });
        return true;
    }

    /**
     * The bot refused this account or signup: sign out and show the screen. No device flag,
     * so another account on the same phone (a parent's) can still log in.
     */
    static void refuse(Context ctx) {
        SessionReset.signOut(ctx);
        showBlocked(ctx);
    }

    /**
     * Play says this user is under 18: flag the device, tell the bot so it can flag the
     * account too (web included), sign out and show the screen.
     */
    static void underAgeFound(Context ctx) {
        Context app = ctx.getApplicationContext();
        markUnder18(app);
        if (underAgeHandled.compareAndSet(false, true)) tellBot(app);
        // every time, so reopening the app in the same process still shows the screen
        SessionReset.signOut(ctx);
        showBlocked(app);
    }

    /** Sends the under-18 bracket before signing out; the reply does not matter. */
    private static void tellBot(Context app) {
        String token = LoginActivity.accessToken;
        if (token != null && !token.isEmpty()) {
            reportIfNeeded(app);
            return;
        }
        // not logged in yet this run: a login carrying the bracket lets the bot flag the account
        SharedPreferences s = app.getSharedPreferences("actifitSets", Context.MODE_PRIVATE);
        String user = s.getString("actifitUser", "");
        String pkey = s.getString("actifitPst", "");
        if (user.isEmpty() || pkey.isEmpty() || !AgeBracket.isValid(current)) return;
        JSONObject body = new JSONObject();
        try {
            body.put(app.getString(R.string.username_param), user);
            body.put(app.getString(R.string.pkey_param), pkey);
            body.put(app.getString(R.string.bchain_param), "HIVE");
            body.put(app.getString(R.string.keeploggedin_param), false);
            body.put(app.getString(R.string.login_source),
                    app.getString(R.string.android) + BuildConfig.VERSION_NAME);
            body.put(FIELD, current);
        } catch (JSONException e) {
            return;
        }
        JsonObjectRequest req = new JsonObjectRequest(Request.Method.POST,
                Utils.apiUrl(app) + app.getString(R.string.login_auth), body,
                reply -> { }, error -> { });
        req.setRetryPolicy(new DefaultRetryPolicy(15_000, 1, 1f));
        req.setShouldCache(false);
        ActifitQueue.scoped(app).add(req);
    }

    static void showBlocked(Context ctx) {
        // no "already showing" guard: singleTask + CLEAR_TASK keep a single block screen, and a
        // start Android drops in the background is retried by the next screen that resumes
        Intent i = new Intent(ctx, AgeBlockedActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        ctx.startActivity(i);
    }

    private static String kindOf(String bracket) {
        return AgeBracket.isUnder18(bracket) ? "under18" : "adult";
    }

    /**
     * Report to the bot once per app version (first launch after an install or update) and
     * again when the kind of bracket changes; never for no signal.
     */
    static boolean shouldReport(Context ctx, @Nullable String bracket, int versionCode) {
        if (!AgeBracket.isValid(bracket)) return false;
        SharedPreferences p = prefs(ctx);
        return p.getInt(P_REPORTED_VERSION, -1) != versionCode
                || !kindOf(bracket).equals(p.getString(P_REPORTED_KIND, ""));
    }

    /** POST /app/ageSignal with the session token; a 403 age refusal blocks. */
    static void reportIfNeeded(Context ctx) {
        final Context app = ctx.getApplicationContext();
        final String bracket = current;
        final int versionCode = BuildConfig.VERSION_CODE;
        final String token = LoginActivity.accessToken;
        if (token == null || token.isEmpty() || !shouldReport(app, bracket, versionCode)) return;
        final String user = app.getSharedPreferences("actifitSets", Context.MODE_PRIVATE).getString("actifitUser", "");
        JSONObject body = new JSONObject();
        try {
            body.put(FIELD, bracket);
        } catch (JSONException e) {
            return;
        }
        JsonObjectRequest req = new JsonObjectRequest(Request.Method.POST,
                Utils.apiUrl(app) + REPORT_PATH, body,
                reply -> {
                    if (SessionToken.isRefused(reply)) return; // not stored: report it next time
                    prefs(app).edit().putInt(P_REPORTED_VERSION, versionCode)
                            .putString(P_REPORTED_KIND, kindOf(bracket)).apply();
                },
                error -> {
                    if (!blockIfRestricted(app, user, error)) Log.w(TAG, "age signal not reported");
                }) {
            @Override
            public Map<String, String> getHeaders() {
                Map<String, String> h = new HashMap<>();
                h.put(app.getString(R.string.validation_header),
                        app.getString(R.string.validation_pre_data) + " " + token);
                return h;
            }
        };
        req.setRetryPolicy(new DefaultRetryPolicy(15_000, 1, 1f));
        req.setShouldCache(false);
        ActifitQueue.scoped(app).add(req);
    }
}
