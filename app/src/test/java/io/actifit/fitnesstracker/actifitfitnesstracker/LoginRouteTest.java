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

    private static final boolean[] BOTH = {false, true};

    @Test
    public void nothingOfOursUnderneathAlwaysOpensADashboard() {
        // launcher, or another app's task: the (exported) extras are ignored
        for (Caller c : Caller.values())
            for (boolean in : BOTH) for (boolean same : BOTH) for (boolean shown : BOTH)
                assertEquals(c + " " + in + " " + same + " " + shown, Next.NEW_DASHBOARD_ON_TOP,
                        LoginRoute.afterLogin(c, false, in, same, shown));
    }

    @Test
    public void returnCallerAlwaysGoesBack() {
        // Arena: back to the challenge, logged in or skipped
        for (boolean in : BOTH) for (boolean same : BOTH) for (boolean shown : BOTH)
            assertEquals(Next.BACK, LoginRoute.afterLogin(Caller.RETURN, true, in, same, shown));
    }

    @Test
    public void dashboardCallerReplacesOnLoginAndGoesBackOnSkip() {
        for (boolean same : BOTH) for (boolean shown : BOTH) {
            assertEquals(Next.FRESH_DASHBOARD, LoginRoute.afterLogin(Caller.DASHBOARD, true, true, same, shown));
            assertEquals(Next.BACK, LoginRoute.afterLogin(Caller.DASHBOARD, true, false, same, shown));
        }
    }

    @Test
    public void otherCallerReusesTheDashboardOnlyWhenItWasOnDisplay() {
        // notification tap over the dashboard, same account: return to it
        for (boolean in : BOTH)
            assertEquals(Next.REUSE_DASHBOARD, LoginRoute.afterLogin(Caller.OTHER, true, in, true, true));
        // over another screen (a post being written): a dashboard on top, so that screen survives
        // and Back returns to it
        for (boolean in : BOTH)
            assertEquals(Next.NEW_DASHBOARD_ON_TOP, LoginRoute.afterLogin(Caller.OTHER, true, in, true, false));
        // the account changed: the dashboard underneath was built for someone else
        for (boolean in : BOTH) for (boolean shown : BOTH)
            assertEquals(Next.FRESH_DASHBOARD, LoginRoute.afterLogin(Caller.OTHER, true, in, false, shown));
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

    // ---- what each decision does, so a reverted flag or handoff fails here ----

    @Test
    public void eachDecisionStartsTheDashboardTheWayItShould() throws Exception {
        String login = source("LoginActivity.java");
        assertTrue("FRESH_DASHBOARD must clear the task",
                Pattern.compile("Next\\.FRESH_DASHBOARD\\)\\s*\\{\\s*mainIntent\\.addFlags\\(\\s*Intent\\.FLAG_ACTIVITY_NEW_TASK\\s*\\|\\s*Intent\\.FLAG_ACTIVITY_CLEAR_TASK\\s*\\)")
                        .matcher(login).find());
        // REUSE only runs with the dashboard on display, so CLEAR_TOP closes nothing but login
        assertTrue("REUSE_DASHBOARD must return to the dashboard underneath",
                Pattern.compile("Next\\.REUSE_DASHBOARD\\)\\s*\\{\\s*mainIntent\\.addFlags\\(\\s*Intent\\.FLAG_ACTIVITY_CLEAR_TOP\\s*\\|\\s*Intent\\.FLAG_ACTIVITY_SINGLE_TOP\\s*\\)")
                        .matcher(login).find());
        assertTrue("the route extras must only count in our own task (exported launcher)",
                login.contains("!isTaskRoot() && inOwnTask()"));
        assertTrue("a token with no stored user must not count as a login",
                login.contains("if (!accessToken.equals(\"\") && !hasStoredUser()) accessToken = \"\";"));
        assertTrue("login must record whether the dashboard was on display",
                login.contains("ActifitApplication.lastResumed == MainActivity.class"));
        // TaskInfo.taskId is API 29: minSdk 28 needs persistentId (a NoSuchFieldError otherwise)
        assertTrue("inOwnTask must not read taskId unguarded on Android 9",
                login.contains("Build.VERSION_CODES.Q ? info.taskId : info.persistentId"));
        assertTrue("withRoute must carry the notification url through signup", login.contains("next.putExtra(\"url\", url)"));
    }

    @Test
    public void reusedDashboardOpensTheNotificationLink() throws Exception {
        Matcher m = Pattern.compile("void\\s+onNewIntent\\s*\\(\\s*Intent\\s+intent\\s*\\)\\s*\\{([^}]*)\\}")
                .matcher(source("MainActivity.java"));
        assertTrue("MainActivity.onNewIntent not found", m.find());
        assertTrue("onNewIntent must keep the new intent", m.group(1).contains("setIntent(intent)"));
        assertTrue("onNewIntent must open the notification target", m.group(1).contains("openNotificationTarget(intent)"));
        assertTrue("a recreated dashboard must not reopen the launch url",
                source("MainActivity.java").contains("if (savedInstanceState == null) openNotificationTarget(getIntent());"));
    }

    @Test
    public void signOutPutsAFreshDashboardUnderLogin() throws Exception {
        String settings = source("SettingsActivity.java");
        assertTrue("sign-out must start [fresh dashboard, login] together",
                Pattern.compile("new\\s+Intent\\([^;]*MainActivity\\.class\\)\\s*\\.addFlags\\(\\s*Intent\\.FLAG_ACTIVITY_NEW_TASK\\s*\\|\\s*Intent\\.FLAG_ACTIVITY_CLEAR_TASK\\s*\\)[\\s\\S]{0,400}startActivities\\(\\s*new\\s+Intent\\[\\]\\s*\\{\\s*dashboard\\s*,\\s*intent\\s*\\}\\s*\\)")
                        .matcher(settings).find());
    }

    private static String source(String name) throws Exception {
        File f = new File(mainDir(), "java/io/actifit/fitnesstracker/actifitfitnesstracker/" + name);
        assertTrue(f + " not found", f.isFile());
        return DialogConsistencyTest.stripComments(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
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
