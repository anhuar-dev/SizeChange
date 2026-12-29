package dev.anhuar.menu;

import dev.anhuar.util.ColorUtil;
import dev.anhuar.util.MessageUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

// Turns an item of menu.yml (material, name, lore, glow) into an ItemStack.
final class MenuItemFactory {

    private MenuItemFactory() {
    }

    // `hints` are extra lore lines, below the item's own.
    static ItemStack build(Logger logger, ConfigurationSection section, List<String> hints,
                           Map<String, String> placeholders, boolean glow) {
        ItemStack item = new ItemStack(parseMaterial(logger, section.getString("material")));
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return item;
        }

        String name = section.getString("name", "");
        List<Component> lore = lore(section.getStringList("lore"), hints, placeholders);
        if (name.isBlank() && lore.isEmpty()) {
            meta.setHideTooltip(true);
        } else {
            meta.displayName(ColorUtil.translate(MessageUtil.applyPlaceholders(name, placeholders)));
            meta.lore(lore);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        if (glow || section.getBoolean("glow")) {
            meta.setEnchantmentGlintOverride(true);
        }
        item.setItemMeta(meta);
        return item;
    }

    // A placeholder may hold several lines, separated by \n.
    private static List<Component> lore(List<String> lines, List<String> hints, Map<String, String> placeholders) {
        List<String> all = new ArrayList<>(lines);
        all.addAll(hints);
        List<Component> lore = new ArrayList<>();
        for (String line : all) {
            for (String part : MessageUtil.applyPlaceholders(line, placeholders).split("\n", -1)) {
                lore.add(ColorUtil.translate(part));
            }
        }
        return lore;
    }

    private static Material parseMaterial(Logger logger, String key) {
        Material material = key == null ? null : Material.matchMaterial(key);
        if (material == null || !material.isItem() || material.isAir()) {
            logger.warning("Invalid material in menu.yml: '" + key + "', using STONE");
            return Material.STONE;
        }
        return material;
    }
}
