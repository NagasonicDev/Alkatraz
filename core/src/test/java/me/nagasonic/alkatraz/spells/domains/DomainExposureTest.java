package me.nagasonic.alkatraz.spells.domains;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Only blocks a player could see are transformed; buried solid rock is left alone. */
class DomainExposureTest {

    @Test
    void airStaysEmptySpace() {
        assertFalse(DomainGeometry.exposed(block(Material.AIR, Material.STONE)));
    }

    @Test
    void liquidsAndPlantsCountAsExposedEvenWhenSurroundedByStone() {
        for (Material material : new Material[]{Material.WATER, Material.LAVA, Material.TALL_GRASS}) {
            assertTrue(DomainGeometry.exposed(block(material, Material.STONE)), material.name());
        }
    }

    @Test
    void solidBlockNextToAirIsExposed() {
        Block stone = block(Material.STONE, Material.STONE);
        Block air = block(Material.AIR, Material.AIR);
        when(stone.getRelative(BlockFace.UP)).thenReturn(air);

        assertTrue(DomainGeometry.exposed(stone));
    }

    @Test
    void solidBlockSurroundedBySolidIsNotExposed() {
        assertFalse(DomainGeometry.exposed(block(Material.STONE, Material.STONE)));
    }

    private static Block block(Material type, Material neighbourType) {
        Block block = mock(Block.class);
        when(block.getType()).thenReturn(type);
        Block neighbour = mock(Block.class);
        when(neighbour.getType()).thenReturn(neighbourType);
        when(block.getRelative(any(BlockFace.class))).thenReturn(neighbour);
        return block;
    }
}
