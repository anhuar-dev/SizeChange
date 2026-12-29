package dev.anhuar.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.anhuar.SizeChange;
import dev.anhuar.menu.MainMenu;
import dev.anhuar.util.DurationUtil;
import dev.anhuar.util.MessageUtil;
import dev.anhuar.util.Tasks;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.function.Consumer;

import static dev.anhuar.command.Arguments.advanced;
import static dev.anhuar.command.Arguments.duration;
import static dev.anhuar.command.Arguments.guarded;
import static dev.anhuar.command.Arguments.permission;
import static dev.anhuar.command.Arguments.player;
import static dev.anhuar.command.Arguments.size;
import static dev.anhuar.command.Arguments.usage;
import static io.papermc.paper.command.brigadier.Commands.literal;

// /sizechange, the only main command. Alone it opens the menu. Players get just set, reset, wand, create and reload; the rest is behind
// Arguments.advanced.
public class SizeCommand {

    private static final String SET = "sizechange.permanent.set";
    private static final String RESET = "sizechange.permanent.reset";
    private static final String TEMPORARY_SET = "sizechange.temporary.set";
    private static final String TEMPORARY_CLEAR = "sizechange.temporary.clear";
    private static final String TEMPORARY_EXTEND = "sizechange.temporary.extend";

    private final SizeChange plugin;

    public SizeCommand(SizeChange plugin) {
        this.plugin = plugin;
    }

