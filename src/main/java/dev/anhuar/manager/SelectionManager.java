package dev.anhuar.manager;

import dev.anhuar.SizeChange;
import dev.anhuar.util.ColorUtil;
import dev.anhuar.util.MessageUtil;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// The two corners each player has marked for /sizechange create, with the wand or
// with /sizechange region pos1|pos2. Memory only, forgotten on quit.
public class SelectionManager implements Listener {

    public static final String PERMISSION = "sizechange.region";

    public record Corner(int x, int y, int z) {
    }

    public record Selection(String world, Corner first, Corner second) {
        public boolean isComplete() {
            return first != null && second != null;
        }
    }

    private final Map<UUID, Selection> selections = new ConcurrentHashMap<>();
    private final NamespacedKey wandKey;

    public SelectionManager(SizeChange plugin) {
        this.wandKey = new NamespacedKey(plugin, "region_wand");
    }

    // Null when nothing is marked.
    public Selection get(Player player) {
        return selections.get(player.getUniqueId());
    }

    public void handleQuit(UUID uuid) {
        selections.remove(uuid);
    }

    // Marking a corner in another world starts over.
    public void mark(Player player, Block block, boolean first) {
        String world = block.getWorld().getName();
        Corner corner = new Corner(block.getX(), block.getY(), block.getZ());
        Selection selection = selections.compute(player.getUniqueId(), (uuid, old) -> {
            boolean keep = old != null && old.world().equals(world);
            return first
                    ? new Selection(world, corner, keep ? old.second() : null)
                    : new Selection(world, keep ? old.first() : null, corner);
        });

        MessageUtil.sendMessage(player, "region-corner", new MessageUtil.PlaceholderBuilder()
                .add("corner", first ? 1 : 2)
                .add("x", corner.x()).add("y", corner.y()).add("z", corner.z())
                .build());
        if (selection.isComplete()) {
            MessageUtil.sendMessage(player, "region-selection-ready", MessageUtil.placeholder("size", describe(selection)));
        }
    }

    // Makes the selection reach from the bottom to the top of the world.
    public boolean expand(Player player) {
        Selection selection = get(player);
        if (selection == null || !selection.isComplete() || !selection.world().equals(player.getWorld().getName())) {
            return false;
        }
        Corner first = selection.first();
        Corner second = selection.second();
        Selection expanded = new Selection(selection.world(),
                new Corner(first.x(), player.getWorld().getMinHeight(), first.z()),
                new Corner(second.x(), player.getWorld().getMaxHeight() - 1, second.z()));
        selections.put(player.getUniqueId(), expanded);
        MessageUtil.sendMessage(player, "region-selection-ready", MessageUtil.placeholder("size", describe(expanded)));
        return true;
    }

    private static String describe(Selection selection) {
        Corner a = selection.first();
        Corner b = selection.second();
        return (Math.abs(a.x() - b.x()) + 1) + " × " + (Math.abs(a.y() - b.y()) + 1) + " × "
                + (Math.abs(a.z() - b.z()) + 1);
    }

    // ---- Wand -----------------------------------------------------------

    public void giveWand(Player player) {
        boolean fits = player.getInventory().addItem(createWand()).isEmpty();
        MessageUtil.sendMessage(player, fits ? "region-wand" : "region-wand-full");
    }

    private ItemStack createWand() {
        ItemStack wand = new ItemStack(Material.BLAZE_ROD);
        wand.editMeta(meta -> {
            meta.displayName(ColorUtil.translate(MessageUtil.getMessage("region-wand-name")));
            meta.lore(MessageUtil.getLines("region-wand-lore").stream().map(ColorUtil::translate).toList());
            meta.getPersistentDataContainer().set(wandKey, PersistentDataType.BYTE, (byte) 1);
        });
        return wand;
    }

    private boolean isWand(ItemStack item) {
        return item != null && item.getType() == Material.BLAZE_ROD && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(wandKey, PersistentDataType.BYTE);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent event) {
        boolean first = event.getAction() == Action.LEFT_CLICK_BLOCK;
        if (!first && event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND || !isWand(event.getItem())
                || !event.getPlayer().hasPermission(PERMISSION)) {
            return;
        }
        event.setCancelled(true);
        mark(event.getPlayer(), event.getClickedBlock(), first);
    }
}
