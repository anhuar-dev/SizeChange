package dev.anhuar.manager;

import dev.anhuar.SizeChange;
import dev.anhuar.util.Tasks;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Draws the particle effect that accompanies a command-triggered size change.
//
// IMPORTANT: every point is spawned with count=1 and zero offset/speed
// (spawnParticle(..., 1, 0, 0, 0, 0)). That is the whole difference between a
// shape and a puff: the count+offset form Bukkit defaults to scatters particles
// randomly inside a box and the extra/speed argument launches them, which is why
// the original one-shot BURST reads as "sprayed everywhere". With count=1 and no
// speed, a particle stays exactly where it is placed, so a task placing points
// along a curve over several ticks actually draws that curve.
//
// The animation is a repeating task rather than a single spawnParticle call, is
// keyed per player so it can be cancelled on quit, and re-reads the player's
// location every frame so it follows them if they move.
public class ParticleAnimator {

    public enum Style {
        // Legacy one-shot puff — kept so an existing setting.yml keeps working.
        BURST,
        // Two strands spiralling up around the player, widest at chest height.
        HELIX,
        // Stacked rings rising and pulsing outward, collapsing in at the end.
        AURA
    }

    private static final int DEFAULT_DURATION_TICKS = 50;

    // Redrawn every other tick: particles outlive the gap, so the shape looks the
    // same for half the packets.
    private static final int FRAME_TICKS = 2;

    // How far the client is sent normal particles by vanilla.
    private static final double VIEW_DISTANCE = 32.0;

    // HELIX: full double spiral redrawn every frame, rotating + pulsing.
    private static final int HELIX_STRANDS = 2;
    private static final int HELIX_POINTS = 34;      // points per strand, bottom -> top
    private static final double HELIX_TURNS = 2.5;
    private static final double HELIX_SPIN_PER_TICK = 0.30;

    // AURA: several full rings redrawn every frame at staggered heights.
    private static final int AURA_RINGS = 4;
    private static final int AURA_RING_POINTS = 22;
    private static final double AURA_SPIN_PER_TICK = 0.16;

    private final SizeChange plugin;
    private final Map<UUID, ScheduledTask> active = new ConcurrentHashMap<>();

    public ParticleAnimator(SizeChange plugin) {
        this.plugin = plugin;
    }

    public void play(Player player, Particle particle, double targetSize) {
        Style style = resolveStyle();

        // The particle's own data requirement (DUST needs DustOptions, BLOCK needs
        // BlockData, ...). Resolved once here instead of per point.
        Object data = resolveData(particle);

        if (style == Style.BURST) {
            spawnBurst(player, particle, data);
            return;
        }

        UUID uuid = player.getUniqueId();
        cancel(uuid);

        int duration = Math.max(10, plugin.getSetting().getConfig()
                .getInt("EFFECTS.PARTICLE.DURATION", DEFAULT_DURATION_TICKS));

        // Clamped so a 16x giant doesn't paint a 30-block-tall helix (and a 0.06x
        // player still gets something visible), while still tracking their size.
        double scale = Math.max(0.35, Math.min(4.0, targetSize));

        int[] elapsed = {0};
        ScheduledTask animation = Tasks.repeat(plugin, player, FRAME_TICKS, task -> {
            if (elapsed[0] >= duration || !drawFrame(player, particle, data, style, scale, elapsed[0], duration)) {
                active.remove(uuid, task);
                task.cancel();
                return;
            }
            elapsed[0] += FRAME_TICKS;
        }, () -> active.remove(uuid));

        if (animation != null) {
            active.put(uuid, animation);
        }
    }

    // Returns false if this particle cannot be drawn.
    private boolean drawFrame(Player player, Particle particle, Object data, Style style,
                              double scale, int elapsed, int duration) {
        Location base = player.getLocation();
        // Looked up once per frame. The World.spawnParticle overloads without a
        // receiver list scan every player in the world for every single point.
        List<Player> viewers = List.copyOf(base.getNearbyPlayers(VIEW_DISTANCE));
        if (viewers.isEmpty()) {
            return true;
        }

        double progress = elapsed / (double) duration;
        // 0 -> 1 -> 0: the shape grows out of the player, holds, then draws back in.
        double envelope = Math.sin(Math.PI * progress);

        try {
            if (style == Style.HELIX) {
                drawHelix(viewers, base, particle, data, scale, envelope, elapsed);
            } else {
                drawAura(viewers, base, particle, data, scale, envelope, progress, elapsed);
            }
            return true;
        } catch (IllegalArgumentException e) {
            // A particle whose data requirement we couldn't satisfy.
            plugin.getLogger().warning("Particle '" + particle.name() + "' could not be drawn: " + e.getMessage());
            return false;
        }
    }

