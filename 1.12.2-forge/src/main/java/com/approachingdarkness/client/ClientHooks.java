package com.approachingdarkness.client;

import com.approachingdarkness.rules.DarknessRules;
import net.minecraft.client.Minecraft;
import net.minecraft.world.DimensionType;
import net.minecraft.world.World;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Client-side hooks injected by the coremod transformer into client-only
 * vanilla methods. They turn a new-moon night into complete visual darkness:
 *
 * <ul>
 *   <li>{@link #shouldSkipSky()} makes the RenderGlobal wrappers skip
 *       {@code renderSky} (sky dome, sunrise/sunset glow, sun, moon, stars) and
 *       {@code renderClouds}.</li>
 *   <li>{@code World.getSunBrightnessBody} is zeroed by
 *       {@link com.approachingdarkness.core.DarknessHooks#adjustSunBrightness(Object, float)},
 *       removing the moonlight factor used by the lightmap in
 *       {@code EntityRenderer.updateLightmap}.</li>
 *   <li>{@link #lightScale(float)} / {@link #lightOffset(float)} remove the
 *       lightmap's minimum-light baseline (0.95/0.96 -> 1.0, 0.05/0.03 -> 0.0)
 *       while the blackout is active, so natural light and even the gamma
 *       slider cannot lift the darkness. Block light (torches, lava, ...)
 *       still lights the world normally.</li>
 * </ul>
 */
public final class ClientHooks {
    private static final Logger LOGGER = LogManager.getLogger("approachingdarkness");
    private static boolean lastLoggedActive = false;

    private ClientHooks() {
    }

    /** True when the local client is in an overworld new-moon night. */
    public static boolean isBlackoutClient() {
        Minecraft mc = Minecraft.getMinecraft();
        World world = mc == null ? null : mc.world;
        boolean active = false;
        if (world != null && world.provider != null
                && world.provider.getDimensionType() == DimensionType.OVERWORLD) {
            active = DarknessRules.isBlackout(world.getWorldTime());
        }
        logTransition(active, world);
        return active;
    }

    /** Wrapper check for RenderGlobal.renderSky / renderClouds. */
    public static boolean shouldSkipSky() {
        return isBlackoutClient();
    }

    /** Replaces the lightmap constants 0.95F / 0.96F with 1.0F during blackout. */
    public static float lightScale(float vanilla) {
        return isBlackoutClient() ? 1.0F : vanilla;
    }

    /** Replaces the lightmap constants 0.05F / 0.03F with 0.0F during blackout. */
    public static float lightOffset(float vanilla) {
        return isBlackoutClient() ? 0.0F : vanilla;
    }

    private static void logTransition(boolean active, World world) {
        if (active == lastLoggedActive) {
            return;
        }
        lastLoggedActive = active;
        if (active && world != null) {
            long time = world.getWorldTime();
            LOGGER.info("[ApproachingDarkness] client blackout ON: worldTime={} phase={} ({}) "
                            + "timeOfDay={}; sky/moon/stars/sunset/clouds hidden, fog black, "
                            + "natural lightmap light zeroed",
                    time, DarknessRules.moonPhase(time), DarknessRules.phaseName(DarknessRules.moonPhase(time)),
                    Math.floorMod(time, (long) DarknessRules.TICKS_PER_DAY));
        } else {
            LOGGER.info("[ApproachingDarkness] client blackout OFF: normal sky and light restored");
        }
    }
}
