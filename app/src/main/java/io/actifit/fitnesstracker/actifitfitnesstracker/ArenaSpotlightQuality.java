package io.actifit.fitnesstracker.actifitfitnesstracker;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Whether a "Share your check-in" text would pass the Arena Spotlight bot's quality check,
 * so the composer only offers Post for a reply the bot would vote.
 *
 * A PORT of actifit-bot arena_spotlight.js qualityCheck (stripPrefill, GENERIC, LOREM,
 * KEYBOARD_ROWS, MASH_WORDS, DENSE, SYLLABIC, isMashWord, DEFAULTS.quality), the same as the
 * website's utils/arenaSpotlight.js. KEEP IN STEP with the bot: it is the judge, this copy
 * only stops a post it would refuse. ArenaSpotlightQualityTest checks it against the JS
 * verdicts in src/test/resources/arena_spotlight_corpus.jsonl.
 *
 * JS semantics are spelled out instead of left to the regex engine, because JVM (unit tests)
 * and Android's ICU-backed java.util.regex differ from JS and from each other: JS \s is
 * Unicode whitespace, JS \b (no u flag) uses ASCII word characters, and Script /
 * Extended_Pictographic are checked in code.
 */
public final class ArenaSpotlightQuality {
    private ArenaSpotlightQuality() {}

    // bot DEFAULTS.quality
    static final int MIN_LETTERS = 20;
    static final int MIN_WORDS = 5;
    static final int MIN_DENSE_CHARS = 12;
    static final int MIN_SYLLABIC_CHARS = 8;
    static final int MIN_DISTINCT_LETTERS = 8;
    static final double MIN_UNIQUE_WORD_RATIO = 0.5;
    static final double MIN_VOWEL_WORD_RATIO = 0.6;
    static final double MAX_MASH_WORD_RATIO = 0.2;
    static final double MAX_VOWEL_PAIR_RATIO = 0.45;
    static final double MIN_DISTINCT_PAIR_RATIO = 0.2;

    /** The bot's reasons. */
    private static final String TOO_SHORT = "too short";
    private static final String TOO_FEW_WORDS = "too few words";
    private static final String NO_CONTENT = "no content beyond prefill or generic comments";
    private static final String LOREM_IPSUM = "lorem ipsum";
    private static final String REPEATED_WORDS = "repeated words";

    /** Composer hints for a text the bot would refuse. */
    public enum Hint { MORE, GENERIC, REAL }

    private static final String WS_CHARS = "\\t\\n\\x0B\\f\\r \\u00a0\\u1680\\u2000-\\u200a\\u2028\\u2029\\u202f\\u205f\\u3000\\ufeff";
    private static final String WS = "[" + WS_CHARS + "]";
    private static final String NWS = "[^" + WS_CHARS + "]";
    private static final String W = "[A-Za-z0-9_]";
    private static final String B = "(?:(?<=" + W + ")(?!" + W + ")|(?<!" + W + ")(?=" + W + "))";

    private static final int CI = Pattern.CASE_INSENSITIVE;

