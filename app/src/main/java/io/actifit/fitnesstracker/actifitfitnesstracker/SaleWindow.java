package io.actifit.fitnesstracker.actifitfitnesstracker;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

/**
 * Product sale window (#78): {@code sale_start} / {@code sale_end} are ISO dates or
 * timestamps in UTC, start inclusive and end exclusive. Seasonal ({@code specialevent})
 * products must have a window, so without one they are not on sale; other products
 * without a window always are. Mirrors the bot's buy check, which has the final word.
 */
final class SaleWindow {

    private SaleWindow() {}

    static boolean isOpen(boolean seasonal, String start, String end, long nowMs) {
        boolean hasStart = start != null && !start.isEmpty();
        boolean hasEnd = end != null && !end.isEmpty();
        if (!hasStart && !hasEnd) return !seasonal;
        Long from = hasStart ? parseMs(start) : null;
        Long until = hasEnd ? parseMs(end) : null;
        // a date we cannot read: hide rather than sell something the bot will refuse
        if ((hasStart && from == null) || (hasEnd && until == null)) return false;
        if (seasonal && (from == null || until == null)) return false;
        return (from == null || nowMs >= from) && (until == null || nowMs < until);
    }

    /** Epoch ms of an ISO timestamp ("2026-12-18T00:00:00Z") or date ("2026-12-18", midnight UTC). */
    static Long parseMs(String iso) {
        try {
            return Instant.parse(iso).toEpochMilli();
        } catch (Exception ignored) { }
        try {
            return java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli();
        } catch (Exception ignored) { }
        try {
            return LocalDate.parse(iso).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
        } catch (Exception ignored) { }
        return null;
    }
}
