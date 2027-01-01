package io.actifit.fitnesstracker.actifitfitnesstracker;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Reads the backend's reply to a gadget confirm call (buy / activate / deactivate).
 * Pure Java so it can be unit-tested; mirrors the web's $confirmFailed + gadgetBuyErrorText.
 */
public final class GadgetReply {

    private GadgetReply() {}

    public enum Kind {
        OK,
        /** A key-rotation / try-again gate: show the server's own message. */
        GATE,
        INSUFFICIENT_AFIT,
        /** Another AFIT action for this account is in flight; nothing was charged. */
        BUSY,
        /** The product can't be bought (gone, not a gadget, bad price); nothing was charged. */
        UNAVAILABLE,
        /** Session missing, expired or replaced (checkHdrs answers 200 with success:false or an error text). */
        SESSION,
        FAILED
    }

    private static final List<String> GATE_CODES =
            Arrays.asList("KEY_ROTATION_REQUIRED", "KEY_ROTATION_HOLD", "KEY_ROTATION_RECOMMENDED", "TRY_AGAIN");
    /** The bot's checks before any session route: a failed lookup, or an account on hold. */
    private static final List<String> NOT_REACHED =
            Arrays.asList("Please try again shortly", "account_suspended", AgeGate.RESTRICTED,
                    "Service temporarily unavailable, please retry shortly");
    private static final Pattern INSUFFICIENT = Pattern.compile("not have enough AFIT funds", Pattern.CASE_INSENSITIVE);
    private static final Pattern BUSY = Pattern.compile("AFIT transaction for this account is being processed",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern UNAVAILABLE = Pattern.compile(
            "^(Product not found|Product is not an in-game gadget|Product cannot be bought|Product price is not valid|Workout generation is temporarily unavailable)",
            Pattern.CASE_INSENSITIVE);

    /**
     * @param hasError  the reply has a truthy "error" field
     * @param error     that field as text ("" if it isn't a string)
     * @param status    the "status" field ("" if absent)
     * @param success   the "success" field, or null if absent
     * @param code      the "code" field ("" if absent)
     */
    public static Kind classify(boolean hasError, String error, String status, Boolean success, String code) {
        if (code != null && GATE_CODES.contains(code)) return Kind.GATE;
        // Allowlist: every gadget route answers {status:'Success'} or {status:'success'} when
        // it worked. Anything else — including an empty object — is not a success.
        boolean ok = !hasError && ("success".equalsIgnoreCase(status)
                || ((status == null || status.isEmpty()) && Boolean.TRUE.equals(success)));
        if (ok) return Kind.OK;
        String e = error == null ? "" : error;
        // the route never ran: as FAILED, a workout fee sent again would count as already paid
        if (SessionToken.isRefusedError(e) || "User mismatch".equals(e)) return Kind.SESSION;
        if (NOT_REACHED.contains(e)) return Kind.GATE;
        if (INSUFFICIENT.matcher(e).find()) return Kind.INSUFFICIENT_AFIT;
        if (BUSY.matcher(e).find()) return Kind.BUSY;
        if (UNAVAILABLE.matcher(e).find()) return Kind.UNAVAILABLE;
        if (Boolean.FALSE.equals(success) && !hasError && !"error".equals(status)) return Kind.SESSION;
        return Kind.FAILED;
    }

    /** What to do with an AFIT action after the server answered its confirm. */
    public enum Outcome {
        /** Done and charged, now or by an earlier confirm. */
        DONE,
        /** An earlier confirm may have charged it: confirm this same transaction again next time. */
        KEEP,
        /** Not charged, and nothing will charge it later. */
        FORGET
    }

    /**
     * @param mayHaveRun an earlier confirm of this action may have reached the route (its reply
     *                   was lost). The server uses a transaction once and then answers any further
     *                   confirm with a plain failure, which only then means "already charged".
     */
    public static Outcome outcome(Kind kind, String error, boolean mayHaveRun) {
        if (kind == Kind.OK || alreadyProcessed(error)) return Outcome.DONE;
        switch (kind) {
            case FAILED: return mayHaveRun ? Outcome.DONE : Outcome.FORGET;
            // Refused before the route. Without an earlier confirm nobody will charge this transaction,
            // and keeping it could complete an action the user has given up or changed since.
            case SESSION:
            case GATE: return mayHaveRun ? Outcome.KEEP : Outcome.FORGET;
            // the rest, busy included, is only answered to the confirm that used the transaction up
            default: return Outcome.FORGET;
        }
    }

    /** Whether a HIVE payment needs no further confirm: bought, or taken with its refund logged. */
    public static boolean hiveSettled(Kind kind, boolean refundPending) {
        return kind == Kind.OK || (refundPending && kind != Kind.GATE);
    }

    /** The server's buy check: anything but a clear yes is a no. */
    public static boolean mayBuy(org.json.JSONObject verdict) {
        return verdict != null && verdict.optBoolean("ok", false);
    }

    /** The "error" text of a refusal (trimmed), or "" when there is none. */
    public static String errorText(org.json.JSONObject reply) {
        Object e = reply == null ? null : reply.opt("error");
        return e instanceof String ? ((String) e).trim() : "";
    }

    /** Words joined by underscores, as in age_restricted or KEY_ROTATION_HOLD. */
    private static final Pattern RAW_CODE = Pattern.compile("[A-Za-z0-9]+(_[A-Za-z0-9]+)+");

    /** What a refusal tells the user: its message, else its error, but never a bare code; "" if neither. */
    public static String readable(org.json.JSONObject reply) {
        if (reply == null) return "";
        for (String field : new String[]{"message", "error"}) {
            Object v = reply.opt(field);
            String text = v instanceof String ? ((String) v).trim() : "";
            if (!text.isEmpty() && !RAW_CODE.matcher(text).matches()) return text;
        }
        return "";
    }

    private static final Pattern ALREADY = Pattern.compile("trx already exists|Transaction already verified",
            Pattern.CASE_INSENSITIVE);

    /** The server has already used this transaction id and won't process it again. */
    public static boolean alreadyProcessed(String error) {
        return error != null && ALREADY.matcher(error).find();
    }
}
