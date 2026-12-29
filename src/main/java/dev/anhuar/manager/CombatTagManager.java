package dev.anhuar.manager;

import dev.anhuar.SizeChange;
import dev.anhuar.util.ColorUtil;
import dev.anhuar.util.MessageUtil;
import dev.anhuar.util.Tasks;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// PvP combat tag. When two players deal damage to each other (see CombatListener),
// BOTH are tagged for DURATION seconds; every fresh hit refreshes the timer.
// While tagged, the player's size is forced to COMBAT.SIZE, the top of the
// precedence chain in OverrideManager. PlayerTicker drives the countdown.
//
// Exclusions are checked only at tag time: if either player is inside a
// COMBAT.EXCLUDED-REGIONS region when the hit lands, nobody is tagged. A player
// already tagged keeps the tag if they later walk into an excluded region.
//
// Tags are read from any thread; everything that touches a Player runs on that
// player's own thread.
public class CombatTagManager {

    private final SizeChange plugin;

    private final Map<UUID, Long> taggedUntil = new ConcurrentHashMap<>();
    private final Map<UUID, BossBar> bossBars = new ConcurrentHashMap<>();

    // Last countdown second shown to each player, to skip redundant packets.
    private final Map<UUID, Integer> shownSeconds = new ConcurrentHashMap<>();

    // "message key + second" -> parsed text. Every tagged player shows the same
    // few strings, so each is parsed once until the next reload.
    private final Map<String, Component> renderCache = new ConcurrentHashMap<>();

    private volatile boolean enabled;
    private volatile long durationMillis;
    private volatile double combatSize;
    private volatile boolean showActionBar;
    private volatile boolean showBossBar;
    private volatile boolean showChat;
    private volatile BossBar.Color bossBarColor;
    private volatile BossBar.Overlay bossBarOverlay;
    private volatile Set<String> excludedRegions = Set.of();

    public CombatTagManager(SizeChange plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        YamlConfiguration c = plugin.getSetting().getConfig();

        renderCache.clear();

        boolean wasEnabled = enabled;
        boolean wasBossBar = showBossBar;

        enabled = Module.COMBAT.isOn(plugin);
        durationMillis = Math.max(1L, c.getLong("COMBAT.DURATION", 15L)) * 1000L;
        combatSize = c.getDouble("COMBAT.SIZE", 1.0);
        showActionBar = c.getBoolean("COMBAT.DISPLAY.ACTIONBAR", true);
        showBossBar = c.getBoolean("COMBAT.DISPLAY.BOSSBAR", true);
        showChat = c.getBoolean("COMBAT.DISPLAY.CHAT", true);
        bossBarColor = parseEnum(BossBar.Color.class, c.getString("COMBAT.BOSSBAR.COLOR"), BossBar.Color.YELLOW);
        bossBarOverlay = parseEnum(BossBar.Overlay.class, c.getString("COMBAT.BOSSBAR.OVERLAY"), BossBar.Overlay.NOTCHED_10);

        excludedRegions = Set.copyOf(c.getStringList("COMBAT.EXCLUDED-REGIONS"));

        if (wasEnabled && !enabled) {
            clearAll();
        } else if (wasBossBar && !showBossBar) {
            hideAllBossBars();
        }

        plugin.getLogger().info("Combat tag " + (enabled ? "enabled" : "disabled")
                + " (" + (durationMillis / 1000) + "s, size " + combatSize + ", "
                + excludedRegions.size() + " excluded regions)");
    }

    // ---- queries (any thread) ------------------------------------------------

    public boolean isTagged(UUID uuid) {
        Long until = taggedUntil.get(uuid);
        return until != null && until > System.currentTimeMillis();
    }

    // Tagged, or tagged until a moment ago and not cleaned up yet.
    public boolean isTracked(UUID uuid) {
        return taggedUntil.containsKey(uuid);
    }

    public double getCombatSize() {
        return combatSize;
    }

    public int getRemainingSeconds(UUID uuid) {
        Long until = taggedUntil.get(uuid);
        if (until == null) {
            return 0;
        }
        return (int) Math.max(0, Math.ceil((until - System.currentTimeMillis()) / 1000.0));
    }

    public int activeCount() {
        return taggedUntil.size();
    }

    // ---- entry points -------------------------------------------------------

