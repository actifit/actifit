package io.actifit.fitnesstracker.actifitfitnesstracker;

/**
 * Turns the age range the OS reports (Play Age Signals ageLower / ageUpper, both inclusive)
 * into the one bracket the bot accepts as {@code age_bracket}. Kept free of Android types so
 * it can be unit tested.
 *
 * The rule is the bot's: a range maps to the LOWEST bracket it allows, so a range that could
 * be under 18 counts as under 18. Raw OS values never leave this class.
 */
final class AgeBracket {
    static final String UNDER_13 = "under_13";
    static final String AGE_13_15 = "13_15";
    static final String AGE_16_17 = "16_17";
    static final String ADULT = "18_plus";

    private AgeBracket() {}

    /** The bracket for an OS range, or null when the OS gave no range (no signal). */
    static String fromRange(Integer lower, Integer upper) {
        if (lower == null && upper == null) return null;
        // With only an upper bound, the youngest age the range allows is 0.
        int youngest = lower == null ? 0 : Math.max(0, lower);
        if (youngest < 13) return UNDER_13;
        if (youngest < 16) return AGE_13_15;
        if (youngest < 18) return AGE_16_17;
        return ADULT;
    }

    static boolean isUnder18(String bracket) {
        return UNDER_13.equals(bracket) || AGE_13_15.equals(bracket) || AGE_16_17.equals(bracket);
    }

    /** What the signup wizard does when the user moves on to the payment step. */
    enum BeforePayment { WAIT, STOP, CONTINUE }

    /**
     * The store signal is read before the payment step so an under-18 is stopped before any
     * memo or amount is shown. Until this run's check has answered, wait; under 18 (this run's
     * bracket or the device flag) stops; 18+ or no signal (declined, unavailable, an error)
     * carries on as before.
     */
    static BeforePayment beforePayment(boolean checked, boolean flagged, String bracket) {
        if (flagged) return BeforePayment.STOP;
        if (!checked) return BeforePayment.WAIT;
        return isUnder18(bracket) ? BeforePayment.STOP : BeforePayment.CONTINUE;
    }

    /** True for the four values the bot accepts; anything else is never sent. */
    static boolean isValid(String bracket) {
        return isUnder18(bracket) || ADULT.equals(bracket);
    }
}
