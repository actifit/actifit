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

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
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

    private static final String PREFS = "actifitSets";
    private static final String P_UNDER18 = "ageUnder18";
    private static final String P_UNDER18_SEEN = "ageUnder18Seen";
    private static final String P_REPORTED_KIND = "ageReportedKind";
    private static final String P_REPORTED_VERSION = "ageReportedVersion";

    /** This process's bracket: memory only, so it is never written to disk. */
    private static volatile String current;
    private static volatile boolean checked;

    interface Done {
        void onBracket(@Nullable String bracket);
    }

    private AgeGate() {}

    static boolean checkedThisRun() {
        return checked;
    }

    /**
     * Asks Play for the bracket and records it. {@code done} runs once on the main thread with
     * the bracket, or null for no signal.
     */
    static void check(Activity activity, Done done) {
        final Context app = activity.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final AtomicBoolean finished = new AtomicBoolean(false);
        final Runnable[] timeout = new Runnable[1];
        final Done once = bracket -> {
            if (!finished.compareAndSet(false, true)) return;
            if (timeout[0] != null) main.removeCallbacks(timeout[0]);
            record(app, bracket);
            done.onBracket(bracket);
        };
        timeout[0] = () -> once.onBracket(null);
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
                        if (finished.get()) return;
                        main.removeCallbacks(timeout[0]);
                        main.postDelayed(timeout[0], CHECK_TIMEOUT_MS);
                        requestAndRead(manager, activity, once);
                    })
                    .addOnFailureListener(e -> noSignal(once, e));
        } catch (Throwable e) {
            noSignal(once, e);
        }
    }

    private static void requestAndRead(AgeSignalsManager manager, Activity activity, Done once) {
        try {
            manager.requestAgeSignalsAccess(AgeSignalsAccessRequest.builder().setActivity(activity).build())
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
        current = AgeBracket.isValid(bracket) ? bracket : null;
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

    /** Blocks when {@code error} is the bot's age refusal; true if it was. */
    static boolean blockIfRestricted(@Nullable Context ctx, @Nullable VolleyError error) {
        if (ctx == null || !isRestricted(error)) return false;
        block(ctx);
        return true;
    }

    /** Sets the flag, signs out on this device and shows the one block screen. */
    static void block(Context ctx) {
        Context app = ctx.getApplicationContext();
        markUnder18(app);
        SessionReset.signOut(app);
        showBlocked(ctx);
    }

    static void showBlocked(Context ctx) {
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
        JSONObject body = new JSONObject();
        try {
            body.put(FIELD, bracket);
        } catch (JSONException e) {
            return;
        }
        JsonObjectRequest req = new JsonObjectRequest(Request.Method.POST,
                Utils.apiUrl(app) + REPORT_PATH, body,
                reply -> prefs(app).edit().putInt(P_REPORTED_VERSION, versionCode)
                        .putString(P_REPORTED_KIND, kindOf(bracket)).apply(),
                error -> {
                    if (!blockIfRestricted(app, error)) Log.w(TAG, "age signal not reported");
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
