package dev.anhuar.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.anhuar.SizeChange;
import dev.anhuar.manager.SizeManager;
import dev.anhuar.util.MessageUtil;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.CustomArgumentType;
import io.papermc.paper.command.brigadier.argument.resolvers.PlayerProfileListResolver;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

import static io.papermc.paper.command.brigadier.Commands.argument;

// The pieces every /sizechange branch is built from, so they all complete, check
// permissions and explain themselves the same way.
final class Arguments {

    private static final List<String> SIZES = List.of("0.5", "1.0", "1.5", "2.0", "3.0");
    private static final List<String> DURATIONS = List.of("30s", "1m", "5m", "10m", "1h", "1d");

    private Arguments() {
    }

    // ---- Arguments ------------------------------------------------------

    static RequiredArgumentBuilder<CommandSourceStack, String> player() {
        return argument("player", StringArgumentType.word()).suggests((context, builder) -> {
            Bukkit.getOnlinePlayers().forEach(player -> offer(builder, player.getName()));
            return builder.buildFuture();
        });
    }

    static RequiredArgumentBuilder<CommandSourceStack, Double> size() {
        return argument("size", DoubleArgumentType.doubleArg(SizeManager.MIN_SIZE, SizeManager.MAX_SIZE))
                .suggests(oneOf(SIZES));
    }

    // Completes the unit once a number is typed: "45" -> 45s, 45m, 45h, 45d.
    static RequiredArgumentBuilder<CommandSourceStack, String> duration() {
        return argument("duration", StringArgumentType.word()).suggests((context, builder) -> {
            String typed = builder.getRemaining();
            if (!typed.isEmpty() && typed.chars().allMatch(Character::isDigit)) {
                for (String unit : List.of("s", "m", "h", "d")) {
                    builder.suggest(typed + unit);
                }
            } else {
                DURATIONS.forEach(value -> offer(builder, value));
            }
            return builder.buildFuture();
        });
    }

    // One word of any characters. StringArgumentType.word() stops at "%", "'", ","
    // or "/", which amounts and region names may contain. The profile type is only
    // what the client is told: it is the vanilla one that reads up to a space.
    static RequiredArgumentBuilder<CommandSourceStack, String> token(String name) {
        return argument(name, new Token());
    }

    private static final class Token implements CustomArgumentType<String, PlayerProfileListResolver> {
        @Override
        public String parse(StringReader reader) {
            int start = reader.getCursor();
            while (reader.canRead() && reader.peek() != ' ') {
                reader.skip();
            }
            return reader.getString().substring(start, reader.getCursor());
        }

        @Override
        public ArgumentType<PlayerProfileListResolver> getNativeType() {
            return ArgumentTypes.playerProfiles();
        }
    }

    // ---- Suggestions ----------------------------------------------------

    static SuggestionProvider<CommandSourceStack> oneOf(List<String> values) {
        return (context, builder) -> {
            values.forEach(value -> offer(builder, value));
            return builder.buildFuture();
        };
    }

    // The client shows whatever it is sent, so the filtering is done here.
    static void offer(SuggestionsBuilder builder, String value) {
        if (value.toLowerCase(Locale.ROOT).startsWith(builder.getRemainingLowerCase())) {
            builder.suggest(value);
        }
    }

    // ---- Checks ---------------------------------------------------------

    static Predicate<CommandSourceStack> permission(String... anyOf) {
        return source -> {
            for (String permission : anyOf) {
                if (source.getSender().hasPermission(permission)) {
                    return true;
                }
            }
            return false;
        };
    }

    // For a command that means two things: `/sizechange set` needs one permission
    // without a duration and another with it.
    static Command<CommandSourceStack> guarded(String permission, Command<CommandSourceStack> command) {
        return context -> {
            if (!context.getSource().getSender().hasPermission(permission)) {
                MessageUtil.sendMessage(context.getSource().getSender(), "no-permission");
                return 0;
            }
            return command.run(context);
        };
    }

    // The long spellings from before /sizechange existed. Kept for the console, where
    // menus and scripts already use them; players only see the short ones.
    static boolean isConsole(CommandSourceStack source) {
        return !(source.getSender() instanceof Player);
    }

    // Everything the menu already does. Players only see it with COMMANDS.ADVANCED,
    // to keep the list short; the console always has it.
    static Predicate<CommandSourceStack> advanced(String... anyOf) {
        return permission(anyOf).and(source -> isConsole(source)
                || SizeChange.getInstance().getSetting().getConfig().getBoolean("COMMANDS.ADVANCED"));
    }

    // What an unfinished command answers: how to finish it.
    static Command<CommandSourceStack> usage(String usage) {
        return context -> {
            MessageUtil.sendMessage(context.getSource().getSender(), "usage", MessageUtil.placeholder("usage", usage));
            return 0;
        };
    }

    // Null, after telling the sender, when nobody online has that name.
    static Player target(CommandContext<CommandSourceStack> context) {
        String name = context.getArgument("player", String.class);
        Player target = Bukkit.getPlayer(name);
        if (target == null) {
            MessageUtil.sendMessage(context.getSource().getSender(), "player-not-found",
                    MessageUtil.placeholder("player", name));
        }
        return target;
    }
}
