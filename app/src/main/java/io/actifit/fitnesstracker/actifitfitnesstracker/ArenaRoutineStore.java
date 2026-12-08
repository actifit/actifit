package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.SharedPreferences;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.NetworkResponse;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.Response;
import com.android.volley.toolbox.HttpHeaderParser;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * Routines for routine challenges (#203), by the challenge's routine_id.
 *
 * A challenge with no routine_id gets the bundled routine for its metric (Mobility). One
 * with a routine_id gets {@code GET arena/routines/:id}: the last copy is kept on the
 * phone (with its ETag) so the routine opens instantly and offline, and each screen visit
 * revalidates it with If-None-Match. A served routine that has never loaded stays
 * unavailable rather than showing another routine's moves.
 */
final class ArenaRoutineStore {
    private ArenaRoutineStore() {}

    private static final String PREFS = "arena_routines";
    private static final String KEY_BODY = "body_";
    private static final String KEY_ETAG = "etag_";
    private static final String KEY_LEVEL = "level_";
    private static final int TIMEOUT_MS = 15000;
    /** Larger bodies are refused rather than cached (a routine is a few KB). */
    private static final int MAX_BODY_BYTES = 256 * 1024;

    interface Callback {
        /** @param routine the fresh routine, or null when it couldn't be fetched */
        void onResult(ArenaRoutine routine);
    }

    /** Language tag used to pick the routine's i18n text ("de", "pt-BR"...). */
    static String locale(Context ctx) {
        try {
            return ctx.getResources().getConfiguration().getLocales().get(0).toLanguageTag();
        } catch (Exception e) {
            return "en";
        }
    }

    /**
     * What to show right now, without the network: the bundled routine when the challenge
     * has no routine_id, else the cached copy (null if it never loaded).
     */
    static ArenaRoutine current(Context ctx, String routineId, String metric) {
        if (routineId == null || routineId.isEmpty()) return ArenaRoutine.forMetric(metric);
        String body = prefs(ctx).getString(KEY_BODY + routineId, null);
        if (body == null) return null;
        try {
            ArenaRoutine r = ArenaRoutine.fromJson(new JSONObject(body), locale(ctx));
            return r != null && routineId.equals(r.id) ? r : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Revalidate a served routine. {@code cb} gets the routine when the server sent a new
     * one, and null when the fetch failed or the id is empty. Nothing is called back on 304
     * (the cached copy from {@link #current} is still right).
     */
    static void refresh(Context ctx, RequestQueue queue, String routineId, Callback cb) {
        if (routineId == null || routineId.isEmpty()) return;
        Context app = ctx.getApplicationContext();
        // the screen's locale: the in-app language can differ from the process's
        final String locale = locale(ctx);
        SharedPreferences sp = prefs(app);
        String url = Utils.apiUrl(app) + "arena/routines/" + ArenaApi.enc(routineId);
        // Revalidate only a copy we can still read; otherwise a 304 would keep an unusable one.
        String etag = current(ctx, routineId, null) != null ? sp.getString(KEY_ETAG + routineId, null) : null;
        RoutineRequest req = new RoutineRequest(url, etag, res -> {
            if (res.notModified) return;
            ArenaRoutine r = null;
            try {
                r = ArenaRoutine.fromJson(new JSONObject(res.body), locale);
            } catch (Exception ignored) {
            }
            if (r == null || !routineId.equals(r.id)) {
                cb.onResult(null);
                return;
            }
            sp.edit().putString(KEY_BODY + routineId, res.body)
                    .putString(KEY_ETAG + routineId, res.etag == null ? "" : res.etag).apply();
            cb.onResult(r);
        }, error -> cb.onResult(null));
        req.setRetryPolicy(new DefaultRetryPolicy(TIMEOUT_MS, 1, 1f));
        req.setShouldCache(false);   // our own cache above; Volley's would answer 304s itself
        queue.add(req);
    }

    /** The level the user last picked for this routine, or null. */
    static String level(Context ctx, String routineKey) {
        return prefs(ctx).getString(KEY_LEVEL + routineKey, null);
    }

    static void saveLevel(Context ctx, String routineKey, String level) {
        prefs(ctx).edit().putString(KEY_LEVEL + routineKey, level).apply();
    }

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static final class Result {
        final boolean notModified;
        final String body;
        final String etag;

        Result(boolean notModified, String body, String etag) {
            this.notModified = notModified;
            this.body = body;
            this.etag = etag;
        }
    }

    /** A GET that sends If-None-Match and reports 304 instead of treating it as an error. */
    private static final class RoutineRequest extends Request<Result> {
        private final String etag;
        private final Response.Listener<Result> listener;

        RoutineRequest(String url, String etag, Response.Listener<Result> listener, Response.ErrorListener error) {
            super(Method.GET, url, error);
            this.etag = etag;
            this.listener = listener;
        }

        @Override
        public Map<String, String> getHeaders() {
            Map<String, String> h = new HashMap<>();
            if (etag != null && !etag.isEmpty()) h.put("If-None-Match", etag);
            return h;
        }

        @Override
        protected Response<Result> parseNetworkResponse(NetworkResponse response) {
            if (response.notModified || response.statusCode == 304) {
                return Response.success(new Result(true, null, etag), null);
            }
            if (response.data == null || response.data.length > MAX_BODY_BYTES) {
                return Response.error(new com.android.volley.ParseError());
            }
            String etagOut = response.headers == null ? null : response.headers.get("ETag");   // case-insensitive map
            String body = new String(response.data, StandardCharsets.UTF_8);
            return Response.success(new Result(false, body, etagOut), HttpHeaderParser.parseCacheHeaders(response));
        }

        @Override
        protected void deliverResponse(Result response) {
            listener.onResponse(response);
        }
    }
}