    /**
     * ASCII-only case-insensitive text for a JS /i regex without the u flag. Android's ICU
     * regex has no ASCII-only CASE_INSENSITIVE, so there [a-z] would also match U+017F and U+212A.
     */
    private static String ci(String ascii) {
        StringBuilder sb = new StringBuilder();
        for (char ch : ascii.toCharArray()) {
            if (ch >= 'a' && ch <= 'z') sb.append('[').append(ch).append(Character.toUpperCase(ch)).append(']');
            else sb.append(ch);
        }
        return sb.toString();
    }
    private static final String HTTP = ci("http") + "[sS]?://";
    private static final Pattern PREFILL = Pattern.compile(
            "[^\\n\u2705.!?\u3002\uff01\uff1f]{0,100}?\\p{Nd}+" + WS + "*/" + WS + "*\\p{Nd}+[^\\n\u2705]{0,100}\u2705"
                    + "([^\\n\u2705\u2014]{0,200}?)" + WS + "*\u2014" + WS + "*[^\u2014\\n]{0,40}?:" + WS
                    + "*(?:https?://)?(?:www\\.)?actifit\\.io/arena/?(?:" + WS + "*#actifit(?:arena)?(?![\\p{L}\\p{N}_]))*",
            CI | Pattern.UNICODE_CASE);
    private static final Pattern PREFILL_TAIL = Pattern.compile(
            "\u2014" + WS + "*[^\u2014\\n]{0,40}?:" + WS + "*(?:" + HTTP + ")?(?:" + ci("www") + "\\.)?" + ci("actifit") + "\\."
                    + ci("io") + "/" + ci("arena") + "/?");
    private static final int PREFILL_MAX_DETAIL = 60;
    private static final Pattern DETAIL_PUNCT = Pattern.compile("[.!?\u3002\uff01\uff1f\u061f]");
    /**
     * Routine titles in every language, as the website's ROUTINE_TITLES (the bot reads them from
     * arena_routines/*.json title + i18n.*.title), and the level names the site and apps write
     * next to them (LEVEL_NAMES; every Android arena_level_* label is one). A prefill detail whose
     * letters and digits are exactly a title, or a title plus a level name (either order), is
     * prefill whatever its brackets, separator, punctuation, emoji or length; anything else there
     * is the user's text when longer than 60 chars or punctuated (the rule in stripPrefill), as in
     * the bot. Served routine titles are added on top: they come from the bot's routine files. KEEP IN STEP with actifit-bot knownRoutineTitle / LEVEL_NAMES.
     */
    private static final String[] ROUTINE_TITLES = {"Hold Strong routine",
            "\u0631\u0648\u062a\u064a\u0646 Hold Strong", "Hold Strong Routine", "Rutina Hold Strong", "Routine Hold Strong",
            "Hold Strong \u0930\u0942\u091f\u0940\u0928", "Hold Strong \u30eb\u30fc\u30c6\u30a3\u30f3",
            "Hold Strong \ub8e8\ud2f4", "Hold Strong-routine", "Trening Hold Strong", "Rotina Hold Strong",
            "\u041a\u043e\u043c\u043f\u043b\u0435\u043a\u0441 Hold Strong", "Hold Strong rutini",
            "\u00ccl\u00e0n\u00e0 Hold Strong", "Hold Strong \u7ec3\u4e60", "14-Day Mobility routine",
            // Daily Hops (def_hops_28d, actifit-bot #293)
            "Daily Hops routine", "Daily Hops Routine", "Daily Hops rutini",
            "Daily Hops \u0930\u0942\u091f\u0940\u0928", "Daily Hops \u30eb\u30fc\u30c6\u30a3\u30f3",
            "Daily Hops \u7ec3\u4e60", "Daily Hops \ub8e8\ud2f4", "Daily Hops-routine", "Rotina Daily Hops",
            "Routine Daily Hops", "Rutina Daily Hops", "Trening Daily Hops", "\u00ccl\u00e0n\u00e0 Daily Hops",
            "\u041a\u043e\u043c\u043f\u043b\u0435\u043a\u0441 Daily Hops",
            "\u0631\u0648\u062a\u064a\u0646 Daily Hops"};
    private static final Pattern NOT_LETTER_OR_DIGIT = Pattern.compile("[^\\p{L}\\p{N}]+");
    static final String[] LEVEL_NAMES = {
            "Easy", "Standard", "Hard", "\u0633\u0647\u0644", "\u0639\u0627\u062f\u064a", "\u0635\u0639\u0628",
            "Leicht", "Schwer", "F\u00e1cil", "Est\u00e1ndar", "Dif\u00edcil", "Facile", "Difficile", "\u0906\u0938\u093e\u0928",
            "\u0938\u093e\u092e\u093e\u0928\u094d\u092f", "\u0915\u0920\u093f\u0928", "\u3084\u3055\u3057\u3044",
            "\u6a19\u6e96", "\u304d\u3064\u3044", "\u0141atwy", "Standardowy", "Trudny", "Padr\u00e3o", "\u041b\u0451\u0433\u043a\u0438\u0439",
            "\u0421\u0442\u0430\u043d\u0434\u0430\u0440\u0442\u043d\u044b\u0439", "\u0421\u043b\u043e\u0436\u043d\u044b\u0439",
            "Kolay", "Standart", "Zor", "\u041b\u0435\u0433\u043a\u0438\u0439", "\u0421\u0442\u0430\u043d\u0434\u0430\u0440\u0442\u043d\u0438\u0439",
            "\u0421\u043a\u043b\u0430\u0434\u043d\u0438\u0439", "\u7b80\u5355", "\u6807\u51c6", "\u56f0\u96be",
            "\uc26c\uc6c0", "\ubcf4\ud1b5", "\uc5b4\ub824\uc6c0", "Makkelijk", "Standaard", "Zwaar", "Normal",
            "R\u1ecdr\u00f9n", "\u00c0\u00e1r\u00edn", "Le"};
    private static final List<String> LEVEL_KEYS = new ArrayList<>();
    private static final HashSet<String> ROUTINE_TITLE_KEYS = new HashSet<>();
    static {
        for (String l : LEVEL_NAMES) LEVEL_KEYS.add(titleKey(l));
        addTitleKeys(ROUTINE_TITLE_KEYS, java.util.Arrays.asList(ROUTINE_TITLES));
    }

