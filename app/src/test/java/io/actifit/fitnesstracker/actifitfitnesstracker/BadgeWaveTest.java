package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class BadgeWaveTest {

    // trimmed from the live api.actifit.io/badgeCatalog and /badgeProgress replies (2026-12-01)
    private static final String CATALOG = "{\"families\":["
            + "{\"id\":\"on_fire\",\"name\":\"On Fire\",\"desc\":\"Post a report on consecutive days.\",\"unit\":\"days in a row\",\"tiers\":["
            + "{\"level\":1,\"badge\":\"on_fire_lev_1\",\"target\":7,\"tier\":\"bronze\",\"art\":\"/img/badges/on_fire_lev_1.png\"},"
            + "{\"level\":2,\"badge\":\"on_fire_lev_2\",\"target\":30,\"tier\":\"silver\",\"art\":\"/img/badges/on_fire_lev_2.png\"}]},"
            + "{\"id\":\"explorer\",\"name\":\"Explorer\",\"desc\":\"Try different activity types.\",\"unit\":\"activity types\",\"tiers\":["
            + "{\"level\":1,\"badge\":\"explorer_lev_1\",\"target\":5,\"tier\":\"bronze\",\"art\":\"/img/badges/explorer_lev_1.png\"}]}],"
            + "\"limited\":[{\"id\":\"endorphin_rush\",\"badge\":\"endorphin_rush\",\"name\":\"Endorphin Rush\",\"desc\":\"Limited edition.\","
            + "\"unit\":\"report days\",\"target\":20,\"from\":\"2026-11-21T00:00:00Z\",\"until\":\"2026-12-31T23:59:59Z\","
            + "\"claim_until\":\"2027-01-07T23:59:59.000Z\",\"art\":\"/img/badges/endorphin_rush.png\"}]}";

    private static final String PROGRESS = "{\"status\":\"success\",\"user\":\"alice\",\"families\":["
            + "{\"id\":\"on_fire\",\"value\":9,\"claimedLevel\":0,\"next\":{\"level\":1,\"badge\":\"on_fire_lev_1\",\"target\":7,\"claimable\":true}},"
            + "{\"id\":\"explorer\",\"value\":6,\"claimedLevel\":1,\"next\":null}],"
            + "\"limited\":[{\"id\":\"endorphin_rush\",\"value\":20,\"target\":20,\"open\":true,\"claimed\":false,\"claimable\":true}]}";

    // ---- parsing ----

    @Test
    public void parsesTheCatalog() {
        BadgeWave.Catalog c = BadgeWave.parseCatalog(CATALOG);
        assertNotNull(c);
        assertEquals(2, c.families.size());
        BadgeWave.Family f = c.family("on_fire");
        assertEquals(2, f.tiers.size());
        assertEquals(30, f.tier(2).target);
        assertEquals("silver", f.tier(2).tier);
        assertNull(f.tier(3));
        BadgeWave.Limited l = c.limited("endorphin_rush");
        assertEquals(20, l.target);
        assertEquals(1798761599000L, l.untilMs);       // 2026-12-31T23:59:59Z
        assertEquals(1799366399000L, l.claimUntilMs);  // 2027-01-07T23:59:59.000Z (with millis)
    }

    @Test
    public void rejectsWhatIsNotACatalog() {
        assertNull(BadgeWave.parseCatalog("<html>502</html>"));
        assertNull(BadgeWave.parseCatalog("{\"status\":\"error\"}"));
        assertNull(BadgeWave.parseCatalog("{\"families\":[],\"limited\":[]}"));
    }

    @Test
    public void skipsAFamilyWithTiersOutOfOrderOrForeignArt() {
        String bad = "{\"families\":["
                + "{\"id\":\"a\",\"name\":\"A\",\"tiers\":[{\"level\":2,\"badge\":\"a_lev_2\",\"target\":1,\"art\":\"/img/badges/a.png\"}]},"
                + "{\"id\":\"b\",\"name\":\"B\",\"tiers\":[{\"level\":1,\"badge\":\"b_lev_1\",\"target\":1,\"art\":\"https://evil.example/x.png\"}]},"
                + "{\"id\":\"c\",\"name\":\"C\",\"tiers\":[{\"level\":1,\"badge\":\"c_lev_1\",\"target\":1,\"art\":\"/img/badges/c_lev_1.png\"}]}]}";
        BadgeWave.Catalog c = BadgeWave.parseCatalog(bad);
        assertEquals(1, c.families.size());
        assertEquals("c", c.families.get(0).id);
    }

    @Test
    public void parsesProgressAndCountsWhatCanBeClaimed() {
        BadgeWave.Progress p = BadgeWave.parseProgress(PROGRESS);
        assertNotNull(p);
        assertTrue(p.families.get("on_fire").next.claimable);
        assertNull("maxed family", p.families.get("explorer").next);
        assertTrue(p.limited.get("endorphin_rush").claimable);
        assertEquals("on_fire tier + the limited edition", 2, p.claimableCount());
    }

    @Test
    public void heldFollowsTheProgress() {
        BadgeWave.Progress p = BadgeWave.parseProgress(PROGRESS);
        assertTrue(BadgeWave.isHeld(p, "explorer_lev_1"));
        assertFalse(BadgeWave.isHeld(p, "on_fire_lev_1"));
        assertFalse(BadgeWave.isHeld(p, "endorphin_rush"));
        assertFalse(BadgeWave.isHeld(null, "explorer_lev_1"));
    }

    @Test
    public void progressErrorsAreNotProgress() {
        assertNull("no families", BadgeWave.parseProgress("{\"status\":\"success\"}"));
        assertNull(BadgeWave.parseProgress("{\"status\":\"error\"}"));
        assertNull(BadgeWave.parseProgress("not json"));
    }

    // ---- ids, names, art ----

    @Test
    public void namesAndArtForHeldBadges() {
        BadgeWave.Catalog c = BadgeWave.parseCatalog(CATALOG);
        assertEquals("On Fire II", c.nameOf("on_fire_lev_2"));
        assertEquals("Endorphin Rush", c.nameOf("endorphin_rush"));
        assertNull("no such tier", c.nameOf("on_fire_lev_3"));
        assertNull("a legacy badge", c.nameOf("rewarded_activity_lev_2"));
        assertEquals("/img/badges/explorer_lev_1.png", c.artOf("explorer_lev_1"));
        assertTrue(BadgeWave.isWaveBadge(c, "endorphin_rush"));
        assertFalse(BadgeWave.isWaveBadge(c, "iso"));
        assertFalse("no catalog yet", BadgeWave.isWaveBadge(null, "on_fire_lev_1"));
    }

    @Test
    public void heldBadgesComeInCatalogOrder() {
        BadgeWave.Catalog c = BadgeWave.parseCatalog(CATALOG);
        List<String> out = BadgeWave.heldInOrder(c, new HashSet<>(Arrays.asList(
                "endorphin_rush", "iso", "explorer_lev_1", "on_fire_lev_2", "on_fire_lev_1")));
        assertEquals(Arrays.asList("on_fire_lev_1", "on_fire_lev_2", "explorer_lev_1", "endorphin_rush"), out);
    }

    @Test
    public void parsesTieredIds() {
        assertArrayEquals(new String[]{"million_stepper", "3"}, BadgeWave.parseTiered("million_stepper_lev_3"));
        assertNull(BadgeWave.parseTiered("endorphin_rush"));
        assertNull(BadgeWave.parseTiered("x_lev_0"));
        assertNull(BadgeWave.parseTiered("_lev_1"));
    }

    @Test
    public void artOnlyFromTheBadgeFolderOnActifit() {
        assertEquals("https://actifit.io/img/badges/on_fire_lev_1.png", BadgeWave.artUrl("/img/badges/on_fire_lev_1.png"));
        assertNull(BadgeWave.artUrl("//evil.example/a.png"));
        assertNull(BadgeWave.artUrl("/img/badges/../../x.png"));
        assertNull(BadgeWave.artUrl(null));
    }

    // ---- rules ----

    @Test
    public void limitedCardStaysUntilItsClaimWindowCloses() {
        BadgeWave.Limited l = BadgeWave.parseCatalog(CATALOG).limited("endorphin_rush");
        assertFalse("before it starts", BadgeWave.showLimited(l, l.fromMs - 1));
        assertTrue("while reports count", BadgeWave.showLimited(l, l.untilMs - 1));
        assertTrue("claim week", BadgeWave.showLimited(l, l.untilMs + 3 * 86400000L));
        assertFalse("after the claim week", BadgeWave.showLimited(l, l.claimUntilMs + 1));
    }

    @Test
    public void refusalReasonsMapToMessages() {
        assertEquals(R.string.badges_err_requirements, BadgeWave.reasonMessage("requirements"));
        assertEquals(R.string.badges_err_previous_level, BadgeWave.reasonMessage("previous_level"));
        assertEquals(R.string.badges_err_closed, BadgeWave.reasonMessage("closed"));
        assertEquals(R.string.badges_claimed, BadgeWave.reasonMessage("already_claimed"));
        assertEquals(R.string.badges_err_generic, BadgeWave.reasonMessage(null));
        assertEquals(R.string.badges_err_generic, BadgeWave.reasonMessage("something_new"));
    }

    @Test
    public void progressFractionIsClamped() {
        assertEquals(0.5f, BadgeWave.fraction(5, 10), 1e-6);
        assertEquals(1f, BadgeWave.fraction(25, 10), 1e-6);
        assertEquals(0f, BadgeWave.fraction(-3, 10), 1e-6);
        assertEquals(1f, BadgeWave.fraction(0, 0), 1e-6);
    }

    @Test
    public void everyKnownFamilyHasATranslatedUnitAndDescription() {
        for (String id : new String[]{"on_fire", "million_stepper", "big_day", "director", "explorer",
                "contender", "podium", "champion", "big_heart", "endorphin_rush"}) {
            assertTrue(id, BadgeWave.unitRes(id) != 0);
            assertTrue(id, BadgeWave.descRes(id) != 0);
        }
        assertEquals("a family added later falls back to the catalog text", 0, BadgeWave.unitRes("new_family"));
    }

    // ---- translations ----

    @Test
    public void everyLanguageHasEveryBadgeString() throws Exception {
        File res = new File("src/main/res");
        if (!res.isDirectory()) res = new File("app/src/main/res");
        Pattern key = Pattern.compile("<(string|plurals) name=\"(badges_[a-z_]+)\"");
        List<String> english = keys(new File(res, "values/strings.xml"), key);
        assertTrue(english.contains("badges_to_claim"));
        assertTrue(english.contains("badges_desc_endorphin_rush"));
        for (String loc : new String[]{"ar", "de", "es", "hi", "it", "ko", "nl", "pt", "pt-rBR", "tr", "uk", "yo", "zh-rCN"}) {
            List<String> have = keys(new File(res, "values-" + loc + "/strings.xml"), key);
            for (String k : english) assertTrue(loc + " is missing " + k, have.contains(k));
        }
    }

    private static List<String> keys(File f, Pattern p) throws Exception {
        Matcher m = p.matcher(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        List<String> out = new ArrayList<>();
        while (m.find()) out.add(m.group(2));
        return out;
    }

    @Test
    public void badgeClaimableIsTheBotsCount() {
        BadgeWave.Claimable c = BadgeWave.parseClaimable("{\"status\":\"success\",\"user\":\"alice\",\"count\":3,"
                + "\"badges\":[{\"badge\":\"on_fire_lev_1\",\"name\":\"On Fire level 1\"},"
                + "{\"badge\":\"on_fire_lev_2\",\"name\":\"On Fire level 2\"},"
                + "{\"badge\":\"rewarded_activity_lev_2\",\"name\":\"Rewarded Activity level 2\"}]}");
        assertNotNull(c);
        assertEquals(3, c.count);
        assertEquals(Arrays.asList("on_fire_lev_1", "on_fire_lev_2", "rewarded_activity_lev_2"), c.ids);
        assertEquals("On Fire level 1", c.names.get(0));
        // a reply that isn't success: nothing to claim, and no fallback
        BadgeWave.Claimable none = BadgeWave.parseClaimable("{\"status\":\"error\",\"count\":5}");
        assertNotNull(none);
        assertEquals(0, none.count);
        // not a /badgeClaimable reply (an error page): null, so the caller may fall back
        assertNull(BadgeWave.parseClaimable("<html>Not Found</html>"));
        assertNull(BadgeWave.parseClaimable(null));
        // no count: the list's length; a negative one: 0; a bad entry is skipped
        BadgeWave.Claimable noCount = BadgeWave.parseClaimable(
                "{\"status\":\"success\",\"badges\":[{\"badge\":\"a\"},{\"name\":\"no id\"},7]}");
        assertEquals(1, noCount.count);
        assertEquals("", noCount.names.get(0));
        assertEquals(0, BadgeWave.parseClaimable("{\"status\":\"success\",\"count\":-2}").count);
    }

    @Test
    public void purchasedLimitedBadgeIsKeptEvenWithoutDates() {
        BadgeWave.Catalog c = BadgeWave.parseCatalog("{\"families\":[],\"limited\":["
                + "{\"id\":\"yule_log_2026\",\"name\":\"Yule Log\",\"art\":\"/img/badges/yule_log_2026.png\","
                + "\"granted\":\"purchase\"},"
                + "{\"id\":\"no_dates\",\"name\":\"Broken\",\"art\":\"/img/badges/no_dates.png\"}]}");
        BadgeWave.Limited yule = c.limited("yule_log_2026");
        assertNotNull(yule);
        assertTrue(yule.purchased);
        assertNull("a challenge badge without dates is still skipped", c.limited("no_dates"));
        assertFalse("no progress card without dates", BadgeWave.showLimited(yule, System.currentTimeMillis()));
        assertEquals(java.util.Collections.singletonList("yule_log_2026"),
                BadgeWave.heldInOrder(c, java.util.Collections.singleton("yule_log_2026")));
    }

    @Test
    public void challengeLimitedBadgeIsNotPurchased() {
        assertFalse(BadgeWave.parseCatalog(CATALOG).limited("endorphin_rush").purchased);
    }

    private static BadgeWave.Family director() {
        java.util.List<BadgeWave.Tier> t = new java.util.ArrayList<>();
        long[] targets = {1, 5, 20};
        for (int l = 1; l <= 3; l++) t.add(new BadgeWave.Tier(l, "director_lev_" + l, targets[l - 1], "bronze", ""));
        return new BadgeWave.Family("director", "Director", "", "", t);
    }

    private static BadgeWave.FamilyProgress at(long value, int claimed, boolean claimable) {
        BadgeWave.Family f = director();
        BadgeWave.Tier next = f.tier(claimed + 1);
        return new BadgeWave.FamilyProgress("director", value, claimed,
                next == null ? null : new BadgeWave.Next(next.level, next.badge, next.target, claimable));
    }

    /** As the bot's /badgeClaimable: every level reached above the held ones, in order. */
    @Test
    public void readyLevelsCountsEveryReachedLevelLikeTheDashboard() {
        BadgeWave.Family f = director();
        assertEquals(2, BadgeWave.readyLevels(f, at(5, 0, true)));    // levels 1 and 2
        assertEquals(3, BadgeWave.readyLevels(f, at(25, 0, true)));
        assertEquals(1, BadgeWave.readyLevels(f, at(25, 2, true)));   // only 3 left
        assertEquals(1, BadgeWave.readyLevels(f, at(4, 0, true)));    // level 2 not reached yet
        assertEquals(2, BadgeWave.readyLevels(f, at(20, 1, true)));
    }

    /** As the bot: counting stops at the first level not reached, even if a later target is lower. */
    @Test
    public void readyLevelsStopsAtTheFirstLevelNotReached() {
        java.util.List<BadgeWave.Tier> t = new java.util.ArrayList<>();
        long[] targets = {1, 50, 10};
        for (int l = 1; l <= 3; l++) t.add(new BadgeWave.Tier(l, "odd_lev_" + l, targets[l - 1], "bronze", ""));
        BadgeWave.Family f = new BadgeWave.Family("odd", "Odd", "", "", t);
        BadgeWave.FamilyProgress fp = new BadgeWave.FamilyProgress("odd", 20, 0,
                new BadgeWave.Next(1, "odd_lev_1", 1, true));
        assertEquals(1, BadgeWave.readyLevels(f, fp));   // level 3's target (10) is met, level 2's is not
    }

    /** A broken reply's negative claimedLevel would make the line and the tiles disagree. */
    @Test
    public void aNegativeClaimedLevelIsReadAsNone() {
        BadgeWave.Progress p = BadgeWave.parseProgress("{\"status\":\"success\",\"families\":[{\"id\":\"director\","
                + "\"value\":25,\"claimedLevel\":-3,\"next\":{\"level\":1,\"badge\":\"director_lev_1\",\"target\":1,"
                + "\"claimable\":true}}],\"limited\":[]}");
        assertEquals(0, p.families.get("director").claimedLevel);
        assertEquals(3, BadgeWave.readyLevels(director(), p.families.get("director")));
    }

    @Test
    public void nothingReadyUnlessTheServerSaysTheNextLevelIs() {
        BadgeWave.Family f = director();
        assertEquals(0, BadgeWave.readyLevels(f, at(25, 0, false)));
        assertEquals(0, BadgeWave.readyLevels(f, at(25, 3, true)));   // all held: no next
        assertEquals(0, BadgeWave.readyLevels(null, at(25, 0, true)));
        assertEquals(0, BadgeWave.readyLevels(f, null));
    }

    /** The bot's live Resolution 2027 entry (#78 phase 2): shown by the limited-edition path, translated. */
    @Test
    public void resolutionBadgeUsesTheLimitedEditionPath() throws Exception {
        String desc = "Limited edition: post reports on 7 different days from 1 to 10 January 2027. "
                + "Claimable until a week after.";
        BadgeWave.Catalog c = BadgeWave.parseCatalog("{\"families\":[],\"limited\":[{\"id\":\"new_year_resolution_2027\","
                + "\"badge\":\"new_year_resolution_2027\",\"name\":\"Resolution 2027\",\"desc\":\"" + desc + "\","
                + "\"unit\":\"report days\",\"target\":7,\"from\":\"2027-01-01T00:00:00Z\","
                + "\"until\":\"2027-01-10T23:59:59Z\",\"claim_until\":\"2027-01-17T23:59:59.000Z\","
                + "\"art\":\"/img/badges/new_year_resolution_2027.png\"}]}");
        BadgeWave.Limited l = c.limited("new_year_resolution_2027");
        assertEquals(7, l.target);
        assertEquals(1799625599000L, l.untilMs);       // 2027-01-10T23:59:59Z
        assertTrue(BadgeWave.unitRes("new_year_resolution_2027") != 0);
        assertTrue(BadgeWave.descRes("new_year_resolution_2027") != 0);
        // the English copy is the bot's own text
        String en = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/main/res/values/strings.xml")), "UTF-8");
        assertTrue(en.contains("name=\"badges_desc_new_year_resolution_2027\">" + desc + "<"));
    }
}
