package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Every popup follows one look and one button rule (ActifitDialog):
 * the main action on the right, Close / Cancel left of it, a tertiary text link at the far left.
 */
public class DialogConsistencyTest {

    // ---- no dialog bypasses the shared helper ----

    private static final Pattern BYPASS = Pattern.compile(
            "new\\s+([\\w.]+\\.)?AlertDialog\\.Builder\\s*\\("
                    + "|new\\s+([\\w.]+\\.)?MaterialAlertDialogBuilder\\s*\\("
                    + "|new\\s+([\\w.]+\\.)?(AppCompat)?Dialog\\s*\\("
                    + "|import\\s+android\\.app\\.AlertDialog;"
                    + "|new\\s+(android\\.app\\.)?ProgressDialog\\s*\\("
                    + "|import\\s+android\\.app\\.ProgressDialog;");

    @Test
    public void everyDialogIsBuiltWithTheSharedHelper() throws Exception {
        List<File> files = javaSources();
        assertTrue("sources not found", !files.isEmpty());
        List<String> bad = new ArrayList<>();
        for (File f : files) {
            if (f.getName().equals("ActifitDialog.java") || f.getName().equals("ActifitProgressDialog.java")) continue;
            String code = stripComments(read(f));
            if (BYPASS.matcher(code).find()) bad.add(f.getName());
        }
        assertTrue("dialogs not built with ActifitDialog / ActifitProgressDialog: " + bad, bad.isEmpty());
    }

    /** Bottom sheets use the app's rounded sheet theme. */
    @Test
    public void bottomSheetsUseTheAppTheme() throws Exception {
        Pattern plain = Pattern.compile("new\\s+(com\\.google\\.android\\.material\\.bottomsheet\\.)?BottomSheetDialog\\s*\\(\\s*[\\w.]+\\s*\\)");
        List<String> bad = new ArrayList<>();
        for (File f : javaSources()) {
            if (plain.matcher(stripComments(read(f))).find()) bad.add(f.getName());
        }
        assertTrue("BottomSheetDialog without R.style.AppTheme_BottomSheet: " + bad, bad.isEmpty());
    }

    // ---- the popup strings exist in every language ----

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

    private static List<File> javaSources() {
        List<File> out = new ArrayList<>();
        collect(new File(mainDir(), "java"), out);
        return out;
    }

    private static void collect(File dir, List<File> out) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File k : kids) {
            if (k.isDirectory()) collect(k, out);
            else if (k.getName().endsWith(".java")) out.add(k);
        }
    }

    /**
     * Drops block and line comments that start outside a string or char literal: "https://" and
     * "video/*" stay code (a regex for block comments took "video/*" as one, hiding what followed).
     * Line breaks inside a block comment are kept.
     */
    static String stripComments(String code) {
        StringBuilder out = new StringBuilder(code.length() + 1);
        int n = code.length();
        for (int i = 0; i < n; i++) {
            char c = code.charAt(i);
            char next = i + 1 < n ? code.charAt(i + 1) : 0;
            if (c == '"' || c == '\'') {
                out.append(c);
                for (i++; i < n; i++) {
                    char d = code.charAt(i);
                    out.append(d);
                    if (d == '\\' && i + 1 < n) out.append(code.charAt(++i));
                    else if (d == c || d == '\n') break;
                }
            } else if (c == '/' && next == '/') {
                while (i + 1 < n && code.charAt(i + 1) != '\n') i++;
            } else if (c == '/' && next == '*') {
                int end = code.indexOf("*/", i + 2);
                int stop = end < 0 ? n : end + 2;
                for (int k = i; k < stop; k++) if (code.charAt(k) == '\n') out.append('\n');
                i = stop - 1;
            } else {
                out.append(c);
            }
        }
        return out.append('\n').toString();
    }

    @Test
    public void commentStripKeepsUrlsInStrings() {
        assertEquals("String u = \"https://actifit.io\"; \n", stripComments("String u = \"https://actifit.io\"; // note"));
        assertEquals("x();\n", stripComments("x();/* a */"));
        // a "/*" inside a string is not a comment: the code after it must stay visible
        assertEquals("t = \"video/*\"; a();\nb(); \n", stripComments("t = \"video/*\"; a();\nb(); // */"));
        assertEquals("c = '\"'; d(); \n", stripComments("c = '\"'; d(); // x"));
        assertEquals("e(\"\\\"//\");\n", stripComments("e(\"\\\"//\");"));
        assertEquals("f();\n\ng();\n", stripComments("f();/* a\n b */\ng();"));
    }
}
