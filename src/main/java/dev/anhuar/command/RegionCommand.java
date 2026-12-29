package dev.anhuar.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.anhuar.SizeChange;
import dev.anhuar.manager.RegionManager;
import dev.anhuar.manager.SelectionManager;
import dev.anhuar.manager.SelectionManager.Selection;
import dev.anhuar.manager.SizeManager;
import dev.anhuar.menu.MainMenu;
import dev.anhuar.menu.RulesMenu;
import dev.anhuar.model.Region;
import dev.anhuar.util.MessageUtil;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;

import static dev.anhuar.command.Arguments.advanced;
import static dev.anhuar.command.Arguments.permission;
import static dev.anhuar.command.Arguments.usage;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;

// /sizechange wand and /sizechange create, which is all it takes: wand -> two corners -> name -> size.
// Also /sizechange region ..., the advanced commands: priorities, new corners, importing
// from WorldGuard.
public class RegionCommand {

    private static final int PAGE_SIZE = 8;
    // "*" can never be a region name, so it is safe as "every region".
    private static final String EVERY = "*";

    private final SizeChange plugin;

    public RegionCommand(SizeChange plugin) {
        this.plugin = plugin;
    }

    // /sizechange wand [full]
    public LiteralArgumentBuilder<CommandSourceStack> wandNode() {
        return literal("wand")
                .requires(permission(SelectionManager.PERMISSION))
                .executes(context -> asPlayer(context, this::giveWand))
                .then(literal("full").executes(context -> asPlayer(context, this::expand)));
    }

    // /sizechange create [name]
    public LiteralArgumentBuilder<CommandSourceStack> createNode() {
        return literal("create")
                .requires(permission(SelectionManager.PERMISSION))
                .executes(context -> asPlayer(context, this::askName))
                .then(Arguments.token("name").executes(context -> create(context, null)));
    }

    public LiteralArgumentBuilder<CommandSourceStack> node() {
        return literal("region")
                .requires(advanced(SelectionManager.PERMISSION))
                .executes(context -> send(context, "help-region"))
                .then(literal("wand").executes(context -> asPlayer(context, this::giveWand)))
                .then(literal("pos1").executes(context -> asPlayer(context, player -> markFeet(player, true))))
                .then(literal("pos2").executes(context -> asPlayer(context, player -> markFeet(player, false))))
                .then(literal("expand").executes(context -> asPlayer(context, this::expand)))
                .then(literal("create")
                        .executes(usage("/sizechange region create <name> [size|deny]"))
                        .then(Arguments.token("name")
                                .executes(context -> create(context, null))
                                .then(rule(false).executes(context -> create(context, string(context, "rule"))))))
                .then(literal("redefine")
                        .executes(usage("/sizechange region redefine <name>"))
                        .then(ownRegion().executes(this::redefine)))
                .then(literal("size")
                        .executes(usage("/sizechange region size <name> <size|deny|none>"))
                        .then(anyRegion().then(rule(true).executes(this::setRule))))
                .then(literal("priority")
                        .executes(usage("/sizechange region priority <name> <number>"))
                        .then(ownRegion().then(argument("priority", IntegerArgumentType.integer(-1000, 1000))
                                .suggests(Arguments.oneOf(List.of("0", "1", "5", "10")))
                                .executes(this::setPriority))))
                .then(literal("delete")
                        .executes(usage("/sizechange region delete <name>"))
                        .then(ownRegion()
                                .executes(this::askDelete)
                                .then(literal("confirm").executes(this::delete))))
                .then(literal("info")
                        .executes(usage("/sizechange region info <name>"))
                        .then(anyRegion().executes(this::info)))
                .then(literal("here").executes(context -> asPlayer(context, this::here)))
                .then(literal("list")
                        .executes(context -> list(context, 1))
                        .then(argument("page", IntegerArgumentType.integer(1))
                                .executes(context -> list(context, context.getArgument("page", Integer.class)))))
                .then(literal("import")
                        .executes(usage("/sizechange region import <names...|*>"))
                        .then(argument("names", StringArgumentType.greedyString())
                                .suggests((context, builder) -> suggestImport(builder))
                                .executes(this::importRegions)))
                .then(literal("worldguard")
                        .executes(this::worldGuardStatus)
                        .then(literal("on").executes(context -> toggleWorldGuard(context, true)))
                        .then(literal("off").executes(context -> toggleWorldGuard(context, false))));
    }

    // ---- Arguments ------------------------------------------------------

