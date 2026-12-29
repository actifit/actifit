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
 * {@code @TargetApi} above minSdk, a NewApi/InlinedApi suppression (by name in any case,
 * AndroidLint-prefixed, its Correctness category, or "all"), {@code @ChecksSdkIntAtLeast},
 * tools:targetApi on a view, a lint.xml or a changed lint block, or a baseline entry. Such code
 * would crash older phones and still pass the build, so it is refused here. Use an SDK_INT check
 * instead. {@code @RequiresApi} is not refused: lint checks its callers, but not when the caller
 * is the framework (an override or callback), so such a method still needs its own SDK_INT guard.
 * A duplicate layout id is refused as well: lint stops on a new one, but updateLintBaseline
 * would absorb it, which is how #228's got in.
 */
public class LintGateTest {

    /** Build.VERSION_CODES names up to API 28 (P), our minSdk. */
    private static final Set<String> CODES_UP_TO_28 = new HashSet<>(Arrays.asList(
            "BASE", "BASE_1_1", "CUPCAKE", "DONUT", "ECLAIR", "ECLAIR_0_1", "ECLAIR_MR1", "FROYO",
            "GINGERBREAD", "GINGERBREAD_MR1", "HONEYCOMB", "HONEYCOMB_MR1", "HONEYCOMB_MR2",
            "ICE_CREAM_SANDWICH", "ICE_CREAM_SANDWICH_MR1", "JELLY_BEAN", "JELLY_BEAN_MR1",
            "JELLY_BEAN_MR2", "KITKAT", "KITKAT_WATCH", "L", "LOLLIPOP", "LOLLIPOP_MR1", "M", "N",
            "N_MR1", "O", "O_MR1", "P"));

    /**
     * The ids that switch NewApi off, matched case-insensitively as lint does: its own, InlinedApi,
     * the IDE's AndroidLint form, its category (Correctness), and "all".
     */
    private static final String API_ID = "(?<![\\w])(?i:(?:AndroidLint)?(?:NewApi|InlinedApi)|Correctness|all)(?![\\w])";
    // Java allows spaces after '@' and around the dots of a qualified name
    private static final String AT = "@\\s*(?:\\w+\\s*\\.\\s*)*";
    private static final Pattern TARGET_API = Pattern.compile(AT + "TargetApi\\s*\\(([^)]*)\\)");
    private static final Pattern SUPPRESS = Pattern.compile(AT + "Suppress\\w*\\s*\\(([^)]*)\\)");
    private static final Pattern CHECKS_SDK = Pattern.compile(AT + "ChecksSdkIntAtLeast\\b");
    private static final Pattern NOINSPECTION = Pattern.compile("(?://|/\\*)\\s*noinspection\\b[^\\n]*" + API_ID);
    /** An id anywhere in one string: lint also splits "SmallSp,NewApi". */
    private static final Pattern API_IDS = Pattern.compile("\"[^\"]*" + API_ID);
    // XML: either quote, and any prefix bound to the tools namespace
    private static final Pattern XML_IGNORE = Pattern.compile("\\w+:ignore\\s*=\\s*(?:\"[^\"]*|'[^']*)" + API_ID);
    private static final Pattern XML_TARGET = Pattern.compile("<\\s*([\\w.]+)[^<>]*?\\w+:targetApi\\s*=\\s*[\"']([^\"']*)[\"']");
    private static final Pattern LAYOUT_ID = Pattern.compile("\\w+:id\\s*=\\s*[\"']@\\+id/(\\w+)[\"']");

    /** app/src */
    static File src() {
        File src = new File("src");
        return new File(src, "main").isDirectory() ? src : new File("app/src");
    }

    /** Every source set lint checks: all but the test ones. */
    static List<File> sourceSets() {
        List<File> sets = new ArrayList<>();
        File[] dirs = src().listFiles(File::isDirectory);
        if (dirs != null) for (File d : dirs) {
            if (!d.getName().equals("test") && !d.getName().equals("androidTest")) sets.add(d);
        }
        assertTrue("no main source set", sets.contains(new File(src(), "main")));
        return sets;
    }

    static File appDir() {
        return src().getAbsoluteFile().getParentFile();
    }

    static int minSdk() throws IOException {
        Matcher m = Pattern.compile("minSdk(?:Version)?\\s*=?\\s*(\\d+)").matcher(read(new File(appDir(), "build.gradle")));
        assertTrue("minSdk not found in app/build.gradle", m.find());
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
        // makes lint take a helper's word that the SDK was checked
        Matcher c = CHECKS_SDK.matcher(code);
        while (c.find()) found.add(c.group());
        return found;
    }

