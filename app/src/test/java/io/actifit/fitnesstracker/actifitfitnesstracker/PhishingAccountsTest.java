package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Test;

import java.util.Set;

public class PhishingAccountsTest {

    @After
    public void reset() {
        PhishingAccounts.setForTest(null);
    }

    @Test
    public void flagsOnlyListedAccounts() {
        PhishingAccounts.setForTest(PhishingAccounts.parse("{\"accounts\":[\"hive.airdrop\",\"karenb54\"]}"));
        assertTrue(PhishingAccounts.isListed("hive.airdrop"));
        assertTrue(PhishingAccounts.isListed("karenb54"));
        assertFalse(PhishingAccounts.isListed("actifit"));
        assertFalse(PhishingAccounts.isListed(null));
        assertFalse(PhishingAccounts.isListed("HIVE.AIRDROP"));
    }

    @Test
    public void nothingIsFlaggedBeforeTheListArrives() {
        assertFalse(PhishingAccounts.isListed("hive.airdrop"));
    }

    @Test
    public void keepsOnlyValidAccountNames() {
        Set<String> s = PhishingAccounts.parse(
                "{\"accounts\":[\"ok.name\",7,null,\"<b>x</b>\",\"Upper\",\"a\",\"toolongaccountname1\",\"ends-\",\"1abc\"]}");
        assertEquals(1, s.size());
        assertTrue(s.contains("ok.name"));
    }

    @Test
    public void notAListMeansFailure() {
        assertNull(PhishingAccounts.parse("<html>502</html>"));
        assertNull(PhishingAccounts.parse("{}"));
        assertNull(PhishingAccounts.parse("{\"accounts\":\"x\"}"));
        assertNull(PhishingAccounts.parse(null));
    }

    @Test
    public void emptyListIsValid() {
        assertEquals(0, PhishingAccounts.parse("{\"accounts\":[]}").size());
    }

    @Test
    public void capsTheListSize() {
        StringBuilder sb = new StringBuilder("{\"accounts\":[");
        for (int i = 0; i < PhishingAccounts.MAX_ACCOUNTS + 50; i++) {
            if (i > 0) sb.append(',');
            sb.append("\"user").append(i).append('"');
        }
        sb.append("]}");
        assertEquals(PhishingAccounts.MAX_ACCOUNTS, PhishingAccounts.parse(sb.toString()).size());
    }

    @Test
    public void plainTextStripsMarkupAndBreaksAddresses() {
        String out = PhishingAccounts.plainText(
                "Claim <a href=\"https://evil.example/x\">here</a> at https://hive-airdrop.example or www.evil.example <img src=x onerror=alert(1)>");
        assertFalse(out.contains("<"));
        assertFalse(out.contains(">"));
        assertFalse(out.matches("(?is).*https?://.*"));
        assertTrue(out.contains("hxxps://hive-airdrop[.]example"));
        assertTrue(out.contains("www[.]evil[.]example"));
    }

    @Test
    public void defangBreaksGluedAndBareAddressesButKeepsNumbers() {
        String out = PhishingAccounts.defang(
                "_https://phish.example/x_ or 1https://a.io or HTTP://b.com hive-claim.net/airdrop. Price 1.5 HIVE.");
        assertFalse(out.matches("(?is).*https?://.*"));
        assertTrue(out.contains("phish[.]example"));
        assertTrue(out.contains("hive-claim[.]net/airdrop"));
        assertTrue(out.contains("Price 1.5 HIVE."));
    }

    @Test
    public void defangBreaksMarkdownLinksAndImages() {
        String out = PhishingAccounts.defang("[claim](https://x.io/a) ![](https://img.example/p.png)");
        assertFalse(out.matches("(?is).*https?://.*"));
        assertTrue(out.contains("x[.]io"));
    }

    @Test
    public void aLoneLessThanDoesNotSwallowTheRest() {
        assertEquals("I <3 Hive and the rest stays", PhishingAccounts.defang("I <3 Hive and the rest stays"));
    }

