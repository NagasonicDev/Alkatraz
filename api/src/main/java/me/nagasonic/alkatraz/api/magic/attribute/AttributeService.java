package me.nagasonic.alkatraz.api.magic.attribute;

import me.nagasonic.alkatraz.api.magic.registry.MagicItemRegistries;
import me.nagasonic.alkatraz.api.magic.trigger.TriggerContext;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Central service that collects {@link AttributeContribution contributions} from all
 * registered {@link AttributeSource sources}, resolves them into final attribute values,
 * and produces {@link AttributeSnapshot snapshots} for any given entity.
 *
 * <p>Use {@link #get(LivingEntity, NamespacedKey)} to retrieve a single attribute value,
 * or {@link #snapshot(LivingEntity, TriggerContext)} to obtain a full snapshot of all
 * resolved attributes for an entity.</p>
 */
public final class AttributeService {

    private static volatile AttributeService instance;

    /** Private constructor; use {@link #getInstance()}. */
    private AttributeService() {}

    /**
     * Returns the singleton instance, creating one if it does not yet exist.
     *
     * @return the current {@link AttributeService} instance
     */
    public static AttributeService getInstance() {
        AttributeService local = instance;
        if (local == null) {
            synchronized (AttributeService.class) {
                local = instance;
                if (local == null) {
                    instance = local = new AttributeService();
                }
            }
        }
        return local;
    }

    /**
     * Replaces the current singleton instance with the provided service.
     * Intended for plugin initialisation and testing.
     *
     * @param service the service instance to set as the singleton
     */
    public static void setInstance(AttributeService service) {
        instance = service;
    }

    /**
     * Clears the singleton instance (called by core on disable). The next
     * {@link #getInstance()} call creates a fresh, empty service.
     */
    public static void clearInstance() {
        instance = null;
    }

    private final List<AttributeSource> sources = new CopyOnWriteArrayList<>();

    /**
     * Registers an {@link AttributeSource} whose contributions will be included in
     * all future snapshot calculations.
     *
     * @param source the attribute source to register
     */
    public void registerSource(AttributeSource source) {
        sources.add(source);
    }

    /**
     * Removes a previously registered {@link AttributeSource}. Callers that
     * register a source should keep a reference and call this (e.g. on plugin
     * disable) so the source does not leak for the lifetime of the server.
     *
     * @param source the attribute source to remove
     */
    public void removeSource(AttributeSource source) {
        sources.remove(source);
    }

    /**
     * Removes all previously registered {@link AttributeSource sources}.
     */
    public void clearSources() {
        sources.clear();
    }

    /**
     * Resolves the final value of an attribute for an entity using an empty trigger context.
     *
     * @param entity    the living entity to query attributes for
     * @param attribute the {@link NamespacedKey} of the attribute to retrieve
     * @return the resolved attribute value, or the attribute's default if not present
     */
    public double get(LivingEntity entity, NamespacedKey attribute) {
        return get(entity, attribute, TriggerContext.empty(entity));
    }

    /**
     * Resolves the final value of an attribute for an entity within the given trigger context.
     *
     * @param entity    the living entity to query attributes for
     * @param attribute the {@link NamespacedKey} of the attribute to retrieve
     * @param context   the trigger context that may influence attribute collection
     * @return the resolved attribute value, or the attribute's default if not present
     */
    public double get(LivingEntity entity, NamespacedKey attribute, TriggerContext context) {
        List<AttributeContribution> contributions = collect(entity, context, attribute).get(attribute);
        return contributions == null ? defaultFor(attribute) : resolve(contributions);
    }

    /**
     * Builds a complete {@link AttributeSnapshot} for the given entity by collecting
     * contributions from all registered sources and resolving each attribute.
     *
     * @param entity  the living entity to snapshot attributes for
     * @param context the trigger context that may influence attribute collection
     * @return an immutable snapshot of all resolved attribute values
     */
    public AttributeSnapshot snapshot(LivingEntity entity, TriggerContext context) {
        Map<NamespacedKey, List<AttributeContribution>> grouped = collect(entity, context, null);

        Map<NamespacedKey, Double> resolved = new HashMap<>();
        for (Map.Entry<NamespacedKey, List<AttributeContribution>> entry : grouped.entrySet()) {
            resolved.put(entry.getKey(), resolve(entry.getValue()));
        }
        return new AttributeSnapshot(resolved);
    }

    /**
     * Collects contributions from every source, optionally for one attribute only.
     *
     * @param only when non-null, contributions for other attributes are dropped
     */
    private Map<NamespacedKey, List<AttributeContribution>> collect(LivingEntity entity, TriggerContext context, NamespacedKey only) {
        Map<NamespacedKey, List<AttributeContribution>> grouped = new HashMap<>();

        for (AttributeSource source : sources) {
            try {
                for (AttributeContribution contribution : source.collect(entity, context, only)) {
                    grouped.computeIfAbsent(contribution.attribute(), k -> new ArrayList<>()).add(contribution);
                }
            } catch (Exception | LinkageError e) {
                java.util.logging.Logger.getLogger("Alkatraz").warning(
                    "AttributeSource " + source.getClass().getSimpleName() + " failed for " + (entity == null ? "null" : entity.getName()) + ": " + e.getMessage());
            }
        }
        return grouped;
    }

    static double resolve(List<AttributeContribution> contributions) {
        List<AttributeContribution> sorted = new ArrayList<>(contributions);
        sorted.sort(Comparator
                .comparing((AttributeContribution c) -> c.sourceType())
                .thenComparingInt(AttributeContribution::priority));

        double value = 0;
        boolean initialized = false;

        Map<AttributeContribution.AttributeOperation, Double> pending = new EnumMap<>(AttributeContribution.AttributeOperation.class);

        for (AttributeContribution contribution : sorted) {
            switch (contribution.operation()) {
                case SET -> pending.put(AttributeContribution.AttributeOperation.SET, contribution.value());
                case ADD -> {
                    double addValue = contribution.value();
                    pending.merge(AttributeContribution.AttributeOperation.ADD, addValue, Double::sum);
                }
                case MULTIPLY -> pending.merge(AttributeContribution.AttributeOperation.MULTIPLY,
                        contribution.value(), (a, b) -> a * b);
            }
        }

        if (pending.containsKey(AttributeContribution.AttributeOperation.SET)) {
            value = pending.get(AttributeContribution.AttributeOperation.SET);
            initialized = true;
        }

        if (!initialized) {
            // A multiplier without an additive base scales 1.0, not 0 (0 * 0.7 = 0).
            value = pending.containsKey(AttributeContribution.AttributeOperation.MULTIPLY)
                    && !pending.containsKey(AttributeContribution.AttributeOperation.ADD) ? 1.0 : 0;
        }

        if (pending.containsKey(AttributeContribution.AttributeOperation.ADD)) {
            value += pending.get(AttributeContribution.AttributeOperation.ADD);
        }

        if (pending.containsKey(AttributeContribution.AttributeOperation.MULTIPLY)) {
            value *= pending.get(AttributeContribution.AttributeOperation.MULTIPLY);
        }

        return value;
    }

    private static double defaultFor(NamespacedKey attribute) {
        return MagicItemRegistries.ATTRIBUTE_TYPES.get(attribute)
                .map(AttributeType::defaultValue)
                .orElse(0D);
    }
}
