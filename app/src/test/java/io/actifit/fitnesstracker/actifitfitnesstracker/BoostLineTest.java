package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

/** Market boost lines, matching iOS GadgetDisplay.boost. */
public class BoostLineTest {

    private static final String EN = "+ _AMOUNT_ _TYPE_ _UNIT_ rewards per report _RECIPIENT_";

    @Test
    public void knownTypesReadAsBefore() {
        assertEquals("+ 10 % AFIT rewards per report to you",
                SingleProductModel.boostLine(EN, "10", "percent_reward", "AFIT", "to you"));
        assertEquals("+ 3 % AFIT rewards per report to you",
                SingleProductModel.boostLine(EN, "3", "percent", "AFIT", "to you"));
        assertEquals("+ 25 SPORTS rewards per report to a friend",
                SingleProductModel.boostLine(EN, "25", "unit", "SPORTS", "to a friend"));
    }

    @Test
    public void aNewBoostTypeNeverShowsAsRawText() {
        // e.g. a phase 2-3 holiday boost type this build doesn't know
        String line = SingleProductModel.boostLine(EN, "15", "percent_reward_checkin_day", "AFIT", "to you");
        assertEquals("+ 15 AFIT rewards per report to you", line);
        assertFalse(line.contains("checkin"));
        assertFalse(line.contains("_"));
    }

    @Test
    public void aMissingAmountDropsThePlusAndTheFigure() {
        assertEquals("AFIT rewards per report to you",
                SingleProductModel.boostLine(EN, "", "percent_reward", "AFIT", "to you"));
        assertEquals("AFIT rewards per report to you",
                SingleProductModel.boostLine(EN, "null", "percent_reward", "AFIT", "to you"));
    }

    @Test
    public void everyTranslationKeepsThePlaceholdersTheLineNeeds() throws Exception {
        java.io.File res = new java.io.File("src/main/res");
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("name=\"boost_match_note\">([^<]*)<");
        int seen = 0;
        for (java.io.File dir : res.listFiles((d, n) -> n.startsWith("values"))) {
            java.io.File f = new java.io.File(dir, "strings.xml");
            if (!f.exists()) continue;
            java.util.regex.Matcher m = p.matcher(new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8"));
            if (!m.find()) continue;
            seen++;
            String t = m.group(1);
            // boostLine drops "+ _AMOUNT_" when there is no figure, so it must lead every template
            assertEquals(dir.getName(), 0, t.indexOf("+ _AMOUNT_"));
            String line = SingleProductModel.boostLine(t, "", "x", "AFIT", "R");
            assertFalse(dir.getName() + ": " + line, line.contains("_"));
        }
        assertEquals(14, seen);
    }

    @Test
    public void theFigureFallsBackToTheMinAmount() throws Exception {
        assertEquals("10", SingleProductModel.boostAmount(new org.json.JSONObject("{\"boost_amount\":10}")));
        assertEquals("5", SingleProductModel.boostAmount(new org.json.JSONObject("{\"boost_min_amount\":5}")));
        assertEquals("5", SingleProductModel.boostAmount(
                new org.json.JSONObject("{\"boost_amount\":null,\"boost_min_amount\":5}")));
        assertEquals("", SingleProductModel.boostAmount(new org.json.JSONObject("{\"boost_amount\":null}")));
    }

    @Test
    public void aMissingBeneficiaryMeansYou() throws Exception {
        assertFalse(SingleProductModel.isFriendBoost(new org.json.JSONObject("{\"boost_amount\":10}")));
        org.junit.Assert.assertTrue(SingleProductModel.isFriendBoost(
                new org.json.JSONObject("{\"boost_beneficiary\":\"friend\"}")));
    }

    @Test
    public void theUnitIsTextNotMarkup() {
        assertEquals("+ 1 &lt;b&gt;X&lt;/b&gt; rewards per report to you",
                SingleProductModel.boostLine(EN, "1", "unit", "<b>X</b>", "to you"));
    }

    @Test
    public void emberStreakShowsItsConditionAndAnUnknownOneShowsNothing() {
        org.junit.Assert.assertTrue(SingleProductModel.conditionRes("arena_checkin_day") != 0);
        assertEquals(0, SingleProductModel.conditionRes("some_new_condition"));
        assertEquals(0, SingleProductModel.conditionRes(""));
        assertEquals("+ 15 % AFIT rewards per report to you, only on days you check in to the Arena",
                SingleProductModel.withCondition(
                        SingleProductModel.boostLine(EN, "15", "percent_reward", "AFIT", "to you"),
                        "only on days you check in to the Arena"));
        assertEquals("line", SingleProductModel.withCondition("line", ""));
    }
}