    @Test
    public void nameLengthLimits() {
        assertTrue(PhishingAccounts.isValidName("abc"));
        assertTrue(PhishingAccounts.isValidName("abcdefghijklmnop")); // 16
        assertFalse(PhishingAccounts.isValidName("abcdefghijklmnopq")); // 17
        assertFalse(PhishingAccounts.isValidName("ab"));
    }

    @Test
    public void plainTextDropsImagesMarkdownAndEntities() {
        // what a revealed post looked like on the phone before (Dec 3 screenshots)
        String out = PhishingAccounts.plainText(
                "## Grey, dull day\n\n![](https://i.ecency.com/DQmAbc/aa0.jpg)\n\n"
                        + "&gt;Niestety pada\n\n**Bold** and *it* and __more__ and ~~old~~\n"
                        + "<img src=\"https://evil.example/t.png\"> https://files.example/p.jpeg?x=1\n"
                        + "Claim [here](https://phish.example/x) now");
        assertFalse(out, out.contains("##"));
        assertFalse(out, out.contains("!["));
        assertFalse(out, out.contains("ecency"));
        assertFalse(out, out.contains("evil"));
        assertFalse(out, out.contains("files"));
        assertFalse(out, out.contains("&gt;"));
        assertFalse(out, out.contains(">"));
        assertFalse(out, out.contains("*"));
        assertFalse(out, out.contains("~~"));
        assertTrue(out, out.startsWith("Grey, dull day"));
        assertTrue(out, out.contains("Niestety pada"));
        assertTrue(out, out.contains("Bold and it and more and old"));
        assertTrue(out, out.contains("Claim here (hxxps://phish[.]example/x) now"));
    }

    @Test
    public void plainTextDecodesEntitiesBeforeDefang() {
        // an encoded dot or scheme must not slip past defang
        String out = PhishingAccounts.plainText("go to hive-claim&#46;net or https&#58;//x&#x2E;io &amp; win");
        assertTrue(out, out.contains("hive-claim[.]net"));
        assertTrue(out, out.contains("hxxps://x[.]io"));
        assertTrue(out, out.contains("& win"));
    }

    @Test
    public void plainTextKeepsSnakeCaseAndUnknownEntities() {
        String out = PhishingAccounts.plainText("my_snake_case name &bogus; 5 * 3 = 15");
        assertTrue(out, out.contains("my_snake_case"));
        assertTrue(out, out.contains("&bogus;"));
        assertTrue(out, out.contains("5 * 3 = 15"));
    }

    @Test
    public void plainTextTurnsBlockTagsIntoLinesAndShowsEncodedTagsAsText() {
        String out = PhishingAccounts.plainText("<p>one</p><p>two<br>three</p>&lt;script&gt;x&lt;/script&gt;");
        assertTrue(out, out.contains("one\ntwo\nthree"));
        // an encoded tag is text the author typed: shown as text, never parsed
        assertTrue(out, out.contains("<script>x</script>"));
        assertFalse(out, out.contains("&lt;"));
    }

    @Test
    public void plainTextKeepsAnHtmlLinksAddressAndDropsImageBeforeTag() {
        String out = PhishingAccounts.plainText(
                "<a href=\"https://phish.example/claim\">Claim now</a> <center>https://files.example/x.jpg</center>");
        assertTrue(out, out.contains("Claim now (hxxps://phish[.]example/claim)"));
        assertFalse(out, out.contains("files"));
    }

    @Test
    public void plainTextKeepsProseWithLessAndGreaterThan() {
        String out = PhishingAccounts.plainText("1 &lt; 2 and 3 &gt; 2 so 2 is in between. I &lt;3 Hive");
        assertEquals("1 < 2 and 3 > 2 so 2 is in between. I <3 Hive", out);
    }

    @Test
    public void plainTextLinkToImageKeepsItsText() {
        String out = PhishingAccounts.plainText("see [photo](https://x.example/a.png) here");
        assertEquals("see photo here", out);
    }

    @Test
    public void plainTextKeepsAnAutolinkAsADefangedAddress() {
        String out = PhishingAccounts.plainText("go &lt;https://evil.example&gt; or <https://bad.example/x>");
        assertTrue(out, out.contains("hxxps://evil[.]example"));
        assertTrue(out, out.contains("hxxps://bad[.]example/x"));
    }

