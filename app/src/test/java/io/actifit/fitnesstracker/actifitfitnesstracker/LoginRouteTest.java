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
            for (boolean in : BOTH) for (boolean same : BOTH)
                assertEquals(c + " " + in + " " + same, Next.NEW_DASHBOARD_ON_TOP, LoginRoute.afterLogin(c, false, in, same));
    }

    @Test
    public void returnCallerGoesBackOnSkipAndOpensADashboardOnANewLogin() {
        // Arena, Skip or Back: back to the challenge
        for (boolean same : BOTH)
            assertEquals(Next.BACK, LoginRoute.afterLogin(Caller.RETURN, true, false, same));
        assertEquals(Next.BACK, LoginRoute.afterLogin(Caller.RETURN, true, true, true));
        // a new login: a dashboard on top, as before, so the account registers for push (its
        // onCreate sends the FCM token); going back to Arena would skip that until a restart
        assertEquals(Next.NEW_DASHBOARD_ON_TOP, LoginRoute.afterLogin(Caller.RETURN, true, true, false));
    }

    @Test
    public void dashboardCallerReplacesOnLoginAndGoesBackOnSkip() {
        for (boolean same : BOTH) {
            assertEquals(Next.FRESH_DASHBOARD, LoginRoute.afterLogin(Caller.DASHBOARD, true, true, same));
            assertEquals(Next.BACK, LoginRoute.afterLogin(Caller.DASHBOARD, true, false, same));
        }
    }

    @Test
    public void otherCallerNeverClosesAScreen() {
        // notification tap, same account: a dashboard on top, as before. Reusing the one underneath
        // was dropped: it could close a screen we cannot see (a Custom Tab, a post being written)
        for (boolean in : BOTH)
            assertEquals(Next.NEW_DASHBOARD_ON_TOP, LoginRoute.afterLogin(Caller.OTHER, true, in, true));
        // the account changed: the screens underneath belong to someone else
        for (boolean in : BOTH)
            assertEquals(Next.FRESH_DASHBOARD, LoginRoute.afterLogin(Caller.OTHER, true, in, false));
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
        assertTrue("the route extras must only count in our own task (exported launcher)",
                login.contains("!isTaskRoot() && inOwnTask()"));
        assertTrue("sameAccount must compare the stored user with the one at open",
                login.contains("hasStoredUser(), storedUser().equals(userAtOpen))"));
        assertTrue("withRoute must carry both route extras through signup",
                login.contains(".putExtra(EXTRA_FRESH_TASK, from.getBooleanExtra(EXTRA_FRESH_TASK, false))")
                        && login.contains(".putExtra(EXTRA_RETURN, from.getBooleanExtra(EXTRA_RETURN, false))"));
        assertTrue("a token with no stored user must not count as a login",
                login.contains("if (!accessToken.equals(\"\") && !hasStoredUser()) accessToken = \"\";"));
        assertTrue("no Next value may clear the screens above the dashboard",
                !login.contains("FLAG_ACTIVITY_CLEAR_TOP") && !login.contains("FLAG_ACTIVITY_REORDER_TO_FRONT"));
        // TaskInfo.taskId is API 29: minSdk 28 needs persistentId (a NoSuchFieldError otherwise)
        assertTrue("inOwnTask must not read taskId unguarded on Android 9",
                login.contains("Build.VERSION_CODES.Q ? info.taskId : info.persistentId"));
        assertTrue("withRoute must carry the notification url through signup", login.contains("next.putExtra(\"url\", url)"));
    }

    /** Without this line a new sign-in from Arena would look like the same account (#235). */
    @Test
    public void theAccountAtOpenIsNotedBeforeAnyLogin() throws Exception {
        String login = source("LoginActivity.java").replaceAll("\\s+", " ");
        int noted = login.indexOf("username = sharedPreferences.getString(\"actifitUser\", \"\");"
                + " pkey = sharedPreferences.getString(\"actifitPst\", \"\"); userAtOpen = username;");
        int firstLogin = login.indexOf("queryAPI(username, pkey, true)");
        assertTrue("noted when login opens", noted >= 0 && noted < firstLogin);
        assertEquals("and never changed after", 2, login.split("userAtOpen = ", -1).length - 1);
    }

    /** Rotating during a sign-in: the reply goes to the new screen, and only one dashboard opens (#233). */
    @Test
    public void aLoginAnswerGoesToTheScreenThatIsOpen() throws Exception {
        String login = source("LoginActivity.java").replaceAll("\\s+", " ");
        assertTrue("shared by the old and the new screen",
                login.contains("private static WeakReference<LoginActivity> open ="));
        assertEquals("opened, or come back to", 2, login.split("open = new WeakReference<>\\(this\\);", -1).length - 1);
        assertEquals("success and error", 2, login.split("loginAnswered\\(firstLoad\\);", -1).length - 1);
        assertTrue(login.contains("if (!isFinishing() && !isDestroyed()) return this; LoginActivity now = open.get();"
                + " return now == null || now.isFinishing() || now.isDestroyed() || now.taskId != taskId ? null : now;"));
        assertTrue(login.contains("if (now == this) { assessLogin(awaited == 0, firstLoad); }"
                + " else if (now != null && (!firstLoad || !accessToken.isEmpty())) {"));
        assertTrue(login.contains("now.assessLogin(!firstLoad, false);"));
        assertTrue(login.contains("private void proceedMain() { if (isFinishing()) return;"));
    }

    @Test
    public void aSecondTapInArenaDoesNotOpenLoginTwice() throws Exception {
        assertTrue(source("ArenaChallengeActivity.java").replaceAll("\\s+", " ").contains(
                "putExtra(LoginActivity.EXTRA_RETURN, true) .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)"));
        assertEquals("opened in one place only", 2,
                source("ArenaChallengeActivity.java").split("LoginActivity\\.class", -1).length);
    }

    @Test
    public void theAvatarLabelNamesTheUser() throws Exception {
        assertTrue(source("MainActivity.java").replaceAll("\\s+", " ").contains(
                "getString(R.string.header_avatar_label, getString(R.string.profile), shownUser)"));
    }

    /** Skip or Back during a sign-in, or a newer one: its late answer must not change the account. */
    @Test
    public void aLateAnswerDoesNotSwitchTheAccount() throws Exception {
        String login = source("LoginActivity.java").replaceAll("\\s+", " ");
        assertTrue(login.contains("final int typed = firstLoad ? 0 : ++typedLogins; if (!firstLoad) awaited = typed;"));
        assertTrue(login.contains("private static int typedLogins = 0; private static int awaited = 0;"));
        assertTrue(login.contains("taskId = getTaskId();"));
        assertTrue(login.contains("return storedUser().equals(user) && getSharedPreferences(\"actifitSets\","
                + " MODE_PRIVATE).getString(\"actifitPst\", \"\").equals(key);"));
        assertEquals("success and error", 2,
                login.split("if \\(!firstLoad && !isAwaited\\(typed\\)\\) return;", -1).length - 1);
        assertTrue("decided before anything is stored", login.indexOf("!isAwaited(typed)) return;")
                < login.indexOf("accessToken = response.getString("));
        assertTrue(login.contains("if (typed != awaited) return false; awaited = 0; return true;"));
        assertTrue("Skip and Back give it up", login.contains("public void finish() { awaited = 0; super.finish(); }"));
        assertTrue("an automatic login only renews the account still stored, and never beats a typed one",
                login.contains("if (response.has(\"success\")"
                        + " && (!firstLoad || (awaited == 0 && isStored(userParam, pstKeyParam)))) {"));
        assertTrue("a late age refusal doesn't sign out another account", login.contains(
                "if (!firstLoad && !isAwaited(typed)) return; if (firstLoad ?"
                        + " AgeGate.blockIfRestricted(this, userParam, error) : AgeGate.blockIfRestricted(this, error)) {"));
    }

    @Test
    public void recreatedDashboardDoesNotReopenTheLaunchUrl() throws Exception {
        assertTrue("after process death the system restores the original intent, whose url was opened",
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