    private static final Pattern TRIM = Pattern.compile("^" + WS + "+|" + WS + "+\\z");

    private static final Pattern MD_IMAGE = Pattern.compile("!\\[[^\\]]*\\]\\([^)]*\\)");
    private static final Pattern MD_LINK = Pattern.compile("\\[([^\\]]*)\\]\\([^)]*\\)");
    private static final Pattern URL = Pattern.compile(B + HTTP + NWS + "+");
    private static final Pattern DOMAIN = Pattern.compile(
            B + "(?:" + ci("www") + "\\.)?[a-zA-Z0-9-]+\\.(?:" + ci("io|com|net|org|blog|app|me|tv|co") + ")" + B + NWS + "*");
    private static final Pattern TAG = Pattern.compile("(^|" + WS + ")[@#][\\p{L}\\p{N}_.-]+");
    private static final Pattern LETTER_RUN = Pattern.compile("(\\p{L})\\1{2,}");

    private static final String[] GENERIC_WORDS = {"thanks for sharing", "congratulations", "keep it up", "keep going",
            "well done", "good job", "great work", "great job", "nice post", "great post", "thank you", "awesome", "amazing",
            "congrats", "my friend", "testing", "thanks", "buddy", "great", "hello", "nice", "good", "cool", "very", "test",
            "wow", "hey", "lol", "done", "hi", "gm", "gn", "ok", "yo"};
    private static final Pattern GENERIC = Pattern.compile(B + "(?:" + String.join("|", GENERIC_WORDS) + ")" + B);
    private static final Pattern LOREM = Pattern.compile(B + "lorem" + WS + "+ipsum" + B + "|" + B + "dolor" + WS + "+sit"
            + WS + "+amet" + B + "|" + B + "(?:consectetur|adipiscing|perspiciatis)" + B);
    private static final String[] KEYBOARD_ROWS = {"qwertyuiop", "asdfghjkl", "zxcvbnm",
            "\u0439\u0446\u0443\u043a\u0435\u043d\u0433\u0448\u0449\u0437\u0445\u044a",
            "\u0444\u044b\u0432\u0430\u043f\u0440\u043e\u043b\u0434\u0436\u044d",
            "\u044f\u0447\u0441\u043c\u0438\u0442\u044c\u0431\u044e"};
    private static final HashSet<String> MASH_WORDS = new HashSet<>(java.util.Arrays.asList("qwer", "asdf", "zxcv", "hjkl",
            "uiop", "sdfg", "dfgh", "fghj", "ghjk", "xcvb", "cvbn", "vbnm",
            "\u0439\u0446\u0443\u043a", "\u0444\u044b\u0432\u0430", "\u044f\u0447\u0441\u043c"));

