package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Login round trips must not stack dashboards (#219). The decision itself is LoginRoute; the
 * source checks below make sure every way into login/signup passes EXTRA_FRESH_TASK when it
 * should, so a new entry point that forgets it fails here instead of in review.
 */
public class LoginRouteTest {

    // ---- the decision (all 8 combinations) ----

    @Test
    public void dashboardCallerStillSignedOutReturnsToThatDashboard() {
        assertEquals(LoginRoute.Next.BACK_TO_DASHBOARD, LoginRoute.afterLogin(true, false, false));
    }

    @Test
    public void dashboardCallerSignedInReplacesTheOldDashboard() {
        assertEquals(LoginRoute.Next.FRESH_DASHBOARD, LoginRoute.afterLogin(true, false, true));
    }

    @Test
    public void extraIsIgnoredWhenLoginIsTheTaskRoot() {
        // launcher, or another app starting the exported activity: nothing of ours underneath
        assertEquals(LoginRoute.Next.NEW_DASHBOARD_ON_TOP, LoginRoute.afterLogin(true, true, true));
        assertEquals(LoginRoute.Next.NEW_DASHBOARD_ON_TOP, LoginRoute.afterLogin(true, true, false));
    }

    @Test
    public void otherCallersKeepTheOldBehaviour() {
        // Arena, notification taps, cold start: dashboard on top, screens underneath untouched
        assertEquals(LoginRoute.Next.NEW_DASHBOARD_ON_TOP, LoginRoute.afterLogin(false, false, true));
        assertEquals(LoginRoute.Next.NEW_DASHBOARD_ON_TOP, LoginRoute.afterLogin(false, false, false));
        assertEquals(LoginRoute.Next.NEW_DASHBOARD_ON_TOP, LoginRoute.afterLogin(false, true, true));
        assertEquals(LoginRoute.Next.NEW_DASHBOARD_ON_TOP, LoginRoute.afterLogin(false, true, false));
    }

    // ---- every entry point passes (or doesn't pass) the extra ----

    /** Dashboard screens: every intent to LoginActivity asks for a fresh task. */
    @Test
    public void dashboardEntriesToLoginSetTheExtra() throws Exception {
        assertEveryIntentHasExtra("MainActivity.java", "LoginActivity", SETS_TRUE);
        assertEveryIntentHasExtra("SettingsActivity.java", "LoginActivity", SETS_TRUE);
    }

    /** Login -> Signup, Signup -> Signup (start over) and Signup -> Login forward it. */
    @Test
    public void signupRoundTripForwardsTheExtra() throws Exception {
        assertEveryIntentHasExtra("LoginActivity.java", "SignupActivity", FORWARDS);
        assertEveryIntentHasExtra("SignupActivity.java", "SignupActivity", FORWARDS);
        assertEveryIntentHasExtra("SignupActivity.java", "LoginActivity", FORWARDS);
    }

    /** Screens the user should come back to keep them: no fresh task. */
    @Test
    public void nonDashboardEntriesDoNotSetTheExtra() throws Exception {
        for (String file : new String[]{"ArenaChallengeActivity.java", "ActifitFirebaseMessagingService.java"}) {
            String code = DialogConsistencyTest.stripComments(read(file));
            assertTrue(file + " opens login", code.contains("LoginActivity.class"));
            assertTrue(file + " must not ask login to clear its screens", !code.contains("EXTRA_FRESH_TASK"));
        }
    }

    private static final int WINDOW = 400;
    private static final String KEY = "(?:LoginActivity\\.)?EXTRA_FRESH_TASK";
    /** putExtra(EXTRA_FRESH_TASK, true): reading the extra or writing false does not count. */
    private static final Pattern SETS_TRUE = Pattern.compile("putExtra\\(\\s*" + KEY + "\\s*,\\s*true\\s*\\)");
    /** putExtra(EXTRA_FRESH_TASK, getIntent().getBooleanExtra(EXTRA_FRESH_TASK, false)). */
    private static final Pattern FORWARDS = Pattern.compile("putExtra\\(\\s*" + KEY + "\\s*,\\s*getIntent\\(\\)\\s*"
            + "\\.getBooleanExtra\\(\\s*" + KEY + "\\s*,\\s*false\\s*\\)\\s*\\)");

    private static void assertEveryIntentHasExtra(String file, String target, Pattern extra) throws Exception {
        String code = DialogConsistencyTest.stripComments(read(file));
        Matcher m = Pattern.compile("new\\s+Intent\\s*\\([^;]*?\\b" + target + "\\.class\\s*\\)").matcher(code);
        List<String> missing = new ArrayList<>();
        int found = 0;
        while (m.find()) {
            found++;
            // the extra is set on the same statement or on the intent within the next few lines
            String after = code.substring(m.start(), Math.min(code.length(), m.end() + WINDOW));
            int start = after.indexOf("startActivity");
            String upToStart = start < 0 ? after : after.substring(0, start);
            if (!extra.matcher(upToStart).find()) {
                // line numbers would be off (comments are stripped), so show the intent itself
                missing.add(file + ": " + m.group().replaceAll("\\s+", " "));
            }
        }
        assertTrue("no intent to " + target + " found in " + file, found > 0);
        assertTrue("intents to " + target + " in " + file + " not matching " + extra + ": " + missing, missing.isEmpty());
    }

    private static String read(String name) throws Exception {
        File main = new File("src/main");
        if (!main.isDirectory()) main = new File("app/src/main");
        File f = new File(main, "java/io/actifit/fitnesstracker/actifitfitnesstracker/" + name);
        assertTrue(f + " not found", f.isFile());
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
}
