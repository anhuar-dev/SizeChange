package dev.anhuar.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionTest {

    @Test
    void boxIncludesBothCornersInAnyOrder() {
        Region box = Region.box("a", "world", 10, 70, -5, 0, 60, 5, 0);
        assertTrue(box.contains(0, 60, -5));
        assertTrue(box.contains(10, 70, 5));
        assertFalse(box.contains(11, 65, 0));
        assertFalse(box.contains(5, 59, 0));
        assertFalse(box.contains(5, 71, 0));
        assertFalse(box.contains(5, 65, 6));
    }

    // An L: the 10x10 square without its upper right quarter.
    @Test
    void polygonFollowsItsShapeAndIncludesItsEdges() {
        Region l = Region.polygon("l", "world", 0, 100,
                new int[]{0, 10, 10, 5, 5, 0}, new int[]{0, 0, 5, 5, 10, 10}, 0);
        assertTrue(l.contains(2, 50, 2));
        assertTrue(l.contains(2, 50, 8));
        assertTrue(l.contains(8, 50, 2));
        assertFalse(l.contains(8, 50, 8));
        assertTrue(l.contains(10, 50, 5));
        assertTrue(l.contains(5, 50, 10));
        assertTrue(l.contains(0, 0, 0));
        assertFalse(l.contains(2, 101, 2));
        assertFalse(l.contains(-1, 50, 2));
    }

    @Test
    void polygonNeedsThreePoints() {
        assertThrows(IllegalArgumentException.class,
                () -> Region.polygon("a", "world", 0, 1, new int[]{0, 1}, new int[]{0, 1}, 0));
    }

    @Test
    void priorityChangeKeepsTheRest() {
        Region box = Region.box("a", "world", 0, 0, 0, 1, 1, 1, 0).withPriority(7);
        assertEquals(7, box.priority());
        assertTrue(box.contains(1, 1, 1));
    }

    @Test
    void namesAreWhatWorldGuardAllowsInLowerCase() {
        assertTrue(Region.isValidName("spawn-2_a"));
        assertTrue(Region.isValidName("o'neil/base"));
        assertFalse(Region.isValidName(""));
        assertFalse(Region.isValidName("Spawn"));
        assertFalse(Region.isValidName("a.b"));
        assertFalse(Region.isValidName("a b"));
        assertFalse(Region.isValidName("*"));
        assertFalse(Region.isValidName("<red>"));
    }
}
