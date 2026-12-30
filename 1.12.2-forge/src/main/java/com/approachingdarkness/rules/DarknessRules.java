package com.approachingdarkness.rules;

import java.util.Locale;

/**
 * Pure moon-phase / night / blackout rules for Minecraft 1.12.2.
 *
 * <p>No Minecraft classes are referenced here so every rule is unit testable.</p>
 *
 * <p>Verified 1.12.2 facts (from the decompiled vanilla code):</p>
 * <ul>
 *   <li>The moon phase is derived from world time:
 *       {@code (worldTime / 24000) % 8}. 0 is a full moon and 4 is a new moon
 *       (the moonless night).</li>
 *   <li>{@code World.getWorldTime()} drives both the phase and the clock; the
 *       server sends it to clients with {@code SPacketTimeUpdate}.</li>
 *   <li>In 1.12.2 vanilla starts mob-night at tick 12541, while the rendered sun
 *       quad (30 blocks half-size at distance 100, rotated by celestialAngle*360)
 *       is still visibly above the horizon until tick 13803. The "sun fully
 *       gone" blackout window used here is the period where the whole sun quad
 *       is below the horizon: time-of-day ticks 13803 through 22197.</li>
 * </ul>
 */
public final class DarknessRules {
    public static final int TICKS_PER_DAY = 24000;
    public static final int TICKS_PER_HOUR = 1000;
    public static final int PHASE_COUNT = 8;

    /** Full moon. */
    public static final int FULL_MOON_PHASE = 0;
    /** New moon: no moon is visible at night. */
    public static final int NEW_MOON_PHASE = 4;

    /**
     * First time-of-day tick at which the whole rendered sun quad is below the
     * horizon (sun fully gone). Computed from the vanilla 1.12.2 sun geometry
     * ({@code 100*cos(theta) + 30*|sin(theta)| < 0}) with float32 celestial angle.
     */
    public static final long NIGHT_START_TICK = 13803L;
    /**
     * First time-of-day tick at which the top edge of the sun quad reappears;
     * the sun-fully-gone blackout window ends here.
     */
    public static final long NIGHT_END_TICK = 22198L;
    /** Tick at which the sun starts setting (18:00 clock); used for evening stage enforcement. */
    public static final long EVENING_START_TICK = 12000L;
    /** Midnight tick (00:00 clock), safely inside the sun-fully-gone window. */
    public static final long MIDNIGHT_TICK = 18000L;

    /** Vanilla 1.12.2 RenderGlobal sun quad: half-size 30 at distance 100. */
    public static final double SUN_DISTANCE = 100.0D;
    public static final double SUN_HALF_SIZE = 30.0D;

    private static final String[] PHASE_NAMES = {
            "Full Moon",
            "Waning Gibbous",
            "Last Quarter",
            "Waning Crescent",
            "New Moon",
            "Waxing Crescent",
            "First Quarter",
            "Waxing Gibbous"
    };

    /** Inputs accepted by {@code /ad moon set} besides 0-7. */
    private static final String[] PHASE_INPUTS = {
            "full", "waning_gibbous", "last_quarter", "waning_crescent",
            "new", "waxing_crescent", "first_quarter", "waxing_gibbous"
    };

    private DarknessRules() {
    }

    /** Moon phase for the given world time: 0 = full moon, 4 = new moon. */
    public static int moonPhase(long worldTime) {
        long day = Math.floorDiv(worldTime, (long) TICKS_PER_DAY);
        return (int) Math.floorMod(day, (long) PHASE_COUNT);
    }

    /** Human-readable phase name. Out-of-range phases wrap modulo 8. */
    public static String phaseName(int phase) {
        return PHASE_NAMES[Math.floorMod(phase, PHASE_COUNT)];
    }

    /** Immutable copy of all phase input names, ordered 0..7. */
    public static String[] phaseInputs() {
        return PHASE_INPUTS.clone();
    }

    /** Immutable copy of all display names, ordered 0..7. */
    public static String[] phaseNames() {
        return PHASE_NAMES.clone();
    }

