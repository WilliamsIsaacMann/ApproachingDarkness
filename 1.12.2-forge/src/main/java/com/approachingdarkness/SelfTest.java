package com.approachingdarkness;

import com.approachingdarkness.rules.DarknessRules;
import com.approachingdarkness.stage.MoonStageEnforcer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

/**
 * Test-only headless server probe, enabled with {@code -Dapproachingdarkness.selftest=true}.
 *
 * <p>Drives the real WorldServer + command manager through the sun-fully-gone
 * boundary, new-moon noon, full-moon midnight, {@code /ad moon set new}, a
 * hostile vanilla {@code /time set 18000} (which resets the 1.12.2 day counter
 * to Full Moon), the automatic remembered-stage enforcement, and
 * {@code /ad night new}. Logs {@code APPROACHING_DARKNESS_TEST_RESULT: PASS ...}
 * or {@code FAIL ...} and shuts the server down.</p>
 */
public final class SelfTest {
    private static final String RESULT = "APPROACHING_DARKNESS_TEST_RESULT: ";
    private static final int WAIT_TICKS = 5;
    private static final int TICKS_PER_DAY = DarknessRules.TICKS_PER_DAY;
    private static final long MIDNIGHT = DarknessRules.MIDNIGHT_TICK;
    /** Open-sky position above the default superflat surface (y=3). */
    private static final BlockPos OPEN_SKY = new BlockPos(8, 80, 8);

    private int state;
    private int waited;
    private String summary = "";

    private SelfTest() {
    }

