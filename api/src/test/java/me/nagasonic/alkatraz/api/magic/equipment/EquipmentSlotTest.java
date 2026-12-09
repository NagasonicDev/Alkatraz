package me.nagasonic.alkatraz.api.magic.equipment;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EquipmentSlotTest {

    @Test
    void vanillaHandIsTheMainHandSlot() {
        assertEquals(EquipmentSlot.MAIN_HAND,
                EquipmentSlot.vanilla(org.bukkit.inventory.EquipmentSlot.HAND));
    }
}
