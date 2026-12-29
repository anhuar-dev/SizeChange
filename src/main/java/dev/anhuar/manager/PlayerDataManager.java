package dev.anhuar.manager;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.anhuar.SizeChange;
import dev.anhuar.db.Database;
import dev.anhuar.db.MongoDB;
import dev.anhuar.db.SQLiteDB;
import dev.anhuar.model.PlayerData;
import dev.anhuar.model.TemporarySizeData;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import lombok.Getter;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

// Owns the permanent size of every online player and its persistence.
//
// IMPORTANT: the permanent size is never read back from the player's scale
// attribute. What is shown can be a region/combat override, a temporary size or
// one frame of an animation, and saving any of those would silently replace the
// player's real size.
//
// Every change is written immediately. A write that fails stays in `unsaved`
// and is retried, so there is no periodic scan of all players.
public class PlayerDataManager {

    private static final long RETRY_MINUTES = 1L;

    // `profile` is captured on join so menus can draw the head from any thread.
    private record Session(String name, PlayerProfile profile, double permanentSize) {
    }

    private final SizeChange plugin;

    @Getter
    private final Database database;

    @Getter
    private final CompletableFuture<Boolean> connectFuture;

    // Present only once the player's data has loaded. Nothing is saved for a
    // player without a session: we would be overwriting data we failed to read.
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

    // Newest snapshot per player that the database has not confirmed yet.
    private final Map<UUID, PlayerData> unsaved = new ConcurrentHashMap<>();
    private final Object writeLock = new Object();

    private final ScheduledTask retryTask;

    public PlayerDataManager(SizeChange plugin) {
        this.plugin = plugin;
        this.database = createDatabase();
        this.connectFuture = database.connect();
        this.retryTask = Bukkit.getAsyncScheduler().runAtFixedRate(plugin, task -> retryUnsaved(),
                RETRY_MINUTES, RETRY_MINUTES, TimeUnit.MINUTES);
    }

    private Database createDatabase() {
        var config = plugin.getSetting().getConfig();
        String type = config.getString("DATABASE.TYPE", "SQLITE").trim().toUpperCase(Locale.ROOT);

        if (type.equals("MONGODB")) {
            plugin.getLogger().info("Using MongoDB as the database");
            return new MongoDB(plugin.getLogger(),
                    config.getString("DATABASE.MONGODB.URI"),
                    config.getString("DATABASE.MONGODB.DATABASE"),
                    config.getString("DATABASE.MONGODB.COLLECTION"),
                    config.getString("DATABASE.MONGODB.ATTRIBUTES-COLLECTION", "player_attributes"));
        }
        if (!type.equals("SQLITE")) {
            plugin.getLogger().warning("Unrecognized database type: '" + type + "'. Defaulting to SQLite.");
        }
        plugin.getLogger().info("Using SQLite as the database");
        return new SQLiteDB(plugin.getLogger(), plugin.getDataFolder().toPath()
                .resolve(config.getString("DATABASE.SQLITE.FILE", "database/players.db")));
    }

    // Completes with null for a new player and exceptionally if the read failed.
    public CompletableFuture<PlayerData> load(UUID uuid) {
        PlayerData pending = unsaved.get(uuid);
        return pending != null ? CompletableFuture.completedFuture(pending) : database.loadPlayer(uuid);
    }

    // `stored` is what load() returned. Player's thread.
    public void openSession(Player player, PlayerData stored) {
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        sessions.put(uuid, new Session(name, player.getPlayerProfile(), stored != null ? stored.getSize() : 1.0));
        if (stored == null || !name.equals(stored.getName())) {
            save(uuid);
        }
    }

    public void closeSession(UUID uuid) {
        sessions.remove(uuid);
    }

    // null while the player's data is not loaded.
    public Double getPermanentSize(UUID uuid) {
        Session session = sessions.get(uuid);
        return session != null ? session.permanentSize() : null;
    }

    public PlayerProfile getProfile(UUID uuid) {
        Session session = sessions.get(uuid);
        return session != null ? session.profile() : null;
    }

    // Also ends any temporary size. Returns false if the data is not loaded.
    public boolean setPermanentSize(UUID uuid, double size) {
        if (sessions.computeIfPresent(uuid, (key, session) -> new Session(session.name(), session.profile(), size)) == null) {
            return false;
        }
        plugin.getManagerHandler().getTemporarySizeManager().discard(uuid);
        save(uuid);
        return true;
    }

    // Queues a write of the player's current permanent + temporary size.
    public void save(UUID uuid) {
        Session session = sessions.get(uuid);
        if (session == null) {
            return;
        }
        PlayerData data = new PlayerData(uuid, session.name(), session.permanentSize());
        TemporarySizeData temporary = plugin.getManagerHandler().getTemporarySizeManager().getTemporarySize(uuid);
        if (temporary != null) {
            data.setTemporarySize(temporary.getTemporarySize(), temporary.getExpirationTime());
        }
        synchronized (writeLock) {
            unsaved.put(uuid, data);
            write(data);
        }
    }

    private void retryUnsaved() {
        for (UUID uuid : List.copyOf(unsaved.keySet())) {
            // The lock keeps a retry from being queued behind a newer save and
            // overwriting it with the older snapshot.
            synchronized (writeLock) {
                PlayerData data = unsaved.get(uuid);
                if (data != null) {
                    write(data);
                }
            }
        }
    }

    private void write(PlayerData data) {
        database.savePlayer(data).whenComplete((ignored, error) -> {
            if (error == null) {
                unsaved.computeIfPresent(data.getUuid(), (key, newest) -> newest == data ? null : newest);
            } else {
                plugin.getLogger().warning("Could not save " + data.getName()
                        + " (will retry): " + error.getMessage());
            }
        });
    }

    // disconnect() waits for queued writes, so everything saved so far lands.
    public void shutdown() {
        retryTask.cancel();
        retryUnsaved();
        database.disconnect();
        if (!unsaved.isEmpty()) {
            plugin.getLogger().severe(unsaved.size() + " player(s) could not be saved before shutdown");
        }
        sessions.clear();
    }
}
