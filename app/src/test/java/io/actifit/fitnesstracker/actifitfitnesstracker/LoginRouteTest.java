package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import io.actifit.fitnesstracker.actifitfitnesstracker.LoginRoute.Caller;
import io.actifit.fitnesstracker.actifitfitnesstracker.LoginRoute.Next;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Login round trips must not stack dashboards (#219, #222). The decision itself is LoginRoute;
 * the source checks below make sure every way into login/signup carries the route it should, and
 * that a new entry point anywhere in the app fails here until it is given one.
 */
public class LoginRouteTest {

    // ---- the decision: every combination ----

    @Test
    public void nothingOfOursUnderneathAlwaysOpensADashboard() {
        // launcher, or another app's task: the (exported) extras are ignored
        for (Caller c : Caller.values()) {
            for (boolean in : new boolean[]{false, true}) {
                for (boolean same : new boolean[]{false, true}) {
                    assertEquals(c + " " + in + " " + same, Next.NEW_DASHBOARD_ON_TOP, LoginRoute.afterLogin(c, false, in, same));
                }
            }
        }
    }

    @Test
    public void returnCallerAlwaysGoesBack() {
        // Arena: back to the challenge, logged in or skipped
        for (boolean in : new boolean[]{false, true}) {
            for (boolean same : new boolean[]{false, true}) {
                assertEquals(Next.BACK, LoginRoute.afterLogin(Caller.RETURN, true, in, same));
            }
        }
    }

    @Test
    public void dashboardCallerReplacesOnLoginAndGoesBackOnSkip() {
        for (boolean same : new boolean[]{false, true}) {
            assertEquals(Next.FRESH_DASHBOARD, LoginRoute.afterLogin(Caller.DASHBOARD, true, true, same));
            assertEquals(Next.BACK, LoginRoute.afterLogin(Caller.DASHBOARD, true, false, same));
        }
    }

    @Test
    public void otherCallerReusesTheDashboardOnlyForTheSameAccount() {
        // notification tap: auto-login (or Skip) over the same state reuses the dashboard underneath
        assertEquals(Next.REUSE_DASHBOARD, LoginRoute.afterLogin(Caller.OTHER, true, true, true));
        assertEquals(Next.REUSE_DASHBOARD, LoginRoute.afterLogin(Caller.OTHER, true, false, true));
        // the account changed (a new login, or another account after a failed auto-login):
        // the dashboard underneath was built for someone else
        assertEquals(Next.FRESH_DASHBOARD, LoginRoute.afterLogin(Caller.OTHER, true, true, false));
        assertEquals(Next.FRESH_DASHBOARD, LoginRoute.afterLogin(Caller.OTHER, true, false, false));
    }

    @Test
    public void callerFromExtras() {
        assertEquals(Caller.OTHER, LoginRoute.caller(false, false));
        assertEquals(Caller.DASHBOARD, LoginRoute.caller(true, false));
        assertEquals(Caller.RETURN, LoginRoute.caller(false, true));
        assertEquals(Caller.RETURN, LoginRoute.caller(true, true));
    }

    // ---- every entry point carries its route ----

    private static final String KEY_FRESH = "(?:LoginActivity\\.)?EXTRA_FRESH_TASK";
    private static final String KEY_RETURN = "(?:LoginActivity\\.)?EXTRA_RETURN";
    /** putExtra(EXTRA_FRESH_TASK, true): reading the extra or writing false does not count. */
    private static final Pattern SETS_FRESH = Pattern.compile("putExtra\\(\\s*" + KEY_FRESH + "\\s*,\\s*true\\s*\\)");
    private static final Pattern SETS_RETURN = Pattern.compile("putExtra\\(\\s*" + KEY_RETURN + "\\s*,\\s*true\\s*\\)");
    /** LoginActivity.withRoute(next, getIntent()): copies both route extras onto the next step. */
    private static final Pattern FORWARDS = Pattern.compile("withRoute\\(\\s*[^;]*?,\\s*getIntent\\(\\)\\s*\\)");
    /** No route at all: the notification tap. */
    private static final Pattern NONE = Pattern.compile("^(?![\\s\\S]*(?:EXTRA_FRESH_TASK|EXTRA_RETURN|withRoute))[\\s\\S]*$");

    /** "File -> Target": the route every intent from that file to that screen must carry. */
    private static final Map<String, Pattern> EXPECTED = new HashMap<>();

    static {
        EXPECTED.put("MainActivity.java -> LoginActivity", SETS_FRESH);
        EXPECTED.put("SettingsActivity.java -> LoginActivity", SETS_FRESH);
        EXPECTED.put("ArenaChallengeActivity.java -> LoginActivity", SETS_RETURN);
        EXPECTED.put("LoginActivity.java -> SignupActivity", FORWARDS);
        EXPECTED.put("SignupActivity.java -> SignupActivity", FORWARDS);
        EXPECTED.put("SignupActivity.java -> LoginActivity", FORWARDS);
        EXPECTED.put("ActifitFirebaseMessagingService.java -> LoginActivity", NONE);
    }

    @Test
    public void everyEntryPointCarriesItsRoute() throws Exception {
        File dir = new File(mainDir(), "java/io/actifit/fitnesstracker/actifitfitnesstracker");
        File[] files = dir.listFiles((d, n) -> n.endsWith(".java"));
        assertTrue("no sources in " + dir, files != null && files.length > 0);
        Arrays.sort(files);
        List<String> problems = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();
        for (File f : files) {
            String code = DialogConsistencyTest.stripComments(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            for (String target : new String[]{"LoginActivity", "SignupActivity"}) {
                if (Pattern.compile("setClass(?:Name)?\\([^;]*\\b" + target + "\\b").matcher(code).find()) {
                    problems.add(f.getName() + ": setClass to " + target + " (use new Intent(..., " + target + ".class))");
                }
                Matcher m = Pattern.compile("new\\s+Intent\\s*\\([^;]*?\\b" + target + "\\.class\\s*\\)").matcher(code);
                while (m.find()) {
                    String key = f.getName() + " -> " + target;
                    seen.merge(key, 1, Integer::sum);
                    Pattern expected = EXPECTED.get(key);
                    if (expected == null) {
                        problems.add("new way into " + target + " in " + f.getName() + ": give it a route in LoginRouteTest.EXPECTED");
                        continue;
                    }
                    if (!expected.matcher(statement(code, m)).find()) {
                        // comment-stripped line numbers would be off, so show the intent itself
                        problems.add(key + " does not match " + expected + ": " + m.group().replaceAll("\\s+", " "));
                    }
                }
            }
        }
        for (String key : EXPECTED.keySet()) {
            if (!seen.containsKey(key)) problems.add("expected entry point not found (moved? update EXPECTED): " + key);
        }
        assertTrue(String.join("\n", problems), problems.isEmpty());
    }

    /** From the start of the statement that builds the intent up to the startActivity that uses it. */
    private static String statement(String code, Matcher m) {
        int from = Math.max(code.lastIndexOf(';', m.start()), Math.max(code.lastIndexOf('{', m.start()), code.lastIndexOf('}', m.start()))) + 1;
        int to = code.indexOf("startActivit", m.end());
        to = to < 0 ? code.length() : Math.min(to, m.end() + 600);
        return code.substring(from, to);
    }

    private static File mainDir() {
        File main = new File("src/main");
        return main.isDirectory() ? main : new File("app/src/main");
    }
}