    private static final Pattern LETTER = Pattern.compile("\\p{L}");
    private static final Pattern LETTER_CLUSTER = Pattern.compile("\\p{L}\\p{M}*");
    private static final Pattern WORD = Pattern.compile("\\p{L}[\\p{L}\\p{M}'\u2019-]*");
    private static final Pattern LATIN_WORD = Pattern.compile("[a-z'\u2019-]+");
    private static final Pattern VOWEL = Pattern.compile("[aeiouy]");
    private static final Pattern VOWEL_PAIR = Pattern.compile("[aeiouy]{2}");

    /** \p{Extended_Pictographic} plus skin tones, ZWJ and VS16, as inclusive code point ranges (from Node's Unicode data). */
    private static final int[] PICTOGRAPHIC = {
            0xA9, 0xA9, 0xAE, 0xAE, 0x200D, 0x200D, 0x203C, 0x203C,
            0x2049, 0x2049, 0x2122, 0x2122, 0x2139, 0x2139, 0x2194, 0x2199,
            0x21A9, 0x21AA, 0x231A, 0x231B, 0x2328, 0x2328, 0x23CF, 0x23CF,
            0x23E9, 0x23F3, 0x23F8, 0x23FA, 0x24C2, 0x24C2, 0x25AA, 0x25AB,
            0x25B6, 0x25B6, 0x25C0, 0x25C0, 0x25FB, 0x25FE, 0x2600, 0x2604,
            0x260E, 0x260E, 0x2611, 0x2611, 0x2614, 0x2615, 0x2618, 0x2618,
            0x261D, 0x261D, 0x2620, 0x2620, 0x2622, 0x2623, 0x2626, 0x2626,
            0x262A, 0x262A, 0x262E, 0x262F, 0x2638, 0x263A, 0x2640, 0x2640,
            0x2642, 0x2642, 0x2648, 0x2653, 0x265F, 0x2660, 0x2663, 0x2663,
            0x2665, 0x2666, 0x2668, 0x2668, 0x267B, 0x267B, 0x267E, 0x267F,
            0x2692, 0x2697, 0x2699, 0x2699, 0x269B, 0x269C, 0x26A0, 0x26A1,
            0x26A7, 0x26A7, 0x26AA, 0x26AB, 0x26B0, 0x26B1, 0x26BD, 0x26BE,
            0x26C4, 0x26C5, 0x26C8, 0x26C8, 0x26CE, 0x26CF, 0x26D1, 0x26D1,
            0x26D3, 0x26D4, 0x26E9, 0x26EA, 0x26F0, 0x26F5, 0x26F7, 0x26FA,
            0x26FD, 0x26FD, 0x2702, 0x2702, 0x2705, 0x2705, 0x2708, 0x270D,
            0x270F, 0x270F, 0x2712, 0x2712, 0x2714, 0x2714, 0x2716, 0x2716,
            0x271D, 0x271D, 0x2721, 0x2721, 0x2728, 0x2728, 0x2733, 0x2734,
            0x2744, 0x2744, 0x2747, 0x2747, 0x274C, 0x274C, 0x274E, 0x274E,
            0x2753, 0x2755, 0x2757, 0x2757, 0x2763, 0x2764, 0x2795, 0x2797,
            0x27A1, 0x27A1, 0x27B0, 0x27B0, 0x27BF, 0x27BF, 0x2934, 0x2935,
            0x2B05, 0x2B07, 0x2B1B, 0x2B1C, 0x2B50, 0x2B50, 0x2B55, 0x2B55,
            0x3030, 0x3030, 0x303D, 0x303D, 0x3297, 0x3297, 0x3299, 0x3299,
            0xFE0F, 0xFE0F, 0x1F004, 0x1F004, 0x1F02C, 0x1F02F, 0x1F094, 0x1F09F,
            0x1F0AF, 0x1F0B0, 0x1F0C0, 0x1F0C0, 0x1F0CF, 0x1F0D0, 0x1F0F6, 0x1F0FF,
            0x1F170, 0x1F171, 0x1F17E, 0x1F17F, 0x1F18E, 0x1F18E, 0x1F191, 0x1F19A,
            0x1F1AE, 0x1F1E5, 0x1F201, 0x1F20F, 0x1F21A, 0x1F21A, 0x1F22F, 0x1F22F,
            0x1F232, 0x1F23A, 0x1F23C, 0x1F23F, 0x1F249, 0x1F25F, 0x1F266, 0x1F321,
            0x1F324, 0x1F393, 0x1F396, 0x1F397, 0x1F399, 0x1F39B, 0x1F39E, 0x1F3F0,
            0x1F3F3, 0x1F3F5, 0x1F3F7, 0x1F4FD, 0x1F4FF, 0x1F53D, 0x1F549, 0x1F54E,
            0x1F550, 0x1F567, 0x1F56F, 0x1F570, 0x1F573, 0x1F57A, 0x1F587, 0x1F587,
            0x1F58A, 0x1F58D, 0x1F590, 0x1F590, 0x1F595, 0x1F596, 0x1F5A4, 0x1F5A5,
            0x1F5A8, 0x1F5A8, 0x1F5B1, 0x1F5B2, 0x1F5BC, 0x1F5BC, 0x1F5C2, 0x1F5C4,
            0x1F5D1, 0x1F5D3, 0x1F5DC, 0x1F5DE, 0x1F5E1, 0x1F5E1, 0x1F5E3, 0x1F5E3,
            0x1F5E8, 0x1F5E8, 0x1F5EF, 0x1F5EF, 0x1F5F3, 0x1F5F3, 0x1F5FA, 0x1F64F,
            0x1F680, 0x1F6C5, 0x1F6CB, 0x1F6D2, 0x1F6D5, 0x1F6E5, 0x1F6E9, 0x1F6E9,
            0x1F6EB, 0x1F6F0, 0x1F6F3, 0x1F6FF, 0x1F7DA, 0x1F7FF, 0x1F80C, 0x1F80F,
            0x1F848, 0x1F84F, 0x1F85A, 0x1F85F, 0x1F888, 0x1F88F, 0x1F8AE, 0x1F8AF,
            0x1F8BC, 0x1F8BF, 0x1F8C2, 0x1F8CF, 0x1F8D9, 0x1F8FF, 0x1F90C, 0x1F93A,
            0x1F93C, 0x1F945, 0x1F947, 0x1F9FF, 0x1FA58, 0x1FA5F, 0x1FA6E, 0x1FAFF,
            0x1FC00, 0x1FFFD
    };

