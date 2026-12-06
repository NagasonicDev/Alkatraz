package me.nagasonic.alkatraz.spells.domains;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pure radial-claim rules: rings, contested fronts, opposing dampening. */
class DomainGeometryTest {

    @Test
    void firstShellContainsOnlyTheSixAxisNeighboursButNotTheOrigin() {
        List<DomainGeometry.Tile> shell = DomainGeometry.ring(0, 0, 0, 1);

        assertEquals(6, shell.size());
        assertTrue(shell.contains(new DomainGeometry.Tile(1, 0, 0)));
        assertTrue(shell.contains(new DomainGeometry.Tile(0, 1, 0)));
        assertTrue(shell.contains(new DomainGeometry.Tile(0, 0, 1)));
        assertFalse(shell.contains(new DomainGeometry.Tile(0, 0, 0)));
        assertFalse(shell.contains(new DomainGeometry.Tile(1, 1, 0)));
    }

    @Test
    void originShellContainsTheOriginOnly() {
        List<DomainGeometry.Tile> shell = DomainGeometry.ring(0, 0, 0, 0);

        assertEquals(List.of(new DomainGeometry.Tile(0, 0, 0)), shell);
    }

    @Test
    void shellsThroughRadiusThreeFillTheWholeSphere() {
        List<DomainGeometry.Tile> sphere = new ArrayList<>();
        for (int radius = 0; radius <= 3; radius++) {
            sphere.addAll(DomainGeometry.ring(0, 0, 0, radius));
        }

        assertEquals(123, sphere.size());
        assertTrue(sphere.contains(new DomainGeometry.Tile(1, 1, 1)));
        assertFalse(sphere.contains(new DomainGeometry.Tile(2, 2, 2)));
    }

    @Test
    void distanceUsesAllThreeAxesInsteadOfChebyshev() {
        DomainGeometry.Tile origin = new DomainGeometry.Tile(0, 0, 0);

        assertEquals(13.0, DomainGeometry.distance(origin, new DomainGeometry.Tile(3, 4, 12)));
        assertTrue(DomainGeometry.distance(origin, new DomainGeometry.Tile(5, 5, 0)) > 7.0);
    }

    @Test
    void exactDistanceTieIsContestedButACloserFrontIsNot() {
        assertTrue(DomainGeometry.isContested(5.0, 5.0, 0.35));
        assertFalse(DomainGeometry.isContested(5.0, 6.0, 0.35));
    }

    @Test
    void opposingDampenAppliesOnlyInsideTheBorderBand() {
        assertEquals(0.4, DomainGeometry.dampen(1.0, 3.0, 0.4));
        assertEquals(0.4, DomainGeometry.dampen(3.0, 3.0, 0.4));
        assertEquals(1.0, DomainGeometry.dampen(4.0, 3.0, 0.4));
    }

    @Test
    void loadedGuardRejectsUnloadedChunks() {
        org.bukkit.World world = org.mockito.Mockito.mock(org.bukkit.World.class);
        org.mockito.Mockito.when(world.isChunkLoaded(0, 0)).thenReturn(true);
        org.mockito.Mockito.when(world.isChunkLoaded(1, 0)).thenReturn(false);

        assertTrue(DomainGeometry.isLoaded(world, new DomainGeometry.Tile(5, 64, 5)));
        assertFalse(DomainGeometry.isLoaded(world, new DomainGeometry.Tile(20, 64, 5)));
        assertFalse(DomainGeometry.isLoaded(null, new DomainGeometry.Tile(5, 64, 5)));
    }
}
