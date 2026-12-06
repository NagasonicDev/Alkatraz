package me.nagasonic.alkatraz.spells.types.properties;

import me.nagasonic.alkatraz.spells.types.properties.implementation.AttackProperties;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AttackPropertiesHitLimitTest {

    private static AttackProperties props() {
        // constructor needs a caster and a location; null is accepted by the base class for this test
        return new AttackProperties(null, null, 10.0, null);
    }

    private static Entity entity() {
        Entity entity = mock(Entity.class);
        when(entity.getUniqueId()).thenReturn(UUID.randomUUID());
        return entity;
    }

    @Test
    void hitLimitAllowsExactlyMaxHits() {
        AttackProperties props = props();
        Entity target = entity();

        assertTrue(props.hit(target, 2));
        assertTrue(props.hit(target, 2));
        assertFalse(props.hit(target, 2));
        assertEquals(2, props.hitCount(target));
    }

    @Test
    void hitCountIsPerEntity() {
        AttackProperties props = props();
        Entity first = entity();
        Entity second = entity();

        props.hit(first, 1);
        assertFalse(props.hit(first, 1));
        assertTrue(props.hit(second, 1));
    }

    @Test
    void legacyHitStillDedupesAndCounts() {
        AttackProperties props = props();
        Entity target = entity();

        assertFalse(props.hasHit(target));
        props.hit(target);
        props.hit(target);
        assertTrue(props.hasHit(target));
        assertEquals(2, props.hitCount(target));
    }
}
