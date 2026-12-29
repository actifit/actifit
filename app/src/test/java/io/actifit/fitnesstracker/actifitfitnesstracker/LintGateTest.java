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
 * instead. {@code @RequiresApi} above minSdk is refused too: lint then checks only the callers, and
 * on an override or callback (the IDE's "Add @RequiresApi" quick fix on onResume or onClick) the
 * caller is the framework, so nothing is checked at all.
 * A duplicate layout id is refused as well: lint stops on a new one, but updateLintBaseline
 * would absorb it, which is how #228's got in.
 * This is a text scan meant to stop the usual, well-meant ways of quieting the gate. It cannot
 * stop deliberate obfuscation (an id built from constants, a Gradle script that skips tasks by a
 * computed name): that is for code review.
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
    private static final Pattern TARGET_API = Pattern.compile(AT + "(?:TargetApi|RequiresApi)\\s*\\(([^)]*)\\)");
    private static final Pattern SUPPRESS = Pattern.compile(AT + "Suppress\\w*\\s*\\(([^)]*)\\)");
    private static final Pattern CHECKS_SDK = Pattern.compile(AT + "ChecksSdkIntAtLeast\\b");
    /** lint honours "noinspection" anywhere in a comment ("// see: noinspection NewApi", "/** noinspection"). */
    private static final Pattern NOINSPECTION = Pattern.compile("noinspection\\b[^\\n]*" + API_ID);
    /** An id anywhere in one string: lint also splits "SmallSp,NewApi". */
    private static final Pattern API_IDS = Pattern.compile("\"[^\"]*" + API_ID);
    // XML: either quote, and any prefix bound to the tools namespace
    private static final Pattern XML_IGNORE = Pattern.compile("\\w+:ignore\\s*=\\s*(?:\"[^\"]*|'[^']*)" + API_ID);
    // attributes before it are skipped whole, so a '>' inside one of their values does not end the tag
    private static final Pattern XML_TARGET = Pattern.compile("<\\s*([\\w.]+)(?:\\s+[\\w:.-]+\\s*=\\s*(?:\"[^\"]*\"|'[^']*'))*?"
            + "\\s+\\w+:targetApi\\s*=\\s*[\"']([^\"']*)[\"']");
    /** Any word starting with "lint" in a Gradle script, except the baseline's file name, or holding "vital". */
    private static final Pattern LINT_WORD = Pattern.compile("(?i)\\blint\\w*\\b(?!-baseline)|\\w*vital\\w*");
    private static final Pattern BASELINE_ID = Pattern.compile("(?i)\\bid\\s*=\\s*[\"'](NewApi|InlinedApi|DuplicateIds)[\"']");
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
        String v = level.trim().replaceFirst("^(?:(?:value|api)\\s*=\\s*)?(?:android\\.os\\.)?(?:Build\\.)?(?:VERSION_CODES\\.)?", "");
        if (v.matches("\\d+")) return Integer.parseInt(v) > minSdk;
        v = v.toUpperCase(java.util.Locale.ROOT); // tools:targetApi also takes "lollipop"
        // a name newer than P (or anything unrecognized) counts as above: minSdk 28 is P
        return minSdk < 28 || !CODES_UP_TO_28.contains(v);
    }

    /** What in this Java source switches the NewApi check off. */
    static List<String> javaBypasses(String source, int minSdk) {
        source = decodeUnicodeEscapes(source);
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

    /** javac reads \\u0022 as a quote before anything else, so the scan does too. */
    static String decodeUnicodeEscapes(String s) {
        Matcher m = Pattern.compile("\\\\u+([0-9a-fA-F]{4})").matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement(String.valueOf((char) Integer.parseInt(m.group(1), 16))));
        return m.appendTail(out).toString();
    }

    /** Numeric character references (&#78;ewApi) read as the characters lint sees. */
    static String decodeXmlEntities(String s) {
        Matcher m = Pattern.compile("&#(?:x([0-9a-fA-F]+)|(\\d+));").matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String ch;
            try {
                int c = m.group(1) != null ? Integer.parseInt(m.group(1), 16) : Integer.parseInt(m.group(2));
                ch = new String(Character.toChars(c));
            } catch (IllegalArgumentException e) { // NumberFormatException too: not a character lint reads either
                ch = m.group();
            }
            m.appendReplacement(out, Matcher.quoteReplacement(ch));
        }
        return m.appendTail(out).toString();
    }

    /**
     * What in this resource file switches the NewApi check off. In a values file a tools:targetApi
     * on an {@code <item>} can just mark a style attribute older Android ignores (styles.xml's
     * splash image), but not when its value is a newer framework resource (@android:color/
     * system_accent1_500, the dynamic-colour quick fix): that one still crashes old phones.
     * Elsewhere (a color selector item, a view) it always hides something.
     */
    static List<String> xmlBypasses(String xml, int minSdk, boolean valuesFile) {
        List<String> found = new ArrayList<>();
        String code = decodeXmlEntities(xml.replaceAll("(?s)<!--.*?-->", ""));
        Matcher i = XML_IGNORE.matcher(code);
        while (i.find()) found.add(i.group());
        Matcher t = XML_TARGET.matcher(code);
        while (t.find()) {
            if (!aboveMinSdk(t.group(2), minSdk)) continue;
            if (valuesFile && t.group(1).equals("item")) {
                int close = code.indexOf('<', t.end());
                String value = code.substring(t.end(), close < 0 ? code.length() : close);
                if (!value.contains("@android:") && !value.contains("?android:")) continue;
            }
            found.add(t.group());
        }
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
                // only a module's build output is skipped, not a source package named "build"
                boolean output = n.equals("build") && (new File(dir, "build.gradle").isFile() || new File(dir, "build.gradle.kts").isFile());
                if (!output && !n.startsWith(".")) out.addAll(files(f, suffix));
            } else if (f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(suffix.toLowerCase(java.util.Locale.ROOT))) {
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
            for (File f : res) for (String b : xmlBypasses(read(f), minSdk, f.getParentFile().getName().startsWith("values"))) bad.add(set.getName() + "/" + f.getName() + ": " + b);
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
        for (File f : files(root, "lint.xml")) if (f.getName().equalsIgnoreCase("lint.xml")) lintXml.add(f);
        assertTrue("a lint.xml can turn NewApi off for its folder: " + lintXml, lintXml.isEmpty());
        // the lint block below is the only lint setting in any build script: no android.lint.x,
        // lintOptions, lintConfig or lint task switched off, and no extra source folder
        List<File> scripts = files(root, ".gradle");
        scripts.addAll(files(root, ".gradle.kts"));
        List<String> lintWords = new ArrayList<>();
        for (File g : scripts) {
            String code = DialogConsistencyTest.stripComments(read(g));
            Matcher w = LINT_WORD.matcher(code);
            while (w.find()) lintWords.add(g.getParentFile().getName() + "/" + g.getName() + ": " + w.group());
            assertTrue(g.getName() + " adds a source folder", !code.contains("srcDir"));
        }
        assertEquals("lint is configured only in app/build.gradle's lint block",
                Arrays.asList(appDir().getName() + "/build.gradle: lint"), lintWords);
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
        Matcher m = BASELINE_ID.matcher(read(new File(appDir(), "lint-baseline.xml")));
        boolean listed = m.find();
        assertTrue("lint-baseline.xml lists a " + (listed ? m.group(1) : "") + " issue: fix it instead of baselining it", !listed);
        assertTrue(BASELINE_ID.matcher("<issue\n id = 'NewApi'").find());
        assertTrue(BASELINE_ID.matcher("<issue id=\"DuplicateIds\"").find());
    }

    @Test
    public void theBypassScanCatchesEachForm() {
        // the forms lint honours, so a quiet scan above means none are present, not a blind regex
        String[] java = {
                "@TargetApi(31) void a() {}",
                "@TargetApi(Build.VERSION_CODES.S) void a() {}",
                "@android.annotation.TargetApi(value = android.os.Build.VERSION_CODES.Q) void a() {}",
                "@ TargetApi(29) void a() {}",
                "@RequiresApi(31) @Override protected void onResume() {}",
                "@RequiresApi(api = Build.VERSION_CODES.S) public void onClick(View v) {}",
                "@androidx.annotation.RequiresApi(value = 30) void a() {}",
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
                "/** noinspection NewApi */ x();",
                "// see: noinspection NewApi\nx();",
                "static final String OPEN = \\u0022/*\\u0022; @SuppressLint(\"NewApi\") void a() {} String CLOSE = \"*/\";",
                "@SuppressLint(\"\\u004EewApi\") void a() {}",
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
        String[] xmlMore = {
                "<View tools:ignore=\"&#78;ewApi\" />",
                "<View android:contentDescription=\"a>b\" tools:targetApi=\"31\" />",
        };
        for (String x : xml) assertEquals(x, 1, xmlBypasses(x, 28, false).size());
        for (String x : xmlMore) assertEquals(x, 1, xmlBypasses(x, 28, false).size());
        // an <item> outside values (a color selector) is not a style attribute
        assertEquals(1, xmlBypasses("<item android:color=\"@android:color/system_accent1_500\" tools:targetApi=\"31\"/>", 28, false).size());
        // a style item whose value is a newer framework resource (the dynamic-colour quick fix)
        assertEquals(1, xmlBypasses("<item name=\"android:colorAccent\" tools:targetApi=\"31\">@android:color/system_accent1_500</item>", 28, true).size());
        assertEquals(1, xmlBypasses("<item name=\"colorPrimary\" tools:targetApi=\"s\">?android:attr/colorAccent</item>", 28, true).size());
        // an out-of-range character reference fails as a finding-free scan, not a crash
        assertEquals(0, xmlBypasses("<View android:text=\"&#99999999999;&#x110000;\" />", 28, false).size());
        assertTrue(LINT_WORD.matcher("tasks.matching { it.name.contains('Vital') }").find());
        assertTrue(!LINT_WORD.matcher("baseline = file('lint-baseline.xml')").find());
        // what is fine: levels at or below minSdk, unrelated suppressions,
        // a style item, and commented-out code
        assertEquals(0, javaBypasses("@TargetApi(23) @TargetApi(Build.VERSION_CODES.N) @TargetApi(28) void a() {}", 28).size());
        assertEquals(0, javaBypasses("@RequiresApi(api = 28) @SuppressLint(\"SetTextI18n\") void a() {}", 28).size());
        assertEquals(0, javaBypasses("// @TargetApi(31)\n/* @SuppressLint(\"NewApi\") */ void a() {}", 28).size());
        assertEquals(0, javaBypasses("@SuppressLint({\"SmallSp\", \"WrongCall\"}) @SuppressWarnings(\"unchecked\") void a() {}", 28).size());
        assertEquals(0, xmlBypasses("<item name=\"android:x\" tools:targetApi=\"31\">y</item>", 28, true).size());
        assertEquals(0, xmlBypasses("<View tools:targetApi=\"lollipop\" />", 28, false).size());
        assertEquals(0, xmlBypasses("<View tools:ignore=\"ContentDescription,SmallSp\" />", 28, false).size());
        assertEquals(0, xmlBypasses("<!-- <View tools:ignore=\"NewApi\" /> -->", 28, false).size());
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
