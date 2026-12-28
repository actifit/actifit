package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Anything built into the APK is public, and Google suspended the Gemini project after the
 * key in BuildConfig was harvested from the app. No Google API key may sit in BuildConfig or
 * in the app's resources (local, gitignored files included: release builds are made from
 * them). Firebase's keys come from google-services.json at build time and are not checked.
 */
public class NoApiKeysInAppTest {

    /** Google API keys, and Hive private keys (WIF: 51 base58 chars starting 5H/5J/5K). */
    private static final Pattern KEY = Pattern.compile("AIza[0-9A-Za-z_\\-]{35}|AQ\\.A[0-9A-Za-z_\\-]{40,}"
            + "|5[HJK][1-9A-HJ-NP-Za-km-z]{49}(?![1-9A-HJ-NP-Za-km-z])");

    @Test
    public void buildConfigHoldsNoApiKey() throws Exception {
        List<String> bad = new ArrayList<>();
        for (Field f : BuildConfig.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == String.class) {
                Object v = f.get(null);
                if (v != null && KEY.matcher(v.toString()).find()) bad.add(f.getName());
            }
        }
        assertTrue("API key in BuildConfig: " + bad + " - call it through the bot instead", bad.isEmpty());
    }

    /** Catches the wiring itself, on machines (CI) whose local.properties holds no key. */
    @Test
    public void buildGradleWiresNoKeyIntoTheApp() throws Exception {
        File gradle = new File("build.gradle");
        if (!new File("src/main").isDirectory()) gradle = new File("app/build.gradle");
        String s = new String(Files.readAllBytes(gradle.toPath()), StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("(?i)(buildConfigField|resValue)[^\\n]*(key|secret|token)").matcher(s);
        assertFalse("build.gradle puts a key into the app: " + (m.find() ? m.group() : ""), m.reset().find());
    }

    @Test
    public void resourcesHoldNoApiKey() throws Exception {
        File res = new File("src/main/res");
        if (!res.isDirectory()) res = new File("app/src/main/res"); // run from the project root
        assertTrue("res folder not found from " + new File(".").getAbsolutePath(), res.isDirectory());
        List<String> bad = new ArrayList<>();
        scan(res, bad);
        // a key pasted into code or assets ships just the same
        scan(new File(res.getParentFile(), "java"), bad);
        scan(new File(res.getParentFile(), "assets"), bad);
        assertTrue("API key in resources: " + bad + " - call it through the bot instead", bad.isEmpty());
    }

    /**
     * Lint copies each flagged source line into lint-baseline.xml, which is committed: a
     * baseline made on a machine with the gitignored unofficial_strings.xml would publish its
     * secret values. Strip those entries after updateLintBaseline (they are only warnings).
     */
    @Test
    public void lintBaselineQuotesNoGitignoredSecrets() throws Exception {
        File baseline = new File("lint-baseline.xml");
        if (!new File("src/main").isDirectory()) baseline = new File("app/lint-baseline.xml");
        assertTrue("lint-baseline.xml not found", baseline.isFile());
        String s = new String(Files.readAllBytes(baseline.toPath()), StandardCharsets.UTF_8);
        assertFalse("lint-baseline.xml quotes unofficial_strings.xml - remove those issues",
                s.contains("unofficial_strings"));
        assertFalse("lint-baseline.xml holds a key", KEY.matcher(s).find());
    }

    private static void scan(File dir, List<String> bad) throws Exception {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) {
                scan(f, bad);
            } else if (f.getName().endsWith(".xml") || f.getName().endsWith(".json") || f.getName().endsWith(".java")) {
                String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
                if (KEY.matcher(s).find()) bad.add(f.getPath());
            }
        }
    }
}