    public static void install() {
        MinecraftForge.EVENT_BUS.register(new SelfTest());
        ApproachingDarkness.LOGGER.info("[ApproachingDarkness] selftest armed "
                + "(-Dapproachingdarkness.selftest=true)");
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
            if (world == null) {
                return;
            }
            if (state == 0) {
                setTime(world, 4L * TICKS_PER_DAY + MIDNIGHT, "new-moon midnight");
                state = 1;
                waited = 0;
                return;
            }
            waited++;
            if (waited < WAIT_TICKS) {
                return;
            }
            waited = 0;
            switch (state) {
                case 1: {
                    int subtracted = world.getSkylightSubtracted();
                    int skyLight = world.getLightFromNeighbors(OPEN_SKY);
                    String desc = "newMoonMidnight skylightSubtracted=" + subtracted
                            + " openSkyLight=" + skyLight + " worldTime=" + world.getWorldTime();
                    check(subtracted == 15, desc + " expected skylightSubtracted=15");
                    check(skyLight == 0, desc + " expected openSkyLight=0");
                    check(world.provider.getMoonPhase(world.getWorldTime()) == 4,
                            desc + " expected provider moonPhase=4");
                    check(DarknessRules.isBlackout(world.getWorldTime()), desc + " expected blackout");
                    summary = desc;
                    setTime(world, 4L * TICKS_PER_DAY + 13000L, "new-moon sunset (sun still visible)");
                    state = 2;
                    return;
                }
                case 2: {
                    long time = world.getWorldTime();
                    int subtracted = world.getSkylightSubtracted();
                    int skyLight = world.getLightFromNeighbors(OPEN_SKY);
                    String desc = "sunNotGone worldTime=" + time + " subtracted=" + subtracted
                            + " openSkyLight=" + skyLight;
                    check(DarknessRules.sunTopHeight(time) > 0.0D, desc + " expected sun still above horizon");
                    check(!DarknessRules.isNight(time), desc + " expected not night");
                    check(!DarknessRules.isBlackout(time), desc + " expected blackout false");
                    check(subtracted < 15, desc + " expected natural skylight kept before sun fully gone");
                    check(skyLight > 0, desc + " expected openSkyLight>0 while sun still visible");
                    setTime(world, 4L * TICKS_PER_DAY + DarknessRules.NIGHT_START_TICK,
                            "new-moon sun-fully-gone boundary tick " + DarknessRules.NIGHT_START_TICK);
                    state = 3;
                    return;
                }
                case 3: {
                    long time = world.getWorldTime();
                    int subtracted = world.getSkylightSubtracted();
                    int skyLight = world.getLightFromNeighbors(OPEN_SKY);
                    String desc = "sunFullyGoneBoundary worldTime=" + time + " subtracted=" + subtracted
                            + " openSkyLight=" + skyLight;
                    check(DarknessRules.isNight(time), desc + " expected night");
                    check(DarknessRules.isBlackout(time), desc + " expected blackout true");
                    check(subtracted == 15, desc + " expected skylightSubtracted=15");
                    check(skyLight == 0, desc + " expected openSkyLight=0");
                    summary += " | " + desc;
                    setTime(world, 4L * TICKS_PER_DAY + 6000L, "new-moon noon");
                    state = 4;
                    return;
                }
                case 4: {
                    int subtracted = world.getSkylightSubtracted();
                    int skyLight = world.getLightFromNeighbors(OPEN_SKY);
                    String desc = "newMoonNoon skylightSubtracted=" + subtracted
                            + " openSkyLight=" + skyLight + " worldTime=" + world.getWorldTime();
                    check(subtracted == 0, desc + " expected skylightSubtracted=0");
                    check(skyLight == 15, desc + " expected openSkyLight=15");
                    check(!DarknessRules.isBlackout(world.getWorldTime()), desc + " expected blackout false");
                    setTime(world, 8L * TICKS_PER_DAY + MIDNIGHT, "full-moon midnight");
                    state = 5;
                    return;
                }
                case 5: {
                    int subtracted = world.getSkylightSubtracted();
                    int skyLight = world.getLightFromNeighbors(OPEN_SKY);
                    String desc = "fullMoonMidnight skylightSubtracted=" + subtracted
                            + " openSkyLight=" + skyLight + " worldTime=" + world.getWorldTime();
                    check(subtracted == 11, desc + " expected vanilla night skylightSubtracted=11");
                    check(skyLight == 4, desc + " expected vanilla openSkyLight=4");
                    check(!DarknessRules.isBlackout(world.getWorldTime()), desc + " expected blackout false");
                    setTime(world, 10L * TICKS_PER_DAY + 6000L, "day 10 noon (phase 2 tonight)");
                    state = 6;
                    return;
                }
                case 6: {
                    long oldTime = world.getWorldTime();
                    // At day 10 daytime (phase 2 tonight), setting phase 4 for tonight shifts
                    // whole days only (2 days forward) and keeps the exact time of day.
                    long expected = oldTime + 2L * TICKS_PER_DAY;
                    int result = server.getCommandManager().executeCommand(server, "ad moon set new");
                    long newTime = world.getWorldTime();
                    String desc = "commandSetNew old=" + oldTime + " new=" + newTime
                            + " result=" + result + " pending=" + MoonStageEnforcer.pendingPhase();
                    check(result > 0, desc + " expected command to execute");
                    check(newTime == expected, desc + " expected new worldTime " + expected);
                    check(MoonStageEnforcer.pendingPhase() == 4, desc + " expected remembered stage 4");
                    check(DarknessRules.phaseForTonight(newTime) == 4, desc + " expected tonight stage 4");
                    check(world.provider.getMoonPhase(newTime) == 4, desc + " expected provider moon phase 4");
                    check(Math.floorMod(newTime, (long) TICKS_PER_DAY)
                            == Math.floorMod(oldTime, (long) TICKS_PER_DAY), desc + " expected time of day kept");
                    summary += " | " + desc;
                    state = 7;
                    return;
                }
                case 7: {
                    // Reproduce the reported failure: vanilla /time set resets 1.12.2 worldTime to an
                    // absolute value, i.e. day 0 (Full Moon). The remembered stage must restore itself.
                    int result = server.getCommandManager().executeCommand(server, "time set 18000");
                    check(result > 0, "vanilla time set 18000 failed result=" + result);
                    ApproachingDarkness.LOGGER.info("[ApproachingDarkness] selftest: executed vanilla "
                            + "'time set 18000' after /ad moon set new, worldTime={}", world.getWorldTime());
                    state = 8;
                    return;
                }
                case 8: {
                    long time = world.getWorldTime();
                    int subtracted = world.getSkylightSubtracted();
                    int skyLight = world.getLightFromNeighbors(OPEN_SKY);
                    String desc = "rememberedStageAfterTimeSet worldTime=" + time + " day="
                            + Math.floorDiv(time, (long) TICKS_PER_DAY) + " moonPhase="
                            + DarknessRules.moonPhase(time) + " subtracted=" + subtracted
                            + " openSkyLight=" + skyLight;
                    check(DarknessRules.moonPhase(time) == 4, desc + " expected enforcer to shift day to phase 4");
                    check(DarknessRules.isBlackout(time), desc + " expected blackout after enforcement");
                    check(subtracted == 15, desc + " expected skylightSubtracted=15");
                    check(skyLight == 0, desc + " expected openSkyLight=0");
                    check(MoonStageEnforcer.pendingPhase() == 4, desc + " expected stage still remembered");
                    summary += " | " + desc;
                    setTime(world, 10L * TICKS_PER_DAY + 6000L, "day 10 noon for /ad night new");
                    state = 9;
                    return;
                }
                case 9: {
                    long oldTime = world.getWorldTime();
                    long expected = 12L * TICKS_PER_DAY + MIDNIGHT;
                    int result = server.getCommandManager().executeCommand(server, "ad night new");
                    long newTime = world.getWorldTime();
                    String desc = "commandNightNew old=" + oldTime + " new=" + newTime
                            + " result=" + result;
                    check(result > 0, desc + " expected command to execute");
                    check(newTime == expected, desc + " expected new worldTime " + expected);
                    check(MoonStageEnforcer.pendingPhase() == 4, desc + " expected remembered stage 4");
                    check(DarknessRules.isBlackout(newTime), desc + " expected blackout at new midnight");
                    check(DarknessRules.phaseForTonight(newTime) == 4, desc + " expected tonight stage 4");
                    check(world.provider.getMoonPhase(newTime) == 4, desc + " expected provider moon phase 4");
                    summary += " | " + desc;
                    state = 10;
                    return;
                }
                case 10: {
                    long time = world.getWorldTime();
                    int subtracted = world.getSkylightSubtracted();
                    int skyLight = world.getLightFromNeighbors(OPEN_SKY);
                    String desc = "afterNightCommandMidnight worldTime=" + time + " subtracted=" + subtracted
                            + " openSkyLight=" + skyLight;
                    check(DarknessRules.isBlackout(time), desc + " expected blackout");
                    check(subtracted == 15, desc + " expected skylightSubtracted=15");
                    check(skyLight == 0, desc + " expected openSkyLight=0");
                    summary += " | " + desc;
                    setTime(world, 12L * TICKS_PER_DAY + DarknessRules.NIGHT_END_TICK + 100L,
                            "after dawn (sun visible again)");
                    state = 11;
                    return;
                }
                case 11: {
                    long time = world.getWorldTime();
                    String desc = "afterDawn worldTime=" + time + " pending=" + MoonStageEnforcer.pendingPhase();
                    check(MoonStageEnforcer.pendingPhase() == -1, desc + " expected remembered stage cleared");
                    check(!DarknessRules.isBlackout(time), desc + " expected blackout false after dawn");
                    check(world.getSkylightSubtracted() < 15, desc + " expected natural skylight restored");
                    pass(summary);
                    return;
                }
                default:
                    return;
            }
        } catch (Throwable t) {
            fail(t.getMessage() == null ? t.toString() : t.getClass().getSimpleName() + ": " + t.getMessage());
        }
    }

    private static void setTime(WorldServer world, long time, String what) {
        world.setWorldTime(time);
        ApproachingDarkness.LOGGER.info("[ApproachingDarkness] selftest: {} worldTime={}", what, world.getWorldTime());
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    private static void pass(String details) {
        ApproachingDarkness.LOGGER.info(RESULT + "PASS " + details);
        shutdown();
    }

    private static void fail(String reason) {
        ApproachingDarkness.LOGGER.error(RESULT + "FAIL reason=" + reason);
        shutdown();
    }

    private static void shutdown() {
        MinecraftServer server = FMLCommonHandler.instance().getMinecraftServerInstance();
        if (server != null) {
            server.initiateShutdown();
        }
    }
}
