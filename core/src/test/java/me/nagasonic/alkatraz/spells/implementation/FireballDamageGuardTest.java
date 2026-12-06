package me.nagasonic.alkatraz.spells.implementation;

import de.tr7zw.changeme.nbtapi.NBT;
import de.tr7zw.changeme.nbtapi.iface.ReadableNBT;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Method;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FireballDamageGuardTest {

    @Test
    @SuppressWarnings("unchecked")
    void untaggedFireballDamageIsIgnored() throws Exception {
        ReadableNBT compound = mock(ReadableNBT.class);
        when(compound.getString("component_id")).thenReturn("");
        Entity fireball = mock(org.bukkit.entity.Fireball.class);
        EntityDamageByEntityEvent event = mock(EntityDamageByEntityEvent.class);
        when(event.getDamager()).thenReturn(fireball);
        when(event.getEntity()).thenReturn(mock(LivingEntity.class));

        Method onDamage = Fireball.class.getDeclaredMethod("onDamage", EntityDamageByEntityEvent.class);
        onDamage.setAccessible(true);
        Fireball spell = new Fireball("FIREBALL");

        try (MockedStatic<NBT> nbt = mockStatic(NBT.class)) {
            nbt.when(() -> NBT.getPersistentData(any(Entity.class), any(Function.class)))
                    .thenAnswer(inv -> ((Function<ReadableNBT, ?>) inv.getArgument(1)).apply(compound));
            assertDoesNotThrow(() -> onDamage.invoke(spell, event));
        }
        verify(event, never()).setDamage(anyDouble());
    }
}
