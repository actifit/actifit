package io.actifit.fitnesstracker.actifitfitnesstracker;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Product sale window (#78): {@code sale_start} / {@code sale_end} are ISO dates or
 * timestamps in UTC, start inclusive and end exclusive. Seasonal ({@code specialevent})
 * products must have an end, so without one they are not on sale (a start is optional);
 * other products without a window always are. Mirrors the bot's saleCheck
 * (gadget_rules.js), which has the final word.
 */
final class SaleWindow {

    private SaleWindow() {}

    private static final java.util.regex.Pattern HOURS_ONLY_OFFSET =
            java.util.regex.Pattern.compile("T[0-9:.]+[+-]\\d{2}$");

    static boolean isOpen(boolean seasonal, String start, String end, long nowMs) {
        boolean hasStart = start != null && !start.isEmpty();
        boolean hasEnd = end != null && !end.isEmpty();
        if (!hasStart && !hasEnd) return !seasonal;
        Long from = hasStart ? parseMs(start) : null;
        Long until = hasEnd ? parseMs(end) : null;
        // a date we cannot read: hide rather than sell something the bot will refuse
        if ((hasStart && from == null) || (hasEnd && until == null)) return false;
        if (seasonal && until == null) return false;
        return (from == null || nowMs >= from) && (until == null || nowMs < until);
    }

    /**
     * Epoch ms of an ISO timestamp ("2026-12-18T00:00:00Z") or date ("2026-12-18", midnight UTC),
     * read about as leniently as the bot's Date.parse: a space for the T, an offset written
     * +0000, and a time with no zone (taken as UTC, the bot server's zone). Null if unreadable,
     * and for forms Date.parse refuses although java.time reads them (surrounding spaces, an
     * hours-only offset such as +00): the bot would refuse that product's buy.
     */
    static Long parseMs(String raw) {
        if (raw == null || !raw.equals(raw.trim())) return null;
        String iso = raw.replaceFirst("^(\\d{4}-\\d{2}-\\d{2}) (\\d)", "$1T$2")
                .replaceFirst("([+-]\\d{2})(\\d{2})$", "$1:$2");
        if (HOURS_ONLY_OFFSET.matcher(iso).find()) return null;
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (Exception ignored) { }
        try {
            return java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli();
        } catch (Exception ignored) { }
        try {
            return java.time.LocalDateTime.parse(iso).toInstant(ZoneOffset.UTC).toEpochMilli();
        } catch (Exception ignored) { }
        try {
            return LocalDate.parse(iso).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        } catch (Exception ignored) { }
        return null;
    }
}
