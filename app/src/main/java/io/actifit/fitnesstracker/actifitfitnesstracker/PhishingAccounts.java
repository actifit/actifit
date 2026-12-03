package io.actifit.fitnesstracker.actifitfitnesstracker;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StyleSpan;
import android.text.style.UnderlineSpan;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.view.AccessibilityDelegateCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.toolbox.StringRequest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Accounts on @hiveio's public blacklist: phishing and fake-airdrop spreaders, mostly hacked
 * accounts that @hiveio removes once they are secured again. Their posts and comments are shown
 * behind a warning (PostAdapter) and left out of feeds, as on actifit.io.
 *
 * The list comes from the bot API's /phishingAccounts (actifit-bot #205), which reads Hive at most
 * every few minutes. The last good list is kept on the phone, so it applies from the first screen after a
 * restart. Until a list is known, or when it cannot be read, nothing is flagged and content shows
 * as normal (fail open). The reply is data: only valid Hive account names are kept, and nothing
 * else from it is ever shown.
 */
final class PhishingAccounts {

    static final String PATH = "phishingAccounts"; // on the bot API, after Utils.apiUrl
    static final long TTL_MS = 10 * 60 * 1000L;
    static final long RETRY_MS = 60 * 1000L;
    static final int MAX_ACCOUNTS = 2000;
    private static final int TIMEOUT_MS = 15000;
    private static final String PREFS = "phishingAccounts";
    private static final String PREF_LIST = "list";
    static final int MAX_PLAIN = 10000; // characters of a flagged post the reveal looks at
    private static final Pattern NAME = Pattern.compile("^[a-z][a-z0-9.-]{1,14}[a-z0-9]$");

    private static volatile Set<String> accounts = Collections.emptySet();
    // guarded by the class lock; elapsedRealtime, 0 = never
    private static long loadedAt;
    private static long failedAt;
    private static boolean loading;
    private static boolean restored;

    private PhishingAccounts() {
    }

    static boolean isListed(String account) {
        return account != null && accounts.contains(account);
    }

    /** Cheap to call often (app start, every post list): asks the server only when the list is
     *  older than 10 minutes, and not within a minute of a failed try. */
    static synchronized void load(Context ctx) {
        Context app = ctx.getApplicationContext();
        if (!restored) {
            restored = true;
            Set<String> saved = parse(prefs(app).getString(PREF_LIST, null));
            if (saved != null) accounts = saved;
        }
        if (loading) return;
        long now = SystemClock.elapsedRealtime();
        if (failedAt != 0 && now - failedAt < RETRY_MS) return;
        if (loadedAt != 0 && now - loadedAt < TTL_MS) return;
        loading = true;
        StringRequest req = new StringRequest(Request.Method.GET, Utils.apiUrl(app) + PATH,
                body -> done(app, body),
                error -> done(app, null));
        req.setShouldCache(false);
        req.setRetryPolicy(new DefaultRetryPolicy(TIMEOUT_MS, 0, 1f));
        ActifitQueue.scoped(app).add(req);
    }

    private static synchronized void done(Context app, String body) {
        loading = false;
        long now = SystemClock.elapsedRealtime();
        Set<String> list = parse(body);
        if (list == null) {
            // keep whatever list we had; the next load() a minute or more from now tries again
            failedAt = now;
            return;
        }
        failedAt = 0;
        loadedAt = now;
        if (!list.equals(accounts)) {
            accounts = list;
            prefs(app).edit().putString(PREF_LIST, body).apply();
        }
    }

