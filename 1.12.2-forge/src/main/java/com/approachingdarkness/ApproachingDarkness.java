package com.approachingdarkness;

import com.approachingdarkness.client.ClientEvents;
import com.approachingdarkness.command.CommandApproachingDarkness;
import com.approachingdarkness.rules.DarknessRules;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStartingEvent;
import net.minecraftforge.fml.relauncher.Side;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Approaching Darkness - Minecraft 1.12.2 Forge.
 *
 * <p>Every new-moon night (moon phase 4) in the overworld becomes pitch black
 * with no natural light. Adds /approachingdarkness (aliases /ad, /darkness) to
 * inspect the current moon stage and set the stage for tonight.</p>
 */
@Mod(modid = ApproachingDarkness.MODID, name = ApproachingDarkness.NAME, version = ApproachingDarkness.VERSION,
        acceptableRemoteVersions = "*")
public final class ApproachingDarkness {
    public static final String MODID = "approachingdarkness";
    public static final String NAME = "Approaching Darkness";
    public static final String VERSION = "1.0.0";
    public static final Logger LOGGER = LogManager.getLogger(MODID);

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        LOGGER.info("[ApproachingDarkness] preInit version={} side={} "
                        + "(pitch-black night = overworld new moon phase {} + night ticks {}..{})",
                VERSION, event.getSide(), DarknessRules.NEW_MOON_PHASE,
                DarknessRules.NIGHT_START_TICK, DarknessRules.NIGHT_END_TICK - 1);
        if (event.getSide() == Side.CLIENT) {
            MinecraftForge.EVENT_BUS.register(new ClientEvents());
            LOGGER.info("[ApproachingDarkness] client fog handler registered; blackout rendering is active "
                    + "on new-moon nights only");
        }
        if (Boolean.getBoolean("approachingdarkness.selftest")) {
            SelfTest.install();
        }
    }

    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        event.registerServerCommand(new CommandApproachingDarkness());
        LOGGER.info("[ApproachingDarkness] command /approachingdarkness (aliases /ad, /darkness) registered");
    }
}
