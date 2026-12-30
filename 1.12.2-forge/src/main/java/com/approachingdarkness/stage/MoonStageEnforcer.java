package com.approachingdarkness.stage;

import com.approachingdarkness.rules.DarknessRules;
import net.minecraft.network.play.server.SPacketTimeUpdate;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Keeps the moon stage chosen with {@code /ad moon set} / {@code /ad night}
 * for tonight even if something else changes the world clock before the night
 * is over.
 *
 * <p>In 1.12.2 {@code /time set 13000} writes the absolute world time, which
 * resets the day counter (and therefore the vanilla moon phase) to day 0
 * (Full Moon). A player who sets a stage and then uses {@code /time set} to
 * skip to night would silently lose the requested stage. After a stage is set,
 * this enforcer watches the overworld clock and, during the evening/night
 * window of that day, shifts whole days whenever needed so the night's moon
 * phase is the requested stage again, then syncs the client with
 * {@link SPacketTimeUpdate}. The remembered stage is cleared once that night
 * ends (dawn / sun visible again) or if the clock is sent into the morning of
 * a later day.</p>
 */
public final class MoonStageEnforcer {
    private static final Logger LOGGER = LogManager.getLogger("approachingdarkness");

    private static volatile int pendingPhase = -1;
    private static volatile boolean nightSeen = false;

    /** Remember the requested stage for the current/upcoming night. */
    public static void setPending(int phase) {
        pendingPhase = phase;
        nightSeen = false;
    }

    /** Requested stage for tonight, or -1 when nothing is remembered. */
    public static int pendingPhase() {
        return pendingPhase;
    }

    /** Forget the remembered stage (server start/stop). */
    public static void reset() {
        pendingPhase = -1;
        nightSeen = false;
    }

    /** Send the overworld time to every player so clients update their sky at once. */
    public static void syncTime(MinecraftServer server, World world) {
        if (server == null || world == null || server.getPlayerList() == null) {
            return;
        }
        SPacketTimeUpdate packet = new SPacketTimeUpdate(world.getTotalWorldTime(), world.getWorldTime(),
                world.getGameRules().getBoolean("doDaylightCycle"));
        server.getPlayerList().sendPacketToAllPlayers(packet);
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server == null) {
            return;
        }
        try {
            WorldServer world = server.getWorld(0);
            if (world != null) {
                enforce(server, world);
            }
        } catch (Throwable t) {
            LOGGER.error("[ApproachingDarkness] moon-stage enforcement failed", t);
        }
    }

    private static void enforce(MinecraftServer server, WorldServer world) {
        int target = pendingPhase;
        if (target < 0) {
            return;
        }
        long time = world.getWorldTime();
        long timeOfDay = Math.floorMod(time, (long) DarknessRules.TICKS_PER_DAY);
        // Evening through the end of the sun-fully-gone night of this day index.
        boolean inWindow = timeOfDay >= DarknessRules.EVENING_START_TICK
                && timeOfDay < DarknessRules.NIGHT_END_TICK;
        if (!inWindow) {
            if (nightSeen) {
                pendingPhase = -1;
                nightSeen = false;
                LOGGER.info("[ApproachingDarkness] tonight's remembered stage {} finished at dawn; "
                        + "vanilla moon cycle resumes", target);
            }
            return;
        }
        if (DarknessRules.isNight(time)) {
            nightSeen = true;
        }
        int phase = DarknessRules.moonPhase(time);
        if (phase == target) {
            return;
        }
        int deltaDays = Math.floorMod(target - phase, DarknessRules.PHASE_COUNT);
        if (deltaDays == 0) {
            return;
        }
        long newTime = time + (long) deltaDays * DarknessRules.TICKS_PER_DAY;
        world.setWorldTime(newTime);
        syncTime(server, world);
        LOGGER.info("[ApproachingDarkness] kept tonight's requested stage {} ({}) after a world-time "
                        + "change: worldTime {} -> {} (day {} {} -> day {} {}, +{} day(s))",
                target, DarknessRules.phaseName(target), time, newTime,
                Math.floorDiv(time, DarknessRules.TICKS_PER_DAY), DarknessRules.clockTime(time),
                Math.floorDiv(newTime, DarknessRules.TICKS_PER_DAY), DarknessRules.clockTime(newTime),
                deltaDays);
    }
}
