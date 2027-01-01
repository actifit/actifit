package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/** The AFIT balance has its own request: trouble with the chain balances must not replace it. */
public class WalletBalanceTest {

    @Test
    public void chainTroubleLeavesTheAfitBalanceAlone() throws Exception {
        String wallet = new String(Files.readAllBytes(Paths.get("src/main/java/io/actifit/fitnesstracker/"
                + "actifitfitnesstracker/WalletActivity.java")), StandardCharsets.UTF_8);
        assertFalse(wallet.contains("actifitBalance.setText(getString(R.string.unable_fetch_balance))"));
        // the server answers "BLURT": null for an account that isn't on Blurt
        assertTrue(wallet.contains("showBlurt(balanceData.optJSONObject(\"BLURT\"));"));
        assertFalse(wallet.contains("balanceData.getJSONObject(\"BLURT\")"));
    }
}
