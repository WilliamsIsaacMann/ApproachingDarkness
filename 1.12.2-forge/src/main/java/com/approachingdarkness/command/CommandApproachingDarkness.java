package com.approachingdarkness.command;

import com.approachingdarkness.rules.DarknessRules;
import com.approachingdarkness.stage.MoonStageEnforcer;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.world.WorldServer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * /approachingdarkness (aliases: /ad, /darkness)
 *
 * <ul>
 *   <li>{@code /ad status} - current moon stage, tonight's stage, blackout state.</li>
 *   <li>{@code /ad night [0-7|name]} - set tonight's stage AND jump to that
 *       night's midnight (defaults to new moon).</li>
 *   <li>{@code /ad moon set <0-7|name> [now]} - set tonight's stage, keeping
 *       the time of day (append {@code now} to jump to that night's midnight).</li>
 *   <li>{@code /ad moon get} - same as status.</li>
 *   <li>{@code /ad moon next} - advance tonight to the next stage.</li>
 *   <li>{@code /ad moon list} - list all 8 stages.</li>
 *   <li>{@code /ad moon clear} - forget a remembered stage for tonight.</li>
 * </ul>
 */
public final class CommandApproachingDarkness extends CommandBase {
    private static final Logger LOGGER = LogManager.getLogger("approachingdarkness");

    private static final String GOLD = "\u00A76";
    private static final String AQUA = "\u00A7b";
    private static final String GRAY = "\u00A77";
    private static final String DARK_GRAY = "\u00A78";
    private static final String GREEN = "\u00A7a";
    private static final String RED = "\u00A7c";
    private static final String WHITE = "\u00A7f";

    @Override
    public String getName() {
        return "approachingdarkness";
    }

    @Override
    public List<String> getAliases() {
        return Arrays.asList("ad", "darkness");
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/approachingdarkness <status|night [stage]|moon [get|set <stage> [now]|next|list|clear]|help>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 0;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        WorldServer world = server == null ? null : server.getWorld(0);
        if (world == null) {
            throw new CommandException("The overworld is not loaded.");
        }
        String sub = args.length == 0 ? "status" : args[0].toLowerCase(Locale.ROOT);
        if ("help".equals(sub)) {
            sendHelp(sender);
            return;
        }
        if ("status".equals(sub)) {
            sendStatus(sender, world);
            return;
        }
        if ("night".equals(sub)) {
            handleNight(server, sender, world, args);
            return;
        }
        if ("moon".equals(sub) || "stage".equals(sub) || "phase".equals(sub)) {
            handleMoon(server, sender, world, args);
            return;
        }
        sender.sendMessage(new TextComponentString(RED + "Unknown subcommand '" + args[0] + "'."));
        sendHelp(sender);
    }

    private void handleNight(MinecraftServer server, ICommandSender sender, WorldServer world, String[] args)
            throws CommandException {
        int phase = DarknessRules.NEW_MOON_PHASE;
        if (args.length > 1) {
            phase = DarknessRules.parsePhase(args[1]);
            if (phase < 0) {
                throw new CommandException("Unknown moon stage '" + args[1] + "'. Use 0-7 or a name: "
                        + "full, waning_gibbous, last_quarter, waning_crescent, new, waxing_crescent, "
                        + "first_quarter, waxing_gibbous.");
            }
        }
        applyPhase(server, sender, world, phase, true);
    }

    private void handleMoon(MinecraftServer server, ICommandSender sender, WorldServer world, String[] args)
            throws CommandException {
        String action = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "get";
        if ("get".equals(action) || "status".equals(action) || "show".equals(action)) {
            sendStatus(sender, world);
            return;
        }
        if ("list".equals(action)) {
            sendList(sender, world);
            return;
        }
        if ("clear".equals(action)) {
            MoonStageEnforcer.reset();
            LOGGER.info("[ApproachingDarkness] {} cleared the remembered stage for tonight", sender.getName());
            sender.sendMessage(new TextComponentString(GOLD + "Cleared the remembered moon stage for tonight; "
                    + "future nights follow the normal vanilla cycle (world time was not changed)."));
            return;
        }
        if ("next".equals(action)) {
            int currentTonight = effectiveStageForTonight(world);
            applyPhase(server, sender, world, (currentTonight + 1) % DarknessRules.PHASE_COUNT, false);
            return;
        }
        if ("set".equals(action)) {
            if (args.length < 3) {
                throw new CommandException("Usage: /approachingdarkness moon set <0-7|full|waning_gibbous|"
                        + "last_quarter|waning_crescent|new|waxing_crescent|first_quarter|waxing_gibbous> [now]");
            }
            int phase = DarknessRules.parsePhase(args[2]);
            if (phase < 0) {
                throw new CommandException("Unknown moon stage '" + args[2] + "'. Use 0-7 or a name: full, "
                        + "waning_gibbous, last_quarter, waning_crescent, new, waxing_crescent, "
                        + "first_quarter, waxing_gibbous.");
            }
            boolean jumpToNight = args.length >= 4
                    && ("now".equalsIgnoreCase(args[3]) || "night".equalsIgnoreCase(args[3]));
            applyPhase(server, sender, world, phase, jumpToNight);
            return;
        }
        throw new CommandException("Usage: /approachingdarkness moon <get|set <stage> [now]|next|list|clear>");
    }

    private void applyPhase(MinecraftServer server, ICommandSender sender, WorldServer world, int phase,
                            boolean jumpToNight) {
        long oldTime = world.getWorldTime();
        int previousTonight = effectiveStageForTonight(world);
        long newTime = jumpToNight
                ? DarknessRules.timeForNightNow(oldTime, phase)
                : DarknessRules.timeForPhaseTonight(oldTime, phase);
        world.setWorldTime(newTime);
        MoonStageEnforcer.setPending(phase);
        MoonStageEnforcer.syncTime(server, world);

        long newDay = Math.floorDiv(newTime, (long) DarknessRules.TICKS_PER_DAY);
        long dayDelta = newDay - Math.floorDiv(oldTime, (long) DarknessRules.TICKS_PER_DAY);
        LOGGER.info("[ApproachingDarkness] {} set tonight's moon stage to {} ({}) at worldTime {} -> {} "
                        + "({}; previous stage for tonight {}, day shift {})",
                sender.getName(), phase, DarknessRules.phaseName(phase), oldTime, newTime,
                jumpToNight ? "jumped to that night's midnight" : "time of day kept",
                previousTonight, dayDelta);

        if (jumpToNight) {
            sender.sendMessage(new TextComponentString(GOLD + "Moon stage for tonight set to " + AQUA + phase
                    + " (" + DarknessRules.phaseName(phase) + ")" + GOLD + "; clock jumped to that night's "
                    + "midnight (" + DarknessRules.clockTime(newTime) + ", day " + newDay + ")."));
        } else {
            sender.sendMessage(new TextComponentString(GOLD + "Moon stage for tonight set to " + AQUA + phase
                    + " (" + DarknessRules.phaseName(phase) + ")" + GOLD + "."));
            if (dayDelta == 0) {
                sender.sendMessage(new TextComponentString(GRAY + "Time of day unchanged ("
                        + DarknessRules.clockTime(newTime) + "); tonight already had stage " + previousTonight + "."));
            } else {
                sender.sendMessage(new TextComponentString(GRAY + "World day shifted forward " + dayDelta
                        + " day(s); time of day (" + DarknessRules.clockTime(newTime) + ") unchanged (was stage "
                        + previousTonight + " for tonight)."));
            }
        }
        if (phase == DarknessRules.NEW_MOON_PHASE) {
            sender.sendMessage(new TextComponentString(RED + "New Moon: once the sun is fully gone, the sky, moon, "
                    + "stars and all natural light go pitch black."));
        } else {
            sender.sendMessage(new TextComponentString(GRAY + "That is a normal vanilla moon stage; "
                    + "nights stay normally lit."));
        }
        if (jumpToNight) {
            if (phase == DarknessRules.NEW_MOON_PHASE) {
                sender.sendMessage(new TextComponentString(DARK_GRAY + "Look at the sky now: the natural light "
                        + "should already be pitch black."));
            }
            sender.sendMessage(new TextComponentString(DARK_GRAY + "Stage is remembered until this night ends, "
                    + "even if world time is changed."));
        } else {
            sender.sendMessage(new TextComponentString(DARK_GRAY + "Stage is remembered until this night ends "
                    + "(even after /time set). Use " + WHITE + "/ad night " + phase + DARK_GRAY + " to jump "
                    + "straight to that night's midnight."));
        }
    }

    private static int effectiveStageForTonight(WorldServer world) {
        int pending = MoonStageEnforcer.pendingPhase();
        return pending >= 0 ? pending : DarknessRules.phaseForTonight(world.getWorldTime());
    }

    private void sendStatus(ICommandSender sender, WorldServer world) {
        long time = world.getWorldTime();
        long day = Math.floorDiv(time, (long) DarknessRules.TICKS_PER_DAY);
        long timeOfDay = Math.floorMod(time, (long) DarknessRules.TICKS_PER_DAY);
        int phaseNow = DarknessRules.moonPhase(time);
        int pending = MoonStageEnforcer.pendingPhase();
        int phaseTonight = pending >= 0 ? pending : DarknessRules.phaseForTonight(time);
        boolean night = DarknessRules.isNight(time);
        boolean blackoutNow = DarknessRules.isBlackout(time);
        boolean blackoutTonight = phaseTonight == DarknessRules.NEW_MOON_PHASE;

        sender.sendMessage(new TextComponentString(DARK_GRAY + "---- " + GOLD + "Approaching Darkness"
                + DARK_GRAY + " ----"));
        sender.sendMessage(new TextComponentString(GRAY + "Current moon stage: " + AQUA + phaseNow
                + " (" + DarknessRules.phaseName(phaseNow) + ")"));
        sender.sendMessage(new TextComponentString(GRAY + "Stage for tonight: " + AQUA + phaseTonight
                + " (" + DarknessRules.phaseName(phaseTonight) + ")"
                + (pending >= 0 ? GRAY + " [remembered]" : "")));
        sender.sendMessage(new TextComponentString(GRAY + "World: day " + day + ", tick " + timeOfDay
                + " (" + DarknessRules.clockTime(time) + ", "
                + (night ? "night - sun fully gone" : "sun not fully gone") + ")"));
        if (pending >= 0) {
            sender.sendMessage(new TextComponentString(GRAY + "Remembered /ad stage " + AQUA + pending
                    + " (" + DarknessRules.phaseName(pending) + ")" + GRAY + " is kept for tonight even after "
                    + "/time set; cleared when this night ends."));
        }
        sender.sendMessage(new TextComponentString(GRAY + "Pitch-black new-moon night now: "
                + (blackoutNow ? GREEN + "ACTIVE" : GRAY + "no")));
        sender.sendMessage(new TextComponentString(GRAY + "Pitch-black new-moon night tonight: "
                + (blackoutTonight ? GREEN + "YES" : GRAY + "no")));
        if (blackoutNow) {
            sender.sendMessage(new TextComponentString(DARK_GRAY + "Natural sky light is 0; the sky, moon, "
                    + "stars and clouds are hidden. Torches and lava still light the world."));
        } else if (blackoutTonight) {
            sender.sendMessage(new TextComponentString(DARK_GRAY + "The sun is not fully gone yet, or the clock "
                    + "is not at night. Use " + WHITE + "/ad night new" + DARK_GRAY + " to jump straight to "
                    + "that night's midnight."));
        } else {
            sender.sendMessage(new TextComponentString(DARK_GRAY + "Use " + WHITE + "/ad moon set new"
                    + DARK_GRAY + " (keeps time of day) or " + WHITE + "/ad night new"
                    + DARK_GRAY + " (jumps straight to midnight)."));
        }
    }

    private void sendList(ICommandSender sender, WorldServer world) {
        int tonight = effectiveStageForTonight(world);
        sender.sendMessage(new TextComponentString(DARK_GRAY + "---- " + GOLD + "Moon stages"
                + DARK_GRAY + " ----"));
        for (int i = 0; i < DarknessRules.PHASE_COUNT; i++) {
            String marker = "";
            if (i == tonight) {
                marker += GREEN + "  <- tonight";
            }
            if (i == DarknessRules.NEW_MOON_PHASE) {
                marker += RED + "  (pitch-black night)";
            }
            sender.sendMessage(new TextComponentString((i == tonight ? GOLD : GRAY) + " " + i + " "
                    + DarknessRules.phaseName(i) + marker));
        }
        sender.sendMessage(new TextComponentString(DARK_GRAY + "Set one with " + WHITE
                + "/ad night <0-7|name>" + DARK_GRAY + " (jumps to that night) or " + WHITE
                + "/ad moon set <0-7|name>" + DARK_GRAY + " (keeps time of day)."));
        sender.sendMessage(new TextComponentString(DARK_GRAY + "Names: " + WHITE
                + "full, waning_gibbous, last_quarter, waning_crescent, new, waxing_crescent, "
                + "first_quarter, waxing_gibbous"));
    }

    private void sendHelp(ICommandSender sender) {
        sender.sendMessage(new TextComponentString(DARK_GRAY + "---- " + GOLD + "Approaching Darkness"
                + DARK_GRAY + " ----"));
        sender.sendMessage(new TextComponentString(GOLD + "/ad status" + GRAY
                + " - current moon stage, tonight's stage and blackout state"));
        sender.sendMessage(new TextComponentString(GOLD + "/ad night [0-7|name]" + GRAY
                + " - set tonight's stage AND jump to that night's midnight (default: new moon)"));
        sender.sendMessage(new TextComponentString(GOLD + "/ad moon set <0-7|name> [now]" + GRAY
                + " - set tonight's stage, keep time of day (append 'now' to jump to midnight)"));
        sender.sendMessage(new TextComponentString(GOLD + "/ad moon get" + GRAY
                + " - same as /ad status"));
        sender.sendMessage(new TextComponentString(GOLD + "/ad moon next" + GRAY
                + " - advance tonight to the next moon stage"));
        sender.sendMessage(new TextComponentString(GOLD + "/ad moon list" + GRAY
                + " - list all 8 moon stages"));
        sender.sendMessage(new TextComponentString(GOLD + "/ad moon clear" + GRAY
                + " - forget a remembered stage for tonight"));
        sender.sendMessage(new TextComponentString(DARK_GRAY + "In 1.12.2 /time set <number> resets the world day "
                + "counter (moon phase to Full Moon). A stage set with /ad is remembered and restored automatically, "
                + "but /ad night new is the fastest way to jump to a pitch-black new-moon midnight."));
        sender.sendMessage(new TextComponentString(DARK_GRAY + "Aliases: /ad, /darkness"));
    }

    private static String[] stageChoices() {
        String[] names = DarknessRules.phaseInputs();
        String[] choices = new String[names.length + DarknessRules.PHASE_COUNT];
        for (int i = 0; i < DarknessRules.PHASE_COUNT; i++) {
            choices[i] = Integer.toString(i);
        }
        System.arraycopy(names, 0, choices, DarknessRules.PHASE_COUNT, names.length);
        return choices;
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args,
                                          @Nullable BlockPos targetPos) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, new String[]{"status", "night", "moon", "help"});
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if ("night".equals(sub) && args.length == 2) {
            return getListOfStringsMatchingLastWord(args, stageChoices());
        }
        boolean moon = "moon".equals(sub) || "stage".equals(sub) || "phase".equals(sub);
        if (moon && args.length == 2) {
            return getListOfStringsMatchingLastWord(args, new String[]{"get", "set", "next", "list", "clear"});
        }
        if (moon && args.length == 3 && "set".equalsIgnoreCase(args[1])) {
            return getListOfStringsMatchingLastWord(args, stageChoices());
        }
        if (moon && args.length == 4 && "set".equalsIgnoreCase(args[1])) {
            return getListOfStringsMatchingLastWord(args, new String[]{"now"});
        }
        return super.getTabCompletions(server, sender, args, targetPos);
    }
}
