package dev.anhuar.listener;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import dev.anhuar.SizeChange;
import dev.anhuar.manager.PlayerDataManager;
import dev.anhuar.model.PlayerData;
import dev.anhuar.util.MessageUtil;
import dev.anhuar.util.Tasks;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class PlayerListener implements Listener {

    // Gives WorldGuard time to finish the player's region setup after a join.
    // Checking at once was found to sometimes miss the region they stand in.
    private static final long JOIN_REGION_CHECK_TICKS = 60L;

    private final SizeChange plugin;

    public PlayerListener(SizeChange plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerJoin(PlayerJoinEvent event) {
        loadPlayer(event.getPlayer());
    }

    // Also used for players already online when the plugin is enabled.
    public void loadPlayer(Player player) {
        plugin.getManagerHandler().getPlayerDataManager().load(player.getUniqueId()).whenComplete((stored, error) -> {
            if (error != null) {
                plugin.getLogger().warning("Could not load data of " + player.getName()
                        + ", their size will not change or be saved until they rejoin: " + error.getMessage());
                return;
            }
            Tasks.run(plugin, player, () -> applyLoaded(player, stored));
        });
        plugin.getManagerHandler().getAttributeModifierManager().handleJoin(player);
    }

    private void applyLoaded(Player player, PlayerData stored) {
        var managers = plugin.getManagerHandler();
        PlayerDataManager data = managers.getPlayerDataManager();

        boolean hasTemporary = stored != null && stored.hasTemporarySize();
        if (hasTemporary) {
            managers.getTemporarySizeManager().restore(player.getUniqueId(), stored.getTemporarySize(),
                    stored.getSize(), stored.getTemporaryExpiration());
        }
        data.openSession(player, stored);
        managers.getOverrideManager().refresh(player, false);

        if (hasTemporary) {
            MessageUtil.sendMessage(player, "temp-size-restored",
                    MessageUtil.placeholder("size", String.valueOf(stored.getTemporarySize())));
        }
        Tasks.later(plugin, player, JOIN_REGION_CHECK_TICKS,
                () -> managers.getOverrideManager().refresh(player, false));
    }

    // Covers both respawning and changing world. PlayerChangedWorldEvent is not
    // an option: Folia never fires it. The short delay lets the teleport settle.
    @EventHandler
    public void onAddToWorld(EntityAddToWorldEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        Tasks.later(plugin, player, 2L, () -> {
            var managers = plugin.getManagerHandler();
            managers.getOverrideManager().refresh(player, false);
            managers.getAttributeModifierManager().applyMissing(player);
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerQuit(PlayerQuitEvent event) {
        plugin.getManagerHandler().handleQuit(event.getPlayer());
    }
}