    private static SharedPreferences prefs(Context app) {
        return app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** The account names in a server reply, or null when the reply is not a list at all. */
    static Set<String> parse(String body) {
        if (body == null) return null;
        try {
            JSONArray arr = new JSONObject(body).optJSONArray("accounts");
            if (arr == null) return null;
            Set<String> out = new HashSet<>();
            for (int i = 0; i < arr.length() && out.size() < MAX_ACCOUNTS; i++) {
                Object v = arr.opt(i);
                if (v instanceof String && isValidName((String) v)) out.add((String) v);
            }
            return Collections.unmodifiableSet(out);
        } catch (Exception e) {
            return null; // not JSON (proxy or error page)
        }
    }

    static boolean isValidName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    private static final Pattern ENTITY = Pattern.compile("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,6});");

    /**
     * A flagged post's text, shown only on request, as clean plain text: images dropped, HTML
     * tags and markdown syntax removed, HTML entities decoded, then {@link #defang}ed.
     *
     * The author writes this text, so every pattern is bounded (no unbounded scan from each
     * opener, no deep repetition) and the input is capped: it runs on the UI thread.
     */
    static String plainText(String body) {
        if (body == null) return "";
        String s = body.length() > MAX_PLAIN ? body.substring(0, MAX_PLAIN) + " …" : body;
        s = s.replace("\r\n", "\n")
                // an HTML link keeps its address: on a phishing warning, where it goes matters most
                .replaceAll("(?i)<a\\b[^<>]{0,500}?\\bhref\\s*=\\s*[\"']?([^\"'\\s<>]{1,2000})[\"']?[^<>]{0,500}>([\\s\\S]{0,500}?)</a\\s*>", "$2 ($1)")
                // stops at the next '<', so it stays linear (code with a '<' in it shows as text)
                .replaceAll("(?i)<(script|style)\\b[^<>]*>[^<]{0,10000}</\\1\\s*>", " ")
                // markdown images go entirely
                .replaceAll("!\\[[^\\]\\n]{0,200}\\]\\(<?[^)\\s>]{0,500}>?(\\s+\"[^\"\\n]{0,500}\")?\\)", " ")
                // markdown links: the visible text and the address (defanged below)
                .replaceAll("\\[([^\\]\\n]{0,200})\\]\\(<?([^)\\s>]{1,500})>?(\\s+\"[^\"\\n]{0,500}\")?\\)", "$1 ($2)")
                .replaceAll("\\[([^\\]\\n]{1,200})\\]\\[[^\\]\\n]{0,100}\\]", "$1")       // reference links
                .replaceAll("(?m)^\\[//\\]:.*$", "")                                     // [//]: # comments
                // bare image addresses go entirely (a link to an image keeps its text)
                .replaceAll("(?i)https?://[^\\s<>()\\[\\]\"']{1,500}?\\.(jpe?g|png|gif|webp)(\\?[^\\s<>()\"']{0,500})?(?=[\\s)\\]<\"']|$)", " ")
                .replaceAll("\\([ \\t]*\\)", "")
                // block-level tags end a line; other tags go. Only real tags: an autolink
                // (<https://x>) stays as an address, and text never loses words to a stray < or >
                .replaceAll("(?i)<\\s*(br|/p|/div|/h[1-6]|/li|/blockquote|/tr|hr)\\b[^<>]*>", "\n")
                .replaceAll("<(?![a-zA-Z][a-zA-Z0-9+.-]{0,20}:)[a-zA-Z/!][^<>]*>", " ");
        // decoded last, so an encoded < or > is text from here on and nothing below strips it
        s = decodeEntities(s)
                .replaceAll("(?m)^[ \\t]*(?:>[ \\t]?){1,20}", "")                     // blockquotes
                .replaceAll("(?m)^[ \\t]{0,3}#{1,6}[ \\t]+", "")                       // headings
                .replaceAll("(?m)^(?=[ \\t]*([-*_=])(?:[ \\t]*\\1){2})[-*_= \\t]++$", "") // rules, setext
                .replaceAll("(?m)^(?=[|: \\t]*+-)[|: \\t-]++$", "")                    // table separators
                .replaceAll("(?m)^[ \\t]*(```|~~~).*$", "")                            // code fences
                .replaceAll("\\*\\*(?=\\S)([^*\\n]{1,300}?)(?<=\\S)\\*\\*", "$1")        // bold
                .replaceAll("(?<![\\w_])__(?=\\S)([^_\\n]{1,300}?)(?<=\\S)__(?![\\w_])", "$1")
                .replaceAll("~~(?=\\S)([^~\\n]{1,300}?)(?<=\\S)~~", "$1")                // strike
                .replaceAll("(?<![\\w*])\\*(?=\\S)([^*\\n]{1,300}?)(?<=\\S)\\*(?![\\w*])", "$1") // *italic*
                .replaceAll("(?<![\\w_])_(?=\\S)([^_\\n]{1,300}?)(?<=\\S)_(?![\\w_])", "$1")     // _italic_, not snake_case
                .replace("`", "")
                .replaceAll("(?m)^[ \\t]+|(?<![ \\t])[ \\t]+$", "")
                .replaceAll("\\n{3,}", "\n\n");
        return defang(s);
    }

    /** &amp;amp; &amp;lt; &amp;#46; &amp;#x2F; and the like, so they read as text (and an encoded dot can't
     *  hide an address from defang). Unknown names are left as they are. */
    static String decodeEntities(String s) {
        Matcher m = ENTITY.matcher(s);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            String e = m.group(1);
            String rep = null;
            try {
                if (e.startsWith("#x") || e.startsWith("#X")) rep = codePoint(Integer.parseInt(e.substring(2), 16));
                else if (e.startsWith("#")) rep = codePoint(Integer.parseInt(e.substring(1)));
                else switch (e) {
                    case "amp": rep = "&"; break;
                    case "lt": rep = "<"; break;
                    case "gt": rep = ">"; break;
                    case "quot": rep = "\""; break;
                    case "apos": rep = "'"; break;
                    case "nbsp": rep = " "; break;
                    default: break;
                }
            } catch (NumberFormatException ignored) {
                // leave it as written
            }
            m.appendReplacement(out, Matcher.quoteReplacement(rep != null ? rep : m.group()));
        }
        m.appendTail(out);
        return out.toString();
    }