    // Called on the victim's thread. The attacker can be in another region on
    // Folia (a long bow shot), so each player is checked and tagged on their own.
    public void onPvpHit(Player attacker, Player victim) {
        if (!enabled || isInExcludedRegion(victim)) {
            return;
        }
        Tasks.run(plugin, attacker, () -> {
            if (isInExcludedRegion(attacker)) {
                return;
            }
            applyTag(attacker);
            Tasks.run(plugin, victim, () -> applyTag(victim));
        });
    }

    // Removes the tag and restores the real size. Player's thread.
    public void clear(Player player) {
        UUID uuid = player.getUniqueId();
        boolean wasTagged = taggedUntil.remove(uuid) != null;
        hideBossBar(player);
        shownSeconds.remove(uuid);
        if (!wasTagged) {
            return;
        }

        plugin.getManagerHandler().getOverrideManager().refresh(player, false);
        if (showChat) {
            MessageUtil.sendMessage(player, "combat-untagged");
        }
    }

    // Countdown update or expiry. Player's thread.
    public void tick(Player player) {
        UUID uuid = player.getUniqueId();
        Long until = taggedUntil.get(uuid);
        if (until == null) {
            return;
        }

        long remaining = until - System.currentTimeMillis();
        if (remaining <= 0) {
            clear(player);
            return;
        }

        int seconds = (int) Math.ceil(remaining / 1000.0);
        Integer shown = shownSeconds.put(uuid, seconds);
        if (shown != null && shown == seconds) {
            return;
        }

        if (showActionBar) {
            player.sendActionBar(render("combat-actionbar", seconds));
        }
        BossBar bar = bossBars.get(uuid);
        if (bar != null) {
            bar.progress((float) Math.min(1.0, remaining / (double) durationMillis));
            bar.name(render("combat-bossbar", seconds));
        }
    }

    public void handleQuit(UUID uuid) {
        taggedUntil.remove(uuid);
        bossBars.remove(uuid);
        shownSeconds.remove(uuid);
    }

    public void shutdown() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (Tasks.owns(player)) {
                hideBossBar(player);
            }
        }
        bossBars.clear();
        taggedUntil.clear();
        shownSeconds.clear();
    }

    // ---- internals ---------------------------------------------------------

    private void applyTag(Player player) {
        if (!player.isOnline() || player.hasPermission(OverrideManager.BYPASS_PERMISSION)) {
            return;
        }

        UUID uuid = player.getUniqueId();
        boolean alreadyActive = isTagged(uuid);
        taggedUntil.put(uuid, System.currentTimeMillis() + durationMillis);

        if (alreadyActive) {
            return;
        }

        plugin.getManagerHandler().getOverrideManager().refresh(player, false);

        if (showChat) {
            MessageUtil.sendMessage(player, "combat-tagged",
                    MessageUtil.placeholder("seconds", String.valueOf(getRemainingSeconds(uuid))));
        }
        if (showBossBar) {
            showBossBarFor(player);
        }
    }

    private void showBossBarFor(Player player) {
        hideBossBar(player);

        BossBar bar = BossBar.bossBar(render("combat-bossbar", getRemainingSeconds(player.getUniqueId())),
                1.0f, bossBarColor, bossBarOverlay);
        bossBars.put(player.getUniqueId(), bar);
        player.showBossBar(bar);
    }

    private void hideBossBar(Player player) {
        BossBar bar = bossBars.remove(player.getUniqueId());
        if (bar != null) {
            player.hideBossBar(bar);
        }
    }

    private void hideAllBossBars() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (bossBars.containsKey(player.getUniqueId())) {
                Tasks.run(plugin, player, () -> hideBossBar(player));
            }
        }
    }

    private void clearAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isTracked(player.getUniqueId())) {
                Tasks.run(plugin, player, () -> clear(player));
            }
        }
    }

    private boolean isInExcludedRegion(Player player) {
        if (excludedRegions.isEmpty()) {
            return false;
        }
        for (String regionId : plugin.getManagerHandler().getRegionManager().at(player)) {
            if (excludedRegions.contains(regionId)) {
                return true;
            }
        }
        return false;
    }

    private Component render(String messageKey, int seconds) {
        return renderCache.computeIfAbsent(messageKey + seconds, key -> ColorUtil.translate(
                MessageUtil.applyPlaceholders(MessageUtil.getMessage(messageKey),
                        MessageUtil.placeholder("seconds", String.valueOf(seconds)))));
    }

    private <E extends Enum<E>> E parseEnum(Class<E> type, String raw, E fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Enum.valueOf(type, raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning(
                    "Invalid " + type.getSimpleName() + " '" + raw + "' in setting.yml, using " + fallback.name());
            return fallback;
        }
    }
}
