package me.nagasonic.alkatraz.spells.util;

import org.bukkit.entity.EnderDragon;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Zombie;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class BossGuardTest {

    @Test
    void onlyBossesAreGuarded() {
        assertTrue(BossGuard.isBoss(mock(EnderDragon.class)));
        assertFalse(BossGuard.isBoss(mock(Zombie.class)));
        assertFalse(BossGuard.isBoss(null));
    }

    @Test
    void bossDamageIsScaledOnce() {
        LivingEntity boss = mock(EnderDragon.class);
        LivingEntity normal = mock(Zombie.class);

        assertEquals(12.0, BossGuard.scaleDamage(boss, 20.0, 0.6), 1e-9);
        assertEquals(20.0, BossGuard.scaleDamage(normal, 20.0, 0.6), 1e-9);
    }

    @Test
    void multiplierIsClampedToAValidRange() {
        LivingEntity boss = mock(EnderDragon.class);
        assertEquals(20.0, BossGuard.scaleDamage(boss, 20.0, 4.0), 1e-9);
        assertEquals(0.0, BossGuard.scaleDamage(boss, 20.0, -1.0), 1e-9);
    }
}
