package dev.anhuar.manager;

import dev.anhuar.util.Tasks;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Reads and writes the vanilla scale attribute. This is only what is SHOWN; the
// size that gets saved lives in PlayerDataManager.
public class SizeManager {

    public static final double MIN_SIZE = 0.0625;
    public static final double MAX_SIZE = 16.0;

    // Last size applied, for readers that may not touch the player (Folia).
    private final Map<UUID, Double> applied = new ConcurrentHashMap<>();

    // Player's thread only.
    public void setSize(Player player, double size) {
        double clamped = Math.max(MIN_SIZE, Math.min(MAX_SIZE, size));

        AttributeInstance attribute = player.getAttribute(Attribute.SCALE);
        if (attribute != null && attribute.getBaseValue() != clamped) {
            attribute.setBaseValue(clamped);
        }
        applied.put(player.getUniqueId(), clamped);
    }

    public double getSize(Player player) {
        if (!Tasks.canRead(player)) {
            return applied.getOrDefault(player.getUniqueId(), 1.0);
        }
        AttributeInstance attribute = player.getAttribute(Attribute.SCALE);
        return attribute != null ? attribute.getBaseValue() : 1.0;
    }

    public void handleQuit(UUID uuid) {
        applied.remove(uuid);
    }
}