    public void register() {
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(root().build(), "Main command of the SizeChange plugin"));
    }

    private LiteralArgumentBuilder<CommandSourceStack> root() {
        RegionCommand regions = new RegionCommand(plugin);
        return literal("sizechange")
                .requires(permission("sizechange.help"))
                .executes(this::executeMenu)
                .then(literal("set")
                        .requires(permission(SET, TEMPORARY_SET))
                        .executes(usage("/sizechange set <player> <size> [duration]"))
                        .then(player().then(size()
                                .executes(guarded(SET, this::executePermanentSet))
                                .then(duration().requires(permission(TEMPORARY_SET))
                                        .executes(this::executeTemporarySet)))))
                .then(literal("reset")
                        .requires(permission(RESET))
                        .executes(usage("/sizechange reset <player>"))
                        .then(player().executes(this::executePermanentReset)))
                .then(literal("extend")
                        .requires(advanced(TEMPORARY_EXTEND))
                        .executes(usage("/sizechange extend <player> <duration>"))
                        .then(player().then(duration().executes(this::executeTemporaryExtend))))
                .then(literal("clear")
                        .requires(advanced(TEMPORARY_CLEAR))
                        .executes(usage("/sizechange clear <player>"))
                        .then(player().executes(this::executeTemporaryClear)))
                .then(literal("view")
                        .requires(advanced("sizechange.view"))
                        .executes(usage("/sizechange view <player>"))
                        .then(player().executes(this::executeView)))
                .then(regions.wandNode())
                .then(regions.createNode())
                .then(regions.node())
                .then(literal("combat")
                        .requires(advanced("sizechange.combat.check", "sizechange.combat.clear"))
                        .executes(usage("/sizechange combat <check|clear> <player>"))
                        .then(literal("check")
                                .requires(permission("sizechange.combat.check"))
                                .executes(usage("/sizechange combat check <player>"))
                                .then(player().executes(this::executeCombatCheck)))
                        .then(literal("clear")
                                .requires(permission("sizechange.combat.clear"))
                                .executes(usage("/sizechange combat clear <player>"))
                                .then(player().executes(this::executeCombatClear))))
                .then(literal("info")
                        .requires(advanced("sizechange.info"))
                        .executes(this::executeInfo))
                .then(literal("reload")
                        .requires(permission("sizechange.reload"))
                        .executes(this::executeReload))
                // Old spellings, see Arguments.isConsole.
                .then(literal("permanent")
                        .requires(Arguments::isConsole)
                        .then(literal("set").then(player().then(size().executes(this::executePermanentSet))))
                        .then(literal("reset").then(player().executes(this::executePermanentReset))))
                .then(literal("temporary")
                        .requires(Arguments::isConsole)
                        .then(literal("set").then(player().then(size().then(duration()
                                .executes(this::executeTemporarySet)))))
                        .then(literal("clear").then(player().executes(this::executeTemporaryClear)))
                        .then(literal("extend").then(player().then(duration()
                                .executes(this::executeTemporaryExtend)))));
    }

    // The menu, or the help for the console and for whoever may not open it.
    private int executeMenu(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!(sender instanceof Player player) || !new MainMenu(plugin).open(player)) {
            MessageUtil.sendMessage(sender, "help-main");
        }
        return 1;
    }

    // Finds the target and runs `action` on the target's own thread, which is the
    // current one everywhere but on Folia.
    private int withTarget(CommandContext<CommandSourceStack> context, Consumer<Player> action) {
        Player target = Arguments.target(context);
        if (target == null) {
            return 0;
        }
        Tasks.run(plugin, target, () -> action.accept(target));
        return 1;
    }

    // Returns 0 after telling the sender the duration is invalid.
    private long parseDuration(CommandSender sender, String duration) {
        long millis = DurationUtil.parse(duration);
        if (millis <= 0) {
            MessageUtil.sendMessage(sender, "invalid-duration");
            return 0;
        }
        return millis;
    }

    private int executePermanentSet(CommandContext<CommandSourceStack> context) {
        return changePermanent(context, context.getArgument("size", Double.class), "size-set");
    }

    private int executePermanentReset(CommandContext<CommandSourceStack> context) {
        return changePermanent(context, 1.0, "size-reset");
    }

    private int changePermanent(CommandContext<CommandSourceStack> context, double size, String messageKey) {
        CommandSender sender = context.getSource().getSender();
        return withTarget(context, target -> {
            var managers = plugin.getManagerHandler();
            if (!managers.getPlayerDataManager().setPermanentSize(target.getUniqueId(), size)) {
                MessageUtil.sendMessage(sender, "error-loading-data");
                return;
            }
            managers.getOverrideManager().refresh(target, true);

            MessageUtil.sendMessage(sender, messageKey,
                    new MessageUtil.PlaceholderBuilder()
                            .add("player", target.getName())
                            .add("size", size)
                            .build());
            if (!sender.equals(target)) {
                MessageUtil.sendMessage(target, "size-changed",
                        MessageUtil.placeholder("size", String.valueOf(size)));
            }
        });
    }

    private int executeView(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        return withTarget(context, target -> {
            var managers = plugin.getManagerHandler();
            Double size = managers.getPlayerDataManager().getPermanentSize(target.getUniqueId());
            if (size == null) {
                MessageUtil.sendMessage(sender, "error-loading-data");
                return;
            }

            var placeholders = new MessageUtil.PlaceholderBuilder()
                    .add("player", target.getName())
                    .add("size", size);
            var temporary = managers.getTemporarySizeManager().getTemporarySize(target.getUniqueId());
            if (temporary == null) {
                MessageUtil.sendMessage(sender, "size-view", placeholders.build());
            } else {
                MessageUtil.sendMessage(sender, "size-view-temp", placeholders
                        .add("temp_size", temporary.getTemporarySize())
                        .add("remaining", DurationUtil.format(temporary.getRemainingTime()))
                        .build());
            }
        });
    }

    private int executeTemporarySet(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        double size = context.getArgument("size", Double.class);
        String duration = context.getArgument("duration", String.class);
        long millis = parseDuration(sender, duration);
        if (millis == 0) {
            return 0;
        }

        return withTarget(context, target -> {
            if (!plugin.getManagerHandler().getTemporarySizeManager().set(target, size, millis)) {
                MessageUtil.sendMessage(sender, "error-loading-data");
                return;
            }

            var placeholders = new MessageUtil.PlaceholderBuilder()
                    .add("player", target.getName())
                    .add("size", size)
                    .add("duration", duration)
                    .build();
            MessageUtil.sendMessage(sender, "temp-size-set", placeholders);
            if (!sender.equals(target)) {
                MessageUtil.sendMessage(target, "temp-size-applied", placeholders);
            }
        });
    }

    private int executeTemporaryExtend(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String duration = context.getArgument("duration", String.class);
        long millis = parseDuration(sender, duration);
        if (millis == 0) {
            return 0;
        }

        return withTarget(context, target -> {
            var updated = plugin.getManagerHandler().getTemporarySizeManager().extend(target.getUniqueId(), millis);
            if (updated == null) {
                MessageUtil.sendMessage(sender, "temp-size-none",
                        MessageUtil.placeholder("player", target.getName()));
                return;
            }

            var placeholders = new MessageUtil.PlaceholderBuilder()
                    .add("player", target.getName())
                    .add("duration", duration)
                    .add("remaining", DurationUtil.format(updated.getRemainingTime()))
                    .build();
            MessageUtil.sendMessage(sender, "temp-size-extended", placeholders);
            if (!sender.equals(target)) {
                MessageUtil.sendMessage(target, "temp-size-extended-target", placeholders);
            }
        });
    }

    private int executeTemporaryClear(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        return withTarget(context, target -> {
            boolean cleared = plugin.getManagerHandler().getTemporarySizeManager().clear(target, true);
            MessageUtil.sendMessage(sender, cleared ? "temp-size-cleared" : "temp-size-none",
                    MessageUtil.placeholder("player", target.getName()));
        });
    }

    private int executeCombatCheck(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        return withTarget(context, target -> {
            var combat = plugin.getManagerHandler().getCombatTagManager();
            boolean tagged = combat.isTagged(target.getUniqueId());
            MessageUtil.sendMessage(sender, tagged ? "combat-check-tagged" : "combat-check-untagged",
                    new MessageUtil.PlaceholderBuilder()
                            .add("player", target.getName())
                            .add("seconds", combat.getRemainingSeconds(target.getUniqueId()))
                            .build());
        });
    }

    private int executeCombatClear(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        return withTarget(context, target -> {
            var combat = plugin.getManagerHandler().getCombatTagManager();
            boolean tagged = combat.isTagged(target.getUniqueId());
            if (tagged) {
                combat.clear(target);
            }
            MessageUtil.sendMessage(sender, tagged ? "combat-cleared" : "combat-not-tagged",
                    MessageUtil.placeholder("player", target.getName()));
        });
    }

    private int executeInfo(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();

        String version = plugin.getPluginMeta().getVersion();
        String database = plugin.getSetting().getString("DATABASE.TYPE");
        int activeTemp = plugin.getManagerHandler().getTemporarySizeManager().activeCount();

        var regionManager = plugin.getManagerHandler().getRegionManager();
        int regions = regionManager.getDenyRegions().size() + regionManager.getSizeRegions().size();

        var worldManager = plugin.getManagerHandler().getWorldManager();
        int worlds = worldManager.getDenyWorlds().size() + worldManager.getSizeWorlds().size();

        int combatTagged = plugin.getManagerHandler().getCombatTagManager().activeCount();
        int attributeModifiers = plugin.getManagerHandler().getAttributeModifierManager().activeCount();

        MessageUtil.sendMessage(sender, "info",
                new MessageUtil.PlaceholderBuilder()
                        .add("version", version)
                        .add("database", database)
                        .add("active_temp", activeTemp)
                        .add("regions", regions)
                        .add("own_regions", regionManager.getStore().all().size())
                        .add("worldguard", regionManager.usesWorldGuard() ? "on" : "off")
                        .add("worlds", worlds)
                        .add("combat", combatTagged)
                        .add("attributes", attributeModifiers)
                        .build());

        return 1;
    }

    private int executeReload(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();

        plugin.getSetting().reload();
        plugin.getMessage().reload();
        plugin.getMenu().reload();

        plugin.getManagerHandler().getRegionManager().reload();
        plugin.getManagerHandler().getWorldManager().reload();
        plugin.getManagerHandler().getCombatTagManager().reload();
        plugin.getManagerHandler().getAttributeModifierManager().reload();
        plugin.getManagerHandler().getOverrideManager().recheckAll();

        // COMMANDS.ADVANCED may have changed what each player can complete.
        Bukkit.getOnlinePlayers().forEach(player -> Tasks.run(plugin, player, player::updateCommands));

        MessageUtil.sendMessage(sender, "reload");

        return 1;
    }
}
