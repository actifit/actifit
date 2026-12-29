package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The release build stops on NewApi (#225), but lint skips code that says it knows better:
 * {@code @TargetApi} above minSdk, a NewApi/InlinedApi suppression (by name, AndroidLint-prefixed,
 * or "all"), or tools:targetApi on a view. Such code would crash older phones and still pass the
 * build, so it is refused here. Use an SDK_INT check instead. {@code @RequiresApi} is not refused:
 * lint checks its callers, but not when the caller is the framework (an override or callback), so
 * such a method still needs its own SDK_INT guard.
 * Duplicate layout ids are refused too: lint's release check does not stop on them (#228).
 */
public class LintGateTest {

    /** Build.VERSION_CODES names up to API 28 (P), our minSdk. */
    private static final Set<String> CODES_UP_TO_28 = new HashSet<>(Arrays.asList(
            "BASE", "BASE_1_1", "CUPCAKE", "DONUT", "ECLAIR", "ECLAIR_0_1", "ECLAIR_MR1", "FROYO",
            "GINGERBREAD", "GINGERBREAD_MR1", "HONEYCOMB", "HONEYCOMB_MR1", "HONEYCOMB_MR2",
            "ICE_CREAM_SANDWICH", "ICE_CREAM_SANDWICH_MR1", "JELLY_BEAN", "JELLY_BEAN_MR1",
            "JELLY_BEAN_MR2", "KITKAT", "KITKAT_WATCH", "L", "LOLLIPOP", "LOLLIPOP_MR1", "M", "N",
            "N_MR1", "O", "O_MR1", "P"));

    private static final Pattern TARGET_API = Pattern.compile("@(?:android\\.annotation\\.)?TargetApi\\s*\\(([^)]*)\\)");
    private static final Pattern SUPPRESS = Pattern.compile("@(?:\\w+\\.)*Suppress\\w*\\s*\\(([^)]*)\\)");
    /**
     * The ids that switch NewApi off, matched case-insensitively as lint does: its own, InlinedApi,
     * the IDE's AndroidLint form, its category (Correctness), and "all".
     */
    private static final String API_ID = "(?<![\\w])(?i:(?:AndroidLint)?(?:NewApi|InlinedApi)|Correctness|all)(?![\\w])";
    private static final Pattern NOINSPECTION = Pattern.compile("//\\s*noinspection\\b[^\\n]*" + API_ID);
    private static final Pattern API_IDS = Pattern.compile("\"" + API_ID + "\"");
    private static final Pattern TOOLS_IGNORE = Pattern.compile("tools:ignore\\s*=\\s*\"[^\"]*" + API_ID);
    private static final Pattern TOOLS_TARGET = Pattern.compile("<\\s*([\\w.]+)[^<>]*?tools:targetApi\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern LAYOUT_ID = Pattern.compile("android:id\\s*=\\s*\"@\\+id/(\\w+)\"");

    static File main() {
        File main = new File("src/main");
        return main.isDirectory() ? main : new File("app/src/main");
    }

    static int minSdk() throws IOException {
        File gradle = new File(main().getAbsoluteFile().getParentFile().getParentFile(), "build.gradle");
        Matcher m = Pattern.compile("minSdk(?:Version)?\\s*=?\\s*(\\d+)").matcher(read(gradle));
        assertTrue("minSdk not found in " + gradle, m.find());
        return Integer.parseInt(m.group(1));
    }

    static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    static boolean aboveMinSdk(String level, int minSdk) {
        String v = level.trim().replaceFirst("^(?:value\\s*=\\s*)?(?:android\\.os\\.)?(?:Build\\.)?(?:VERSION_CODES\\.)?", "");
        if (v.matches("\\d+")) return Integer.parseInt(v) > minSdk;
        v = v.toUpperCase(java.util.Locale.ROOT); // tools:targetApi also takes "lollipop"
        // a name newer than P (or anything unrecognized) counts as above: minSdk 28 is P
        return minSdk < 28 || !CODES_UP_TO_28.contains(v);
    }

    /** What in this Java source switches the NewApi check off. */
    static List<String> javaBypasses(String source, int minSdk) {
        List<String> found = new ArrayList<>();
        Matcher n = NOINSPECTION.matcher(source);
        while (n.find()) found.add(n.group().trim());
        String code = DialogConsistencyTest.stripComments(source);
        Matcher t = TARGET_API.matcher(code);
        while (t.find()) if (aboveMinSdk(t.group(1), minSdk)) found.add(t.group());
        Matcher s = SUPPRESS.matcher(code);
        while (s.find()) if (API_IDS.matcher(s.group(1)).find()) found.add(s.group());
        return found;
    }

    /** What in this resource file switches the NewApi check off. */
    static List<String> xmlBypasses(String xml, int minSdk) {
        List<String> found = new ArrayList<>();
        String code = xml.replaceAll("(?s)<!--.*?-->", "");
        Matcher i = TOOLS_IGNORE.matcher(code);
        while (i.find()) found.add(i.group());
        Matcher t = TOOLS_TARGET.matcher(code);
        // on a style <item> it only marks an attribute older Android ignores; on a view it hides
        // a class that does not exist there
        while (t.find()) if (!t.group(1).equals("item") && aboveMinSdk(t.group(2), minSdk)) found.add(t.group());
        return found;
    }

    static List<String> duplicateIds(String xml) {
        List<String> dups = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Matcher m = LAYOUT_ID.matcher(xml.replaceAll("(?s)<!--.*?-->", ""));
        while (m.find()) if (!seen.add(m.group(1))) dups.add(m.group(1));
        return dups;
    }

    static List<File> files(File dir, String suffix) {
        List<File> out = new ArrayList<>();
        File[] list = dir.listFiles();
        if (list == null) return out;
        for (File f : list) {
            if (f.isDirectory()) out.addAll(files(f, suffix));
            else if (f.getName().endsWith(suffix)) out.add(f);
        }
        return out;
    }

    @Test
    public void nothingSwitchesOffTheApiCheck() throws Exception {
        int minSdk = minSdk();
        List<String> bad = new ArrayList<>();
        List<File> java = files(new File(main(), "java"), ".java");
        assertTrue("no sources found", java.size() > 50);
        for (File f : java) for (String b : javaBypasses(read(f), minSdk)) bad.add(f.getName() + ": " + b);
        List<File> res = files(new File(main(), "res"), ".xml");
        res.add(new File(main(), "AndroidManifest.xml"));
        for (File f : res) for (String b : xmlBypasses(read(f), minSdk)) bad.add(f.getName() + ": " + b);
        assertTrue("these hide an API newer than minSdk " + minSdk + " from the release lint gate;"
                + " use an SDK_INT check instead: " + bad, bad.isEmpty());
    }

    @Test
    public void theBypassScanCatchesEachForm() {
        // the forms lint honours, so a quiet scan above means none are present, not a blind regex
        assertEquals(1, javaBypasses("@TargetApi(31) void a() {}", 28).size());
        assertEquals(1, javaBypasses("@TargetApi(Build.VERSION_CODES.S) void a() {}", 28).size());
        assertEquals(1, javaBypasses("@android.annotation.TargetApi(value = android.os.Build.VERSION_CODES.Q) void a() {}", 28).size());
        assertEquals(1, javaBypasses("@SuppressLint(\"NewApi\") void a() {}", 28).size());
        assertEquals(1, javaBypasses("@SuppressLint({\"WrongConstant\", \"InlinedApi\"}) void a() {}", 28).size());
        assertEquals(1, javaBypasses("@SuppressWarnings(\"NewApi\") void a() {}", 28).size());
        assertEquals(1, javaBypasses("//noinspection NewApi\nx.longValueExact();", 28).size());
        assertEquals(1, xmlBypasses("<View tools:ignore=\"HardcodedText,NewApi\" />", 28).size());
        assertEquals(1, xmlBypasses("<android.widget.Foo tools:targetApi=\"31\" />", 28).size());
        assertEquals(1, javaBypasses("@SuppressLint(\"all\") void a() {}", 28).size());
        assertEquals(1, javaBypasses("@SuppressWarnings(\"AndroidLintNewApi\") void a() {}", 28).size());
        assertEquals(1, javaBypasses("//noinspection AndroidLintNewApi\nx();", 28).size());
        assertEquals(1, javaBypasses("//noinspection all\nx();", 28).size());
        assertEquals(1, javaBypasses("//noinspection ALL\nx();", 28).size());
        assertEquals(1, javaBypasses("@SuppressLint(\"ALL\") void a() {}", 28).size());
        assertEquals(1, javaBypasses("@SuppressLint(\"newapi\") void a() {}", 28).size());
        assertEquals(1, javaBypasses("@SuppressLint(\"Correctness\") void a() {}", 28).size());
        assertEquals(1, xmlBypasses("<View tools:ignore=\"Correctness\" />", 28).size());
        // code after a "/*" in a string is still scanned
        assertEquals(1, javaBypasses("String t = \"video/*\"; @SuppressLint(\"NewApi\") void a() {}", 28).size());
        assertEquals(1, xmlBypasses("<View tools:ignore=\"all\" />", 28).size());
        assertEquals(1, xmlBypasses("<View tools:ignore=\"UnusedAttribute, AndroidLintInlinedApi\" />", 28).size());
        // what is fine: levels at or below minSdk, guarded @RequiresApi, unrelated suppressions,
        // a style item, and commented-out code
        assertEquals(0, javaBypasses("@TargetApi(23) @TargetApi(Build.VERSION_CODES.N) @TargetApi(28) void a() {}", 28).size());
        assertEquals(0, javaBypasses("@RequiresApi(api = 31) @SuppressLint(\"SetTextI18n\") void a() {}", 28).size());
        assertEquals(0, javaBypasses("// @TargetApi(31)\n/* @SuppressLint(\"NewApi\") */ void a() {}", 28).size());
        assertEquals(0, xmlBypasses("<item name=\"android:x\" tools:targetApi=\"31\">y</item>", 28).size());
        assertEquals(0, xmlBypasses("<View tools:targetApi=\"lollipop\" />", 28).size());
        assertEquals(0, javaBypasses("@SuppressLint({\"SmallSp\", \"WrongCall\"}) @SuppressWarnings(\"unchecked\") void a() {}", 28).size());
        assertEquals(0, xmlBypasses("<View tools:ignore=\"ContentDescription,SmallSp\" />", 28).size());
        assertEquals(0, xmlBypasses("<!-- <View tools:ignore=\"NewApi\" /> -->", 28).size());
    }

    @Test
    public void noLayoutDeclaresAnIdTwice() throws Exception {
        List<String> bad = new ArrayList<>();
        List<File> layouts = new ArrayList<>();
        File[] dirs = new File(main(), "res").listFiles((d, n) -> n.startsWith("layout"));
        assertTrue("no layout folders", dirs != null && dirs.length > 0);
        for (File d : dirs) layouts.addAll(files(d, ".xml"));
        for (File f : layouts) {
            List<String> dups = duplicateIds(read(f));
            if (!dups.isEmpty()) bad.add(f.getParentFile().getName() + "/" + f.getName() + " " + dups);
        }
        // findViewById returns the first match, so code meant for the second one silently misses it
        assertTrue("duplicate @+id in: " + bad, bad.isEmpty());
        assertEquals(Arrays.asList("a"), duplicateIds("<A android:id=\"@+id/a\"/><B android:id=\"@+id/a\"/>"));
        assertEquals(0, duplicateIds("<A android:id=\"@+id/a\"/><!-- <B android:id=\"@+id/a\"/> -->").size());
    }
}
