package dev.anhuar.manager;

import dev.anhuar.model.Region;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionStoreTest {

    @TempDir
    Path folder;
    private Path file;

    @BeforeEach
    void setUp() {
        file = folder.resolve("regions.yml");
    }

    private RegionStore open() {
        RegionStore store = new RegionStore(Logger.getAnonymousLogger(), file);
        store.load();
        return store;
    }

    @Test
    void everythingSurvivesAReload() {
        assertTrue(open().put(List.of(
                Region.box("arena", "world", -10, -64, 5, 10, 319, 20, 3),
                Region.box("arena", "world_nether", 0, 0, 0, 1, 1, 1, 0),
                Region.polygon("o'neil", "my.world", -5, 50, new int[]{0, 10, -3}, new int[]{0, 0, 9}, -2))));

        RegionStore store = open();
        assertEquals(3, store.all().size());
        assertEquals(2, store.named("arena").size());
        assertTrue(store.has("my.world", "o'neil"));
        Region polygon = store.named("o'neil").getFirst();
        assertArrayEquals(new int[]{0, 10, -3}, polygon.xs());
        assertEquals(-2, polygon.priority());
        assertEquals(-5, polygon.minY());
        assertEquals("arena", store.at("world", 0, 319, 5).getFirst().name());
        assertTrue(store.at("world", 11, 0, 5).isEmpty());
        assertTrue(store.at("elsewhere", 0, 0, 0).isEmpty());
    }

    @Test
    void putReplacesTheSameRegionAndRemoveClearsEveryWorld() {
        RegionStore store = open();
        store.put(List.of(Region.box("a", "world", 0, 0, 0, 1, 1, 1, 0), Region.box("a", "end", 0, 0, 0, 1, 1, 1, 0)));
        store.put(List.of(Region.box("a", "world", 5, 5, 5, 6, 6, 6, 0)));
        assertEquals(2, store.all().size());
        assertTrue(store.at("world", 0, 0, 0).isEmpty());
        assertTrue(store.remove("a"));
        assertTrue(store.isEmpty());
        assertTrue(open().isEmpty());
    }

    @Test
    void anUnreadableEntryIsSkippedButNeverLost() throws Exception {
        Files.writeString(file, """
                regions:
                - name: bad
                  world: world
                  min: 1 2
                  max: 3 4 5
                - name: good
                  world: world
                  min: 0 0 0
                  max: 1 1 1
                """);
        RegionStore store = open();
        assertEquals(1, store.all().size());
        store.put(List.of(Region.box("new", "world", 0, 0, 0, 1, 1, 1, 0)));
        assertTrue(Files.readString(file).contains("name: bad"));
        assertEquals(2, open().all().size());
    }

    @Test
    void aBrokenFileIsNeverOverwritten() throws Exception {
        RegionStore store = open();
        store.put(List.of(Region.box("a", "world", 0, 0, 0, 1, 1, 1, 0)));
        String broken = "regions: [ {name: a\n  oops";
        Files.writeString(file, broken);
        store.load();
        assertEquals(1, store.all().size());
        assertFalse(store.put(List.of(Region.box("b", "world", 0, 0, 0, 1, 1, 1, 0))));
        assertEquals(broken, Files.readString(file));
    }
}
