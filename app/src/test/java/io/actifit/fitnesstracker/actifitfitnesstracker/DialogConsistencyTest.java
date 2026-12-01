package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.DialogInterface;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import io.actifit.fitnesstracker.actifitfitnesstracker.ActifitDialogButtons.Role;

/**
 * Every popup follows one look and one button rule (ActifitDialog / ActifitDialogButtons):
 * the main action on the right, Close / Cancel left of it, a tertiary text link at the far left.
 */
public class DialogConsistencyTest {

    // ---- the button rule ----

    @Test
    public void rolesMapToTheAlertDialogSlots() {
        assertEquals(DialogInterface.BUTTON_POSITIVE, ActifitDialogButtons.whichFor(Role.MAIN));
        assertEquals(DialogInterface.BUTTON_NEGATIVE, ActifitDialogButtons.whichFor(Role.CLOSE));
        assertEquals(DialogInterface.BUTTON_NEUTRAL, ActifitDialogButtons.whichFor(Role.TERTIARY));
        for (Role r : Role.values()) {
            assertEquals(r, ActifitDialogButtons.roleFor(ActifitDialogButtons.whichFor(r)));
        }
        assertNull(ActifitDialogButtons.roleFor(0));
    }

    @Test
    public void buttonsReadTertiaryThenCloseThenMain() {
        assertEquals(Arrays.asList(Role.TERTIARY, Role.CLOSE, Role.MAIN),
                ActifitDialogButtons.leftToRight(true, true, true));
        assertEquals(Arrays.asList(Role.CLOSE, Role.MAIN), ActifitDialogButtons.leftToRight(true, true, false));
        assertEquals(Arrays.asList(Role.TERTIARY, Role.CLOSE), ActifitDialogButtons.leftToRight(false, true, true));
        // a close-only dialog: Close alone, at the right edge
        assertEquals(Collections.singletonList(Role.CLOSE), ActifitDialogButtons.leftToRight(false, true, false));
    }

    // ---- no dialog bypasses the shared helper ----

    private static final Pattern BYPASS = Pattern.compile(
            "new\\s+(androidx\\.appcompat\\.app\\.)?AlertDialog\\.Builder\\s*\\("
                    + "|import\\s+android\\.app\\.AlertDialog;"
                    + "|new\\s+(android\\.app\\.)?ProgressDialog\\s*\\("
                    + "|import\\s+android\\.app\\.ProgressDialog;");

    @Test
    public void everyDialogIsBuiltWithTheSharedHelper() throws Exception {
        File dir = new File(mainDir(), "java/io/actifit/fitnesstracker/actifitfitnesstracker");
        File[] files = dir.listFiles((d, n) -> n.endsWith(".java"));
        assertTrue("sources not found in " + dir.getAbsolutePath(), files != null && files.length > 0);
        List<String> bad = new ArrayList<>();
        for (File f : files) {
            String code = stripComments(read(f));
            if (BYPASS.matcher(code).find()) bad.add(f.getName());
        }
        assertTrue("dialogs not built with ActifitDialog / ActifitProgressDialog: " + bad, bad.isEmpty());
    }

    /** Bottom sheets use the app's rounded sheet theme. */
    @Test
    public void bottomSheetsUseTheAppTheme() throws Exception {
        File dir = new File(mainDir(), "java/io/actifit/fitnesstracker/actifitfitnesstracker");
        Pattern plain = Pattern.compile("new\\s+(com\\.google\\.android\\.material\\.bottomsheet\\.)?BottomSheetDialog\\s*\\(\\s*[\\w.]+\\s*\\)");
        List<String> bad = new ArrayList<>();
        for (File f : dir.listFiles((d, n) -> n.endsWith(".java"))) {
            if (plain.matcher(stripComments(read(f))).find()) bad.add(f.getName());
        }
        assertTrue("BottomSheetDialog without R.style.AppTheme_BottomSheet: " + bad, bad.isEmpty());
    }

    // ---- the popup strings exist in every language, and strings.xml stays CRLF ----

    private static final String[] NEW_KEYS = {
            "dialog_title_success", "dialog_title_error", "dialog_title_confirm", "dialog_title_notice",
            "post_result_success_title", "post_result_error_title", "select_activity_type",
            "route_stop_title", "route_stop_message", "route_stop_save", "route_keep_going",
            "hc_permission_title", "hc_permission_message", "hc_permission_request", "hc_open_settings",
            "hc_open_settings_failed", "hc_not_now", "hc_features_limited", "hc_update_needed_title",
            "hc_app_required_title", "hc_update_needed_message", "hc_app_required_message",
            "hc_go_to_play_store"};

    @Test
    public void popupStringsAreTranslatedEverywhere() throws Exception {
        File res = new File(mainDir(), "res");
        File[] dirs = res.listFiles((d, n) -> n.startsWith("values") && new File(d, n + "/strings.xml").isFile());
        assertTrue(dirs != null && dirs.length >= 14);
        List<String> missing = new ArrayList<>();
        for (File d : dirs) {
            String xml = read(new File(d, "strings.xml"));
            for (String k : NEW_KEYS) {
                if (!xml.contains("<string name=\"" + k + "\">")) missing.add(d.getName() + ":" + k);
            }
        }
        assertTrue("missing popup strings: " + missing, missing.isEmpty());
    }

    @Test
    public void stringsFilesKeepCrlfLineEndings() throws Exception {
        File res = new File(mainDir(), "res");
        List<String> mixed = new ArrayList<>();
        for (File d : res.listFiles((dd, n) -> n.startsWith("values"))) {
            File f = new File(d, "strings.xml");
            if (!f.isFile()) continue;
            String s = read(f);
            int lf = 0, crlf = 0;
            for (int i = 0; i < s.length(); i++) {
                if (s.charAt(i) == '\n') {
                    lf++;
                    if (i > 0 && s.charAt(i - 1) == '\r') crlf++;
                }
            }
            if (lf != crlf) mixed.add(d.getName());
        }
        assertTrue("strings.xml with LF lines: " + mixed, mixed.isEmpty());
    }

    // ---- helpers ----

    private static File mainDir() {
        File main = new File("src/main");
        if (!main.isDirectory()) main = new File("app/src/main"); // run from the project root
        assertTrue("src/main not found from " + new File(".").getAbsolutePath(), main.isDirectory());
        return main;
    }

    private static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    /** Drops block and line comments (good enough for this check: no string holds them). */
    private static String stripComments(String code) {
        return code.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
    }
}
