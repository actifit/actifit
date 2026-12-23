package io.actifit.fitnesstracker.actifitfitnesstracker;

import org.json.JSONObject;
import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.xml.parsers.DocumentBuilderFactory;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ArenaSpotlightQualityTest {

    /**
     * Same verdict as the bot's JS qualityCheck on every corpus line. The corpus
     * (src/test/resources/arena_spotlight_corpus.jsonl, {"t": text, "r": reason or ""}) was
     * scored by the website's copy of the check (identical to the bot's): the shared spec
     * cases, Android prefills in every locale, app strings in every locale, real wave/snap
     * replies and generated junk. Regenerate with scripts/arena_spotlight_corpus/ (see its README)
     * when the bot's check changes.
     */
    @Test
    public void matchesTheBotOnTheCorpus() throws Exception {
        InputStream in = getClass().getClassLoader().getResourceAsStream("arena_spotlight_corpus.jsonl");
        assertNotNull("corpus missing", in);
        int n = 0;
        List<String> bad = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            for (String line; (line = r.readLine()) != null; ) {
                if (line.isEmpty()) continue;
                JSONObject o = new JSONObject(line);
                String want = o.getString("r");
                String got = ArenaSpotlightQuality.reason(o.getString("t"));
                if (!want.equals(got == null ? "" : got)) bad.add("want '" + want + "' got '" + got + "': " + o.getString("t"));
                n++;
            }
        }
        assertTrue("corpus too small: " + n, n > 2000);
        assertEquals(n + " cases, mismatches: " + bad.subList(0, Math.min(10, bad.size())), 0, bad.size());
    }

    private static final String[] TITLES = {"14-Day Mobility Challenge", "Hold Strong", "Weekly Global Top-N", "Daily Focus Goal",
            "Eighty Character Official Arena Title For Testing The Prefill Head Limits Ok Yes", "Move More! Challenge",
            "Stretch. Breathe. Repeat"};

    /** The text the composer opens with must never qualify on its own, in any locale, alone or pasted twice. */
    @Test
    public void theUneditedPrefillNeverQualifies() throws Exception {
        int locales = 0;
        for (Map<String, String> s : localeStrings()) {
            locales++;
            for (String key : new String[]{"arena_share_head", "arena_share_head_session"}) {
                for (String title : TITLES) {
                    for (String detail : new String[]{"", "Plank Ladder (" + s.get("arena_level_standard") + ")",
                            "Wall Sit (" + s.get("arena_level_hard") + ")", "Hip Flow", "Hold Strong routine!",
                            "Hold Strong routine (" + s.get("arena_level_hard") + ")."}) {
                        String p = prefill(s, key, 3, 14, title, detail);
                        assertFalse(p, ArenaSpotlightQuality.passes(p));
                        assertFalse(p, ArenaSpotlightQuality.passes(p + "\n" + p));
                        assertEquals(p, ArenaSpotlightQuality.Hint.MORE, ArenaSpotlightQuality.hint(p));
                        assertEquals(p, ArenaSpotlightQuality.Hint.MORE, ArenaSpotlightQuality.hint(p, p, null));
                    }
                }
            }
        }
        assertEquals(13, locales);
    }

    /**
     * The bot keeps a routine detail over 60 chars or with . ! ? (it reads like the user's own
     * words), so that prefill can pass the bot by itself; the composer still asks for more.
     */
    @Test
    public void aLongOrPunctuatedRoutineDetailIsNotTheUsersOwnText() {
        String mine = "My core is finally getting stronger after these two weeks of planks.";
        for (String detail : new String[]{"Push It! Core Blast (Standard)",
                "Full Body Strength Builder With Planks And Wall Sits For Everyone (Hard)"}) {
            String p = ArenaShare.body("Day 3/14 of the Hold Strong \u2705", detail, "join me");
            assertEquals(p, ArenaSpotlightQuality.Hint.MORE, ArenaSpotlightQuality.hint(p, p, null));
            assertEquals(p, ArenaSpotlightQuality.Hint.MORE, ArenaSpotlightQuality.hint(p + "\n" + p, p, null));
            assertNull(p, ArenaSpotlightQuality.hint(p + " " + mine, p, null));
        }
    }

    /** As the bot: a detail that is a served routine's title (with "(level)") is prefill, whatever its punctuation. */
    @Test
    public void aServedRoutineTitleIsPrefillLikeTheBotsRoutineFiles() {
        java.util.List<String> titles = java.util.Arrays.asList("Push It! Core Blast", "\u00a1Empuja! N\u00facleo");
        String p = ArenaShare.body("Day 3/14 of the Hold Strong \u2705", "Push It! Core Blast (Standard)", "join me");
        assertNotNull(ArenaSpotlightQuality.reason(p, titles));
        // with a few words of the user's own: passes only while the detail counts as the user's text
        String es = ArenaShare.body("D\u00eda 3/14: Hold Strong \u2705", "\u00a1Empuja! N\u00facleo (F\u00e1cil).", "\u00fanete") + " Hoy me sent\u00ed bien";
        assertNull(ArenaSpotlightQuality.reason(es, null));
        assertNotNull(ArenaSpotlightQuality.reason(es, titles));
        // without the served title the bot's 60-char / punctuation rule keeps it: only the prefill guard catches it
        assertNull(ArenaSpotlightQuality.reason(p, null));
        assertNull(ArenaSpotlightQuality.reason(ArenaShare.body("Day 3/14 of the Hold Strong \u2705",
                "Push It! Core Blast. My plank went way longer today and I feel so much stronger now", "join me"), titles));
    }

    /** Android may format the day with the locale's digits (Arabic-Indic in ar). */
    @Test
    public void aPrefillWithArabicIndicDigitsIsStillThePrefill() {
        String p = ArenaShare.body("\u0627\u0644\u064a\u0648\u0645 \u0663/\u0661\u0664 \u0645\u0646 Hold Strong \u2705", "", "\u0627\u0646\u0636\u0645 \u0625\u0644\u064a\u0651");
        assertFalse(p, ArenaSpotlightQuality.passes(p));
        assertTrue(p, ArenaSpotlightQuality.passes(p + " My hips feel so much looser after this week, really enjoying it."));
    }

    /** A known routine title is prefill even with punctuation, so a few words after it are still too few. */
    @Test
    public void aKnownRoutineTitleWithPunctuationIsPrefill() {
        for (String detail : new String[]{"Hold Strong routine (Hard).", "Hold Strong routine!", "Hold Strong routine (Hard)\u2026"}) {
            String p = ArenaShare.body("Day 3/14 of the Hold Strong \u2705", detail, "join me") + " Felt good again today";
            assertNotNull(p, ArenaSpotlightQuality.reason(p));
        }
    }

    /**
     * Daily Hops (actifit-bot #293): every title the bot pins is known here too, so with no served
     * titles (routine not loaded) a punctuated Daily Hops detail is still prefill, not the user's text.
     */
    @Test
    public void everyDailyHopsTitleIsAKnownRoutineTitle() {
        for (String title : new String[]{
                "Daily Hops routine",
                "Daily Hops Routine",
                "Daily Hops rutini",
                "Daily Hops \u0930\u0942\u091f\u0940\u0928",
                "Daily Hops \u30eb\u30fc\u30c6\u30a3\u30f3",
                "Daily Hops \u7ec3\u4e60",
                "Daily Hops \ub8e8\ud2f4",
                "Daily Hops-routine",
                "Rotina Daily Hops",
                "Routine Daily Hops",
                "Rutina Daily Hops",
                "Trening Daily Hops",
                "\u00ccl\u00e0n\u00e0 Daily Hops",
                "\u041a\u043e\u043c\u043f\u043b\u0435\u043a\u0441 Daily Hops",
                "\u0631\u0648\u062a\u064a\u0646 Daily Hops"}) {
            for (String detail : new String[]{title + "!", title + " (Hard)."}) {
                String p = ArenaShare.body("Day 3/28 of the Daily Hops \u2705", detail, "join me") + " Felt good again today";
                assertNotNull(p, ArenaSpotlightQuality.reason(p));
            }
        }
    }

    /** The bot strips "title + level" only for the level names it knows: every app label must be one. */
    @Test
    public void everyAppLevelLabelIsABotLevelName() throws Exception {
        java.util.Set<String> bot = new java.util.HashSet<>(java.util.Arrays.asList(ArenaSpotlightQuality.LEVEL_NAMES));
        for (Map<String, String> s : localeStrings())
            for (String k : new String[]{"arena_level_easy", "arena_level_standard", "arena_level_hard"})
                assertTrue(k + " = " + s.get(k), bot.contains(s.get(k)));
    }

    /** Title plus level in any order or separator is prefill; text of the user's own in the brackets is not. */
    @Test
    public void titlePlusLevelAnyFormIsPrefillButOwnTextIsNot() {
        String add = " Felt good again today";
        // punctuated or long: kept as the user's text by the 60-char / punctuation rule alone
        for (String detail : new String[]{"Hold Strong routine \u00b7 Hard!", "Hold Strong routine - Easy.",
                "Hard. Hold Strong routine", "\ud83d\udcaa\ud83d\udcaa\ud83d\udcaa Hold Strong routine (Standard)!!! \ud83d\udcaa\ud83d\udcaa\ud83d\udcaa"}) {
            String p = ArenaShare.body("Day 3/14 of the Hold Strong \u2705", detail, "join me") + add;
            assertNotNull(p, ArenaSpotlightQuality.reason(p));
        }
        String own = ArenaShare.body("Day 3/14 of the Hold Strong \u2705", "Hold Strong routine (my plank felt great today, longest hold yet)", "join me");
        assertNull(own, ArenaSpotlightQuality.reason(own));
    }

    @Test
    public void thePrefillPlusARealSentencePasses() throws Exception {
        String mine = "My hips feel so much looser after this week, really enjoying it.";
        for (Map<String, String> s : localeStrings()) {
            String p = prefill(s, "arena_share_head", 3, 14, "14-Day Mobility Challenge", "Hip Flow");
            assertTrue(p, ArenaSpotlightQuality.passes(p + " " + mine));
            assertTrue(p, ArenaSpotlightQuality.passes(mine + "\n" + p));
            assertNull(ArenaSpotlightQuality.hint(p + " " + mine));
        }
    }

    @Test
    public void hintsMapTheBotsReasons() {
        String p = "Day 3/14 of the Hold Strong \u2705 \u2014 join me: actifit.io/arena #actifit #actifitarena";
        assertNull(ArenaSpotlightQuality.hint("Planks felt much easier today, my core is finally getting stronger"));
        assertEquals(ArenaSpotlightQuality.Hint.MORE, ArenaSpotlightQuality.hint(""));
        assertEquals(ArenaSpotlightQuality.Hint.MORE, ArenaSpotlightQuality.hint(p));
        assertEquals(ArenaSpotlightQuality.Hint.MORE, ArenaSpotlightQuality.hint(p + " Felt good"));
        assertEquals(ArenaSpotlightQuality.Hint.MORE, ArenaSpotlightQuality.hint("Glad I made it this week"));
        assertEquals(ArenaSpotlightQuality.Hint.GENERIC, ArenaSpotlightQuality.hint(p + " Nice post, thanks for sharing, keep it up! Great work"));
        assertEquals(ArenaSpotlightQuality.Hint.GENERIC, ArenaSpotlightQuality.hint("great great great great great great great great"));
        assertEquals(ArenaSpotlightQuality.Hint.GENERIC, ArenaSpotlightQuality.hint("lorem ipsum dolor sit amet consectetur adipiscing elit sed do"));
        assertEquals(ArenaSpotlightQuality.Hint.REAL, ArenaSpotlightQuality.hint("asdf qwer zxcv hjkl uiop asdfgh qwerty zxcvb"));
        assertEquals(ArenaSpotlightQuality.Hint.REAL, ArenaSpotlightQuality.hint("baeiou teaoui miaeou souiea luoeai riaeou"));
        // too few real words (no vowels): the bot says "too few words", so it reads as "write more"
        assertEquals(ArenaSpotlightQuality.Hint.MORE, ArenaSpotlightQuality.hint("xkcd bcdf ghjkl mnpq rstvw xzbc dfgh brrr"));
    }

    private static String prefill(Map<String, String> s, String key, int day, int total, String title, String detail) {
        return ArenaShare.body(String.format(Locale.ROOT, s.get(key), day, total, title), detail, s.get("arena_share_join"));
    }

    /** arena_share_* and arena_level_* of every locale that has the share strings (values-pt-rBR does not). */
    private static List<Map<String, String>> localeStrings() throws Exception {
        File res = new File("src/main/res");
        if (!res.isDirectory()) res = new File("app/src/main/res");
        List<Map<String, String>> out = new ArrayList<>();
        File[] dirs = res.listFiles((d, name) -> name.startsWith("values"));
        assertNotNull(dirs);
        for (File dir : dirs) {
            File f = new File(dir, "strings.xml");
            if (!f.isFile()) continue;
            NodeList nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f).getElementsByTagName("string");
            Map<String, String> m = new HashMap<>();
            for (int i = 0; i < nodes.getLength(); i++) {
                Element e = (Element) nodes.item(i);
                String name = e.getAttribute("name");
                if (name.startsWith("arena_share_") || name.startsWith("arena_level_"))
                    m.put(name, e.getTextContent().replace("\\'", "'").replace("\\\"", "\""));
            }
            if (m.containsKey("arena_share_head")) {
                for (String k : new String[]{"arena_share_head_session", "arena_share_join", "arena_level_standard", "arena_level_hard"})
                    assertNotNull(dir.getName() + " lacks " + k, m.get(k));
                out.add(m);
            }
        }
        return out;
    }
}
