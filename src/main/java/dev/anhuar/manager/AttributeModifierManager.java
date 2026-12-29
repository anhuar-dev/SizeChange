package dev.anhuar.manager;

import dev.anhuar.SizeChange;
import dev.anhuar.db.Database;
import dev.anhuar.model.AttributeModifierData;
import dev.anhuar.util.MessageUtil;
import dev.anhuar.util.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlotGroup;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Optional, self-contained feature: extra vanilla attribute modifiers (speed,
// damage, max health, ...) applied to players, permanently or for a limited time.
// Structurally a sibling of TemporarySizeManager: it owns the in-memory state of
// online players, and PlayerTicker tells it when something expires.
//
// It is deliberately orthogonal to the size system: it never touches
// Attribute.SCALE (always blocked) and the size system never touches anything
// else, so there is no interaction with regions, worlds, or the combat tag.
//
// Persistence is a separate per-player row/document (Database.loadAttributes /
// saveAttributes); every mutation is write-through. Bukkit-added modifiers on a
// player persist in player.dat across relogs, so handleJoin() always strips our
// modifiers first and then re-applies from the database — the DB is the source
// of truth, exactly like the size system.
//
// Methods taking a Player must run on that player's thread. Lists in `live` are
// immutable and replaced on every change, so any thread can read them.
public class AttributeModifierManager {

    // Curated set used for tab-completion and for the "ALLOWED is empty = allow
    // everything supported" case. Every entry is an attribute a player entity has
    // on 1.21.4.
    private static final Set<String> SUPPORTED = Set.of(
            "minecraft:max_health",
            "minecraft:movement_speed",
            "minecraft:attack_damage",
            "minecraft:attack_speed",
            "minecraft:attack_knockback",
            "minecraft:armor",
            "minecraft:armor_toughness",
            "minecraft:knockback_resistance",
            "minecraft:luck",
            "minecraft:max_absorption",
            "minecraft:jump_strength",
            "minecraft:safe_fall_distance",
            "minecraft:fall_damage_multiplier",
            "minecraft:gravity",
            "minecraft:movement_efficiency",
            "minecraft:water_movement_efficiency",
            "minecraft:step_height",
            "minecraft:block_interaction_range",
            "minecraft:entity_interaction_range",
            "minecraft:block_break_speed",
            "minecraft:mining_efficiency",
            "minecraft:sneaking_speed",
            "minecraft:submerged_mining_speed",
            "minecraft:sweeping_damage_ratio",
            "minecraft:burning_time",
            "minecraft:explosion_knockback_resistance",
            "minecraft:oxygen_bonus"
    );

    private static final String BLOCKED = "minecraft:scale";

    private final SizeChange plugin;
    private final String namespace;

    // Present only once the player's modifiers have loaded. Without an entry
    // nothing may be changed or saved, or stored modifiers would be overwritten.
    private final Map<UUID, List<AttributeModifierData>> live = new ConcurrentHashMap<>();

    private volatile boolean enabled;
    private volatile double minAmount;
    private volatile double maxAmount;
    private volatile Set<String> allowed = Set.of();

    public AttributeModifierManager(SizeChange plugin) {
        this.plugin = plugin;
        this.namespace = new NamespacedKey(plugin, "probe").getNamespace();
        readSettings();
    }

    // ---- configuration ----------------------------------------------------

    private void readSettings() {
        YamlConfiguration c = plugin.getSetting().getConfig();
        enabled = c.getBoolean("ATTRIBUTES.ENABLED", true);
        minAmount = c.getDouble("ATTRIBUTES.MIN-AMOUNT", -1024.0);
        maxAmount = c.getDouble("ATTRIBUTES.MAX-AMOUNT", 1024.0);

        Set<String> newAllowed = new HashSet<>();
        for (String raw : c.getStringList("ATTRIBUTES.ALLOWED")) {
            Attribute attr = resolveAttribute(raw);
            if (attr != null) {
                newAllowed.add(attr.getKey().toString());
            } else {
                plugin.getLogger().warning("Unknown attribute in ATTRIBUTES.ALLOWED: '" + raw + "'");
            }
        }
        allowed = Set.copyOf(newAllowed);
    }

    public void reload() {
        boolean wasEnabled = enabled;
        readSettings();

        if (wasEnabled && !enabled) {
            live.clear();
            for (Player player : Bukkit.getOnlinePlayers()) {
                Tasks.run(plugin, player, () -> stripAll(player));
            }
        } else if (!wasEnabled && enabled) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                handleJoin(player);
            }
        }

        plugin.getLogger().info("Attributes " + (enabled ? "enabled" : "disabled")
                + " (" + allowed.size() + " allowed" + (allowed.isEmpty() ? ", empty = all supported)" : ")"));
    }

    public boolean isEnabled() {
        return enabled;
    }

    public double clampAmount(double amount) {
        return Math.max(minAmount, Math.min(maxAmount, amount));
    }

    // ---- attribute resolution / whitelist -------------------------------

    // Accepts "movement_speed", "minecraft:movement_speed" and the legacy dotted
    // form "generic.movement_speed". Returns null for anything unresolvable.
    @SuppressWarnings("deprecation")
    public Attribute resolveAttribute(String input) {
        if (input == null || input.isBlank()) {
            return null;
        }
        String s = input.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("minecraft:")) {
            s = s.substring("minecraft:".length());
        }
        int dot = s.indexOf('.');
        if (dot >= 0) {
            s = s.substring(dot + 1);
        }
        try {
            return Registry.ATTRIBUTE.get(NamespacedKey.minecraft(s));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public boolean isAllowed(Attribute attr) {
        if (attr == null) {
            return false;
        }
        String key = attr.getKey().toString();
        if (key.equals(BLOCKED)) {
            return false;
        }
        if (allowed.isEmpty()) {
            return SUPPORTED.contains(key);
        }
        return allowed.contains(key);
    }

    public List<String> allowedShortNames() {
        Collection<String> source = allowed.isEmpty() ? SUPPORTED : allowed;
        List<String> out = new ArrayList<>(source.size());
        for (String key : source) {
            out.add(shortName(key));
        }
        out.sort(String::compareTo);
        return out;
    }

    // ---- mutations (player's thread) -------------------------------------

    public boolean isLoaded(UUID uuid) {
        return live.containsKey(uuid);
    }

    // durationMillis == null -> permanent modifier; otherwise temporary.
    // Replaces a previous modifier of the same attribute and kind.
    public void setModifier(Player player, Attribute attr, double amount, String operation, Long durationMillis) {
        List<AttributeModifierData> current = live.get(player.getUniqueId());
        if (current == null) {
            return;
        }
        String attrKey = attr.getKey().toString();
        Long expiration = durationMillis != null ? System.currentTimeMillis() + durationMillis : null;
        AttributeModifierData data = new AttributeModifierData(attrKey, amount, operation, expiration);

        List<AttributeModifierData> updated = without(current, attrKey, data.isTemporary());
        updated.add(data);
        store(player, updated);
        applyModifier(player, data);
    }

    public boolean clearModifier(Player player, Attribute attr, boolean temporary) {
        List<AttributeModifierData> current = modifiersOf(player.getUniqueId());
        List<AttributeModifierData> updated = without(current, attr.getKey().toString(), temporary);
        if (updated.size() == current.size()) {
            return false;
        }
        store(player, updated);
        removeModifier(player, attr, temporary);
        return true;
    }

    public int clearAll(Player player) {
        int count = count(player.getUniqueId());
        if (count > 0) {
            store(player, List.of());
        }
        stripAll(player);
        return count;
    }

    // Returns the updated modifier, or null if there is no temporary one.
    public AttributeModifierData extendTemporary(Player player, Attribute attr, long extraMillis) {
        String attrKey = attr.getKey().toString();
        List<AttributeModifierData> updated = new ArrayList<>(modifiersOf(player.getUniqueId()));
        for (int i = 0; i < updated.size(); i++) {
            AttributeModifierData old = updated.get(i);
            if (old.isTemporary() && old.getAttribute().equals(attrKey)) {
                long base = Math.max(old.getExpiration(), System.currentTimeMillis());
                AttributeModifierData extended = new AttributeModifierData(attrKey, old.getAmount(),
                        old.getOperation(), base + extraMillis);
                updated.set(i, extended);
                store(player, updated);
                return extended;
            }
        }
        return null;
    }

    private static List<AttributeModifierData> without(List<AttributeModifierData> list, String attrKey, boolean temporary) {
        List<AttributeModifierData> result = new ArrayList<>(list);
        result.removeIf(d -> d.isTemporary() == temporary && d.getAttribute().equals(attrKey));
        return result;
    }

    private void store(Player player, List<AttributeModifierData> modifiers) {
        UUID uuid = player.getUniqueId();
        List<AttributeModifierData> snapshot = List.copyOf(modifiers);
        live.put(uuid, snapshot);
        database().saveAttributes(uuid, player.getName(), snapshot).exceptionally(error -> {
            plugin.getLogger().warning("Could not save attributes of " + player.getName() + ": " + error.getMessage());
            return null;
        });
    }

    // ---- queries ------------------------------------------------------

    public List<AttributeModifierData> modifiersOf(UUID uuid) {
        return live.getOrDefault(uuid, List.of());
    }

    public int count(UUID uuid) {
        return modifiersOf(uuid).size();
    }

    public int activeCount() {
        int total = 0;
        for (List<AttributeModifierData> list : live.values()) {
            for (AttributeModifierData d : list) {
                if (d.isTemporary()) {
                    total++;
                }
            }
        }
        return total;
    }

    public boolean hasExpired(UUID uuid) {
        for (AttributeModifierData data : modifiersOf(uuid)) {
            if (data.isExpired()) {
                return true;
            }
        }
        return false;
    }

    public String shortName(String attributeKey) {
        int colon = attributeKey.indexOf(':');
        return colon >= 0 ? attributeKey.substring(colon + 1) : attributeKey;
    }

    // ---- lifecycle --------------------------------------------------

    public void handleJoin(Player player) {
        if (!enabled) {
            return;
        }
        database().loadAttributes(player.getUniqueId()).whenComplete((stored, error) -> {
            if (error != null) {
                plugin.getLogger().warning("Could not load attributes of " + player.getName() + ": " + error.getMessage());
                return;
            }
            Tasks.run(plugin, player, () -> applyStored(player, stored));
        });
    }

    private void applyStored(Player player, List<AttributeModifierData> stored) {
        if (!enabled) {
            return;
        }
        List<AttributeModifierData> kept = new ArrayList<>(stored);
        kept.removeIf(d -> d.isExpired() || resolveAttribute(d.getAttribute()) == null);

        if (kept.size() != stored.size()) {
            store(player, kept);
        } else {
            live.put(player.getUniqueId(), List.copyOf(kept));
        }
        stripAll(player); // leftovers a previous session saved in player.dat
        applyMissing(player);

        long temporary = kept.stream().filter(AttributeModifierData::isTemporary).count();
        if (temporary > 0) {
            MessageUtil.sendMessage(player, "attribute-restored",
                    MessageUtil.placeholder("count", String.valueOf(temporary)));
        }
    }

    // Puts back modifiers the player should have but doesn't: a respawn carries
    // over only base values. Existing ones are left alone, because removing and
    // re-adding a max_health modifier would cut the player's current health.
    public void applyMissing(Player player) {
        for (AttributeModifierData data : modifiersOf(player.getUniqueId())) {
            applyModifier(player, data);
        }
    }

    // Removes whatever ran out.
    public void tick(Player player) {
        if (!hasExpired(player.getUniqueId())) {
            return;
        }
        List<AttributeModifierData> remaining = new ArrayList<>();
        List<AttributeModifierData> expired = new ArrayList<>();
        for (AttributeModifierData data : modifiersOf(player.getUniqueId())) {
            (data.isExpired() ? expired : remaining).add(data);
        }
        store(player, remaining);

        for (AttributeModifierData data : expired) {
            Attribute attr = resolveAttribute(data.getAttribute());
            if (attr != null) {
                removeModifier(player, attr, true);
            }
            MessageUtil.sendMessage(player, "attribute-temp-expired",
                    MessageUtil.placeholder("attribute", shortName(data.getAttribute())));
        }
    }

    public void handleQuit(Player player) {
        stripAll(player);
        live.remove(player.getUniqueId());
    }

    public void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (Tasks.owns(player)) {
                stripAll(player);
            }
        }
        live.clear();
    }

    // ---- internals ------------------------------------------------

    private Database database() {
        return plugin.getManagerHandler().getPlayerDataManager().getDatabase();
    }

    private void applyModifier(Player player, AttributeModifierData data) {
        Attribute attr = resolveAttribute(data.getAttribute());
        if (attr == null) {
            return;
        }
        AttributeInstance inst = player.getAttribute(attr);
        if (inst == null) {
            return;
        }

        AttributeModifier.Operation op;
        try {
            op = AttributeModifier.Operation.valueOf(data.getOperation());
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid attribute operation stored: '" + data.getOperation() + "'");
            return;
        }

        AttributeModifier wanted = new AttributeModifier(modifierKey(attr, data.isTemporary()),
                data.getAmount(), op, EquipmentSlotGroup.ANY);
        if (inst.getModifiers().contains(wanted)) {
            return;
        }
        removeBukkitModifier(inst, wanted.getKey());
        inst.addModifier(wanted);
    }

    private void removeModifier(Player player, Attribute attr, boolean temporary) {
        AttributeInstance inst = player.getAttribute(attr);
        if (inst != null) {
            removeBukkitModifier(inst, modifierKey(attr, temporary));
        }
    }

    private void removeBukkitModifier(AttributeInstance inst, NamespacedKey key) {
        for (AttributeModifier modifier : new ArrayList<>(inst.getModifiers())) {
            if (key.equals(modifier.getKey())) {
                inst.removeModifier(modifier);
            }
        }
    }

    // Remove every modifier this plugin ever added, across all attributes.
    private void stripAll(Player player) {
        for (Attribute attr : Registry.ATTRIBUTE) {
            AttributeInstance inst = player.getAttribute(attr);
            if (inst == null) {
                continue;
            }
            for (AttributeModifier modifier : new ArrayList<>(inst.getModifiers())) {
                NamespacedKey key = modifier.getKey();
                if (key != null && namespace.equals(key.getNamespace())) {
                    inst.removeModifier(modifier);
                }
            }
        }
    }

    private NamespacedKey modifierKey(Attribute attr, boolean temporary) {
        return new NamespacedKey(plugin, (temporary ? "temp_" : "perm_") + attr.getKey().getKey());
    }
}