    @Test
    public void plainTextDoubleUnderscoreNeedsWordBoundary() {
        assertEquals("snake__case__x and bold", PhishingAccounts.plainText("snake__case__x and __bold__"));
    }

    @Test
    public void plainTextDropsRulesTablesAndCommentLines() {
        String out = PhishingAccounts.plainText("a\n\n***\n\n| x | y |\n|---|:-:|\n\nb\n[//]: # (placeholder)\nTitle\n=====");
        assertFalse(out, out.contains("***"));
        assertFalse(out, out.contains("---"));
        assertFalse(out, out.contains("placeholder"));
        assertFalse(out, out.contains("==="));
        assertTrue(out, out.contains("| x | y |"));
    }

    @Test
    public void plainTextStaysFastOnHostileInput() {
        // each of these took seconds to over a minute before the patterns were bounded
        String[] units = {"**x ", "~~x ", "__x ", "*a ", "_a ", "http://", "[", "![", "[a](x", "![a](x",
                "<a href=x>", "<br ", ">", "* ", "- ", "&#", "`", "<script>", "<style>", "<script></",
                "á", "á.", ".́a", "<script ", "<style x="};
        for (String u : units) {
            StringBuilder sb = new StringBuilder();
            while (sb.length() < 70000) sb.append(u);
            long t0 = System.nanoTime();
            String out = PhishingAccounts.plainText(sb.toString());
            long ms = (System.nanoTime() - t0) / 1000000;
            // ~150 ms worst case on a desktop JVM; well above that means a pattern went quadratic again
            assertTrue(u + " took " + ms + " ms", ms < 1500);
            assertTrue(u, out.length() <= PhishingAccounts.MAX_PLAIN + 10);
        }
    }

    @Test
    public void plainTextLongRunOfSpacesIsFast() {
        StringBuilder sb = new StringBuilder("a");
        for (int i = 0; i < 9998; i++) sb.append(' ');
        long t0 = System.nanoTime();
        assertEquals("a b", PhishingAccounts.plainText(sb.append('b').toString()));
        assertTrue((System.nanoTime() - t0) / 1000000 < 500);
    }

    @Test
    public void plainTextHtmlLinkWithTagsInsideKeepsItsAddress() {
        assertEquals("claim here (hxxps://phish[.]example/x)",
                PhishingAccounts.plainText("<a href=\"https://phish.example/x\"><b>claim</b> here</a>"));
        // the usual phishing banner: an image that is a link
        assertEquals("(hxxps://phish[.]example/y)",
                PhishingAccounts.plainText("<a href=\"https://phish.example/y\"><img src=\"https://cdn.example/b.png\"></a>"));
    }

    @Test
    public void plainTextDropsScriptAndStyleContents() {
        assertEquals("a b", PhishingAccounts.plainText("a <script>alert(1)</script> <style>p{x:y}</style> b"));
        assertEquals("a b", PhishingAccounts.plainText("a <SCRIPT type=\"x\">bad()</script > b"));
        assertEquals("a b", PhishingAccounts.plainText("a <style media=\"x\">p>q{c:d}</STYLE> b"));
    }