    /**
     * Vanilla {@code WorldProvider.calculateCelestialAngle} for the given world
     * time (0 at noon, 0.25 around sunset, 0.5 at midnight, 0.75 around sunrise).
     */
    public static float celestialAngle(long worldTime) {
        int ticks = (int) Math.floorMod(worldTime, (long) TICKS_PER_DAY);
        float f = (float) ticks / (float) TICKS_PER_DAY - 0.25F;
        if (f < 0.0F) {
            f += 1.0F;
        }
        if (f > 1.0F) {
            f -= 1.0F;
        }
        float f1 = 1.0F - (float) ((Math.cos((double) f * Math.PI) + 1.0D) / 2.0D);
        return f + (f1 - f) / 3.0F;
    }

    /**
     * Vanilla {@code World.getSunBrightnessFactor} for a clear sky (the
     * rain/thunder darkening is deliberately ignored so thunderstorms during
     * the day never trigger a night blackout).
     */
    public static float clearSkySunBrightnessFactor(long worldTime) {
        float f = celestialAngle(worldTime);
        float f1 = 1.0F - ((float) Math.cos((double) f * (Math.PI * 2.0D)) * 2.0F + 0.5F);
        f1 = clamp(f1, 0.0F, 1.0F);
        return 1.0F - f1;
    }

    /** Vanilla {@code World.calculateSkylightSubtracted} on a clear sky (0..11). */
    public static int clearSkySkylightSubtracted(long worldTime) {
        float factor = clearSkySunBrightnessFactor(worldTime);
        return (int) ((1.0F - factor) * 11.0F);
    }

    /**
     * Vertical position of the topmost corner of the rendered sun quad
     * relative to the horizon, in the same arbitrary units as vanilla: the sun
     * sits at y=100 and the quad spans +/-30, rotated by celestialAngle*360
     * around the X axis. Positive = at least part of the sun is above the
     * horizon; negative = the whole sun is below the horizon.
     */
    public static double sunTopHeight(long worldTime) {
        double theta = (double) celestialAngle(worldTime) * Math.PI * 2.0D;
        return SUN_DISTANCE * Math.cos(theta) + SUN_HALF_SIZE * Math.abs(Math.sin(theta));
    }

    /** True when the entire sun quad is below the horizon (sun fully gone). */
    public static boolean isSunFullyGone(long worldTime) {
        return sunTopHeight(worldTime) < 0.0D;
    }

    /**
     * Whether the sun is fully gone in the overworld. Time-of-day ticks
     * [13803, 22198) - see {@link #NIGHT_START_TICK} / {@link #NIGHT_END_TICK}.
     */
    public static boolean isNight(long worldTime) {
        long timeOfDay = Math.floorMod(worldTime, (long) TICKS_PER_DAY);
        return timeOfDay >= NIGHT_START_TICK && timeOfDay < NIGHT_END_TICK;
    }

    /** True when the moon phase is the new moon (phase 4). */
    public static boolean isNewMoon(long worldTime) {
        return moonPhase(worldTime) == NEW_MOON_PHASE;
    }

    /**
     * True when the overworld is currently in a pitch-black new-moon night.
     * This is the exact condition for the darkness hooks.
     */
    public static boolean isBlackout(long worldTime) {
        return isNewMoon(worldTime) && isNight(worldTime);
    }

    /**
     * Phase of the night that is currently active, or will happen next.
     *
     * <p>A moon phase is rolled with the day counter at world time multiples of
     * 24000. Between dawn (tick 23460) and the rollover at 24000 the upcoming
     * night already belongs to the next day index.</p>
     */
    public static int phaseForTonight(long worldTime) {
        long safeTime = Math.max(0L, worldTime);
        long day = Math.floorDiv(safeTime, (long) TICKS_PER_DAY);
        long timeOfDay = Math.floorMod(safeTime, (long) TICKS_PER_DAY);
        if (timeOfDay >= NIGHT_END_TICK) {
            day += 1L;
        }
        return (int) Math.floorMod(day, (long) PHASE_COUNT);
    }

