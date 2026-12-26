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
        // the top of each band, from below
        assertEquals("under_13", AgeBracket.fromRange(12, 12));
        assertEquals("13_15", AgeBracket.fromRange(15, 15));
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

    @Test
    public void underEighteenStopsBeforeThePaymentStep() {
        for (String b : new String[]{"under_13", "13_15", "16_17"}) {
            assertEquals(b, AgeBracket.BeforePayment.STOP, AgeBracket.beforePayment(true, false, b));
        }
    }

    @Test
    public void anAdultGoesOnToPayment() {
        assertEquals(AgeBracket.BeforePayment.CONTINUE, AgeBracket.beforePayment(true, false, "18_plus"));
    }

    @Test
    public void noSignalGoesOnToPaymentAsToday() {
        // declined, unavailable, not a mandatory region, an error or a timeout: no bracket
        assertEquals(AgeBracket.BeforePayment.CONTINUE, AgeBracket.beforePayment(true, false, null));
        assertEquals(AgeBracket.BeforePayment.CONTINUE, AgeBracket.beforePayment(true, false, "17"));
    }

    @Test
    public void aFlaggedDeviceStopsEvenWhenThisRunHasNoBracket() {
        // another check this run found under 18 and a later one timed out
        assertEquals(AgeBracket.BeforePayment.STOP, AgeBracket.beforePayment(true, true, null));
        assertEquals(AgeBracket.BeforePayment.STOP, AgeBracket.beforePayment(true, true, "18_plus"));
        // a flagged device never waits on a check to stop
        assertEquals(AgeBracket.BeforePayment.STOP, AgeBracket.beforePayment(false, true, null));
    }

    @Test
    public void thePaymentStepWaitsUntilTheCheckHasAnswered() {
        // even with a bracket in hand: nothing goes on to payment before this run's check
        assertEquals(AgeBracket.BeforePayment.WAIT, AgeBracket.beforePayment(false, false, null));
        assertEquals(AgeBracket.BeforePayment.WAIT, AgeBracket.beforePayment(false, false, "18_plus"));
    }
}
