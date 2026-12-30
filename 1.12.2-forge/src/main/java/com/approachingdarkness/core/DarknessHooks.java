package com.approachingdarkness.core;

import com.approachingdarkness.rules.DarknessRules;
import net.minecraft.world.DimensionType;
import net.minecraft.world.World;

/**
 * Common hooks injected by the coremod transformer into {@code net.minecraft.world.World}.
 *
 * <p>This class must never reference client-only classes: it runs on dedicated
 * servers too.</p>
 */
public final class DarknessHooks {
    /** Vanilla subtracts at most 11 from skylight; 15 removes natural skylight completely. */
    public static final int NO_SKYLIGHT_SUBTRACTED = 15;

    private DarknessHooks() {
    }

    /**
     * True on the overworld during a new-moon night.
     */
    public static boolean isBlackoutWorld(Object worldObject) {
        if (!(worldObject instanceof World)) {
            return false;
        }
        World world = (World) worldObject;
        if (world.provider == null || world.provider.getDimensionType() != DimensionType.OVERWORLD) {
            return false;
        }
        return DarknessRules.isBlackout(world.getWorldTime());
    }

    /**
     * Post-hook for {@code World.calculateSkylightSubtracted(float)}.
     * Returning 15 subtracts all natural sky light (sky light 15 -> light level 0).
     */
    public static int adjustSkylightSubtracted(Object worldObject, int vanilla) {
        return isBlackoutWorld(worldObject) ? NO_SKYLIGHT_SUBTRACTED : vanilla;
    }

    /**
     * Post-hook for {@code World.getSunBrightnessBody(float)}. Returns 0 during
     * blackout so the client lightmap gets no moonlight / sky baseline.
     */
    public static float adjustSunBrightness(Object worldObject, float vanilla) {
        return isBlackoutWorld(worldObject) ? 0.0F : vanilla;
    }
}
