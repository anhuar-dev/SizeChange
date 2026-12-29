package dev.anhuar.db;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import dev.anhuar.model.AttributeModifierData;
import dev.anhuar.model.PlayerData;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;

public class SQLiteDB implements Database {

    private static final Gson GSON = new Gson();
    private static final Type MODIFIER_LIST_TYPE = new TypeToken<List<AttributeModifierData>>() {
    }.getType();

    private final Logger logger;
    private final Path file;

    // IMPORTANT: exactly one thread. A JDBC Connection is not thread-safe and
    // every statement below shares this one.
    private final DatabaseThreads threads = new DatabaseThreads("SQLite", 1);
    private Connection connection;

    public SQLiteDB(Logger logger, Path file) {
        this.logger = logger;
        this.file = file.toAbsolutePath();
    }

    @Override
    public CompletableFuture<Boolean> connect() {
        return threads.submit(() -> {
            try {
                Files.createDirectories(file.getParent());
                connection = DriverManager.getConnection("jdbc:sqlite:" + file);
                createSchema();
                logger.info("SQLite database connected: " + file);
                return true;
            } catch (SQLException | IOException e) {
                logger.severe("Error connecting to SQLite: " + e.getMessage());
                return false;
            }
        });
    }

    private void createSchema() throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            stmt.execute("PRAGMA journal_mode=WAL");
            stmt.execute("PRAGMA synchronous=NORMAL");

            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS players (
                        uuid TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        size REAL NOT NULL,
                        lastUpdate INTEGER NOT NULL,
                        temporarySize REAL,
                        temporaryExpiration INTEGER
                    )
                    """);

            // Databases created before temporary sizes existed.
            Set<String> columns = new HashSet<>();
            try (ResultSet rs = stmt.executeQuery("PRAGMA table_info(players)")) {
                while (rs.next()) {
                    columns.add(rs.getString("name"));
                }
            }
            if (!columns.contains("temporarySize")) {
                stmt.execute("ALTER TABLE players ADD COLUMN temporarySize REAL");
            }
            if (!columns.contains("temporaryExpiration")) {
                stmt.execute("ALTER TABLE players ADD COLUMN temporaryExpiration INTEGER");
            }

            // One row per player; the modifier list is a JSON array in `data`.
            stmt.execute("""
                    CREATE TABLE IF NOT EXISTS player_attributes (
                        uuid TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        data TEXT NOT NULL,
                        lastUpdate INTEGER NOT NULL
                    )
                    """);
        }
    }

    @Override
    public void disconnect() {
        // Queued last, so it runs after every pending save.
        threads.submit(() -> {
            if (connection != null) {
                connection.close();
            }
            return null;
        });
        if (threads.shutdown()) {
            logger.info("SQLite database disconnected");
        } else {
            logger.warning("SQLite did not finish its pending writes in time");
        }
    }

    @Override
    public CompletableFuture<PlayerData> loadPlayer(UUID uuid) {
        return threads.submit(uuid, () -> {
            String sql = "SELECT name, size, lastUpdate, temporarySize, temporaryExpiration FROM players WHERE uuid = ?";
            try (PreparedStatement stmt = connection.prepareStatement(sql)) {
                stmt.setString(1, uuid.toString());
                try (ResultSet rs = stmt.executeQuery()) {
                    if (!rs.next()) {
                        return null;
                    }
                    PlayerData data = new PlayerData(uuid, rs.getString("name"), rs.getDouble("size"));
                    data.setLastUpdate(rs.getLong("lastUpdate"));
                    if (rs.getObject("temporarySize") != null && rs.getObject("temporaryExpiration") != null) {
                        data.setTemporarySize(rs.getDouble("temporarySize"), rs.getLong("temporaryExpiration"));
                    }
                    return data;
                }
            }
        });
    }

    @Override
    public CompletableFuture<Void> savePlayer(PlayerData data) {
        return threads.submit(data.getUuid(), () -> {
            String sql = """
                    INSERT INTO players (uuid, name, size, lastUpdate, temporarySize, temporaryExpiration)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT(uuid) DO UPDATE SET
                        name = excluded.name,
                        size = excluded.size,
                        lastUpdate = excluded.lastUpdate,
                        temporarySize = excluded.temporarySize,
                        temporaryExpiration = excluded.temporaryExpiration
                    """;
            try (PreparedStatement stmt = connection.prepareStatement(sql)) {
                stmt.setString(1, data.getUuid().toString());
                stmt.setString(2, data.getName());
                stmt.setDouble(3, data.getSize());
                stmt.setLong(4, data.getLastUpdate());
                stmt.setObject(5, data.getTemporarySize(), Types.REAL);
                stmt.setObject(6, data.getTemporaryExpiration(), Types.INTEGER);
                stmt.executeUpdate();
            }
            return null;
        });
    }

    @Override
    public CompletableFuture<List<AttributeModifierData>> loadAttributes(UUID uuid) {
        return threads.submit(uuid, () -> {
            try (PreparedStatement stmt = connection.prepareStatement(
                    "SELECT data FROM player_attributes WHERE uuid = ?")) {
                stmt.setString(1, uuid.toString());
                try (ResultSet rs = stmt.executeQuery()) {
                    List<AttributeModifierData> parsed = rs.next()
                            ? GSON.fromJson(rs.getString("data"), MODIFIER_LIST_TYPE) : null;
                    return parsed != null ? parsed : List.of();
                }
            }
        });
    }

    @Override
    public CompletableFuture<Void> saveAttributes(UUID uuid, String name, List<AttributeModifierData> modifiers) {
        List<AttributeModifierData> snapshot = List.copyOf(modifiers);
        return threads.submit(uuid, () -> {
            String sql = """
                    INSERT INTO player_attributes (uuid, name, data, lastUpdate)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT(uuid) DO UPDATE SET
                        name = excluded.name,
                        data = excluded.data,
                        lastUpdate = excluded.lastUpdate
                    """;
            try (PreparedStatement stmt = connection.prepareStatement(sql)) {
                stmt.setString(1, uuid.toString());
                stmt.setString(2, name);
                stmt.setString(3, GSON.toJson(snapshot, MODIFIER_LIST_TYPE));
                stmt.setLong(4, System.currentTimeMillis());
                stmt.executeUpdate();
            }
            return null;
        });
    }
}
