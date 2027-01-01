package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;

import androidx.annotation.Nullable;

import com.android.volley.RequestQueue;
import com.android.volley.Response;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonObjectRequest;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/**
 * A JSON call with the session header. When the server refuses the token, the session is renewed
 * once and the call sent once more; the listener only sees the final answer.
 */
final class SessionRequest extends JsonObjectRequest {

    private final Context app;
    private final RequestQueue queue;
    private final String user;
    @Nullable private final JSONObject body;
    private final Response.Listener<JSONObject> onOk;
    private final boolean mayRenew;
    private final String token = LoginActivity.accessToken;

    SessionRequest(Context ctx, RequestQueue queue, String user, int method, String url,
                   @Nullable JSONObject body, Response.Listener<JSONObject> onOk, Response.ErrorListener onError) {
        this(ctx, queue, user, method, url, body, onOk, onError, true);
    }

    private SessionRequest(Context ctx, RequestQueue queue, String user, int method, String url,
                           @Nullable JSONObject body, Response.Listener<JSONObject> onOk,
                           Response.ErrorListener onError, boolean mayRenew) {
        super(method, url, body, onOk, onError);
        this.app = ctx.getApplicationContext();
        this.queue = queue;
        this.user = user;
        this.body = body;
        this.onOk = onOk;
        this.mayRenew = mayRenew;
    }

    @Override
    public Map<String, String> getHeaders() {
        Map<String, String> h = new HashMap<>();
        h.put("Content-Type", "application/json");
        h.put(app.getString(R.string.validation_header), app.getString(R.string.validation_pre_data) + " " + token);
        return h;
    }

    @Override
    protected void deliverResponse(JSONObject response) {
        SessionToken.answer(response, token, mayRenew,
                (refused, cb) -> SessionToken.refresh(app, user, refused, cb),
                this::isCanceled, super::deliverResponse, () -> {
                    // a new request: Volley's own can't be queued twice
                    SessionRequest again = new SessionRequest(app, queue, user, getMethod(), getUrl(), body,
                            onOk, getErrorListener(), false);
                    again.setRetryPolicy(getRetryPolicy());
                    again.setTag(getTag());
                    again.setShouldCache(shouldCache());
                    queue.add(again);
                });
    }

    @Override
    public void deliverError(VolleyError error) {
        AgeGate.blockIfRestricted(app, user, error);
        super.deliverError(error);
    }
}
