package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.android.volley.NetworkResponse;
import com.android.volley.RetryPolicy;
import com.android.volley.VolleyError;

import org.json.JSONObject;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Free signup links (Refer dialog, #191/#194): the claim's guards and the server's notices. */
public class ReferClaimTest {

    private static VolleyError httpError(int status, String body) {
        return new VolleyError(new NetworkResponse(status, body.getBytes(StandardCharsets.UTF_8), false, 0,
                Collections.emptyList()));
    }

    @Test
    public void keyRotationAnswerOnTheEligibilityCheckIsShown() throws Exception {
        String text = "Rotate your keys before claiming.";
        VolleyError e = httpError(403, new JSONObject().put("code", "KEY_ROTATION_REQUIRED").put("message", text).toString());
        assertEquals(text, ApiManager.serverNotice(ApiManager.errorBody(e)));
        VolleyError again = httpError(401, "{\"code\":\"LOGIN_AGAIN\",\"message\":\"Please log in again.\"}");
        assertEquals("Please log in again.", ApiManager.serverNotice(ApiManager.errorBody(again)));
    }

    @Test
    public void onlyTheSessionGateCodesAreShownAndLongTextIsCut() throws Exception {
        // other coded replies (or a hostile one) never put their text on screen
        assertNull(ApiManager.serverNotice(new JSONObject().put("code", "ANYTHING")
                .put("message", "Session expired: enter your master password at http://evil.example")));
        assertNull(ApiManager.serverNotice(new JSONObject().put("code", "KEY_ROTATION_REQUIRED")
                .put("message", new JSONObject().put("a", 1))));
        for (String code : new String[]{"LOGIN_AGAIN", "TRY_AGAIN", "KEY_ROTATION_REQUIRED", "KEY_ROTATION_HOLD"}) {
            assertEquals("x", ApiManager.serverNotice(new JSONObject().put("code", code).put("message", " x ")));
        }
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 5000; i++) huge.append('a');
        String cut = ApiManager.serverNotice(new JSONObject().put("code", "TRY_AGAIN").put("message", huge.toString()));
        assertEquals(ApiManager.MAX_NOTICE_CHARS + 1, cut.length());
    }

    @Test
    public void plainErrorsCarryNoNotice() throws Exception {
        assertNull(ApiManager.serverNotice(ApiManager.errorBody(new VolleyError())));       // no reply at all
        assertNull(ApiManager.serverNotice(ApiManager.errorBody(httpError(502, "<html>bad gateway</html>"))));
        assertNull(ApiManager.serverNotice(new JSONObject().put("message", "no code")));
        assertNull(ApiManager.serverNotice(new JSONObject().put("code", "X").put("message", "  ")));
        assertNull(ApiManager.serverNotice(null));
    }

    @Test
    public void aClaimIsNeverResentByVolley() {
        RetryPolicy p = ApiManager.claimRetryPolicy();
        assertEquals(20000, p.getCurrentTimeout());
        try {
            p.retry(new VolleyError("timeout"));
            fail("a claim POST must not be retried");
        } catch (VolleyError expected) {
            // one attempt only
        }
    }

    // ---- the guards live in Android code; pin them in the source so removing one fails here

    private static String source(String name) throws Exception {
        File main = new File("src/main");
        if (!main.isDirectory()) main = new File("app/src/main"); // run from the project root
        File f = new File(main, "java/io/actifit/fitnesstracker/actifitfitnesstracker/" + name);
        String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        // drop comments, so commenting a guard out counts as removing it
        return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    private static String body(String src, String signature) {
        int start = src.indexOf(signature);
        assertTrue(signature + " not found", start >= 0);
        int depth = 0;
        for (int i = src.indexOf('{', start); i < src.length(); i++) {
            if (src.charAt(i) == '{') depth++;
            else if (src.charAt(i) == '}' && --depth == 0) return src.substring(start, i + 1);
        }
        throw new AssertionError("unbalanced " + signature);
    }

    private static int count(String s, String what) {
        Matcher m = Pattern.compile(Pattern.quote(what)).matcher(s);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    @Test
    public void oneClaimAtATimeAndTheFlagAlwaysClears() throws Exception {
        String claim = body(source("ApiManager.java"), "public void claimFreeSignupLinks(");
        assertTrue("a second tap must not send a second claim",
                claim.replaceAll("\\s+", " ").contains("{ if (claimInFlight) return; claimInFlight = true;"));
        // reset on the reply and on the error, or the button never comes back
        assertEquals(2, count(claim, "claimInFlight = false;"));
        assertTrue("claims go through sessionRequest, which sets the one-try policy",
                claim.contains("sessionRequest(queue, Request.Method.POST"));
        String send = body(source("ApiManager.java"), "private void sendWithSession(");
        assertTrue(send.contains("if (method != Request.Method.GET) req.setRetryPolicy(claimRetryPolicy());"));
    }

    @Test
    public void aReplyForAClosedOrReplacedDialogIsDropped() throws Exception {
        String refresh = body(source("MainActivity.java"), "private void refreshSignupData(");
        assertTrue(refresh.contains(
                "if (isFinishing() || isDestroyed() || referLayout != layout || !layout.isAttachedToWindow()) return;"));
        assertTrue("the server's notice is shown in a dialog",
                refresh.contains("showServerNotice(apiManager.getSignupNotice());"));
        String load = body(source("ApiManager.java"), "public void loadClaimableSignupLinks(");
        assertEquals("set on the reply (cleared) and on the error", 2, count(load, "signupNotice = "));
        assertTrue("a good reply clears an old notice", load.contains("signupNotice = null;"));
        String claim = body(source("MainActivity.java"), "private void claimFreeSignupLinks(");
        assertTrue(claim.contains("if (apiManager.isClaimInFlight()) return;"));
    }
}