    /**
     * Returns a world time that gives the upcoming (or current) night the
     * requested moon phase while keeping the time of day unchanged.
     *
     * <p>Only whole days are added (0..7), so the world clock, weather timers
     * and everything else stay intact and the vanilla moon cycle continues
     * normally afterwards. The result is never negative.</p>
     */
    public static long timeForPhaseTonight(long worldTime, int targetPhase) {
        int phase = Math.floorMod(targetPhase, PHASE_COUNT);
        long safeTime = Math.max(0L, worldTime);
        long day = Math.floorDiv(safeTime, (long) TICKS_PER_DAY);
        long timeOfDay = Math.floorMod(safeTime, (long) TICKS_PER_DAY);
        int nightDayOffset = timeOfDay >= NIGHT_END_TICK ? 1 : 0;
        int currentTonightPhase = (int) Math.floorMod(day + nightDayOffset, (long) PHASE_COUNT);
        int deltaDays = Math.floorMod(phase - currentTonightPhase, PHASE_COUNT);
        long newDay = day + deltaDays;
        return newDay * (long) TICKS_PER_DAY + timeOfDay;
    }

    /**
     * World time at midnight ({@link #MIDNIGHT_TICK}) of the target night, so
     * the night currently underway or coming next has the requested moon
     * stage. Unlike {@link #timeForPhaseTonight(long, int)} this deliberately
     * jumps the clock forward to midnight of that night (keeping the correct
     * vanilla day index so the moon phase really is the requested stage).
     */
    public static long timeForNightNow(long worldTime, int targetPhase) {
        int phase = Math.floorMod(targetPhase, PHASE_COUNT);
        long safeTime = Math.max(0L, worldTime);
        long day = Math.floorDiv(safeTime, (long) TICKS_PER_DAY);
        long timeOfDay = Math.floorMod(safeTime, (long) TICKS_PER_DAY);
        long upcomingNightDay = day + (timeOfDay >= NIGHT_END_TICK ? 1L : 0L);
        int currentPhase = (int) Math.floorMod(upcomingNightDay, (long) PHASE_COUNT);
        int deltaDays = Math.floorMod(phase - currentPhase, PHASE_COUNT);
        long nightDay = upcomingNightDay + (long) deltaDays;
        return nightDay * (long) TICKS_PER_DAY + MIDNIGHT_TICK;
    }

    /**
     * Parses a phase from 0..7 or a name such as {@code new}, {@code new_moon},
     * {@code full_moon}, {@code waning_gibbous}. Returns -1 when invalid.
     */
    public static int parsePhase(String text) {
        if (text == null) {
            return -1;
        }
        String s = text.trim().toLowerCase(Locale.ROOT).replace(' ', '_').replace('-', '_');
        if (s.isEmpty()) {
            return -1;
        }
        try {
            int numeric = Integer.parseInt(s);
            return numeric >= 0 && numeric < PHASE_COUNT ? numeric : -1;
        } catch (NumberFormatException ignored) {
            // fall through to names
        }
        switch (s) {
            case "full":
            case "full_moon":
                return 0;
            case "waning_gibbous":
            case "waninggibbous":
                return 1;
            case "last_quarter":
            case "lastquarter":
            case "third_quarter":
                return 2;
            case "waning_crescent":
            case "waningcrescent":
                return 3;
            case "new":
            case "new_moon":
            case "nomoon":
            case "no_moon":
                return 4;
            case "waxing_crescent":
            case "waxingcrescent":
                return 5;
            case "first_quarter":
            case "firstquarter":
                return 6;
            case "waxing_gibbous":
            case "waxinggibbous":
                return 7;
            default:
                return -1;
        }
    }

    /** Formats the in-game clock time for a world time (tick 0 = 06:00). */
    public static String clockTime(long worldTime) {
        long timeOfDay = Math.floorMod(worldTime, (long) TICKS_PER_DAY);
        long minutes = (timeOfDay * 1440L / (long) TICKS_PER_DAY + 360L) % 1440L;
        return String.format(Locale.ROOT, "%02d:%02d", minutes / 60L, minutes % 60L);
    }

    private static float clamp(float value, float min, float max) {
        return value < min ? min : (value > max ? max : value);
    }
}
