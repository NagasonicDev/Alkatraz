package me.nagasonic.alkatraz.spells.implementation;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * Task 6: the fixed wind lane prism keeps its original bounds: from one block behind
 * the origin to one past its length, half-width plus a half block, and four blocks up.
 */
class TempestRoadLaneTest {

    private final World world = mock(World.class);
    private final Location origin = new Location(world, 0, 0, 0);
    private final Vector forward = new Vector(1, 0, 0);
    private final Vector right = new Vector(0, 0, 1);

    @Test
    void originAndForwardSpanAreInside() {
        assertTrue(insideAt(0, 0, 0));
        assertTrue(insideAt(18, 1, 2));
        assertTrue(insideAt(36, 0, -3));
    }

    @Test
    void rearAndFrontEdgesIncludeTheOneBlockMarginOnly() {
        assertTrue(insideAt(-1, 0, 0));
        assertTrue(insideAt(37, 0, 0));
        assertFalse(insideAt(-1.5, 0, 0));
        assertFalse(insideAt(37.5, 0, 0));
    }

    @Test
    void sidewaysIsCappedAtHalfWidthPlusMargin() {
        assertTrue(insideAt(10, 0, 3.5));
        assertFalse(insideAt(10, 0, 3.6));
    }

    @Test
    void verticalPrismIsMinusOneAndAHalfToFour() {
        assertTrue(insideAt(10, -1.5, 0));
        assertTrue(insideAt(10, 4.0, 0));
        assertFalse(insideAt(10, 4.1, 0));
        assertFalse(insideAt(10, -1.6, 0));
    }

    private boolean insideAt(double along, double up, double across) {
        Location loc = origin.clone().add(forward.clone().multiply(along))
                .add(right.clone().multiply(across)).add(0, up, 0);
        return TempestRoad.isInsideLane(loc, origin, forward, right, 36, 3.0);
    }
}
