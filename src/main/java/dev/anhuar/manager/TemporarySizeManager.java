package dev.anhuar.manager;

import dev.anhuar.SizeChange;
import dev.anhuar.model.TemporarySizeData;
import dev.anhuar.util.MessageUtil;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Active temporary sizes of online players. Expiry is wall-clock based and
// detected by PlayerTicker, so there is no scheduled task per player. Entries
// are replaced, never mutated, so other threads always read a consistent one.
//
// Mutating methods must run on the player's thread.
public class TemporarySizeManager {

    private final SizeChange plugin;
    private final Map<UUID, TemporarySizeData> temporarySizes = new ConcurrentHashMap<>();

    public TemporarySizeManager(SizeChange plugin) {
        this.plugin = plugin;
    }

    // Returns false if the player's data is not loaded.
    public boolean set(Player player, double size, long durationMillis) {
        UUID uuid = player.getUniqueId();
        Double permanent = data().getPermanentSize(uuid);
        if (permanent == null) {
            return false;
        }
        temporarySizes.put(uuid, new TemporarySizeData(uuid, size, permanent, expiryAfter(durationMillis)));
        data().save(uuid);
        plugin.getManagerHandler().getOverrideManager().refresh(player, true);
        return true;
    }

    // Join: puts back what the database had. No save, no animation.
    public void restore(UUID uuid, double size, double permanentSize, long expirationTime) {
        temporarySizes.put(uuid, new TemporarySizeData(uuid, size, permanentSize, expirationTime));
    }

    // Returns the updated entry, or null if no temporary size is active.
    public TemporarySizeData extend(UUID uuid, long extraMillis) {
        TemporarySizeData updated = temporarySizes.computeIfPresent(uuid, (key, current) ->
                new TemporarySizeData(uuid, current.getTemporarySize(), current.getOriginalSize(),
                        // From now if it already ran out but was not cleared yet.
                        Math.max(current.getExpirationTime(), System.currentTimeMillis()) + extraMillis));
        if (updated != null) {
            data().save(uuid);
        }
        return updated;
    }

    // Drops the entry only; the caller saves and refreshes.
    public void discard(UUID uuid) {
        temporarySizes.remove(uuid);
    }

    // Ends the temporary size. `animate` is for commands; expiry is instant.
    public boolean clear(Player player, boolean animate) {
        UUID uuid = player.getUniqueId();
        TemporarySizeData removed = temporarySizes.remove(uuid);
        if (removed == null) {
            return false;
        }
        data().save(uuid);

        OverrideManager overrides = plugin.getManagerHandler().getOverrideManager();
        overrides.refresh(player, animate);
        if (!overrides.isOverridden(uuid)) {
            MessageUtil.sendMessage(player, "temp-size-expired",
                    MessageUtil.placeholder("size", String.valueOf(removed.getOriginalSize())));
        }
        return true;
    }

    public boolean isExpired(UUID uuid) {
        TemporarySizeData data = temporarySizes.get(uuid);
        return data != null && data.isExpired();
    }

    public void tick(Player player) {
        if (isExpired(player.getUniqueId())) {
            clear(player, false);
        }
    }

    public boolean hasTemporarySize(UUID uuid) {
        return temporarySizes.containsKey(uuid);
    }

    public TemporarySizeData getTemporarySize(UUID uuid) {
        return temporarySizes.get(uuid);
    }

    public int activeCount() {
        return temporarySizes.size();
    }

    public void shutdown() {
        temporarySizes.clear();
    }

    private PlayerDataManager data() {
        return plugin.getManagerHandler().getPlayerDataManager();
    }

    private static long expiryAfter(long durationMillis) {
        return System.currentTimeMillis() + durationMillis;
    }
}
