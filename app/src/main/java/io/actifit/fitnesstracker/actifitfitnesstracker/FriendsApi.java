package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.app.Activity;
import android.content.Context;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.RequestQueue;

import java.net.URLEncoder;

/**
 * Friend write-actions.
 *
 * Each action is two steps:
 *   1. Sign a posting-auth `custom_json` (id "actifit", {transaction, target}) on this phone
 *      and broadcast it straight to Hive ({@link HiveBroadcaster}). The backend no longer
 *      signs for the app.
 *   2. Call the friend endpoint's *HiveKeychain variant with the transaction id and the
 *      exact signed operation; the backend finds it on the chain and checks it matches. The
 *      call carries the login session, like the app's other calls.
 */
public class FriendsApi {

    public interface Callback {
        /** On failure {@code message} is one of the app's own texts to show; on success it is null. */
        void onDone(boolean success, String message);
    }

    // The confirm route polls the chain for up to 150 s before answering.
    private static final int CONFIRM_TIMEOUT_MS = 175000;

    public static void addFriend(Context ctx, Activity act, String me, String target, Callback cb) {
        doFriendAction(ctx, act, me, target, "add-friend-request", "addFriendHiveKeychain", cb);
    }

    public static void acceptFriend(Context ctx, Activity act, String me, String target, Callback cb) {
        doFriendAction(ctx, act, me, target, "accept-friendship", "acceptFriendHiveKeychain", cb);
    }

    public static void cancelRequest(Context ctx, Activity act, String me, String target, Callback cb) {
        doFriendAction(ctx, act, me, target, "cancel-friend-request", "cancelFriendRequestHiveKeychain", cb);
    }

    public static void unfriend(Context ctx, Activity act, String me, String target, Callback cb) {
        doFriendAction(ctx, act, me, target, "cancel-friendship", "dropFriendshipHiveKeychain", cb);
    }

    /** The signed operation's json — the same shape the app has always sent. */
    static String friendJson(String txName, String target) {
        return "{\"transaction\":" + HiveTx.jsonString(txName) + ",\"target\":" + HiveTx.jsonString(target) + "}";
    }

    private static void doFriendAction(Context ctx, Activity act, String me, String target,
                                       String txName, String endpoint, Callback cb) {
        if (me == null || me.isEmpty() || target == null || target.isEmpty()) {
            finish(act, cb, false, ctx.getString(R.string.friends_error_login));
            return;
        }
        SessionToken.ensure(ctx, me); // ready by the time the operation is on chain
        HiveTx.Op op = HiveTx.CustomJson.posting(me, "actifit", friendJson(txName, target));
        HiveBroadcaster.broadcast(ctx, HiveBroadcaster.ops(op), HiveBroadcaster.KeyRole.POSTING, result -> {
            if (!result.ok) {
                finish(act, cb, false, result.error);
                return;
            }
            String url = Utils.apiUrl(ctx) + endpoint + "/" + enc(me) + "/" + enc(target) + "/"
                    + result.refBlockNum + "/" + enc(result.txId) + "/HIVE?bchain=HIVE&operation=" + enc(result.operationsJson);
            confirm(ctx, act, ActifitQueue.scoped(ctx), me, url, cb, 2);
        });
    }

    private static void confirm(Context ctx, Activity act, RequestQueue queue, String me, String url, Callback cb,
                                int attemptsLeft) {
        SessionRequest req = new SessionRequest(ctx, queue, me, Request.Method.GET, url, null,
                response -> {
                    boolean ok = "success".equals(response.optString("status"));
                    // The server's own text is English only, so it is never shown.
                    if (ok) finish(act, cb, true, null);
                    else confirmFailed(ctx, act, me, cb, SessionToken.isRefused(response)
                            ? R.string.gadget_session_expired : R.string.friends_action_failed);
                },
                error -> {
                    // The op is already on chain, so only ever retry this confirm call — with
                    // the SAME transaction id (the server refuses an id it has processed).
                    if (attemptsLeft > 1 && !AgeGate.isRestricted(error)) {
                        confirm(ctx, act, queue, me, url, cb, attemptsLeft - 1);
                    } else {
                        confirmFailed(ctx, act, me, cb, R.string.friends_action_failed);
                    }
                });
        req.setRetryPolicy(new DefaultRetryPolicy(CONFIRM_TIMEOUT_MS, 0, 1f));
        req.setShouldCache(false);
        queue.add(req);
    }

    /** Silent once the age refusal has signed the user out: its own screen is opening. */
    private static void confirmFailed(Context ctx, Activity act, String me, Callback cb, int text) {
        if (SessionToken.isSignedIn(ctx, me)) finish(act, cb, false, ctx.getString(text));
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return "";
        }
    }

    private static void finish(Activity act, Callback cb, boolean ok, String msg) {
        if (cb == null) return;
        if (act != null) {
            // Don't deliver onto a dead activity — its callback mutates now-invalid views.
            if (act.isFinishing() || act.isDestroyed()) return;
            act.runOnUiThread(() -> cb.onDone(ok, msg));
        } else {
            cb.onDone(ok, msg);
        }
    }
}
