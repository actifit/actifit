package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Gadget buy / activate / deactivate, and the AI workout fee (same rules as an AFIT buy).
 *
 * Each action is signed and broadcast on the device ({@link HiveBroadcaster}), then
 * confirmed by the backend's *Keychain route, which finds the transaction on the chain,
 * checks its operations match the ?operation= we send, and ties it to the gadget.
 *
 * Money safety:
 *  - The signed transaction is saved (per user, gadget and action) BEFORE it is sent, and
 *    kept until the backend confirms it. Tapping again, or reopening the Market, settles
 *    that same transaction — re-sends it, checks the chain, or re-confirms it — instead of
 *    signing a new one, so a lost reply or a killed app can never become a second payment.
 *  - While any purchase of a gadget is unresolved, every buy button of that gadget settles
 *    it rather than starting another purchase.
 *  - Paying in HIVE moves funds BEFORE the confirm. The backend answers a bare
 *    {status:'error'} for every confirm failure (including "this tx was already used"), so a
 *    HIVE payment is only forgotten on an explicit success; until then the user is shown the
 *    transaction id and told not to pay again.
 *  - Only one action per gadget at a time.
 */
public final class GadgetApi {

    private GadgetApi() {}

    public interface Callback {
        /** Main thread. message is user-facing; null on success. */
        void onDone(boolean ok, String message);
    }

    public interface QuoteCallback {
        /** Main thread. quote is null (and error set) when the price couldn't be read. */
        void onQuote(HiveQuote quote, String error);
    }

    /** A HIVE price read from one API server; the confirm goes to the same server. */
    public static final class HiveQuote {
        /** Head-room over the quoted rate, so a price refresh on the server between quote and
         *  confirm can't make an honest payment fall short. */
        private static final BigDecimal HIVE_PRICE_BUFFER = new BigDecimal("1.005");

        public final String amount;   // "12.346 HIVE"
        final String apiBase;
        final double priceAfit;

        HiveQuote(String amount, String apiBase, double priceAfit) {
            this.amount = amount;
            this.apiBase = apiBase;
            this.priceAfit = priceAfit;
        }

        /** The AFIT price in HIVE at the rate in the server's reply. Throws when the reply has no rate. */
        static BigDecimal price(JSONObject reply, double priceAfit) throws org.json.JSONException {
            return BigDecimal.valueOf(priceAfit).multiply(BigDecimal.valueOf(reply.getDouble("afitHiveLastPrice")));
        }

        /** What to pay for this price (the buffer on top, rounded up), or null without a usable price. */
        static HiveQuote of(BigDecimal hivePrice, String apiBase, double priceAfit) {
            if (hivePrice.signum() <= 0) return null;
            BigDecimal amount = hivePrice.multiply(HIVE_PRICE_BUFFER).setScale(3, RoundingMode.CEILING);
            return new HiveQuote(amount.toPlainString() + " HIVE", apiBase, priceAfit);
        }

        /** Whether this amount still pays for the gadget at today's rate. */
        boolean covers(BigDecimal hivePrice) {
            return hivePrice.signum() > 0
                    && new BigDecimal(amount.replace(" HIVE", "")).compareTo(hivePrice) >= 0;
        }
    }

    static final String ACT_BUY = "buy";
    static final String ACT_BUY_HIVE = "buyhive";
    static final String ACT_ACTIVATE = "activate";
    static final String ACT_DEACTIVATE = "deactivate";
    static final String ACT_WORKOUT = "workout";
    /** Stands in for the gadget id in the workout fee's record and lock. */
    private static final String WORKOUT_ID = "workout";
    /** Per-user flag: a workout fee went through and its workout isn't generated yet. */
    private static final String WORKOUT_PAID = "workoutpaid";

