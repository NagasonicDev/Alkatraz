package me.nagasonic.alkatraz.items.magic.condition.implementation;

import me.nagasonic.alkatraz.api.magic.condition.Condition;
import me.nagasonic.alkatraz.api.magic.instance.Engraving;
import me.nagasonic.alkatraz.api.magic.instance.MagicItemInstance;
import me.nagasonic.alkatraz.api.magic.trigger.TriggerContext;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;

import java.util.List;
import java.util.Map;

/**
 * Blocks an activation while a per-item cooldown is still active.
 * <p>
 * Cooldown time only starts once the activation actually succeeds: the
 * condition records a "pending" cooldown on the {@link TriggerContext} and
 * {@link #commitPending(List, TriggerContext)} applies it after the effects
 * have executed, so a later failing condition never consumes the cooldown.
 */
public final class CooldownCondition implements Condition {

    private static final String PENDING_PARAM = "alkatraz:pending_cooldowns";

    private record PendingCooldown(String itemKey, long end) {}

    private final double seconds;

    public CooldownCondition(double seconds) {
        this.seconds = Math.max(0.0, seconds);
    }

    @Override
    public boolean test(TriggerContext context) {
        LivingEntity actor = context.actor();
        if (actor == null) {
            return false;
        }
        String itemKey = itemKey(context);
        long now = System.currentTimeMillis();
        if (CooldownTracker.isOnCooldown(actor.getUniqueId(), itemKey, now)) {
            return false;
        }
        pendingCooldowns(context).add(new PendingCooldown(itemKey, now + (long) (seconds * 1000)));
        return true;
    }

    /**
     * Applies any pending cooldowns recorded by cooldown conditions in the given
     * list. Intended to be called by the trigger pipeline after effects execute.
     */
    public static void commitPending(List<Condition> conditions, TriggerContext context) {
        if (conditions == null || context == null) {
            return;
        }
        for (Condition condition : conditions) {
            if (condition instanceof CooldownCondition cooldown) {
                cooldown.commit(context);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static java.util.List<PendingCooldown> pendingCooldowns(TriggerContext context) {
        Object raw = context.parameter(PENDING_PARAM);
        if (raw instanceof List<?> list) {
            return (java.util.List<PendingCooldown>) list;
        }
        java.util.List<PendingCooldown> pending = new java.util.ArrayList<>();
        context.setParameter(PENDING_PARAM, pending);
        return pending;
    }

    @SuppressWarnings("unchecked")
    private void commit(TriggerContext context) {
        LivingEntity actor = context.actor();
        Object raw = context.parameter(PENDING_PARAM);
        if (actor == null || !(raw instanceof List<?> list) || list.isEmpty()) {
            return;
        }
        // Drain once: commitPending calls commit per cooldown condition, later calls are no-ops.
        java.util.List<PendingCooldown> pending = new java.util.ArrayList<>((java.util.List<PendingCooldown>) list);
        list.clear();
        for (PendingCooldown entry : pending) {
            CooldownTracker.markCooldown(actor.getUniqueId(), entry.itemKey(), entry.end());
        }
    }

    private static String itemKey(TriggerContext context) {
        MagicItemInstance source = context.sourceItem();
        return source != null ? stableItemKey(source) : "no-source";
    }

    /**
     * Builds a stable per-item identity key for cooldown tracking.
     * <p>
     * The per-instance UUID is deliberately not persisted (see
     * {@link me.nagasonic.alkatraz.items.magic.persistence.ItemInstanceSerializer}) so identical
     * items can stack, which means every read of an item produces a fresh random UUID. Keying
     * cooldowns on that UUID would reset them on every trigger event. Instead the key is derived
     * from the item's identity-relevant state (definition, modifiers, engravings), which is
     * deterministic across reads of the same physical item.
     */
    public static String stableItemKey(MagicItemInstance instance) {
        // Appended field-by-field rather than starting from NamespacedKey#toString so the
        // intermediate "namespace:key" string is never allocated. The separator and field
        // order match NamespacedKey#toString exactly, so the produced key is byte-identical
        // (see also MagicKeys#format).
        NamespacedKey definition = instance.definitionKey();
        StringBuilder key = new StringBuilder(32 + instance.modifiers().size() * 24
                + instance.engravings().size() * 48);
        key.append(definition.getNamespace()).append(':').append(definition.getKey());
        for (NamespacedKey modifier : instance.modifiers()) {
            key.append('|').append(modifier);
        }
        for (Engraving engraving : instance.engravings()) {
            key.append('|').append(engraving.engravingKey()).append('@').append(engraving.triggerKey());
        }
        return key.toString();
    }

    public static Condition fromConfig(Map<String, Object> config) {
        double seconds = Double.parseDouble(String.valueOf(config.getOrDefault("seconds", 1.0)));
        return new CooldownCondition(seconds);
    }
}