    @Test
    public void defangSeesThroughAnyNumberOfMarksAroundTheDot() {
        String five = "᠋᠋᠋᠋᠋";
        assertEquals("evil[.]com", PhishingAccounts.defang("evil" + five + ".com"));
        assertEquals("evil[.]com", PhishingAccounts.defang("evil." + five + "com"));
        assertEquals("evil[.]com", PhishingAccounts.defang("evil󠄀󠄁󠄂.com")); // VS17+
        String marks = "́́́́́́";
        assertEquals("evil" + marks + "[.]" + marks + "com", PhishingAccounts.defang("evil" + marks + "." + marks + "com"));
        // a joiner or mark inside the ending
        assertEquals("evil[.]c\u200Dom", PhishingAccounts.defang("evil.c\u200Dom"));
        assertEquals("evil[.]c\u0301om", PhishingAccounts.defang("evil.c\u0301om"));
        // and around an IP address's dots
        assertEquals("1́[.]2[.]3‍[.]́4", PhishingAccounts.defang("1́.2.3‍.́4"));
        assertEquals("1⃣[.]2⃣[.]3⃣[.]4⃣", PhishingAccounts.defang("1⃣.2⃣.3⃣.4⃣"));
        // shorthand format controls, which browsers ignore
        assertEquals("evil[.]com", PhishingAccounts.defang("evil𛲠.com"));
        assertEquals("evil[.]com", PhishingAccounts.defang("evil.c𛲡om"));
        // other full stops, next to any non-CJK letter
        assertEquals("сайт[.]рф", PhishingAccounts.defang("сайт。рф"));
        assertEquals("eviĺ[.]com", PhishingAccounts.defang("eviĺ。com"));
        assertEquals("世界。abc", PhishingAccounts.defang("世界。abc"));
        assertEquals("\uFF83\uFF7D\uFF84\uFF61\uFF83\uFF7D\uFF84", PhishingAccounts.defang("\uFF83\uFF7D\uFF84\uFF61\uFF83\uFF7D\uFF84"));
        assertEquals("\u6642\u3005\u3002OK \u3131\u3131\u3002ab", PhishingAccounts.defang("\u6642\u3005\u3002OK \u3131\u3131\u3002ab"));
        assertEquals("\ud840\udc0b\u3002abc", PhishingAccounts.defang("\ud840\udc0b\u3002abc")); // CJK Ext-B
        // plain sentences are left alone
        assertEquals("Done. Next", PhishingAccounts.defang("Done. Next"));
        assertEquals("version 1.2 ok", PhishingAccounts.defang("version 1.2 ok"));
    }

    @Test
    public void defangStaysFastOnMarkFloods() {
        String[] units = {"á", "á.", ".́a", "a.‍b", "1́.", "a᠋", "́", "á。"};
        for (String u : units) {
            StringBuilder sb = new StringBuilder("a");
            while (sb.length() < 20000) sb.append(u);
            sb.append(".bc");
            long t0 = System.nanoTime();
            PhishingAccounts.defang(sb.toString());
            long ms = (System.nanoTime() - t0) / 1000000;
            assertTrue(u + " took " + ms + " ms", ms < 1500);
        }
    }

    @Test
    public void defangLeavesOtherScriptsAlone() {
        assertEquals("你好。世界. これは。テスト", PhishingAccounts.defang("你好。世界. これは。テスト"));
        assertEquals("x² ½ ™ 👨‍👩‍👧 می‌خواهم", PhishingAccounts.defang("x² ½ ™ 👨‍👩‍👧 می‌خواهم"));
    }

    @Test
    public void defangStripsOtherInvisibleCharacters() {
        assertTrue(PhishingAccounts.defang("ht͏tps://evil️.com").contains("hxxps://evil[.]com"));
        assertTrue(PhishingAccounts.defang("evil⠀.com").contains("evil[.]com"));
        assertTrue(PhishingAccounts.defang("evil‌.‍com").contains("[.]"));
        assertTrue(PhishingAccounts.defang("eviĺ.com").contains("[.]"));
    }

    @Test
    public void defangCatchesLookAlikes() {
        assertTrue(PhishingAccounts.defang("ｈｔｔｐｓ：／／evil．com").contains("hxxps://evil[.]com"));
        assertTrue(PhishingAccounts.defang("ht​tps://evil­.com").contains("hxxps://evil[.]com"));
        assertTrue(PhishingAccounts.defang("evil。com").contains("evil[.]com"));
        assertTrue(PhishingAccounts.defang("hive-claim.рф/airdrop").contains("hive-claim[.]рф"));
        assertTrue(PhishingAccounts.defang("go 1.2.3.4/claim").contains("1[.]2[.]3[.]4"));
    }

    @Test
    public void plainTextHandlesNull() {
        assertEquals("", PhishingAccounts.plainText(null));
    }

    @Test
    public void defangHandlesNull() {
        assertEquals("", PhishingAccounts.defang(null));
    }
}
