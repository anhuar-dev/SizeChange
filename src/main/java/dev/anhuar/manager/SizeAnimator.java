package dev.anhuar.manager;

import dev.anhuar.SizeChange;
import dev.anhuar.util.Tasks;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Smooth ~0.8s size transition plus the EFFECTS.* sound and particles. Used only
// for changes made by a command; region/world crossings, expiry and join apply
// instantly because they can happen far more often. ANIMATION.ENABLED turns the
// transition off without affecting the effects.
//
// All methods must run on the player's thread, except shutdown().
public class SizeAnimator {

    private static final int DURATION_TICKS = 16;

    private final SizeChange plugin;
    private final SizeManager sizeManager;
    private final ParticleAnimator particleAnimator;
    private final Map<UUID, ScheduledTask> active = new ConcurrentHashMap<>();

    public SizeAnimator(SizeChange plugin, SizeManager sizeManager) {
        this.plugin = plugin;
        this.sizeManager = sizeManager;
        this.particleAnimator = new ParticleAnimator(plugin);
    }

    public void animateTo(Player player, double target) {
        UUID uuid = player.getUniqueId();
        cancel(uuid);

        double start = sizeManager.getSize(player);
        if (Math.abs(target - start) < 0.0001) {
            sizeManager.setSize(player, target);
            return;
        }

        if (!Module.EFFECTS.isOn(plugin)) {
            sizeManager.setSize(player, target);
            return;
        }

        playEffects(player, target);

        if (!plugin.getSetting().getConfig().getBoolean("ANIMATION.ENABLED", true)) {
            sizeManager.setSize(player, target);
            return;
        }

        int[] elapsed = {0};
        ScheduledTask animation = Tasks.repeat(plugin, player, 1L, task -> {
            if (++elapsed[0] >= DURATION_TICKS) {
                sizeManager.setSize(player, target);
                active.remove(uuid, task);
                task.cancel();
                return;
            }
            // Quadratic ease-out: fast at first, settling gently.
            double left = 1 - (double) elapsed[0] / DURATION_TICKS;
            sizeManager.setSize(player, start + (target - start) * (1 - left * left));
        }, () -> active.remove(uuid));

        if (animation != null) {
            active.put(uuid, animation);
        }
    }

    private void playEffects(Player player, double target) {
        var config = plugin.getSetting().getConfig();

        if (config.getBoolean("EFFECTS.SOUND.ENABLED", true)) {
            String name = config.getString("EFFECTS.SOUND.NAME", "");
            if (!name.isBlank()) {
                try {
                    Sound sound = Sound.valueOf(name.trim().toUpperCase(Locale.ROOT));
                    player.getWorld().playSound(player.getLocation(), sound, 1.0f, 1.0f);
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().warning("Invalid EFFECTS.SOUND.NAME in setting.yml: '" + name + "'");
                }
            }
        }

        if (config.getBoolean("EFFECTS.PARTICLE.ENABLED", true)) {
            String name = config.getString("EFFECTS.PARTICLE.NAME", "");
            if (!name.isBlank()) {
                try {
                    particleAnimator.play(player, Particle.valueOf(name.trim().toUpperCase(Locale.ROOT)), target);
                } catch (IllegalArgumentException e) {
                    plugin.getLogger().warning("Invalid EFFECTS.PARTICLE.NAME in setting.yml: '" + name + "'");
                }
            }
        }
    }

    // Stops the size transition only; running particles finish by themselves.
    public void cancel(UUID uuid) {
        ScheduledTask task = active.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    public void shutdown() {
        active.values().forEach(ScheduledTask::cancel);
        active.clear();
        particleAnimator.shutdown();
    }
}
