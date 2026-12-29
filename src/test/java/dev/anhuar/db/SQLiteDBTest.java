package dev.anhuar.db;

import dev.anhuar.model.AttributeModifierData;
import dev.anhuar.model.PlayerData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SQLiteDBTest {

    private static final Logger LOGGER = Logger.getLogger("test");
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    @TempDir
    Path folder;

    private SQLiteDB db;

    @BeforeEach
    void open() {
        db = new SQLiteDB(LOGGER, folder.resolve("database/players.db"));
        assertTrue(db.connect().join());
    }

    @AfterEach
    void close() {
        db.disconnect();
    }

    private void reopen() {
        db.disconnect();
        open();
    }

    @Test
    @DisplayName("an unknown player loads as null, with no attributes")
    void unknownPlayer() {
        assertNull(db.loadPlayer(PLAYER).join());
        assertTrue(db.loadAttributes(PLAYER).join().isEmpty());
    }

    @Test
    @DisplayName("permanent and temporary size survive a restart")
    void roundTrip() {
        PlayerData data = new PlayerData(PLAYER, "Steve", 2.5);
        long expiration = System.currentTimeMillis() + 60_000;
        data.setTemporarySize(0.5, expiration);
        db.savePlayer(data).join();
        reopen();

        PlayerData loaded = db.loadPlayer(PLAYER).join();
        assertEquals("Steve", loaded.getName());
        assertEquals(2.5, loaded.getSize());
        assertEquals(0.5, loaded.getTemporarySize());
        assertEquals(expiration, loaded.getTemporaryExpiration());
    }

    @Test
    @DisplayName("saving without a temporary size removes the stored one")
    void clearsTemporary() {
        PlayerData data = new PlayerData(PLAYER, "Steve", 2.0);
        data.setTemporarySize(0.5, System.currentTimeMillis() + 60_000);
        db.savePlayer(data);
        db.savePlayer(new PlayerData(PLAYER, "Steve", 2.0));

        assertFalse(db.loadPlayer(PLAYER).join().hasTemporarySize());
    }

    @Test
    @DisplayName("writes still queued at shutdown are not lost, and the last one wins")
    void disconnectFlushesQueue() {
        for (int i = 1; i <= 200; i++) {
            db.savePlayer(new PlayerData(PLAYER, "Steve", i / 100.0));
        }
        reopen();

        assertEquals(2.0, db.loadPlayer(PLAYER).join().getSize());
    }

    @Test
    @DisplayName("a failed read or write is an error, never 'no data'")
    void failuresAreReported() throws Exception {
        try (var other = DriverManager.getConnection("jdbc:sqlite:" + folder.resolve("database/players.db"));
             var stmt = other.createStatement()) {
            stmt.execute("DROP TABLE players");
        }

        assertThrows(CompletionException.class, () -> db.loadPlayer(PLAYER).join());
        assertThrows(CompletionException.class, () -> db.savePlayer(new PlayerData(PLAYER, "Steve", 1.0)).join());
    }

    @Test
    @DisplayName("attribute modifiers survive a restart, permanent and temporary")
    void attributesRoundTrip() {
        List<AttributeModifierData> modifiers = List.of(
                new AttributeModifierData("minecraft:movement_speed", 0.2, "ADD_SCALAR", null),
                new AttributeModifierData("minecraft:max_health", 4.0, "ADD_NUMBER", 1234L));
        db.saveAttributes(PLAYER, "Steve", modifiers).join();
        reopen();

        assertEquals(modifiers, db.loadAttributes(PLAYER).join());
    }

    @Test
    @DisplayName("a database from before temporary sizes is upgraded in place")
    void upgradesOldSchema() throws Exception {
        Path old = folder.resolve("old.db");
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + old);
             var stmt = connection.createStatement()) {
            stmt.execute("CREATE TABLE players (uuid TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, "
                    + "size REAL NOT NULL, lastUpdate INTEGER NOT NULL)");
            stmt.execute("INSERT INTO players VALUES ('" + PLAYER + "', 'Steve', 3.0, 1)");
        }

        SQLiteDB upgraded = new SQLiteDB(LOGGER, old);
        try {
            assertTrue(upgraded.connect().join());
            assertEquals(3.0, upgraded.loadPlayer(PLAYER).join().getSize());
        } finally {
            upgraded.disconnect();
        }
    }
}