    // The WHOLE double spiral, redrawn every frame (~68 points), rotating a little
    // each tick and with its radius driven by `envelope` (grows out, holds,
    // draws back in). The per-point sin term pinches the radius at the feet and
    // head so it reads as a cocoon rather than a straight cylinder.
    private void drawHelix(List<Player> viewers, Location base, Particle particle, Object data,
                           double scale, double envelope, int elapsed) {
        if (envelope <= 0.02) {
            return;
        }

        double height = 2.4 * scale;
        double maxRadius = 0.85 * scale;
        double spin = elapsed * HELIX_SPIN_PER_TICK;

        for (int i = 0; i < HELIX_POINTS; i++) {
            double f = i / (double) (HELIX_POINTS - 1);
            double y = f * height;
            double radius = maxRadius * envelope * (0.25 + 0.75 * Math.sin(Math.PI * f));
            double angle = spin + f * HELIX_TURNS * 2 * Math.PI;

            for (int strand = 0; strand < HELIX_STRANDS; strand++) {
                double a = angle + strand * (2 * Math.PI / HELIX_STRANDS);
                spawn(viewers, base.getWorld(), particle, data,
                        base.getX() + Math.cos(a) * radius,
                        base.getY() + y + 0.1,
                        base.getZ() + Math.sin(a) * radius);
            }
        }
    }

    // Several full rings, redrawn every frame (~88 points) at staggered heights.
    // Each ring loops feet -> head on its own phase, widest at chest height; the
    // global `envelope` scales every radius so the whole aura blooms and closes.
    private void drawAura(List<Player> viewers, Location base, Particle particle, Object data,
                          double scale, double envelope, double progress, int elapsed) {
        if (envelope <= 0.02) {
            return;
        }

        double height = 2.4 * scale;
        double maxRadius = 1.1 * scale;

        for (int ring = 0; ring < AURA_RINGS; ring++) {
            double phase = (progress * 1.3 + ring / (double) AURA_RINGS) % 1.0;
            double radius = maxRadius * envelope * Math.sin(Math.PI * phase);
            if (radius <= 0.03) {
                continue;
            }

            double y = phase * height;
            double spin = elapsed * AURA_SPIN_PER_TICK + ring * 0.7;

            for (int i = 0; i < AURA_RING_POINTS; i++) {
                double a = (i / (double) AURA_RING_POINTS) * 2 * Math.PI + spin;
                spawn(viewers, base.getWorld(), particle, data,
                        base.getX() + Math.cos(a) * radius,
                        base.getY() + y + 0.1,
                        base.getZ() + Math.sin(a) * radius);
            }
        }
    }

    private void spawnBurst(Player player, Particle particle, Object data) {
        Location loc = player.getLocation().add(0, 1, 0);
        if (data == null) {
            player.getWorld().spawnParticle(particle, loc, 15, 0.3, 0.5, 0.3);
        } else {
            player.getWorld().spawnParticle(particle, loc, 15, 0.3, 0.5, 0.3, 0, data);
        }
    }

    private void spawn(List<Player> viewers, World world, Particle particle, Object data,
                       double x, double y, double z) {
        world.spawnParticle(particle, viewers, null, x, y, z, 1, 0, 0, 0, 0, data, false);
    }

    // Some particles refuse to spawn without an extra data object. Supplying a
    // sensible default keeps every entry in the picker menu usable instead of
    // silently drawing nothing for DUST and friends.
    private Object resolveData(Particle particle) {
        Class<?> type = particle.getDataType();
        if (type == Void.class) {
            return null;
        }
        if (type == Particle.DustOptions.class) {
            return new Particle.DustOptions(Color.fromRGB(0x7FD8FF), 1.0f);
        }
        if (type == Particle.DustTransition.class) {
            return new Particle.DustTransition(Color.fromRGB(0x7FD8FF), Color.WHITE, 1.0f);
        }
        if (org.bukkit.block.data.BlockData.class.isAssignableFrom(type)) {
            return Material.WHITE_CONCRETE.createBlockData();
        }
        if (type == ItemStack.class) {
            return new ItemStack(Material.SNOWBALL);
        }
        return null;
    }

    private Style resolveStyle() {
        String raw = plugin.getSetting().getString("EFFECTS.PARTICLE.STYLE");
        if (raw == null || raw.isBlank()) {
            return Style.HELIX;
        }
        try {
            return Style.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("Invalid EFFECTS.PARTICLE.STYLE in setting.yml: '"
                    + raw + "', using HELIX");
            return Style.HELIX;
        }
    }

    public void cancel(UUID uuid) {
        ScheduledTask task = active.remove(uuid);
        if (task != null) {
            task.cancel();
        }
    }

    public void shutdown() {
        active.values().forEach(ScheduledTask::cancel);
        active.clear();
    }
}
