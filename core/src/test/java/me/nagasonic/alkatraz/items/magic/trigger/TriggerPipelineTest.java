package me.nagasonic.alkatraz.items.magic.trigger;

import me.nagasonic.alkatraz.api.magic.definition.ItemDefinition;
import me.nagasonic.alkatraz.api.magic.definition.ItemVisual;
import me.nagasonic.alkatraz.api.magic.effect.Effect;
import me.nagasonic.alkatraz.api.magic.equipment.EquipmentSlot;
import me.nagasonic.alkatraz.api.magic.instance.Engraving;
import me.nagasonic.alkatraz.api.magic.instance.MagicItemInstance;
import me.nagasonic.alkatraz.api.magic.modifier.EngravingDefinition;
import me.nagasonic.alkatraz.api.magic.registry.MagicItemRegistries;
import me.nagasonic.alkatraz.api.magic.registry.MagicKeys;
import me.nagasonic.alkatraz.api.magic.trigger.InternalTriggerEvent;
import me.nagasonic.alkatraz.api.magic.trigger.TriggerContext;
import me.nagasonic.alkatraz.items.magic.equipment.EquipmentService;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TriggerPipelineTest {

    @AfterEach
    void tearDown() {
        MagicItemRegistries.clearAll();
    }

    @Test
    void twoEngravingsOnSameTriggerBothRun() {
        NamespacedKey trigger = MagicKeys.alkatraz("on_damage_dealt");
        NamespacedKey itemKey = MagicKeys.alkatraz("test_item");
        AtomicInteger runeACount = new AtomicInteger();
        AtomicInteger runeBCount = new AtomicInteger();
        Effect countA = context -> runeACount.incrementAndGet();
        Effect countB = context -> runeBCount.incrementAndGet();

        MagicItemRegistries.ITEM_DEFINITIONS.register(new ItemDefinition(
                itemKey, ItemVisual.of(Material.STICK, "Test", List.of()),
                List.of(), Map.of(), Map.of(), List.of(), Map.of()));
        MagicItemRegistries.ENGRAVING_DEFINITIONS.register(new EngravingDefinition(
                MagicKeys.alkatraz("test_rune_a"), ItemVisual.of(Material.FIRE_CHARGE, "A", List.of()),
                Map.of(), List.of(), List.of(countA), List.of(), Map.of()));
        MagicItemRegistries.ENGRAVING_DEFINITIONS.register(new EngravingDefinition(
                MagicKeys.alkatraz("test_rune_b"), ItemVisual.of(Material.FIRE_CHARGE, "B", List.of()),
                Map.of(), List.of(), List.of(countB), List.of(), Map.of()));

        MagicItemInstance instance = new MagicItemInstance(null, itemKey, List.of(),
                List.of(new Engraving(MagicKeys.alkatraz("test_rune_a"), trigger),
                        new Engraving(MagicKeys.alkatraz("test_rune_b"), trigger)),
                Map.of(), Map.of());
        LivingEntity actor = mock(LivingEntity.class);
        when(actor.getUniqueId()).thenReturn(UUID.randomUUID());
        TriggerContext context = new TriggerContext(actor, null, null, instance, EquipmentSlot.MAIN_HAND, Map.of());

        TriggerPipeline pipeline = new TriggerPipeline(new EquipmentService());
        pipeline.dispatch(new InternalTriggerEvent(trigger, context));

        assertEquals(1, runeACount.get());
        assertEquals(1, runeBCount.get());
    }
}
