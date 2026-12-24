package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AgeBracketTest {

    @Test
    public void googlesDefaultBandsMapToTheirBracket() {
        assertEquals("under_13", AgeBracket.fromRange(0, 12));
        assertEquals("13_15", AgeBracket.fromRange(13, 15));
        assertEquals("16_17", AgeBracket.fromRange(16, 17));
        assertEquals("18_plus", AgeBracket.fromRange(18, null));
    }

    @Test
    public void aRangeThatCouldBeUnder18CountsAsItsLowestBracket() {
        // Custom Play Console bands, e.g. 13-16 and 17+, straddle the bot's brackets.
        assertEquals("13_15", AgeBracket.fromRange(13, 16));
        assertEquals("16_17", AgeBracket.fromRange(17, null));
        assertEquals("under_13", AgeBracket.fromRange(null, 20));
        assertEquals("under_13", AgeBracket.fromRange(-1, 5));
    }

    @Test
    public void noRangeIsNoSignal() {
        assertNull(AgeBracket.fromRange(null, null));
    }

    @Test
    public void onlyTheFourBotValuesAreValidAndOnlyAdultsPass() {
        for (String b : new String[]{"under_13", "13_15", "16_17"}) {
            assertTrue(b, AgeBracket.isValid(b));
            assertTrue(b, AgeBracket.isUnder18(b));
        }
        assertTrue(AgeBracket.isValid("18_plus"));
        assertFalse(AgeBracket.isUnder18("18_plus"));
        assertFalse(AgeBracket.isValid(null));
        assertFalse(AgeBracket.isValid("17"));
        assertFalse(AgeBracket.isUnder18(null));
    }
}
