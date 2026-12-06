package me.nagasonic.alkatraz.spells.domains;

import org.bukkit.Location;
import org.bukkit.World;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Pressure distance is measured from the centre of the origin block. */
class DomainCenterTest {

    @Test
    void pressureDistanceUsesBlockCentresOnEveryAxis() {
        World world = mock(World.class);
        when(world.getName()).thenReturn("test");
        Domain domain = new Domain(null, null, UUID.randomUUID(), world,
                new Location(world, 1, 2, 3), 4, null, List.of());

        assertEquals(0.0, domain.distanceTo(new Location(world, 1.5, 2.5, 3.5)));
        assertEquals(1.0, domain.distanceTo(new Location(world, 1.5, 1.5, 3.5)));
    }
}
