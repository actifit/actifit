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
    public void defangStripsMarkupAndBreaksAddresses() {
        String out = PhishingAccounts.defang(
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
    public void defangHandlesNull() {
        assertEquals("", PhishingAccounts.defang(null));
    }
}
