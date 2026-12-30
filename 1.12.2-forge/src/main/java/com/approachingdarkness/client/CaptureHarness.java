package com.approachingdarkness.client;

import java.io.File;
import java.io.FileWriter;
import java.util.List;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.approachingdarkness.rules.DarknessRules;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.text.ITextComponent;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * CI-only client capture harness (enabled with -Dapproachingdarkness.capture=true).
 *
 * <p>Runs inside a real Minecraft client launched by mc-runtime-test. Once the
 * auto-created integrated-server world is loaded, it builds a small torch-lit
 * camp scene out of real blocks, runs the mod's /ad night new command plus a
 * Minecraft /title, then saves two genuine framebuffer screenshots through
 * vanilla {@link ScreenShotHelper}: one banner shot with the title + HUD and
 * one clean HUD-hidden shot for the avatar. Nothing in here runs in normal play.</p>
 */
@SideOnly(Side.CLIENT)
public final class CaptureHarness {
    private static final Logger LOGGER = LogManager.getLogger("approachingdarkness");
    private static final int GROUND_RADIUS = 8;
    private static final int CLEAR_HEIGHT = 12;
    private static final int WAIT_SCENE_SETTLE_TICKS = 6;
    private static final int WAIT_NIGHT_RENDER_TICKS = 24;
    private static final int WAIT_AVATAR_TITLE_DELAY_TICKS = 3;
    private static final int WAIT_AVATAR_TITLE_TICKS = 18;

    private int stage = 0;
    private int stageTicks = 0;
    private volatile boolean sceneReady = false;
    private volatile String sceneError = null;
    private boolean finished = false;

