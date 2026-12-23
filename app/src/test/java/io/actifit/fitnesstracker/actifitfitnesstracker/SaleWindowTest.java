package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SaleWindowTest {

    private static long at(String iso) { return SaleWindow.parseMs(iso); }

    @Test
    public void openInsideTheWindowStartInclusiveEndExclusive() {
        String s = "2026-12-20T00:00:00Z", e = "2027-01-06T00:00:00Z";
        assertTrue(SaleWindow.isOpen(true, s, e, at(s)));
        assertTrue(SaleWindow.isOpen(true, s, e, at("2026-12-31T12:00:00Z")));
        assertFalse(SaleWindow.isOpen(true, s, e, at(e)));
        assertFalse(SaleWindow.isOpen(true, s, e, at(s) - 1));
    }

    @Test
    public void plainDatesMeanMidnightUtc() {
        assertEquals(at("2026-12-20T00:00:00Z"), at("2026-12-20"));
        assertTrue(SaleWindow.isOpen(true, "2026-12-20", "2027-01-06", at("2027-01-05T23:59:59Z")));
        assertFalse(SaleWindow.isOpen(true, "2026-12-20", "2027-01-06", at("2027-01-06T00:00:00Z")));
    }

    @Test
    public void seasonalWithoutAnEndIsNotOnSale() {
        long now = at("2026-12-25T00:00:00Z");
        assertFalse(SaleWindow.isOpen(true, "", "", now));
        assertFalse(SaleWindow.isOpen(true, null, null, now));
        assertFalse(SaleWindow.isOpen(true, "2026-12-01", "", now));
    }

    @Test
    public void seasonalWithOnlyAnEndIsOnSaleUntilThen() {
        // as the bot's saleCheck: sale_end alone is a window, a start is optional
        assertTrue(SaleWindow.isOpen(true, "", "2027-01-06", at("2026-12-25T00:00:00Z")));
        assertTrue(SaleWindow.isOpen(true, null, "2027-01-06", at("2026-12-25T00:00:00Z")));
        assertFalse(SaleWindow.isOpen(true, "", "2027-01-06", at("2027-01-06T00:00:00Z")));
    }

    @Test
    public void readsTheLooserFormsTheBotAccepts() {
        long utc = at("2026-12-20T10:30:00Z");
        assertEquals(utc, (long) SaleWindow.parseMs("2026-12-20T10:30:00"));        // no zone: UTC
        assertEquals(utc, (long) SaleWindow.parseMs("2026-12-20 10:30:00"));        // space for T
        assertEquals(utc, (long) SaleWindow.parseMs("2026-12-20T10:30:00+0000"));   // offset without colon
        assertEquals(utc, (long) SaleWindow.parseMs("2026-12-20T12:30:00+0200"));
        assertEquals(utc, (long) SaleWindow.parseMs("2026-12-20T10:30:00.000Z"));  // Mongo Date as JSON
        // what the bot's Date.parse refuses, the app refuses too (it would not sell it)
        assertNull(SaleWindow.parseMs(" 2026-12-20T10:30:00Z "));
        assertNull(SaleWindow.parseMs("2026-12-20T10:30:00+00"));
        assertNull(SaleWindow.parseMs("2026-12-20 10:30:00-05"));
        assertEquals(at("2026-12-20T15:30:00Z"), (long) SaleWindow.parseMs("2026-12-20T10:30:00-0500"));
        assertEquals(at("2026-12-20T00:00:00Z"), (long) SaleWindow.parseMs("2026-12-20"));
        assertNull(SaleWindow.parseMs(null));
        assertNull(SaleWindow.parseMs("2026-13-40"));
    }

    @Test
    public void regularProductsWithoutAWindowStayOnSale() {
        assertTrue(SaleWindow.isOpen(false, "", "", at("2026-12-25T00:00:00Z")));
        assertTrue(SaleWindow.isOpen(false, "2026-12-01", "", at("2026-12-25T00:00:00Z")));
        assertFalse(SaleWindow.isOpen(false, "", "2026-12-01", at("2026-12-25T00:00:00Z")));
    }

    @Test
    public void unreadableDateHidesTheItem() {
        assertNull(SaleWindow.parseMs("next tuesday"));
        assertFalse(SaleWindow.isOpen(false, "next tuesday", "", at("2026-12-25T00:00:00Z")));
    }

    @Test
    public void offsetTimestampsAreReadToo() {
        assertEquals(at("2026-12-19T22:00:00Z"), (long) SaleWindow.parseMs("2026-12-20T00:00:00+02:00"));
    }
}