    /** What in this resource file switches the NewApi check off. */
    static List<String> xmlBypasses(String xml, int minSdk) {
        List<String> found = new ArrayList<>();
        String code = xml.replaceAll("(?s)<!--.*?-->", "");
        Matcher i = XML_IGNORE.matcher(code);
        while (i.find()) found.add(i.group());
        Matcher t = XML_TARGET.matcher(code);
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
            if (f.isDirectory()) {
                String n = f.getName();
                if (!n.equals("build") && !n.startsWith(".")) out.addAll(files(f, suffix));
            } else if (f.getName().endsWith(suffix)) {
                out.add(f);
            }
        }
        return out;
    }

    @Test
    public void nothingSwitchesOffTheApiCheck() throws Exception {
        int minSdk = minSdk();
        List<String> bad = new ArrayList<>();
        int javaCount = 0;
        for (File set : sourceSets()) {
            List<File> java = files(new File(set, "java"), ".java");
            javaCount += java.size();
            for (File f : java) for (String b : javaBypasses(read(f), minSdk)) bad.add(set.getName() + "/" + f.getName() + ": " + b);
            List<File> res = files(new File(set, "res"), ".xml");
            File manifest = new File(set, "AndroidManifest.xml");
            if (manifest.isFile()) res.add(manifest);
            for (File f : res) for (String b : xmlBypasses(read(f), minSdk)) bad.add(set.getName() + "/" + f.getName() + ": " + b);
        }
        assertTrue("no sources found", javaCount > 50);
        assertTrue("these hide an API newer than minSdk " + minSdk + " from the release lint gate;"
                + " use an SDK_INT check instead: " + bad, bad.isEmpty());
    }

    /** The gate's settings stay as they are, and nothing else configures lint. */
    @Test
    public void theLintGateConfigIsUnchanged() throws Exception {
        File root = appDir().getParentFile();
        List<File> lintXml = new ArrayList<>();
        for (File f : files(root, "lint.xml")) if (f.getName().equals("lint.xml")) lintXml.add(f);
        assertTrue("a lint.xml can turn NewApi off for its folder: " + lintXml, lintXml.isEmpty());
        for (File g : files(root, ".gradle")) {
            String code = DialogConsistencyTest.stripComments(read(g));
            assertTrue(g.getName() + " uses lintOptions/lintConfig",
                    !code.contains("lintOptions") && !code.contains("lintConfig"));
        }
        String gradle = DialogConsistencyTest.stripComments(read(new File(appDir(), "build.gradle")));
        Matcher m = Pattern.compile("(?m)^\\s*lint\\s*\\{([^{}]*)\\}").matcher(gradle);
        assertTrue("lint block not found in app/build.gradle", m.find());
        Set<String> settings = new HashSet<>();
        for (String line : m.group(1).split("\n")) if (!line.trim().isEmpty()) settings.add(line.trim());
        assertEquals("the release gate is pinned: a change here must be reviewed with this test",
                new HashSet<>(Arrays.asList("checkReleaseBuilds true", "fatal.add('NewApi')",
                        "baseline = file('lint-baseline.xml')")), settings);
        assertTrue("one lint block only", !m.find());
    }

    /** lint skips whatever the baseline lists: an entry there switches the gate off for it. */
    @Test
    public void theBaselineHidesNoApiOrDuplicateId() throws Exception {
        String s = read(new File(appDir(), "lint-baseline.xml"));
        for (String id : new String[]{"NewApi", "InlinedApi", "DuplicateIds"}) {
            assertTrue("lint-baseline.xml lists a " + id + " issue: fix it instead of baselining it",
                    !s.contains("id=\"" + id + "\""));
        }
    }

    @Test
    public void theBypassScanCatchesEachForm() {
        // the forms lint honours, so a quiet scan above means none are present, not a blind regex
        String[] java = {
                "@TargetApi(31) void a() {}",
                "@TargetApi(Build.VERSION_CODES.S) void a() {}",
                "@android.annotation.TargetApi(value = android.os.Build.VERSION_CODES.Q) void a() {}",
                "@ TargetApi(29) void a() {}",
                "@SuppressLint(\"NewApi\") void a() {}",
                "@SuppressLint({\"WrongConstant\", \"InlinedApi\"}) void a() {}",
                "@SuppressLint(\"SmallSp,NewApi\") void a() {}",
                "@SuppressWarnings(\"NewApi\") void a() {}",
                "@ SuppressLint(\"NewApi\") void a() {}",
                "@android.annotation.\n  SuppressLint(\"NewApi\") void a() {}",
                "@SuppressLint(\"all\") void a() {}",
                "@SuppressLint(\"ALL\") void a() {}",
                "@SuppressLint(\"newapi\") void a() {}",
                "@SuppressLint(\"Correctness\") void a() {}",
                "@SuppressWarnings(\"AndroidLintNewApi\") void a() {}",
                "//noinspection NewApi\nx.longValueExact();",
                "//noinspection AndroidLintNewApi\nx();",
                "//noinspection all\nx();",
                "//noinspection ALL\nx();",
                "/* noinspection NewApi */ x();",
                "@ChecksSdkIntAtLeast(api = 29) static boolean ok() { return true; }",
                // code after a "/*" in a string is still scanned
                "String t = \"video/*\"; @SuppressLint(\"NewApi\") void a() {}",
        };
        for (String j : java) assertEquals(j, 1, javaBypasses(j, 28).size());
        String[] xml = {
                "<View tools:ignore=\"HardcodedText,NewApi\" />",
                "<View tools:ignore='NewApi' />",
                "<View t:ignore=\"NewApi\" />",
                "<View tools:ignore=\"Correctness\" />",
                "<View tools:ignore=\"all\" />",
                "<View tools:ignore=\"UnusedAttribute, AndroidLintInlinedApi\" />",
                "<android.widget.Foo tools:targetApi=\"31\" />",
                "<android.widget.Foo tools:targetApi='31' />",
                "<android.widget.Foo t:targetApi=\"S\" />",
        };
        for (String x : xml) assertEquals(x, 1, xmlBypasses(x, 28).size());
        // what is fine: levels at or below minSdk, guarded @RequiresApi, unrelated suppressions,
        // a style item, and commented-out code
        assertEquals(0, javaBypasses("@TargetApi(23) @TargetApi(Build.VERSION_CODES.N) @TargetApi(28) void a() {}", 28).size());
        assertEquals(0, javaBypasses("@RequiresApi(api = 31) @SuppressLint(\"SetTextI18n\") void a() {}", 28).size());
        assertEquals(0, javaBypasses("// @TargetApi(31)\n/* @SuppressLint(\"NewApi\") */ void a() {}", 28).size());
        assertEquals(0, javaBypasses("@SuppressLint({\"SmallSp\", \"WrongCall\"}) @SuppressWarnings(\"unchecked\") void a() {}", 28).size());
        assertEquals(0, xmlBypasses("<item name=\"android:x\" tools:targetApi=\"31\">y</item>", 28).size());
        assertEquals(0, xmlBypasses("<View tools:targetApi=\"lollipop\" />", 28).size());
        assertEquals(0, xmlBypasses("<View tools:ignore=\"ContentDescription,SmallSp\" />", 28).size());
        assertEquals(0, xmlBypasses("<!-- <View tools:ignore=\"NewApi\" /> -->", 28).size());
    }

    @Test
    public void noLayoutDeclaresAnIdTwice() throws Exception {
        List<String> bad = new ArrayList<>();
        int layouts = 0;
        for (File set : sourceSets()) {
            File[] dirs = new File(set, "res").listFiles((d, n) -> n.startsWith("layout"));
            if (dirs == null) continue;
            for (File d : dirs) for (File f : files(d, ".xml")) {
                layouts++;
                List<String> dups = duplicateIds(read(f));
                if (!dups.isEmpty()) bad.add(set.getName() + "/" + d.getName() + "/" + f.getName() + " " + dups);
            }
        }
        assertTrue("no layouts found", layouts > 10);
        // findViewById returns the first match, so code meant for the second one silently misses it
        assertTrue("duplicate @+id in: " + bad, bad.isEmpty());
        assertEquals(Arrays.asList("a"), duplicateIds("<A android:id=\"@+id/a\"/><B android:id=\"@+id/a\"/>"));
        assertEquals(Arrays.asList("a"), duplicateIds("<A android:id='@+id/a'/><B android:id=\"@+id/a\"/>"));
        assertEquals(0, duplicateIds("<A android:id=\"@+id/a\"/><!-- <B android:id=\"@+id/a\"/> -->").size());
    }
}