    public CaptureHarness() {
        LOGGER.info("[ApproachingDarkness] capture harness enabled (CI screenshots, real client frames)");
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || finished) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.world == null || mc.player == null || mc.currentScreen != null) {
            return;
        }
        if (mc.player.ticksExisted < 2) {
            return;
        }
        try {
            tick(mc);
        } catch (Throwable t) {
            fail(mc, t);
        }
    }

    private void tick(Minecraft mc) {
        stageTicks++;
        switch (stage) {
            case 0:
                startSceneBuild(mc);
                break;
            case 1:
                if (sceneError != null) {
                    throw new IllegalStateException("scene build failed: " + sceneError);
                }
                if (!sceneReady || stageTicks < WAIT_SCENE_SETTLE_TICKS) {
                    return;
                }
                lockCamera(mc);
                issueNightAndTitle(mc);
                stage = 2;
                stageTicks = 0;
                break;
            case 2:
                lockCamera(mc);
                holdTorch(mc);
                if (stageTicks < WAIT_NIGHT_RENDER_TICKS) {
                    return;
                }
                boolean active = ClientHooks.isBlackoutClient();
                LOGGER.info("[ApproachingDarkness] capture: banner frame worldTime={} phase={} blackoutActive={} resolution={}x{}",
                        mc.world.getWorldTime(), DarknessRules.moonPhase(mc.world.getWorldTime()),
                        active, mc.displayWidth, mc.displayHeight);
                saveScreenshot(mc, "blackout-banner.png");
                stage = 3;
                stageTicks = 0;
                break;
            case 3:
                lockCamera(mc);
                holdTorch(mc);
                if (stageTicks < WAIT_AVATAR_TITLE_DELAY_TICKS) {
                    return;
                }
                issueAvatarTitle(mc);
                stage = 4;
                stageTicks = 0;
                break;
            case 4:
                lockCamera(mc);
                holdTorch(mc);
                if (stageTicks < WAIT_AVATAR_TITLE_TICKS) {
                    return;
                }
                LOGGER.info("[ApproachingDarkness] capture: avatar frame worldTime={} phase={} blackoutActive={}",
                        mc.world.getWorldTime(), DarknessRules.moonPhase(mc.world.getWorldTime()),
                        ClientHooks.isBlackoutClient());
                saveScreenshot(mc, "blackout-avatar.png");
                writeResult(mc, true, "banner=blackout-banner.png avatar=blackout-avatar.png");
                finished = true;
                break;
            default:
                break;
        }
    }

    private void startSceneBuild(final Minecraft mc) {
        final IntegratedServer server = mc.getIntegratedServer();
        if (server == null) {
            return;
        }
        stage = 1;
        stageTicks = 0;
        sceneReady = false;
        sceneError = null;
        LOGGER.info("[ApproachingDarkness] capture: world ready, scheduling camp scene build");
        server.addScheduledTask(new Runnable() {
            @Override
            public void run() {
                try {
                    buildScene(server);
                    sceneReady = true;
                    LOGGER.info("[ApproachingDarkness] capture: camp scene built");
                } catch (Throwable t) {
                    sceneError = String.valueOf(t);
                    LOGGER.error("[ApproachingDarkness] capture: camp scene build failed", t);
                }
            }
        });
    }

    private void issueNightAndTitle(final Minecraft mc) {
        final IntegratedServer server = mc.getIntegratedServer();
        if (server == null) {
            return;
        }
        LOGGER.info("[ApproachingDarkness] capture: issuing /ad night new and title commands");
        server.addScheduledTask(new Runnable() {
            @Override
            public void run() {
                exec(server, "gamerule doDaylightCycle false");
                exec(server, "weather clear");
                exec(server, "ad night new");
                exec(server, "title @a times 0 100 10");
                exec(server, "title @a title {\"text\":\"Approaching Darkness\",\"color\":\"white\",\"bold\":true}");
                exec(server, "title @a subtitle {\"text\":\"New Moon nights are pitch black - no natural light\",\"color\":\"gray\"}");
            }
        });
    }


    private void issueAvatarTitle(final Minecraft mc) {
        final IntegratedServer server = mc.getIntegratedServer();
        if (server == null) {
            return;
        }
        LOGGER.info("[ApproachingDarkness] capture: issuing square-avatar title");
        server.addScheduledTask(new Runnable() {
            @Override
            public void run() {
                exec(server, "title @a clear");
                exec(server, "title @a times 0 100 10");
                exec(server, "title @a title {\"text\":\"Approaching\",\"color\":\"white\",\"bold\":true}");
                exec(server, "title @a subtitle {\"text\":\"Darkness\",\"color\":\"white\",\"bold\":true}");
            }
        });
    }

    private void issueServerCommands(Minecraft mc, final String... commands) {
        final IntegratedServer server = mc.getIntegratedServer();
        if (server == null) {
            return;
        }
        server.addScheduledTask(new Runnable() {
            @Override
            public void run() {
                for (String command : commands) {
                    exec(server, command);
                }
            }
        });
    }

    private static void exec(MinecraftServer server, String command) {
        int result = server.getCommandManager().executeCommand(server, command);
        LOGGER.info("[ApproachingDarkness] capture: command '{}' -> result={}", command, result);
    }

    private void lockCamera(Minecraft mc) {
        mc.player.rotationYaw = 0.0F;
        mc.player.rotationPitch = 10.0F;
        mc.player.rotationYawHead = 0.0F;
        mc.player.prevRotationYaw = 0.0F;
        mc.player.prevRotationPitch = 10.0F;
        mc.player.renderYawOffset = 0.0F;
        mc.player.prevRenderYawOffset = 0.0F;
    }

    private void holdTorch(Minecraft mc) {
        mc.player.inventory.currentItem = 0;
        if (mc.player.inventory.getStackInSlot(0).isEmpty()) {
            mc.player.inventory.setInventorySlotContents(0, new ItemStack(Blocks.TORCH));
        }
    }

    private void saveScreenshot(Minecraft mc, String name) {
        File base = new File(System.getProperty("approachingdarkness.captureDir", "."));
        File directory = new File(base, "screenshots");
        if (!directory.exists() && !directory.mkdirs()) {
            throw new IllegalStateException("could not create capture directory " + directory.getAbsolutePath());
        }
        ITextComponent message = ScreenShotHelper.saveScreenshot(base, name, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        File file = new File(directory, name);
        LOGGER.info("[ApproachingDarkness] capture: saved {} exists={} bytes={} message={}",
                file.getAbsolutePath(), file.exists(), file.length(), message == null ? "null" : message.getUnformattedText());
        if (!file.isFile() || file.length() == 0L) {
            throw new IllegalStateException("screenshot was not written: " + file.getAbsolutePath());
        }
    }

    private void fail(Minecraft mc, Throwable t) {
        LOGGER.error("[ApproachingDarkness] capture: FAILED at stage {}", stage, t);
        if (mc != null) {
            mc.gameSettings.hideGUI = false;
        }
        writeResult(mc, false, String.valueOf(t));
        finished = true;
    }

    private void writeResult(Minecraft mc, boolean ok, String detail) {
        String marker = "APPROACHING_DARKNESS_CAPTURE: " + (ok ? "PASS" : "FAIL") + " " + detail;
        LOGGER.info("[ApproachingDarkness] {}", marker);
        String path = System.getProperty("approachingdarkness.captureResult", "capture-result.txt");
        try (FileWriter writer = new FileWriter(path)) {
            writer.write(marker + "\n");
            if (mc != null && mc.world != null) {
                writer.write("worldTime=" + mc.world.getWorldTime()
                        + " phase=" + DarknessRules.moonPhase(mc.world.getWorldTime())
                        + " blackoutActive=" + ClientHooks.isBlackoutClient() + "\n");
            }
        } catch (Exception e) {
            LOGGER.error("[ApproachingDarkness] capture: could not write result {}", path, e);
        }
    }

    // ------------------------------------------------------------------
    // Server-thread scene construction (all real blocks in the real world)
    // ------------------------------------------------------------------

    private static void buildScene(MinecraftServer server) {
        WorldServer world = server.getWorld(0);
        if (world == null) {
            throw new IllegalStateException("overworld missing");
        }
        List<EntityPlayerMP> players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) {
            throw new IllegalStateException("no player present");
        }
        EntityPlayerMP player = players.get(0);
        int cx = MathHelper.floor(player.posX);
        int cz = MathHelper.floor(player.posZ);
        int topY = world.getTopSolidOrLiquidBlock(new BlockPos(cx, 0, cz)).getY();
        int gy = Math.max(63, topY);

        WorldInfo info = world.getWorldInfo();
        info.setRaining(false);
        info.setThunderTime(0);
        info.setRainTime(0);
        info.setCleanWeatherTime(1000000);

        IBlockState air = Blocks.AIR.getDefaultState();
        IBlockState grass = Blocks.GRASS.getDefaultState();
        IBlockState path = Blocks.GRASS_PATH.getDefaultState();
        IBlockState dirt = Blocks.DIRT.getDefaultState();
        IBlockState torch = Blocks.TORCH.getDefaultState();

        // Clear a box above the clearing.
        for (int dx = -GROUND_RADIUS; dx <= GROUND_RADIUS; dx++) {
            for (int dz = -GROUND_RADIUS; dz <= GROUND_RADIUS; dz++) {
                for (int dy = 1; dy <= CLEAR_HEIGHT; dy++) {
                    BlockPos pos = new BlockPos(cx + dx, gy + dy, cz + dz);
                    if (!world.isAirBlock(pos)) {
                        world.setBlockState(pos, air, 2);
                    }
                }
            }
        }

        // Solid ground: grass field with a dirt foundation and a central path.
        for (int dx = -GROUND_RADIUS; dx <= GROUND_RADIUS; dx++) {
            for (int dz = -GROUND_RADIUS; dz <= GROUND_RADIUS; dz++) {
                for (int dy = -2; dy <= -1; dy++) {
                    world.setBlockState(new BlockPos(cx + dx, gy + dy, cz + dz), dirt, 2);
                }
                IBlockState top = (dx >= -1 && dx <= 1 && dz >= 0 && dz <= 10) ? path : grass;
                world.setBlockState(new BlockPos(cx + dx, gy, cz + dz), top, 2);
            }
        }

        // Three real block trees flanking the path.
        buildTree(world, cx - 5, gy + 1, cz + 4, 5, 0);
        buildTree(world, cx + 5, gy + 1, cz + 4, 5, 1);
        buildTree(world, cx - 6, gy + 1, cz + 9, 6, 1);
        buildTree(world, cx + 6, gy + 1, cz + 9, 6, 0);

        // Small camp props on the right side.
        world.setBlockState(new BlockPos(cx + 4, gy + 1, cz + 2), Blocks.CRAFTING_TABLE.getDefaultState(), 2);
        world.setBlockState(new BlockPos(cx + 5, gy + 1, cz + 2), Blocks.FURNACE.getDefaultState(), 2);
        world.setBlockState(new BlockPos(cx - 4, gy + 1, cz + 2), Blocks.CHEST.getDefaultState(), 2);

        // Torches lining the path (real light sources so the blackout contrast is visible).
        int[][] torchOffsets = {
                {-2, 2}, {2, 2}, {-2, 5}, {2, 5},
                {-2, 8}, {2, 8}, {-4, 0}, {4, 0},
                {-4, 6}, {4, 6}
        };
        for (int[] o : torchOffsets) {
            BlockPos pos = new BlockPos(cx + o[0], gy + 1, cz + o[1]);
            world.setBlockState(pos, torch, 3);
            world.checkLightFor(net.minecraft.world.EnumSkyBlock.BLOCK, pos);
            world.checkLightFor(net.minecraft.world.EnumSkyBlock.BLOCK, pos.up());
        }

        // Scatter tall grass and a few flowers away from the path and props.
        for (int dx = -7; dx <= 7; dx++) {
            for (int dz = -2; dz <= 10; dz++) {
                if (Math.abs(dx) <= 2 && dz >= -1 && dz <= 10) {
                    continue;
                }
                if (dx >= 3 && dx <= 5 && dz >= 1 && dz <= 3) {
                    continue;
                }
                if (dx >= -5 && dx <= -3 && dz >= 1 && dz <= 2) {
                    continue;
                }
                int hash = Math.floorMod(dx * 37 + dz * 17 + dx * dz * 5, 23);
                BlockPos base = new BlockPos(cx + dx, gy + 1, cz + dz);
                if (hash == 0 && world.isAirBlock(base)) {
                    world.setBlockState(base, Blocks.TALLGRASS.getStateFromMeta(1), 2);
                } else if (hash == 7 && world.isAirBlock(base)) {
                    world.setBlockState(base, (dx < 0 ? Blocks.RED_FLOWER : Blocks.YELLOW_FLOWER).getDefaultState(), 2);
                }
            }
        }

        // Put the player on the path centre, facing down the lit trail.
        player.rotationYaw = 0.0F;
        player.rotationPitch = 10.0F;
        player.setPositionAndUpdate(cx + 0.5D, gy + 1.0D, cz + 0.5D);
        player.inventory.currentItem = 0;
        player.inventory.setInventorySlotContents(0, new ItemStack(Blocks.TORCH));
        player.inventoryContainer.detectAndSendChanges();
    }

    private static void buildTree(WorldServer world, int x, int y, int z, int height, int leafMeta) {
        IBlockState log = Blocks.LOG.getStateFromMeta(leafMeta);
        IBlockState leaves = Blocks.LEAVES.getStateFromMeta(leafMeta);
        for (int i = 0; i < height; i++) {
            world.setBlockState(new BlockPos(x, y + i, z), log, 2);
        }
        int top = y + height;
        for (int dy = -2; dy <= 1; dy++) {
            int radius = dy <= -1 ? 2 : 1;
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (dx == 0 && dz == 0 && dy <= 0) {
                        continue;
                    }
                    if (radius == 2 && Math.abs(dx) == 2 && Math.abs(dz) == 2) {
                        continue;
                    }
                    BlockPos pos = new BlockPos(x + dx, top + dy, z + dz);
                    if (world.isAirBlock(pos)) {
                        world.setBlockState(pos, leaves, 2);
                    }
                }
            }
        }
    }
}
