package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.android.volley.NetworkResponse;
import com.android.volley.VolleyError;

import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;

public class AgeGateTest {

    private static VolleyError http(int status, String body) {
        return new VolleyError(new NetworkResponse(status, body.getBytes(StandardCharsets.UTF_8),
                false, 0, (java.util.List<com.android.volley.Header>) null));
    }

    @Test
    public void theBotsTwoRefusalShapesAreRecognised() throws Exception {
        assertTrue(AgeGate.isRestricted(new JSONObject("{\"error\":\"age_restricted\"}")));
        assertTrue(AgeGate.isRestricted(new JSONObject(
                "{\"accountCreated\":false,\"reason\":\"age_restricted\",\"retryable\":false}")));
        assertFalse(AgeGate.isRestricted(new JSONObject("{\"error\":\"KEY_ROTATION_REQUIRED\"}")));
        assertFalse(AgeGate.isRestricted((JSONObject) null));
    }

    @Test
    public void onlyA403WithTheAgeErrorBlocks() {
        assertTrue(AgeGate.isRestricted(http(403, "{\"error\":\"age_restricted\"}")));
        assertFalse(AgeGate.isRestricted(http(401, "{\"error\":\"age_restricted\"}")));
        assertFalse(AgeGate.isRestricted(http(403, "{\"error\":\"KEY_ROTATION_HOLD\"}")));
        assertFalse(AgeGate.isRestricted(http(403, "<html>proxy</html>")));
        assertFalse(AgeGate.isRestricted(new VolleyError("timeout")));
        assertFalse(AgeGate.isRestricted((VolleyError) null));
    }

    @Test
    public void noSignalLeavesTheFieldOut() throws Exception {
        JSONObject body = new JSONObject();
        AgeGate.putBracket(body);
        assertFalse(body.has(AgeGate.FIELD));
    }
}