    /** The server accepts a transaction for 7 hours; stop re-confirming a little before. */
    private static final long PENDING_MAX_AGE_MS = 6L * 60 * 60 * 1000;

    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    // The confirm routes poll the chain for up to 150 s before answering, so wait longer
    // than that: a client timeout first would abandon a purchase the server then completes.
    private static final OkHttpClient CONFIRM_HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(175, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build();
    private static final OkHttpClient QUICK_HTTP = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build();

    private static final Set<String> IN_FLIGHT = Collections.synchronizedSet(new HashSet<>());

    /** True while any action for this gadget is running — the card keeps its buttons off. */
    public static boolean isBusy(String user, String gadgetId) {
        return IN_FLIGHT.contains(user + "|" + gadgetId);
    }

    /**
     * True when a purchase of this gadget (AFIT or HIVE) is signed but not yet confirmed:
     * a buy tap should settle it (buyWithHive with a null quote) instead of quoting again.
     */
    public static boolean hasUnresolvedPurchase(Context ctx, String user, String gadgetId) {
        return unresolvedBuyKey(ctx.getApplicationContext(), user, gadgetId) != null;
    }

    // ---------------------------------------------------------------- actions

    public static void buyWithAfit(Context ctx, String user, String gadgetId, Callback cb) {
        String base = Utils.apiUrl(ctx);
        start(ctx, ACT_BUY, user, gadgetId, GadgetOps.buy(user, gadgetId), HiveBroadcaster.KeyRole.POSTING,
                base + "buyGadgetKeychain/" + enc(user) + "/" + enc(gadgetId) + "/{tx}/HIVE", cb);
    }

    /**
     * Asks the server whether this user may buy the gadget now (sale window, limits,
     * requirements), then reads the current AFIT→HIVE rate from the same server and prices
     * it, so the user sees the exact amount before paying. Nothing is quoted unless the
     * server says yes: a HIVE refusal after payment needs a manual refund.
     */
    public static void quoteHive(Context ctx, String user, String gadgetId, double priceAfit, QuoteCallback cb) {
        final Context app = ctx.getApplicationContext();
        final String base = Utils.apiUrl(app);
        EXECUTOR.execute(() -> {
            HiveQuote q = null;
            String refusal = null;
            try {
                refusal = buyRefusal(app, base, user, gadgetId);
                if (refusal == null) q = HiveQuote.of(hivePrice(app, base, priceAfit), base, priceAfit);
            } catch (Exception ignored) {
                // q stays null
            }
            final HiveQuote fq = q;
            final String why = refusal != null ? refusal : app.getString(R.string.signing_error_network);
            MAIN.post(() -> cb.onQuote(fq, fq == null ? why : null));
        });
    }

    /** Why the server won't sell this gadget to this user now, or null when it will. Blocking. */
    private static String buyRefusal(Context app, String base, String user, String gadgetId) throws Exception {
        Request check = new Request.Builder()
                .url(base + "productBuyCheck/" + enc(user) + "/" + enc(gadgetId)).get().build();
        try (Response resp = QUICK_HTTP.newCall(check).execute()) {
            JSONObject verdict = new JSONObject(resp.body() == null ? "" : resp.body().string());
            return GadgetReply.mayBuy(verdict) ? null : errorText(app, verdict);
        }
    }

    /** The AFIT price in HIVE at the server's current rate. Blocking. */
    private static BigDecimal hivePrice(Context app, String base, double priceAfit) throws Exception {
        Request req = new Request.Builder().url(base + app.getString(R.string.afit_price_he)).get().build();
        try (Response resp = QUICK_HTTP.newCall(req).execute()) {
            return HiveQuote.price(new JSONObject(resp.body() == null ? "" : resp.body().string()), priceAfit);
        }
    }

    /**
     * The server's buy check alone, for the Market's "Available to me" filter (only gadgets with
     * an Arena Challenge requirement: the check is limited to 60 a minute). Main thread:
     * TRUE it can be bought, FALSE the server said no, null when it couldn't tell.
     */
    public static void buyCheck(Context ctx, String user, String gadgetId, java.util.function.Consumer<Boolean> cb) {
        final String base = Utils.apiUrl(ctx.getApplicationContext());
        EXECUTOR.execute(() -> {
            Boolean answer = null;
            try {
                Request check = new Request.Builder()
                        .url(base + "productBuyCheck/" + enc(user) + "/" + enc(gadgetId)).get().build();
                try (Response resp = QUICK_HTTP.newCall(check).execute()) {
                    if (resp.isSuccessful()) {
                        JSONObject verdict = new JSONObject(resp.body() == null ? "" : resp.body().string());
                        answer = SingleProductModel.buyCheckAnswer(verdict);
                    }
                }
            } catch (Exception ignored) {
                // answer stays null: the gadget stays listed and the buy itself is checked again
            }
            final Boolean fa = answer;
            MAIN.post(() -> cb.accept(fa));
        });
    }

    /**
     * Pays the quoted amount in HIVE (active key), then confirms with the same server. The
     * server is asked once more first: while the Pay dialog was open the sale may have ended
     * or the price gone up, and a payment it refuses needs a manual refund.
     * quote null: only settle an unresolved purchase (see hasUnresolvedPurchase).
     */
    public static void buyWithHive(Context ctx, String user, String gadgetId, HiveQuote quote, Callback cb) {
        start(ctx, ACT_BUY_HIVE, user, gadgetId,
                quote == null ? null
                        : GadgetOps.buyWithHive(user, ctx.getString(R.string.actifit_market), gadgetId, quote.amount),
                HiveBroadcaster.KeyRole.ACTIVE,
                quote == null ? null
                        : quote.apiBase + "buyGadgetHiveKeychain/" + enc(user) + "/" + enc(gadgetId) + "/{tx}/HIVE",
                quote, cb);
    }

    /** benefic: the friend receiving the boost, or null. */
    public static void activate(Context ctx, String user, String gadgetId, String benefic, Callback cb) {
        String b = benefic == null ? "" : benefic.replace("@", "").trim();
        start(ctx, ACT_ACTIVATE, user, gadgetId, GadgetOps.activate(user, gadgetId, b),
                HiveBroadcaster.KeyRole.POSTING, Utils.apiUrl(ctx) + "activateGadgetKeychain/" + enc(user)
                        + "/" + enc(gadgetId) + "/{tx}/HIVE/" + enc(b), cb);
    }

    public static void deactivate(Context ctx, String user, String gadgetId, Callback cb) {
        start(ctx, ACT_DEACTIVATE, user, gadgetId, GadgetOps.deactivate(user, gadgetId),
                HiveBroadcaster.KeyRole.POSTING, Utils.apiUrl(ctx) + "deactivateGadgetKeychain/" + enc(user)
                        + "/" + enc(gadgetId) + "/{tx}/HIVE", cb);
    }

    /**
     * Pays the AI workout fee. ok means paid: also when the server had already taken this
     * payment on an earlier attempt whose reply was lost. Check the AFIT balance first.
     */
    public static void payWorkout(Context ctx, String user, Callback cb) {
        start(ctx, ACT_WORKOUT, user, WORKOUT_ID, GadgetOps.generateWorkout(user), HiveBroadcaster.KeyRole.POSTING,
                Utils.apiUrl(ctx) + "generateWorkoutKeychain/" + enc(user) + "/{tx}/HIVE", cb);
    }

    /** A workout fee is signed but not confirmed: payWorkout settles it rather than paying again. */
    public static boolean hasPendingWorkout(Context ctx, String user) {
        return prefs(ctx.getApplicationContext()).contains(ACT_WORKOUT + "|" + user + "|" + WORKOUT_ID);
    }

    /** The fee is paid but its workout isn't generated yet: generate without paying. */
    public static boolean workoutPaid(Context ctx, String user) {
        return prefs(ctx.getApplicationContext()).getBoolean(WORKOUT_PAID + "|" + user, false);
    }

    /** Call once the paid-for workout has been generated. */
    public static void clearWorkoutPaid(Context ctx, String user) {
        prefs(ctx.getApplicationContext()).edit().remove(WORKOUT_PAID + "|" + user).commit();
    }

    /**
     * Settles every remembered gadget action for this user (e.g. a HIVE payment whose confirm never
     * got through because the app was closed). cb runs on the main thread once per action
     * that ended: ok when it went through, else with a message worth showing (may be null).
     */
    public static void resumePending(Context ctx, String user, Callback cb) {
        final Context app = ctx.getApplicationContext();
        for (Map.Entry<String, ?> e : prefs(app).getAll().entrySet()) {
            final String key = e.getKey();
            final String[] parts = key.split("\\|", 3);
            // The workout fee is settled from the wizard, which then generates the workout.
            if (parts.length != 3 || !parts[1].equals(user) || parts[0].equals(ACT_WORKOUT)) continue;
            final String lock = user + "|" + parts[2];
            if (!IN_FLIGHT.add(lock)) continue;
            EXECUTOR.execute(() -> {
                String msg;
                try {
                    // read again under the lock: another tap may have settled it meanwhile
                    String record = prefs(app).getString(key, null);
                    if (record == null) return;
                    msg = settle(app, key, Pending.parse(record));
                } finally {
                    IN_FLIGHT.remove(lock);
                }
                final String m = msg;
                MAIN.post(() -> cb.onDone(m == null, m));
            });
        }
    }

    // ---------------------------------------------------------------- plumbing

    private static void start(Context ctx, String action, String user, String gadgetId, HiveTx.Op op,
                              HiveBroadcaster.KeyRole role, String urlTemplate, Callback cb) {
        start(ctx, action, user, gadgetId, op, role, urlTemplate, null, cb);
    }

    /** quote: a HIVE purchase to check once more before signing, or null. */
    private static void start(Context ctx, String action, String user, String gadgetId, HiveTx.Op op,
                              HiveBroadcaster.KeyRole role, String urlTemplate, HiveQuote quote, Callback cb) {
        final Context app = ctx.getApplicationContext();
        final String lock = user + "|" + gadgetId;
        if (!IN_FLIGHT.add(lock)) {
            cb.onDone(false, app.getString(R.string.gadget_action_in_progress));
            return;
        }
        final boolean isBuy = ACT_BUY.equals(action) || ACT_BUY_HIVE.equals(action);
        EXECUTOR.execute(() -> {
            String msg;
            try {
                // An earlier attempt is unresolved: settle THAT one, don't start another.
                // For a buy, either currency's purchase counts, so the other button can't buy twice.
                String key = isBuy ? unresolvedBuyKey(app, user, gadgetId) : action + "|" + user + "|" + gadgetId;
                Pending earlier = key == null ? null : Pending.parse(prefs(app).getString(key, null));
                // (A workout fee is never re-paid this way: settle() still checks the old one.)
                if (earlier != null && expired(earlier) && !isHiveBuy(key) && !isWorkout(key)) {
                    forget(app, key); // nothing was charged and the server won't take it any more
                    earlier = null;
                }
                if (earlier != null) {
                    msg = settle(app, key, earlier);
                } else if (key != null && isHiveBuy(key)) {
                    // A HIVE payment record we can't read: report it once, and don't pay on this tap.
                    msg = dropUnreadable(app, key);
                } else if (op == null) {
                    msg = app.getString(R.string.error_performing_operation); // nothing left to settle
                } else {
                    msg = quote == null ? null : refusalBeforePaying(app, quote, user, gadgetId);
                    if (msg == null) {
                        msg = signSendConfirm(app, action + "|" + user + "|" + gadgetId, op, role, urlTemplate);
                    }
                }
            } catch (Exception e) {
                msg = app.getString(R.string.error_performing_operation);
            } finally {
                IN_FLIGHT.remove(lock);
            }
            final String m = msg;
            MAIN.post(() -> cb.onDone(m == null, m));
        });
    }

    /** {@link #buyRefusal}, where no answer is a refusal too: nothing is paid on a guess. */
    private static String refusalBeforePaying(Context app, HiveQuote quote, String user, String gadgetId) {
        try {
            String refusal = buyRefusal(app, quote.apiBase, user, gadgetId);
            if (refusal != null) return refusal;
            return quote.covers(hivePrice(app, quote.apiBase, quote.priceAfit)) ? null
                    : app.getString(R.string.gadget_price_changed);
        } catch (Exception e) {
            return app.getString(R.string.signing_error_network);
        }
    }

    /** Fresh action. Blocking; returns null on success, else a user-facing message. */
    private static String signSendConfirm(Context app, String key, HiveTx.Op op, HiveBroadcaster.KeyRole role,
                                          String urlTemplate) {
        HiveBroadcaster.Result r = HiveBroadcaster.signAndSend(app, HiveBroadcaster.ops(op), role, null, signed ->
                // Saved BEFORE sending: if the reply is lost or the app dies, it is settled later.
                // Its age counts from signing (a reused tx keeps its original age).
                prefs(app).edit().putString(key, new Pending(signed, urlTemplate,
                        signed.expiresAtMs - 120_000L, false, false).serialize()).commit());
        if (!r.ok) {
            if (!r.ambiguous) {
                forget(app, key); // it never reached the chain: nothing to settle
                return r.error;
            }
            Pending kept = Pending.parse(prefs(app).getString(key, null));
            return kept == null ? r.error : app.getString(R.string.gadget_still_checking, kept.signed.txId);
        }
        Pending p = Pending.parse(prefs(app).getString(key, null));
        if (p == null) return app.getString(R.string.error_performing_operation);
        p = p.markSent();
        prefs(app).edit().putString(key, p.serialize()).commit();
        return confirmAndSettle(app, key, p, false);
    }

    /** An unresolved action from an earlier attempt. Blocking. */
    private static String settle(Context app, String key, Pending p) {
        boolean hive = isHiveBuy(key);
        if (p == null) {
            if (hive) return dropUnreadable(app, key);
            prefs(app).edit().remove(key).commit();
            return null;
        }
        if (expired(p) && !isWorkout(key)) {
            // Past the server's window: it can no longer confirm this. Never drop a HIVE
            // payment silently (even one never seen accepted — it may have landed): the user
            // needs the id to ask support.
            forget(app, key);
            return hive ? app.getString(R.string.gadget_hive_expired, p.signed.txId) : null;
        }
        if (!p.sent) {
            HiveBroadcaster.Result r = HiveBroadcaster.resend(app, p.signed, roleOf(key));
            if (!r.ok) {
                if (r.ambiguous) return app.getString(R.string.gadget_still_checking, p.signed.txId);
                forget(app, key); // it never landed: nothing was paid
                return app.getString(R.string.gadget_previous_not_landed);
            }
            p = p.markSent();
            prefs(app).edit().putString(key, p.serialize()).commit();
        }
        return confirmAndSettle(app, key, p, true);
    }

    /**
     * Confirms a broadcast action and decides whether to keep remembering it.
     * @return null on success, else a user-facing message. Runs off the main thread.
     */
    private static String confirmAndSettle(Context ctx, String key, Pending p, boolean resumed) {
        final boolean paidOnChain = isHiveBuy(key);
        final boolean workout = isWorkout(key);
        String url = p.urlTemplate.replace("{tx}", enc(p.signed.txId))
                // The routes read the chain from ?bchain= while the verifier uses the path
                // one: send both, identical.
                + "?bchain=HIVE&operation=" + enc(p.signed.opsJson);
        JSONObject reply = null;
        boolean retried = false;
        boolean renewed = false;
        final boolean askedBefore = p.asked;
        final String user = key.split("\\|", 3)[1];
        // One retry, only when no JSON came back at all (dropped connection, a proxy's HTML
        // timeout page). Safe: the server refuses to process the same transaction twice.
        for (int attempt = 0; attempt < 2 && reply == null; attempt++) {
            retried = attempt > 0;
            // Saved before asking: if the app dies now, the server may still process this one.
            prefs(ctx).edit().putString(key, p.withAsked(true).serialize()).commit();
            // The session token: the workout route requires it, the gadget routes ignore it.
            String token = LoginActivity.accessToken;
            Request req = new Request.Builder().url(url).get()
                    .header(ctx.getString(R.string.validation_header),
                            ctx.getString(R.string.validation_pre_data) + " " + token)
                    .build();
            try (Response resp = CONFIRM_HTTP.newCall(req).execute()) {
                if (resp.body() != null) reply = new JSONObject(resp.body().string());
            } catch (Exception ignored) {
                // maybe retry
            }
            if (!renewed && SessionToken.isRefused(reply)) {
                renewed = true;
                prefs(ctx).edit().putString(key, p.withAsked(askedBefore || retried).serialize()).commit();
                // Refused before the route ran: with a new session this attempt is still the first.
                if (SessionToken.refreshBlocking(ctx, user, token)) {
                    reply = null;
                    attempt--;
                }
            }
        }
        if (reply == null) {
            // keep: confirm again later
            return ctx.getString(paidOnChain ? R.string.gadget_hive_unconfirmed : R.string.gadget_confirm_unknown,
                    p.signed.txId);
        }

        AgeGate.blockIfRestricted(ctx, user, reply);
        Object err = reply.opt("error");
        boolean hasError = err != null && err != JSONObject.NULL && !Boolean.FALSE.equals(err);
        String errText = err instanceof String ? (String) err : "";
        Boolean success = reply.has("success") ? reply.optBoolean("success") : null;
        String code = reply.optString("code", "");
        GadgetReply.Kind kind = GadgetReply.classify(hasError, errText, reply.optString("status", ""), success, code);

        if (paidOnChain) {
            // The HIVE has moved whatever the server said. Its failure reply can't tell "already
            // bought with this payment" from "failed after taking it", so keep the payment on
            // record (until the server's window closes) and never let the user pay again.
            if (GadgetReply.hiveSettled(kind, reply.optBoolean("refund_pending", false))) {
                forget(ctx, key);
                return kind == GadgetReply.Kind.OK ? null : errorText(ctx, reply);
            }
            if (code.startsWith("KEY_ROTATION")) return gateMessage(ctx, reply); // the user must act first
            return ctx.getString((resumed || retried) && kind != GadgetReply.Kind.GATE
                    ? R.string.gadget_hive_needs_support : R.string.gadget_hive_unconfirmed, p.signed.txId);
        }
        switch (GadgetReply.outcome(kind, errText, askedBefore || retried)) {
            case DONE:
                if (workout) {
                    forgetAsPaid(ctx, key); // the wizard generates the workout
                    return null;
                }
                forget(ctx, key);
                return kind == GadgetReply.Kind.OK ? null
                        : ctx.getString(R.string.gadget_already_processed, p.signed.txId);
            case KEEP: // the record stays as saved before the call
                if (!workout) return ctx.getString(R.string.gadget_confirm_unknown, p.signed.txId);
                break;
            default:
                forget(ctx, key);
        }
        return refusalText(ctx, key, kind, reply);
    }

    private static String refusalText(Context ctx, String key, GadgetReply.Kind kind, JSONObject reply) {
        switch (kind) {
            case GATE: return gateMessage(ctx, reply);
            case INSUFFICIENT_AFIT: return ctx.getString(R.string.gadget_buy_insufficient_afit);
            case BUSY: return ctx.getString(R.string.gadget_buy_busy);
            case UNAVAILABLE: return ctx.getString(isWorkout(key) ? R.string.workout_fee_unavailable
                    : key.startsWith(ACT_ACTIVATE + "|") ? R.string.gadget_activate_unavailable
                    : R.string.gadget_buy_unavailable);
            case SESSION: return ctx.getString(R.string.gadget_session_expired);
            default: return errorText(ctx, reply); // e.g. already_active, invalid friend
        }
    }

    /** The stored key of an unresolved purchase of this gadget (HIVE first), or null. */
    private static String unresolvedBuyKey(Context app, String user, String gadgetId) {
        for (String action : new String[]{ACT_BUY_HIVE, ACT_BUY}) {
            String key = action + "|" + user + "|" + gadgetId;
            if (prefs(app).contains(key)) return key;
        }
        return null;
    }

    /** Every gadget refusal carries human text in "error": show it as it is. */
    private static String errorText(Context ctx, JSONObject reply) {
        String m = GadgetReply.errorText(reply);
        return m.isEmpty() ? ctx.getString(R.string.error_performing_operation) : m;
    }

    private static String gateMessage(Context ctx, JSONObject reply) {
        String m = GadgetReply.readable(reply);
        return m.isEmpty() ? ctx.getString(R.string.error_performing_operation) : m;
    }

    private static void forget(Context ctx, String key) {
        Pending p = Pending.parse(prefs(ctx).getString(key, null));
        if (p != null) HiveBroadcaster.forget(roleOf(key), p.signed.opsJson);
        prefs(ctx).edit().remove(key).commit();
    }

    /** Drops a record that can't be read; for a HIVE payment, returns its id for support. */
    private static String dropUnreadable(Context app, String key) {
        String txId = "?";
        try {
            txId = new JSONObject(prefs(app).getString(key, "{}")).optString("tx", "?");
        } catch (Exception ignored) {
            // keep "?"
        }
        prefs(app).edit().remove(key).commit();
        return app.getString(R.string.gadget_hive_needs_support, txId);
    }

    /** Forgets a workout fee that went through, in the same write that marks it paid. */
    private static void forgetAsPaid(Context ctx, String key) {
        Pending p = Pending.parse(prefs(ctx).getString(key, null));
        if (p != null) HiveBroadcaster.forget(roleOf(key), p.signed.opsJson);
        prefs(ctx).edit().remove(key).putBoolean(WORKOUT_PAID + "|" + key.split("\\|", 3)[1], true).commit();
    }

    private static boolean isWorkout(String key) {
        return key.startsWith(ACT_WORKOUT + "|");
    }

    private static boolean isHiveBuy(String key) {
        return key.startsWith(ACT_BUY_HIVE + "|");
    }

    private static HiveBroadcaster.KeyRole roleOf(String key) {
        return isHiveBuy(key) ? HiveBroadcaster.KeyRole.ACTIVE : HiveBroadcaster.KeyRole.POSTING;
    }

    private static boolean expired(Pending p) {
        return System.currentTimeMillis() - p.createdMs > PENDING_MAX_AGE_MS;
    }

    /**
     * The Market shows this gadget as owned, so any purchase of it still on record has gone
     * through (the buy buttons are hidden while a copy is owned): stop re-confirming it.
     */
    public static void clearSettledPurchase(Context ctx, String user, String gadgetId) {
        if (isBusy(user, gadgetId)) return;
        Context app = ctx.getApplicationContext();
        String key;
        while ((key = unresolvedBuyKey(app, user, gadgetId)) != null) {
            Pending p = Pending.parse(prefs(app).getString(key, null));
            if (p != null) HiveBroadcaster.forget(roleOf(key), p.signed.opsJson);
            prefs(app).edit().remove(key).apply(); // called while drawing the list: no disk wait
        }
    }

    /**
     * For gadgets that can be bought while a copy is owned (Frosty Friend), owning one proves
     * nothing. Instead, note how many copies the user had bought when they paid...
     */
    public static void noteOwnCopies(Context ctx, String user, String gadgetId, int ownCopies) {
        ownCounts(ctx).edit().putInt(user + "|" + gadgetId, ownCopies).apply();
    }

    /** ...and once the Market shows more than that, the payment went through: stop re-confirming it. */
    public static void clearIfOwnCopiesGrew(Context ctx, String user, String gadgetId, int ownCopies) {
        String k = user + "|" + gadgetId;
        int atPayment = ownCounts(ctx).getInt(k, Integer.MAX_VALUE);
        if (ownCopies > atPayment && !isBusy(user, gadgetId)) {
            clearSettledPurchase(ctx, user, gadgetId);
            ownCounts(ctx).edit().remove(k).apply();
        }
    }

    private static SharedPreferences ownCounts(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences("gadgetOwnCopies", Context.MODE_PRIVATE);
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("gadgetPending", Context.MODE_PRIVATE);
    }

    /**
     * A signed action awaiting its confirm. sent: a node has accepted it. asked: the server may
     * have processed it (a confirm was sent and not refused up front).
     */
    static final class Pending {
        final HiveBroadcaster.Signed signed;
        final String urlTemplate;
        final long createdMs;
        final boolean sent;
        final boolean asked;

        Pending(HiveBroadcaster.Signed signed, String urlTemplate, long createdMs, boolean sent, boolean asked) {
            this.signed = signed;
            this.urlTemplate = urlTemplate;
            this.createdMs = createdMs;
            this.sent = sent;
            this.asked = asked;
        }

        Pending markSent() {
            return new Pending(signed, urlTemplate, createdMs, true, asked);
        }

        Pending withAsked(boolean asked) {
            return new Pending(signed, urlTemplate, createdMs, sent, asked);
        }

        String serialize() {
            try {
                return new JSONObject().put("tx", signed.txId).put("txJson", signed.txJson)
                        .put("ref", signed.refBlockNum).put("ops", signed.opsJson).put("exp", signed.expiresAtMs)
                        .put("blk", signed.startBlock).put("expSec", signed.expirationSec)
                        .put("url", urlTemplate).put("at", createdMs).put("sent", sent)
                        .put("asked", asked).toString();
            } catch (Exception e) {
                return "";
            }
        }

        static Pending parse(String s) {
            if (s == null || s.isEmpty()) return null;
            try {
                JSONObject o = new JSONObject(s);
                return new Pending(new HiveBroadcaster.Signed(o.getString("txJson"), o.getString("tx"),
                        o.getInt("ref"), o.getString("ops"), o.getLong("exp"),
                        // older records lack these: the absence proof then answers "can't tell"
                        o.optLong("blk", -1), o.optLong("expSec", o.getLong("exp") / 1000)),
                        o.getString("url"), o.getLong("at"), o.getBoolean("sent"),
                        // older records don't say: a sent one may have been processed
                        o.optBoolean("asked", o.getBoolean("sent")));
            } catch (Exception e) {
                return null;
            }
        }
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return "";
        }
    }
}
