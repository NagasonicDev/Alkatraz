package me.nagasonic.alkatraz.spells.implementation;

import org.bukkit.Location;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Task 8: eight stable landing slots around the caster, one ring 1.5 blocks out.
 */
class WayfarersCallSlotTest {

    private final Location anchor = new Location(null, 12, 64, -3);

    @Test
    void eightHashesLandOnEightDistinctSlots() {
        Set<String> slots = new HashSet<>();
        for (int hash = 0; hash < 8; hash++) {
            Location slot = WayfarersCall.beside(anchor, hash);
            slots.add(slot.getX() + "," + slot.getZ());
            assertEquals(1.5, Math.hypot(slot.getX() - anchor.getX(), slot.getZ() - anchor.getZ()), 1e-9);
            assertEquals(anchor.getY(), slot.getY(), 0.0);
        }
        assertEquals(8, slots.size(), "each slot is distinct");
    }

    @Test
    void sameHashIsStableAndWrapsByEight() {
        Location first = WayfarersCall.beside(anchor, 3);
        Location again = WayfarersCall.beside(anchor, 3);
        Location wrapped = WayfarersCall.beside(anchor, 11);
        assertEquals(first.getX(), again.getX(), 0.0);
        assertEquals(first.getZ(), again.getZ(), 0.0);
        assertEquals(first.getX(), wrapped.getX(), 0.0);
        assertEquals(first.getZ(), wrapped.getZ(), 0.0);
    }

    @Test
    void negativeHashUsesFloorMod() {
        Location negative = WayfarersCall.beside(anchor, -1);
        Location seven = WayfarersCall.beside(anchor, 7);
        assertEquals(seven.getX(), negative.getX(), 0.0);
        assertEquals(seven.getZ(), negative.getZ(), 0.0);
        assertTrue(Double.isFinite(negative.getX()) && Double.isFinite(negative.getZ()));
    }
}
