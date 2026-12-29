package dev.anhuar.menu;

import dev.anhuar.SizeChange;
import dev.anhuar.util.Tasks;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;

// Marks an inventory as one of this plugin's menus and knows what each slot does.
// Built through MenuView.
public class MenuHolder implements InventoryHolder {

    @FunctionalInterface
    public interface Click {
        void run(Player player, ClickType type);
    }

    private final Map<Integer, Click> clicks = new HashMap<>();
    private Inventory inventory;

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    Map<Integer, Click> clicks() {
        return clicks;
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    // Nothing can be taken from, put into or moved inside a menu.
    public static class MenuListener implements Listener {

        private final SizeChange plugin;

        public MenuListener(SizeChange plugin) {
            this.plugin = plugin;
        }

        @EventHandler
        public void onClick(InventoryClickEvent event) {
            Inventory top = event.getView().getTopInventory();
            if (!(top.getHolder() instanceof MenuHolder holder) || !(event.getWhoClicked() instanceof Player player)) {
                return;
            }
            event.setCancelled(true);

            // The client sends DOUBLE_CLICK in addition to the two normal clicks.
            if (!top.equals(event.getClickedInventory()) || event.getClick() == ClickType.DOUBLE_CLICK) {
                return;
            }
            Click click = holder.clicks.get(event.getSlot());
            if (click == null) {
                return;
            }

            // Inventories must not be opened or closed inside the click event. By the
            // next tick the player may already be in another menu: then it is ignored.
            ClickType type = event.getClick();
            Tasks.later(plugin, player, 1L, () -> {
                if (player.getOpenInventory().getTopInventory().getHolder() == holder) {
                    playSound(player);
                    click.run(player, type);
                }
            });
        }

        private void playSound(Player player) {
            String sound = MenuView.section(plugin, "common").getString("click-sound", "");
            if (!sound.isBlank() && Key.parseable(sound)) {
                player.playSound(Sound.sound(Key.key(sound), Sound.Source.MASTER, 0.4f, 1.2f));
            }
        }

        @EventHandler
        public void onDrag(InventoryDragEvent event) {
            if (event.getView().getTopInventory().getHolder() instanceof MenuHolder) {
                event.setCancelled(true);
            }
        }
    }
}
