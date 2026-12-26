package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;

import io.actifit.fitnesstracker.actifitfitnesstracker.SignupOutcome.Kind;

import org.junit.Test;

public class SignupOutcomeTest {

    @Test
    public void quoteReasons() {
        assertEquals(Kind.QUOTED, SignupOutcome.ofQuote("quoted"));
        assertEquals(Kind.USERNAME_TAKEN, SignupOutcome.ofQuote("username_taken"));
        assertEquals(Kind.PROMO_INVALID, SignupOutcome.ofQuote("promo_invalid"));
        assertEquals(Kind.INVALID_REFERRER, SignupOutcome.ofQuote("invalid_referrer"));
        assertEquals(Kind.INVALID_EMAIL, SignupOutcome.ofQuote("invalid_email"));
        assertEquals(Kind.RATE_LIMITED, SignupOutcome.ofQuote("rate_limited"));
        assertEquals(Kind.DISABLED, SignupOutcome.ofQuote("signup_disabled"));
        assertEquals(Kind.RETRY, SignupOutcome.ofQuote("price_unavailable"));
        assertEquals(Kind.RETRY, SignupOutcome.ofQuote("server_error"));
        assertEquals(Kind.RETRY, SignupOutcome.ofQuote(null));
        assertEquals(Kind.INVALID, SignupOutcome.ofQuote("invalid_keys"));
    }

    @Test
    public void createdWinsOverAnyReason() {
        assertEquals(Kind.CREATED, SignupOutcome.ofSubmit(true, "created", false));
        assertEquals(Kind.CREATED, SignupOutcome.ofSubmit(true, "already_created", false));
    }

    @Test
    public void submitReasons() {
        assertEquals(Kind.PENDING, SignupOutcome.ofSubmit(false, "payment_pending", true));
        assertEquals(Kind.UNDERPAID, SignupOutcome.ofSubmit(false, "payment_insufficient", false));
        assertEquals(Kind.PROMO_INVALID, SignupOutcome.ofSubmit(false, "promo_invalid", false));
        assertEquals(Kind.RATE_LIMITED, SignupOutcome.ofSubmit(false, "rate_limited", true));
        assertEquals(Kind.DISABLED, SignupOutcome.ofSubmit(false, "signup_disabled", true));
        assertEquals(Kind.INVALID_REFERRER, SignupOutcome.ofSubmit(false, "invalid_referrer", false));
    }

    @Test
    public void usernameTakenAfterClaimIsAFinalFailure() {
        // a paid signup whose name was taken is refunded by support: never "pick another name"
        assertEquals(Kind.FAILED, SignupOutcome.ofSubmit(false, "username_taken", false));
    }

    @Test
    public void temporaryVersusFinalFailures() {
        assertEquals(Kind.RETRY, SignupOutcome.ofSubmit(false, "creation_failed", true));
        assertEquals(Kind.RETRY, SignupOutcome.ofSubmit(false, "server_error", true));
        assertEquals(Kind.RETRY, SignupOutcome.ofSubmit(false, null, false));
        assertEquals(Kind.FAILED, SignupOutcome.ofSubmit(false, "creation_failed", false));
        assertEquals(Kind.FAILED, SignupOutcome.ofSubmit(false, "memo_mismatch", false));
        assertEquals(Kind.FAILED, SignupOutcome.ofSubmit(false, "invalid_keys", false));
    }

    @Test
    public void retryDelayIsClamped() {
        assertEquals(10_000L, SignupOutcome.retryDelayMs(0));
        assertEquals(5_000L, SignupOutcome.retryDelayMs(1));
        assertEquals(10_000L, SignupOutcome.retryDelayMs(10));
        assertEquals(60_000L, SignupOutcome.retryDelayMs(3600));
    }

    @Test
    public void campaignCodeRefusalsAreNotFailedSignups() {
        // bot #289: the website's captcha and the code's caps; nothing was created or charged
        for (boolean retryable : new boolean[]{false, true}) {
            assertEquals(Kind.PROMO_WEB_ONLY, SignupOutcome.ofSubmit(false, "captcha_required", retryable));
            assertEquals(Kind.PROMO_WEB_ONLY, SignupOutcome.ofSubmit(false, "captcha_failed", retryable));
            assertEquals(Kind.PROMO_LIMIT, SignupOutcome.ofSubmit(false, "promo_ip_limit", retryable));
            assertEquals(Kind.PROMO_LIMIT, SignupOutcome.ofSubmit(false, "promo_daily_limit", retryable));
        }
        assertEquals(Kind.PROMO_WEB_ONLY, SignupOutcome.ofQuote("captcha_required"));
        assertEquals(Kind.PROMO_LIMIT, SignupOutcome.ofQuote("promo_daily_limit"));
        // the captcha service being down is temporary, as before
        assertEquals(Kind.RETRY, SignupOutcome.ofSubmit(false, "captcha_unavailable", true));
    }

    @Test
    public void anAgeRefusalIsItsOwnOutcomeNeverAFailedOrRetriedSignup() {
        assertEquals(Kind.AGE_RESTRICTED, SignupOutcome.ofQuote("age_restricted"));
        // the bot sends retryable:false; even a stray true must not retry or start a refund
        assertEquals(Kind.AGE_RESTRICTED, SignupOutcome.ofSubmit(false, "age_restricted", false));
        assertEquals(Kind.AGE_RESTRICTED, SignupOutcome.ofSubmit(false, "age_restricted", true));
    }
}
