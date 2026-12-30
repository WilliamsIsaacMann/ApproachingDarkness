package com.approachingdarkness;

import com.approachingdarkness.rules.DarknessRules;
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
 * <p>It drives the real WorldServer + command manager through new-moon
 * midnight, new-moon noon, full-moon midnight and the {@code /ad moon set new}
 * command, asserting both the skylight getter hook and the world's internal
 * skylightSubtracted field (via getLightFromNeighbors). Logs
 * {@code APPROACHING_DARKNESS_TEST_RESULT: PASS ...} or {@code FAIL ...} and
 * shuts the server down.</p>
 */
public final class SelfTest {
    private static final String RESULT = "APPROACHING_DARKNESS_TEST_RESULT: ";
    private static final int WAIT_TICKS = 5;
    private static final int TICKS_PER_DAY = 24000;
    /** Open-sky position above the default superflat surface (y=3). */
    private static final BlockPos OPEN_SKY = new BlockPos(8, 80, 8);

    private int state;
    private int waited;
    private String earlierObservations = "";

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
                world.setWorldTime(4L * TICKS_PER_DAY + 18000L); // day 4 -> new moon, midnight
                ApproachingDarkness.LOGGER.info("[ApproachingDarkness] selftest: new-moon midnight, "
                        + "worldTime={}", world.getWorldTime());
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
                    check(skyLight == 0, desc + " expected openSkyLight=0 (field skylightSubtracted=15)");
                    check(world.provider.getMoonPhase(world.getWorldTime()) == 4,
                            desc + " expected provider moonPhase=4");
                    check(DarknessRules.isBlackout(world.getWorldTime()),
                            desc + " expected blackout rule true");
                    earlierObservations = desc;
                    world.setWorldTime(4L * TICKS_PER_DAY + 6000L); // same new-moon day, noon
                    state = 2;
                    return;
                }
                case 2: {
                    int subtracted = world.getSkylightSubtracted();
                    int skyLight = world.getLightFromNeighbors(OPEN_SKY);
                    String desc = "newMoonNoon skylightSubtracted=" + subtracted
                            + " openSkyLight=" + skyLight + " worldTime=" + world.getWorldTime();
                    check(subtracted == 0, desc + " expected skylightSubtracted=0");
                    check(skyLight == 15, desc + " expected openSkyLight=15");
                    check(!DarknessRules.isBlackout(world.getWorldTime()),
                            desc + " expected blackout rule false");
                    world.setWorldTime(8L * TICKS_PER_DAY + 18000L); // day 8 -> full moon, midnight
                    state = 3;
                    return;
                }
                case 3: {
                    int subtracted = world.getSkylightSubtracted();
                    int skyLight = world.getLightFromNeighbors(OPEN_SKY);
                    String desc = "fullMoonMidnight skylightSubtracted=" + subtracted
                            + " openSkyLight=" + skyLight + " worldTime=" + world.getWorldTime();
                    check(subtracted == 11, desc + " expected vanilla night skylightSubtracted=11");
                    check(skyLight == 4, desc + " expected vanilla openSkyLight=4");
                    check(!DarknessRules.isBlackout(world.getWorldTime()),
                            desc + " expected blackout rule false");
                    world.setWorldTime(10L * TICKS_PER_DAY + 6000L); // day 10, noon
                    state = 4;
                    return;
                }
                case 4: {
                    long oldTime = world.getWorldTime();
                    // At day 10 midday (phase 2 tonight), setting phase 4 for tonight shifts
                    // whole days only (2 days forward) and keeps the exact time of day.
                    long expected = oldTime + 2L * TICKS_PER_DAY;
                    int result = server.getCommandManager().executeCommand(server, "ad moon set new");
                    long newTime = world.getWorldTime();
                    String desc = "commandSetNew old=" + oldTime + " new=" + newTime
                            + " commandResult=" + result;
                    check(result > 0, desc + " expected command to execute");
                    check(newTime == expected, desc + " expected new worldTime " + expected);
                    check(DarknessRules.phaseForTonight(newTime) == 4,
                            desc + " expected tonight stage 4");
                    check(world.provider.getMoonPhase(newTime) == 4,
                            desc + " expected provider moon phase 4");
                    world.setWorldTime(newTime + 12000L); // midnight of that new-moon day
                    state = 5;
                    return;
                }
                case 5: {
                    int subtracted = world.getSkylightSubtracted();
                    int skyLight = world.getLightFromNeighbors(OPEN_SKY);
                    String desc = "afterCommandMidnight skylightSubtracted=" + subtracted
                            + " openSkyLight=" + skyLight + " worldTime=" + world.getWorldTime();
                    check(subtracted == 15, desc + " expected skylightSubtracted=15");
                    check(skyLight == 0, desc + " expected openSkyLight=0");
                    check(DarknessRules.isBlackout(world.getWorldTime()),
                            desc + " expected blackout rule true");
                    pass(desc + " | " + earlierObservations);
                    return;
                }
                default:
                    return;
            }
        } catch (Throwable t) {
            fail(t.getMessage() == null ? t.toString() : t.getClass().getSimpleName() + ": " + t.getMessage());
        }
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
