package com.approachingdarkness;

import com.approachingdarkness.rules.DarknessRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DarknessRulesTest {
    private static final int DAY = 24000;

    @Test
    void moonPhaseComesFromTheDayCounter() {
        assertEquals(0, DarknessRules.moonPhase(0L));
        assertEquals(0, DarknessRules.moonPhase(18000L));
        assertEquals(1, DarknessRules.moonPhase(1L * DAY + 5000L));
        assertEquals(4, DarknessRules.moonPhase(4L * DAY + 18000L));
        assertEquals(7, DarknessRules.moonPhase(7L * DAY + 23500L));
        assertEquals(0, DarknessRules.moonPhase(8L * DAY + 6000L));
        assertEquals(4, DarknessRules.moonPhase(12L * DAY + 6000L));
    }

    @Test
    void vanillaSkylightCurveRemainsUnchanged() {
        assertEquals(3, DarknessRules.clearSkySkylightSubtracted(12540L));
        assertEquals(4, DarknessRules.clearSkySkylightSubtracted(12541L));
        assertEquals(11, DarknessRules.clearSkySkylightSubtracted(18000L));
        assertEquals(4, DarknessRules.clearSkySkylightSubtracted(23459L));
        assertEquals(3, DarknessRules.clearSkySkylightSubtracted(23460L));
        assertEquals(0, DarknessRules.clearSkySkylightSubtracted(6000L));
    }

    @Test
    void nightWindowIsSunFullyGoneNotVanillaMobNight() {
        // Vanilla mob-night begins at 12541 while the huge rendered sun quad is still visibly up.
        assertTrue(DarknessRules.sunTopHeight(12541L) > 0.0D);
        assertTrue(DarknessRules.sunTopHeight(13000L) > 0.0D);
        assertTrue(DarknessRules.sunTopHeight(13802L) > 0.0D);
        assertTrue(DarknessRules.sunTopHeight(13803L) < 0.0D);
        assertTrue(DarknessRules.sunTopHeight(18000L) < 0.0D);
        assertTrue(DarknessRules.sunTopHeight(22197L) < 0.0D);
        assertTrue(DarknessRules.sunTopHeight(22198L) > 0.0D);

        assertFalse(DarknessRules.isSunFullyGone(13802L));
        assertTrue(DarknessRules.isSunFullyGone(13803L));
        assertTrue(DarknessRules.isSunFullyGone(22197L));
        assertFalse(DarknessRules.isSunFullyGone(22198L));

        assertFalse(DarknessRules.isNight(0L));
        assertFalse(DarknessRules.isNight(6000L));
        assertFalse(DarknessRules.isNight(12541L));
        assertFalse(DarknessRules.isNight(13000L));
        assertFalse(DarknessRules.isNight(13802L));
        assertTrue(DarknessRules.isNight(13803L));
        assertTrue(DarknessRules.isNight(18000L));
        assertTrue(DarknessRules.isNight(22197L));
        assertFalse(DarknessRules.isNight(22198L));
        assertFalse(DarknessRules.isNight(23999L));
    }

    @Test
    void blackoutIsOnlyNewMoonWhenSunFullyGone() {
        assertTrue(DarknessRules.isBlackout(4L * DAY + 13803L));
        assertTrue(DarknessRules.isBlackout(4L * DAY + 18000L));
        assertTrue(DarknessRules.isBlackout(4L * DAY + 22197L));

        assertFalse(DarknessRules.isBlackout(4L * DAY + 6000L));   // new moon, daytime
        assertFalse(DarknessRules.isBlackout(4L * DAY + 12541L)); // vanilla mob-night, sun still visible
        assertFalse(DarknessRules.isBlackout(4L * DAY + 13000L)); // sunset, sun still visible
        assertFalse(DarknessRules.isBlackout(4L * DAY + 13802L)); // just before sun fully gone
        assertFalse(DarknessRules.isBlackout(4L * DAY + 22198L)); // sun reappears
        assertFalse(DarknessRules.isBlackout(0L + 18000L));       // full moon, midnight
        assertFalse(DarknessRules.isBlackout(3L * DAY + 18000L)); // waning crescent, midnight
        assertFalse(DarknessRules.isBlackout(5L * DAY + 18000L)); // waxing crescent, midnight
    }

    @Test
    void tonightStageTracksTheUpcomingNight() {
        assertEquals(2, DarknessRules.phaseForTonight(10L * DAY + 6000L));
        assertEquals(2, DarknessRules.phaseForTonight(10L * DAY + 18000L));
        assertEquals(2, DarknessRules.phaseForTonight(10L * DAY + 22197L));
        // Once the sun starts rising after the night, tonight's night belongs to the next day index.
        assertEquals(3, DarknessRules.phaseForTonight(10L * DAY + 22198L));
        assertEquals(3, DarknessRules.phaseForTonight(10L * DAY + 23999L));
        assertEquals(3, DarknessRules.phaseForTonight(11L * DAY));
    }

    @Test
    void settingTonightKeepsTimeOfDayAndShiftsWholeDaysForward() {
        long noonDay10 = 10L * DAY + 6000L;
        long newTime = DarknessRules.timeForPhaseTonight(noonDay10, 4);
        assertEquals(12L * DAY + 6000L, newTime);
        assertEquals(4, DarknessRules.phaseForTonight(newTime));
        assertEquals(4, DarknessRules.moonPhase(newTime));
        assertEquals(6000L, Math.floorMod(newTime, (long) DAY));
        assertTrue(newTime >= noonDay10);

        long nightDay10 = 10L * DAY + 18000L;
        long newNight = DarknessRules.timeForPhaseTonight(nightDay10, 4);
        assertEquals(12L * DAY + 18000L, newNight);
        assertTrue(DarknessRules.isBlackout(newNight));
        assertEquals(18000L, Math.floorMod(newNight, (long) DAY));
    }

    @Test
    void settingTheSameStageChangesNothing() {
        long noonDay10 = 10L * DAY + 6000L;
        assertEquals(noonDay10, DarknessRules.timeForPhaseTonight(noonDay10, 2));
        long nightDay10 = 10L * DAY + 18000L;
        assertEquals(nightDay10, DarknessRules.timeForPhaseTonight(nightDay10, 2));
    }

    @Test
    void dawnEdgeCaseTargetsTheNextNight() {
        // 04:12:30 (tick 22250): the sun is already rising, so the upcoming night belongs to day 11.
        long dawn = 10L * DAY + 22250L;
        assertEquals(3, DarknessRules.phaseForTonight(dawn));
        long newTime = DarknessRules.timeForPhaseTonight(dawn, 2);
        assertEquals(17L * DAY + 22250L, newTime);
        assertEquals(2, DarknessRules.phaseForTonight(newTime));
        assertEquals(22250L, Math.floorMod(newTime, (long) DAY));
        assertTrue(newTime >= dawn);
    }

    @Test
    void phaseWrapAndNonNegativeResults() {
        long fullNoon = 7L * DAY + 6000L; // phase 7 for tonight
        assertEquals(8L * DAY + 6000L, DarknessRules.timeForPhaseTonight(fullNoon, 0));
        assertEquals(0, DarknessRules.phaseForTonight(DarknessRules.timeForPhaseTonight(fullNoon, 0)));

        long day0Noon = 6000L;
        long newTime = DarknessRules.timeForPhaseTonight(day0Noon, 7);
        assertEquals(7L * DAY + 6000L, newTime);
        assertEquals(7, DarknessRules.phaseForTonight(newTime));
        assertTrue(newTime >= 0L);

        long day3Noon = 3L * DAY + 6000L; // tonight phase 3
        long toPhase1 = DarknessRules.timeForPhaseTonight(day3Noon, 1);
        assertEquals(9L * DAY + 6000L, toPhase1);
        assertEquals(1, DarknessRules.phaseForTonight(toPhase1));
        assertTrue(toPhase1 >= day3Noon);
    }

    @Test
    void timeForNightNowJumpsToTheCorrectNightMidnight() {
        assertEquals(12L * DAY + 18000L, DarknessRules.timeForNightNow(10L * DAY + 6000L, 4));
        assertEquals(12L * DAY + 18000L, DarknessRules.timeForNightNow(10L * DAY + 22197L, 4));
        assertEquals(12L * DAY + 18000L, DarknessRules.timeForNightNow(10L * DAY + 22198L, 4));
        assertEquals(4L * DAY + 18000L, DarknessRules.timeForNightNow(4L * DAY + 22197L, 4));
        assertEquals(7L * DAY + 18000L, DarknessRules.timeForNightNow(4L * DAY + 18000L, 7));
        assertEquals(4, DarknessRules.phaseForTonight(DarknessRules.timeForNightNow(10L * DAY + 6000L, 4)));
        assertEquals(7, DarknessRules.phaseForTonight(DarknessRules.timeForNightNow(4L * DAY + 18000L, 7)));
        assertEquals(18000L, Math.floorMod(DarknessRules.timeForNightNow(10L * DAY + 6000L, 4), (long) DAY));
        assertTrue(DarknessRules.isBlackout(DarknessRules.timeForNightNow(10L * DAY + 6000L, 4)));
        assertTrue(DarknessRules.isBlackout(DarknessRules.timeForNightNow(3L * DAY + 22250L, 4)));
    }

    @Test
    void phaseNamesParsingAndClock() {
        assertEquals("Full Moon", DarknessRules.phaseName(0));
        assertEquals("New Moon", DarknessRules.phaseName(4));
        assertEquals("Waxing Gibbous", DarknessRules.phaseName(7));
        assertEquals("New Moon", DarknessRules.phaseName(12));

        assertEquals(0, DarknessRules.parsePhase("0"));
        assertEquals(7, DarknessRules.parsePhase("7"));
        assertEquals(4, DarknessRules.parsePhase("04"));
        assertEquals(4, DarknessRules.parsePhase("new"));
        assertEquals(4, DarknessRules.parsePhase("New_Moon"));
        assertEquals(4, DarknessRules.parsePhase("new moon"));
        assertEquals(4, DarknessRules.parsePhase("nomoon"));
        assertEquals(0, DarknessRules.parsePhase("full"));
        assertEquals(0, DarknessRules.parsePhase("full-moon"));
        assertEquals(1, DarknessRules.parsePhase("waning_gibbous"));
        assertEquals(2, DarknessRules.parsePhase("last quarter"));
        assertEquals(3, DarknessRules.parsePhase("waning_crescent"));
        assertEquals(5, DarknessRules.parsePhase("waxing_crescent"));
        assertEquals(6, DarknessRules.parsePhase("first_quarter"));
        assertEquals(7, DarknessRules.parsePhase("waxing gibbous"));

        assertEquals(-1, DarknessRules.parsePhase("8"));
        assertEquals(-1, DarknessRules.parsePhase("-1"));
        assertEquals(-1, DarknessRules.parsePhase("bogus"));
        assertEquals(-1, DarknessRules.parsePhase(""));
        assertEquals(-1, DarknessRules.parsePhase(null));

        assertEquals(8, DarknessRules.phaseInputs().length);
        assertEquals("new", DarknessRules.phaseInputs()[4]);
        assertEquals("waxing_gibbous", DarknessRules.phaseInputs()[7]);

        assertEquals("06:00", DarknessRules.clockTime(0L));
        assertEquals("12:00", DarknessRules.clockTime(6000L));
        assertEquals("18:00", DarknessRules.clockTime(12000L));
        assertEquals("19:00", DarknessRules.clockTime(13000L));
        assertEquals("00:00", DarknessRules.clockTime(18000L));
        assertEquals("05:59", DarknessRules.clockTime(23999L));
    }
}
