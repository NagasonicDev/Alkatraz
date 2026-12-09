package me.nagasonic.alkatraz.spells.domains;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.junit.jupiter.api.Test;

import java.util.Iterator;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Incremental expansion cursor and chunk-scoped restore. */
class DomainRestoreTest {

    private static Domain domain() {
        World world = mock(World.class);
        when(world.getName()).thenReturn("test");
        return new Domain(null, null, UUID.randomUUID(), world,
                new Location(world, 0, 64, 0), 4, null, List.of());
    }

    @Test
    void restoreChunkOnlyRestoresTilesInThatChunk() {
        Domain domain = domain();
        BlockState state = mock(BlockState.class);
        domain.addTile(new DomainTile(new DomainGeometry.Tile(1, 64, 1), state, null, domain.casterId()));
        domain.addTile(new DomainTile(new DomainGeometry.Tile(2, 64, 2), state, null, domain.casterId()));
        domain.addTile(new DomainTile(new DomainGeometry.Tile(17, 64, 1), state, null, domain.casterId()));

        assertEquals(1, domain.restoreChunk(0, 0));
        assertEquals(1, domain.tiles().size());
        assertEquals(1, domain.claimed().size());
        assertEquals(17, domain.tiles().get(0).coord().x());
    }

    @Test
    void expandCursorIsKeptWithinARingAndRestartsOnTheNextRing() {
        Domain domain = domain();

        Iterator<DomainGeometry.Tile> ring = domain.expandCursor(0);
        assertTrue(ring.hasNext());
        ring.next();

        assertSame(ring, domain.expandCursor(0), "same ring keeps its cursor");
        assertNotSame(ring, domain.expandCursor(1), "next ring starts a fresh cursor");
    }
}