    private RequiredArgumentBuilder<CommandSourceStack, String> ownRegion() {
        return Arguments.token("name").suggests((context, builder) -> {
            Set<String> names = new TreeSet<>();
            regions().getStore().all().forEach(region -> names.add(region.name()));
            names.forEach(name -> Arguments.offer(builder, name));
            return builder.buildFuture();
        });
    }

    private RequiredArgumentBuilder<CommandSourceStack, String> anyRegion() {
        return Arguments.token("name").suggests((context, builder) -> {
            regions().names().forEach(name -> Arguments.offer(builder, name));
            return builder.buildFuture();
        });
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> rule(boolean removable) {
        List<String> values = new ArrayList<>(List.of("deny", "0.5", "1.5", "2.0", "3.0"));
        if (removable) {
            values.add("none");
        }
        return argument("rule", StringArgumentType.word()).suggests(Arguments.oneOf(values));
    }

    // Completes the last word only, leaving out what was already typed.
    private CompletableFuture<Suggestions> suggestImport(SuggestionsBuilder builder) {
        String typed = builder.getRemaining();
        int lastWord = typed.lastIndexOf(' ') + 1;
        Set<String> chosen = new LinkedHashSet<>(List.of(typed.substring(0, lastWord).split(" +")));

        SuggestionsBuilder word = builder.createOffset(builder.getStart() + lastWord);
        if (lastWord == 0) {
            Arguments.offer(word, EVERY);
        }
        for (String name : pendingImports()) {
            if (!chosen.contains(name)) {
                Arguments.offer(word, name);
            }
        }
        return word.buildFuture();
    }

    // ---- Marking --------------------------------------------------------

    private int giveWand(Player player) {
        selections().giveWand(player);
        return 1;
    }

    private int markFeet(Player player, boolean first) {
        selections().mark(player, player.getLocation().getBlock(), first);
        return 1;
    }

    private int expand(Player player) {
        return selections().expand(player) ? 1 : send(player, "region-no-selection");
    }

    // Null, after telling the player, unless both corners are marked.
    private Selection selection(Player player) {
        Selection selection = selections().get(player);
        if (selection == null || !selection.isComplete()) {
            send(player, "region-no-selection");
            return null;
        }
        return selection;
    }

    private static Region box(String name, Selection selection, int priority) {
        var a = selection.first();
        var b = selection.second();
        return Region.box(name, selection.world(), a.x(), a.y(), a.z(), b.x(), b.y(), b.z(), priority);
    }

    // ---- Editing --------------------------------------------------------

    // Without a name: asks for it in chat.
    private int askName(Player player) {
        if (selection(player) == null) {
            return 0;
        }
        plugin.getManagerHandler().getChatInputManager().request(player, "region-name-prompt",
                input -> {
                    // A name that is not valid or is taken: ask again.
                    if (create(player, input.trim().toLowerCase(Locale.ROOT), null) == 0) {
                        askName(player);
                    }
                }, () -> { });
        return 1;
    }

    private int create(CommandContext<CommandSourceStack> context, String rule) {
        return asPlayer(context, player -> create(player, name(context), rule));
    }

    private int create(Player player, String name, String rule) {
        if (!Region.isValidName(name)) {
            return send(player, "region-invalid-name");
        }
        if (regions().exists(name)) {
            return send(player, regions().getStore().named(name).isEmpty() ? "region-exists-worldguard"
                    : "region-exists", placeholders(name));
        }
        if (rule != null && !isRule(rule, false)) {
            return send(player, "region-invalid-size");
        }
        Selection selection = selection(player);
        if (selection == null) {
            return 0;
        }
        if (!regions().getStore().put(List.of(box(name, selection, 0)))) {
            return send(player, "region-save-failed");
        }
        if (rule != null) {
            applyRule(name, rule);
        }
        recheck();
        send(player, "region-created", placeholders(name));
        // Next step at once: which size.
        if (rule == null) {
            new RulesMenu(plugin, RulesMenu.Type.REGIONS, viewer -> new MainMenu(plugin).open(viewer))
                    .chooseSize(player, name, 0);
        }
        return 1;
    }

    private int redefine(CommandContext<CommandSourceStack> context) {
        return asPlayer(context, player -> {
            String name = name(context);
            Selection selection = selection(player);
            if (selection == null) {
                return 0;
            }
            for (Region old : regions().getStore().named(name)) {
                if (old.world().equals(selection.world())) {
                    return save(player, List.of(box(name, selection, old.priority())), "region-redefined", name);
                }
            }
            return send(player, "region-not-found", placeholders(name));
        });
    }

    private int setPriority(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String name = name(context);
        int priority = context.getArgument("priority", Integer.class);
        List<Region> found = regions().getStore().named(name);
        if (found.isEmpty()) {
            return send(sender, "region-not-found", placeholders(name));
        }
        return save(sender, found.stream().map(region -> region.withPriority(priority)).toList(),
                "region-priority-set", name);
    }

    private int save(CommandSender sender, Collection<Region> changed, String messageKey, String name) {
        if (!regions().getStore().put(changed)) {
            return send(sender, "region-save-failed");
        }
        recheck();
        send(sender, messageKey, placeholders(name));
        return 1;
    }

    // Works for WorldGuard's regions too: the size goes by name.
    private int setRule(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String name = name(context);
        String rule = string(context, "rule");
        // A rule left behind by a region that is gone can still be removed.
        if (!regions().exists(name) && regions().getOverrideSize(name) == null) {
            return send(sender, "region-not-found", placeholders(name));
        }
        if (!isRule(rule, true)) {
            return send(sender, "region-invalid-size");
        }
        applyRule(name, rule);
        send(sender, "region-size-set", placeholders(name));
        return 1;
    }

    private static boolean isRule(String rule, boolean removable) {
        if (rule.equalsIgnoreCase("deny") || (removable && rule.equalsIgnoreCase("none"))) {
            return true;
        }
        try {
            double size = Double.parseDouble(rule);
            return size >= SizeManager.MIN_SIZE && size <= SizeManager.MAX_SIZE;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private void applyRule(String name, String rule) {
        switch (rule.toLowerCase(Locale.ROOT)) {
            case "deny" -> regions().setDeny(name);
            case "none" -> regions().clearRule(name);
            default -> regions().setSize(name, Double.parseDouble(rule));
        }
    }

    private int askDelete(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String name = name(context);
        boolean found = !regions().getStore().named(name).isEmpty();
        send(sender, found ? "region-delete-confirm" : "region-not-found", placeholders(name));
        return found ? 1 : 0;
    }

    private int delete(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String name = name(context);
        if (regions().getStore().named(name).isEmpty()) {
            return send(sender, "region-not-found", placeholders(name));
        }
        if (!regions().delete(name)) {
            return send(sender, "region-save-failed");
        }
        send(sender, regions().exists(name) ? "region-deleted-worldguard" : "region-deleted", placeholders(name));
        return 1;
    }

    // ---- Looking --------------------------------------------------------

    private int info(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        String name = name(context);
        List<Region> found = regions().getStore().named(name);
        if (found.isEmpty()) {
            boolean worldGuard = regions().exists(name);
            send(sender, worldGuard ? "region-info-worldguard" : "region-not-found", placeholders(name));
            return worldGuard ? 1 : 0;
        }
        for (Region region : found) {
            send(sender, "region-info", describe(region));
        }
        return 1;
    }

    private int here(Player player) {
        List<String> names = regions().at(player);
        if (names.isEmpty()) {
            return send(player, "region-here-none");
        }
        send(player, "region-here-header");
        names.forEach(name -> send(player, "region-list-line", new MessageUtil.PlaceholderBuilder(placeholders(name))
                .add("world", player.getWorld().getName()).build()));
        return 1;
    }

    private int list(CommandContext<CommandSourceStack> context, int requested) {
        CommandSender sender = context.getSource().getSender();
        List<Region> all = regions().getStore().all();
        if (all.isEmpty()) {
            return send(sender, "region-list-empty");
        }
        int pages = (all.size() + PAGE_SIZE - 1) / PAGE_SIZE;
        int page = Math.min(requested, pages);
        var paging = new MessageUtil.PlaceholderBuilder()
                .add("count", all.size()).add("page", page).add("pages", pages)
                .add("previous", Math.max(1, page - 1)).add("next", Math.min(pages, page + 1))
                .build();

        send(sender, "region-list-header", paging);
        all.subList((page - 1) * PAGE_SIZE, Math.min(all.size(), page * PAGE_SIZE))
                .forEach(region -> send(sender, "region-list-line", describe(region)));
        if (pages > 1) {
            send(sender, "region-list-footer", paging);
        }
        return 1;
    }

    // ---- WorldGuard -----------------------------------------------------

    // Available even with REGIONS.WORLDGUARD off: turning it off and importing
    // are the two halves of leaving WorldGuard, in either order.
    private List<String> pendingImports() {
        return plugin.getRegionHook().regionNames().stream().filter(name -> !newCopies(name).isEmpty()).toList();
    }

    // Copies of a WorldGuard region, minus those already brought over: importing
    // twice must not undo changes made to the own region since.
    private List<Region> newCopies(String name) {
        return plugin.getRegionHook().copy(name).stream()
                .filter(copy -> !regions().getStore().has(copy.world(), copy.name()))
                .toList();
    }

    private int importRegions(CommandContext<CommandSourceStack> context) {
        CommandSender sender = context.getSource().getSender();
        if (!regions().isWorldGuardInstalled()) {
            return send(sender, "region-worldguard-missing");
        }

        String typed = string(context, "names").trim().toLowerCase(Locale.ROOT);
        Collection<String> names = typed.equals(EVERY)
                ? plugin.getRegionHook().regionNames() : new LinkedHashSet<>(List.of(typed.split(" +")));

        List<Region> copies = new ArrayList<>();
        List<String> imported = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        int skipped = 0;
        for (String name : names) {
            List<Region> found = newCopies(name);
            if (!found.isEmpty()) {
                copies.addAll(found);
                imported.add(name);
            } else if (plugin.getRegionHook().regionExists(name)) {
                skipped++;
            } else {
                missing.add(name);
            }
        }

        if (!copies.isEmpty() && !regions().getStore().put(copies)) {
            return send(sender, "region-save-failed");
        }
        recheck();

        for (String name : missing) {
            send(sender, "region-import-not-found", placeholders(name));
        }
        if (skipped > 0) {
            send(sender, "region-import-skipped", new MessageUtil.PlaceholderBuilder().add("count", skipped).build());
        }
        if (imported.isEmpty()) {
            return send(sender, "region-import-nothing");
        }
        send(sender, "region-imported", new MessageUtil.PlaceholderBuilder().add("count", imported.size()).build());
        // "*" can bring hundreds; past one page, /sizechange region list shows them.
        imported.stream().limit(PAGE_SIZE).forEach(name ->
                send(sender, "region-import-line", placeholders(name)));
        if (imported.size() > PAGE_SIZE) {
            send(sender, "region-import-more", new MessageUtil.PlaceholderBuilder()
                    .add("count", imported.size() - PAGE_SIZE).build());
        }
        return imported.size();
    }

    private int worldGuardStatus(CommandContext<CommandSourceStack> context) {
        return send(context, !regions().isWorldGuardInstalled() ? "region-worldguard-missing"
                : regions().usesWorldGuard() ? "region-worldguard-on" : "region-worldguard-off");
    }

    private int toggleWorldGuard(CommandContext<CommandSourceStack> context, boolean enabled) {
        regions().setWorldGuardEnabled(enabled);
        return worldGuardStatus(context);
    }

    // ---- Helpers --------------------------------------------------------

    private RegionManager regions() {
        return plugin.getManagerHandler().getRegionManager();
    }

    private SelectionManager selections() {
        return plugin.getManagerHandler().getSelectionManager();
    }

    private void recheck() {
        plugin.getManagerHandler().getOverrideManager().recheckAll();
    }

    private static String string(CommandContext<CommandSourceStack> context, String argument) {
        return context.getArgument(argument, String.class);
    }

    private static String name(CommandContext<CommandSourceStack> context) {
        return string(context, "name").toLowerCase(Locale.ROOT);
    }

    // {name} is for showing, {arg} for inside a '...' click action.
    private Map<String, String> placeholders(String name) {
        Double size = regions().getOverrideSize(name);
        String rule = size == null ? "none" : regions().getDenyRegions().contains(name) ? "deny" : String.valueOf(size);
        return new MessageUtil.PlaceholderBuilder()
                .addSafe("name", name)
                .add("arg", Region.isValidName(name) ? name.replace("'", "\\'") : "")
                .add("size", rule)
                .build();
    }

    private Map<String, String> describe(Region region) {
        return new MessageUtil.PlaceholderBuilder(placeholders(region.name()))
                .add("world", region.world())
                .add("priority", region.priority())
                .add("shape", region.isPolygon() ? "polygon" : "box")
                .add("min", region.minX() + " " + region.minY() + " " + region.minZ())
                .add("max", region.maxX() + " " + region.maxY() + " " + region.maxZ())
                .build();
    }

    private interface PlayerAction {
        int run(Player player);
    }

    private static int asPlayer(CommandContext<CommandSourceStack> context, PlayerAction action) {
        CommandSender sender = context.getSource().getSender();
        return sender instanceof Player player ? action.run(player) : send(sender, "gui-console-only");
    }

    // These return 0 so a refusal can be sent and returned in one go.
    private static int send(CommandContext<CommandSourceStack> context, String key) {
        return send(context.getSource().getSender(), key);
    }

    private static int send(CommandSender sender, String key) {
        MessageUtil.sendMessage(sender, key);
        return 0;
    }

    private static int send(CommandSender sender, String key, Map<String, String> placeholders) {
        MessageUtil.sendMessage(sender, key, placeholders);
        return 0;
    }
}