    private static String codePoint(int cp) {
        return Character.isValidCodePoint(cp) && cp != 0 ? new String(Character.toChars(cp)) : "";
    }

    /** A run of combining marks and joiners, which can sit invisibly around a dot. */
    private static final String MARKS = "[\\p{M}\\u200C\\u200D\\u061C\\u17B4]*+";
    /** Kana, CJK ideographs and Hangul: a full stop next to these ends a sentence, not a domain part. */
    private static final String CJK = "[\\u3005-\\u3007\\u3040-\\u30FF\\u3130-\\u318F\\u3400-\\u4DBF\\u4E00-\\u9FFF"
            + "\\uAC00-\\uD7AF\\uF900-\\uFAFF\\uFF66-\\uFFDC\\x{20000}-\\x{3FFFF}]";
    /** Not a letter or digit: used instead of \b, which is slow over long runs of marks. */
    private static final String NO_ALNUM_BEFORE = "(?<![\\p{L}\\p{N}])", NO_ALNUM_AFTER = "(?![\\p{L}\\p{N}])";

    /**
     * Web addresses broken (hxxps://, example[.]com, 1[.]2[.]3[.]4) so they are neither links nor
     * something to copy and open by mistake. Look-alikes are folded first (fullwidth Latin,
     * invisible characters, other full stops next to non-CJK letters), so they can't hide an
     * address; other text (CJK punctuation, emoji and Persian joiners, superscripts) is left as written.
     */
    static String defang(String body) {
        if (body == null) return "";
        StringBuilder sb = new StringBuilder(body.length());
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            sb.append(c >= '！' && c <= '～' ? (char) (c - 0xFEE0) : c); // fullwidth ASCII
        }
        return sb.toString()
                .replaceAll("[\\u00AD\\u034F\\u115F\\u1160\\u180B-\\u180F\\u200B\\u200E\\u200F\\u202A-\\u202E\\u2060-\\u2064\\u2066-\\u2069\\u2800\\u3164\\uFE00-\\uFE0F\\uFEFF\\uFFA0\\x{1BCA0}-\\x{1BCA3}\\x{E0100}-\\x{E01EF}]", "")
                .replaceAll("(?i)(h)tt(ps?)://", "$1xx$2://")
                // browsers read these as a dot (сайт。рф); between CJK it's a sentence, left alone
                .replaceAll("((?!" + CJK + ")[\\p{L}\\p{N}-]" + MARKS + ")[\\u3002\\uFF61\\uFE52\\u2024](?=" + MARKS + "(?!" + CJK + ")\\p{L})", "$1.")
                // bare addresses too (hive-claim.net/airdrop, www.x.com, сайт.рф): the dot before each
                // part, unless the next part is CJK (a sentence, not a domain). Any number of joiners
                // and combining marks around the dot or inside the ending doesn't hide it (browsers
                // drop them); the runs are possessive, so this stays linear.
                .replaceAll("([\\p{L}\\p{N}-]" + MARKS + ")\\.(?=" + MARKS + "(?!" + CJK + ")\\p{L}(?:" + MARKS + "\\p{L}){1,23}(?!" + MARKS + "\\p{L}))", "$1[.]")
                // IPv4; marks stay with their digit (keycaps 1⃣)
                .replaceAll(NO_ALNUM_BEFORE + "(\\d{1,3}" + MARKS + ")\\.(" + MARKS + "\\d{1,3}" + MARKS + ")\\.("
                        + MARKS + "\\d{1,3}" + MARKS + ")\\.(" + MARKS + "\\d{1,3})" + NO_ALNUM_AFTER, "$1[.]$2[.]$3[.]$4")
                .replaceAll("[ \\t]{2,}", " ")
                .trim();
    }

    /**
     * A one-text row (a notification, a transfer memo): from a listed account, the warning takes
     * the text's place and a tap shows the text as {@link #plainText}; from anyone else, the row
     * gets back its own look and shows prefix + text. Safe on recycled rows.
     */
    static void bindRowText(TextView tv, String author, String prefix, String text, boolean revealed,
                            View.OnClickListener onToggle) {
        Object[] orig = (Object[]) tv.getTag(R.id.phishing_text);
        if (orig == null) {
            // the row's own look, put back when the view is recycled for someone else
            orig = new Object[]{tv.getTextColors(), tv.getBackground(), new int[]{tv.getPaddingStart(),
                    tv.getPaddingTop(), tv.getPaddingEnd(), tv.getPaddingBottom(), tv.getMaxLines()},
                    tv.getEllipsize()};
            tv.setTag(R.id.phishing_text, orig);
        }
        if (!isListed(author)) {
            int[] p = (int[]) orig[2];
            tv.setTextColor((ColorStateList) orig[0]);
            tv.setBackground((Drawable) orig[1]);
            tv.setPaddingRelative(p[0], p[1], p[2], p[3]);
            if (p[4] > 0) tv.setMaxLines(p[4]); // -1: the cap was a height, never changed here
            tv.setEllipsize((TextUtils.TruncateAt) orig[3]);
            tv.setOnClickListener(null);
            tv.setClickable(false);
            ViewCompat.setAccessibilityDelegate(tv, null);
            tv.setText(prefix + text);
            return;
        }
        Context c = tv.getContext();
        String action = c.getString(revealed ? R.string.phishing_hide_text : R.string.phishing_show_text);
        SpannableStringBuilder sb = new SpannableStringBuilder(c.getString(R.string.phishing_hidden_notice, author));
        if (revealed) sb.append("\n\n").append(plainText(text));
        sb.append("\n\n");
        int start = sb.length();
        sb.append(action); // styled like a link so it reads as the thing to tap
        sb.setSpan(new StyleSpan(Typeface.BOLD), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new UnderlineSpan(), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        tv.setText(sb);
        // rows may cap their text (notifications: 3 lines), which would cut the warning off
        tv.setMaxLines(Integer.MAX_VALUE);
        tv.setEllipsize(null);
        int color = ContextCompat.getColor(c, R.color.phishingGuardText);
        tv.setTextColor(color);
        tv.setBackground(new RippleDrawable(ColorStateList.valueOf(color & 0x33FFFFFF),
                ContextCompat.getDrawable(c, R.drawable.phishing_guard_bg), null));
        int pad = Math.round(10 * c.getResources().getDisplayMetrics().density);
        tv.setPaddingRelative(pad, pad, pad, pad);
        tv.setOnClickListener(onToggle);
        // TalkBack: a button that says what it does ("double-tap to Show text")
        ViewCompat.setAccessibilityDelegate(tv, new AccessibilityDelegateCompat() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfoCompat info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(Button.class.getName());
                info.addAction(new AccessibilityNodeInfoCompat.AccessibilityActionCompat(
                        AccessibilityNodeInfoCompat.ACTION_CLICK, action));
            }
        });
    }

    // tests only
    static synchronized void setForTest(Set<String> list) {
        accounts = list == null ? Collections.emptySet() : list;
        loadedAt = 0;
        failedAt = 0;
        loading = false;
        restored = true;
    }
}
