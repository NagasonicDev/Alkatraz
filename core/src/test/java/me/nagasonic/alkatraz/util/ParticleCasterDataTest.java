package me.nagasonic.alkatraz.util;

import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ParticleCasterDataTest {

    /**
     * Particles whose {@code getDataType()} is {@link Float} (e.g. {@code SCULK_CHARGE},
     * and {@code DRAGON_BREATH} on newer Paper) make the server throw
     * {@code IllegalArgumentException: missing required data class java.lang.Float} when
     * data is null. {@code ParticleCaster} must substitute a neutral default.
     */
    @Test
    void floatDataParticleReceivesNeutralDefaultWhenDataIsNull() {
        World world = mock(World.class);
        LivingEntity caster = mock(LivingEntity.class);
        Player player = mock(Player.class);
        when(world.getPlayers()).thenReturn(List.of(player));
        when(player.getLocation()).thenReturn(new Location(world, 0, 0, 0));
        Location target = new Location(world, 0, 0, 0);

        ParticleCaster.spawn(caster, world, Particle.SCULK_CHARGE, target, 1);

        ArgumentCaptor<Object> data = ArgumentCaptor.forClass(Object.class);
        verify(player).spawnParticle(
                eq(Particle.SCULK_CHARGE), eq(target), anyInt(),
                anyDouble(), anyDouble(), anyDouble(), anyDouble(), data.capture());
        assertEquals(Float.valueOf(1.0f), data.getValue());
    }
}