    /** The bot's reason this text would be refused, or null when it passes. */
    public static String reason(String body) {
        return reason(body, null);
    }

    /**
     * As {@link #reason(String)}, also treating {@code titles} (the served routine's own titles,
     * which the bot knows from its routine files) as routine titles.
     */
    static String reason(String body, Collection<String> titles) {
        String text = stripPrefill(body == null ? "" : body, titleKeys(titles));
        text = MD_IMAGE.matcher(text).replaceAll(" ");
        text = MD_LINK.matcher(text).replaceAll("$1");
        text = URL.matcher(text).replaceAll(" ");
        text = DOMAIN.matcher(text).replaceAll(" ");
        text = TAG.matcher(text).replaceAll(" ");
        text = dropPictographic(text);
        text = LETTER_RUN.matcher(text).replaceAll("$1$1");
        text = text.toLowerCase(Locale.ROOT);

        if (LOREM.matcher(text).find()) return LOREM_IPSUM;
        if (count(LETTER, GENERIC.matcher(text).replaceAll(" ")) < 5) return NO_CONTENT;
        List<String> letters = all(LETTER_CLUSTER, text);
        List<String> words = new ArrayList<>();
        for (String w : all(WORD, text)) if (w.length() >= 2) words.add(w);
        int dense = 0, syllabic = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            Character.UnicodeScript s = Character.UnicodeScript.of(cp);
            boolean syl = s == Character.UnicodeScript.HANGUL || s == Character.UnicodeScript.HIRAGANA
                    || s == Character.UnicodeScript.KATAKANA;
            if (syl || s == Character.UnicodeScript.HAN || s == Character.UnicodeScript.THAI) dense++;
            if (syl) syllabic++;
            i += Character.charCount(cp);
        }
        if (dense > 0 && dense >= letters.size() / 2.0) {
            if ((dense - syllabic) / (double) MIN_DENSE_CHARS + syllabic / (double) MIN_SYLLABIC_CHARS < 1) return TOO_SHORT;
        } else {
            if (letters.size() < MIN_LETTERS) return TOO_SHORT;
            int real = 0;
            for (String w : words) if (!LATIN_WORD.matcher(w).matches() || VOWEL.matcher(w).find()) real++;
            if (real < MIN_WORDS) return TOO_FEW_WORDS;
        }
        if (new HashSet<>(letters).size() < MIN_DISTINCT_LETTERS) return "too few distinct letters";
        if (!words.isEmpty() && new HashSet<>(words).size() / (double) words.size() < MIN_UNIQUE_WORD_RATIO) return REPEATED_WORDS;
        int cyrillic = 0, cyrillicMash = 0;
        for (String w : words) if (isCyrillicWord(w)) { cyrillic++; if (isMashWord(w)) cyrillicMash++; }
        if (cyrillic > 0 && cyrillicMash / (double) cyrillic > MAX_MASH_WORD_RATIO) return "keyboard mash";
        List<String> latin = new ArrayList<>();
        for (String w : words) if (LATIN_WORD.matcher(w).matches()) latin.add(w);
        if (!latin.isEmpty()) {
            int vowelWords = 0, mash = 0;
            for (String w : latin) { if (VOWEL.matcher(w).find()) vowelWords++; if (isMashWord(w)) mash++; }
            if (vowelWords / (double) latin.size() < MIN_VOWEL_WORD_RATIO) return "no vowels";
            if (mash / (double) latin.size() > MAX_MASH_WORD_RATIO) return "keyboard mash";
            List<String> pairs = new ArrayList<>();
            for (String w : latin) {
                String l = w.replaceAll("[^a-z]", "");
                for (int k = 0; k + 1 < l.length(); k++) pairs.add(l.substring(k, k + 2));
            }
            if (pairs.size() >= 10) {
                int vowelPairs = 0;
                for (String p : pairs) if (VOWEL_PAIR.matcher(p).matches()) vowelPairs++;
                if (vowelPairs / (double) pairs.size() > MAX_VOWEL_PAIR_RATIO) return "implausible letters";
                if (new HashSet<>(pairs).size() / (double) pairs.size() < MIN_DISTINCT_PAIR_RATIO) return "implausible letters";
            }
        }
        return null;
    }

    public static boolean passes(String body) {
        return reason(body) == null;
    }

    /**
     * The composer's hint for {@code body}, which the app prefilled with {@code prefill}. The
     * user's own text must pass on its own too: the bot keeps a long or punctuated routine
     * detail of the prefill, so the untouched prefill could pass the bot's check by itself.
     */
    public static Hint hint(String body, String prefill, Collection<String> titles) {
        Hint h = hint(body, titles);
        if (h != null || prefill == null || prefill.trim().isEmpty() || body == null) return h;
        return hint(body.replace(prefill.trim(), " "), titles);
    }

    /**
     * The composer's hint, or null when the text passes. Not enough of the user's own words
     * (including the untouched prefill) is MORE; greetings, praise, lorem or repeats are
     * GENERIC; anything else (keyboard mash, no vowels...) is REAL.
     */
    public static Hint hint(String body) {
        return hint(body, (Collection<String>) null);
    }

    private static Hint hint(String body, Collection<String> titles) {
        HashSet<String> keys = titleKeys(titles);
        String r = reason(body, titles);
        if (r == null) return null;
        if (r.equals(TOO_SHORT) || r.equals(TOO_FEW_WORDS)) return Hint.MORE;
        if (r.equals(NO_CONTENT)) {
            // still typing: few letters of the user's own beyond the prefill is "write more"
            return count(LETTER, stripPrefill(body == null ? "" : body, keys)) < MIN_LETTERS ? Hint.MORE : Hint.GENERIC;
        }
        if (r.equals(LOREM_IPSUM) || r.equals(REPEATED_WORDS)) return Hint.GENERIC;
        return Hint.REAL;
    }

    static String stripPrefill(String text, HashSet<String> titleKeys) {
        Matcher m = PREFILL.matcher(text);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String detail = m.group(1);
            String d = TRIM.matcher(detail).replaceAll("");
            String rep = knownRoutineTitle(d, titleKeys) || d.length() <= PREFILL_MAX_DETAIL && !DETAIL_PUNCT.matcher(d).find() ? " " : " " + detail + " ";
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return PREFILL_TAIL.matcher(sb.toString()).replaceAll(" ");
    }

    private static String titleKey(String t) {
        String n = Normalizer.normalize(t == null ? "" : t, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return NOT_LETTER_OR_DIGIT.matcher(n).replaceAll("");
    }

    /** Each title's key, and the key of the title plus each level name, either order. */
    private static void addTitleKeys(HashSet<String> keys, Collection<String> titles) {
        for (String t : titles) {
            String k = titleKey(t);
            if (k.isEmpty()) continue;
            keys.add(k);
            for (String lk : LEVEL_KEYS) {
                keys.add(k + lk);
                keys.add(lk + k);
            }
        }
    }

    private static HashSet<String> titleKeys(Collection<String> titles) {
        if (titles == null || titles.isEmpty()) return ROUTINE_TITLE_KEYS;
        HashSet<String> keys = new HashSet<>(ROUTINE_TITLE_KEYS);
        addTitleKeys(keys, titles);
        return keys;
    }

    private static boolean knownRoutineTitle(String detail, HashSet<String> keys) {
        String d = titleKey(detail);
        return !d.isEmpty() && keys.contains(d);
    }

    private static String dropPictographic(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            if (isPictographic(cp)) sb.append(' ');
            else sb.appendCodePoint(cp);
            i += Character.charCount(cp);
        }
        return sb.toString();
    }

    private static boolean isPictographic(int cp) {
        int lo = 0, hi = PICTOGRAPHIC.length / 2 - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (cp < PICTOGRAPHIC[2 * mid]) hi = mid - 1;
            else if (cp > PICTOGRAPHIC[2 * mid + 1]) lo = mid + 1;
            else return true;
        }
        return false;
    }

    private static boolean isCyrillicWord(String w) {
        for (int i = 0; i < w.length(); ) {
            int cp = w.codePointAt(i);
            if (cp != '\'' && cp != '\u2019' && cp != '-' && Character.UnicodeScript.of(cp) != Character.UnicodeScript.CYRILLIC) return false;
            i += Character.charCount(cp);
        }
        return true;
    }

    static boolean isMashWord(String w) {
        if (MASH_WORDS.contains(w)) return true;
        for (String row : KEYBOARD_ROWS) {
            for (String r : new String[]{row, new StringBuilder(row).reverse().toString()}) {
                for (int k = 0; k + 5 <= r.length(); k++) if (w.contains(r.substring(k, k + 5))) return true;
            }
        }
        return false;
    }

    private static int count(Pattern p, String s) {
        Matcher m = p.matcher(s);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    private static List<String> all(Pattern p, String s) {
        Matcher m = p.matcher(s);
        List<String> out = new ArrayList<>();
        while (m.find()) out.add(m.group());
        return out;
    }
}
