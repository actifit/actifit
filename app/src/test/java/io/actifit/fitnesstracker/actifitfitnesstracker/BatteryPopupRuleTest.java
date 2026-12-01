package io.actifit.fitnesstracker.actifitfitnesstracker;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BatteryPopupRuleTest {
    private static final String DEVICE = "Device Tracking";
    private static final long DAY = UiHelper.BATTERY_POPUP_INTERVAL_MS;

    @Test
    public void onlyPhoneSensorTrackingNeedsTheExemption() {
        assertTrue(UiHelper.needsBatteryExemption(DEVICE, DEVICE));
        assertTrue("unset: the sensor service runs", UiHelper.needsBatteryExemption(null, DEVICE));
        assertFalse(UiHelper.needsBatteryExemption("Health Connect Tracking", DEVICE));
        assertFalse(UiHelper.needsBatteryExemption("Fitbit Tracking", DEVICE));
    }

    @Test
    public void popupShowsAtMostOnceADay() {
        long now = 10 * DAY;
        assertTrue("never shown", UiHelper.batteryPopupDue(0L, now));
        assertFalse("an hour ago", UiHelper.batteryPopupDue(now - DAY / 24, now));
        assertTrue("a day ago", UiHelper.batteryPopupDue(now - DAY, now));
        assertTrue("clock moved back", UiHelper.batteryPopupDue(now + DAY, now));
    }
}
