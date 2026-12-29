package dev.anhuar.menu;

import dev.anhuar.SizeChange;
import dev.anhuar.util.MessageUtil;
import dev.anhuar.util.Tasks;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

// Text typed in chat for a menu: a name, a number, a search.
public class ChatInputManager implements Listener {

    private record Request(Consumer<String> onInput, Runnable onCancel) {
    }

    private final SizeChange plugin;
    private final Map<UUID, Request> pending = new ConcurrentHashMap<>();

    public ChatInputManager(SizeChange plugin) {
        this.plugin = plugin;
    }

    // Closes the menu and hands the next chat message to `onInput`, or runs
    // `onCancel` if it is "cancel". Both on the player's thread; both should open
    // a menu again, so nobody is left halfway.
    public void request(Player player, String promptKey, Consumer<String> onInput, Runnable onCancel) {
        player.closeInventory();
        MessageUtil.sendMessage(player, promptKey);
        MessageUtil.sendMessage(player, "config-input-hint");
        pending.put(player.getUniqueId(), new Request(onInput, onCancel));
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Request request = pending.remove(player.getUniqueId());
        if (request == null) {
            return;
        }

        event.setCancelled(true);
        String input = PlainTextComponentSerializer.plainText().serialize(event.message());

        if (input.trim().equalsIgnoreCase("cancel")) {
            MessageUtil.sendMessage(player, "config-input-cancelled");
            Tasks.run(plugin, player, request.onCancel());
            return;
        }
        Tasks.run(plugin, player, () -> request.onInput().accept(input));
    }
}
