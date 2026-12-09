package me.nagasonic.alkatraz.items.magic.condition.implementation;

import me.nagasonic.alkatraz.api.magic.condition.Condition;
import me.nagasonic.alkatraz.api.magic.equipment.EquipmentSlot;
import me.nagasonic.alkatraz.api.magic.instance.MagicItemInstance;
import me.nagasonic.alkatraz.api.magic.registry.MagicKeys;
import me.nagasonic.alkatraz.api.magic.trigger.TriggerContext;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CooldownPendingTest {

    private static final UUID ACTOR = UUID.fromString("00000000-0000-0000-0000-000000000003");

    @AfterEach
    void tearDown() {
        CooldownTracker.clearAll();
    }

    @Test
    void twoPendingCooldownsBothCommit() {
        LivingEntity actor = mock(LivingEntity.class);
        when(actor.getUniqueId()).thenReturn(ACTOR);
        MagicItemInstance sourceA = MagicItemInstance.createDefault(MagicKeys.alkatraz("a_item"));
        MagicItemInstance sourceB = MagicItemInstance.createDefault(MagicKeys.alkatraz("b_item"));

        TriggerContext context = new TriggerContext(actor, null, null, sourceA, EquipmentSlot.MAIN_HAND, Map.of());
        CooldownCondition longCooldown = new CooldownCondition(60);
        assertTrue(longCooldown.test(context));

        TriggerContext scoped = context.withSource(sourceB, EquipmentSlot.MAIN_HAND);
        CooldownCondition shortCooldown = new CooldownCondition(5);
        assertTrue(shortCooldown.test(scoped));

        List<Condition> conditions = List.of(longCooldown, shortCooldown);
        CooldownCondition.commitPending(conditions, scoped);

        long now = System.currentTimeMillis();
        assertTrue(CooldownTracker.isOnCooldown(ACTOR, CooldownCondition.stableItemKey(sourceA), now + 30_000));
        assertTrue(CooldownTracker.isOnCooldown(ACTOR, CooldownCondition.stableItemKey(sourceB), now));
        assertFalse(CooldownTracker.isOnCooldown(ACTOR, CooldownCondition.stableItemKey(sourceB), now + 30_000));
    }
}
