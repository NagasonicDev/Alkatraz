package me.nagasonic.alkatraz.api.magic.attribute;

import me.nagasonic.alkatraz.api.magic.trigger.TriggerContext;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.LivingEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Strategy interface for providers that supply {@link AttributeContribution contributions}
 * for an entity. Implementations are registered with {@link AttributeService} and called
 * during snapshot resolution.
 */
public interface AttributeSource {

    /**
     * Returns the source type that categorises all contributions produced by this source.
     *
     * @return the {@link AttributeContribution.AttributeSourceType} of this source
     */
    AttributeContribution.AttributeSourceType sourceType();

    /**
     * Collects all attribute contributions this source provides for the given entity
     * within the specified trigger context.
     *
     * @param entity  the living entity to collect contributions for
     * @param context the trigger context influencing attribute collection
     * @return a collection of {@link AttributeContribution contributions}; may be empty
     */
    Collection<AttributeContribution> collect(LivingEntity entity, TriggerContext context);

    /**
     * Collects contributions for a single attribute when the caller only needs that one.
     * The default implementation filters {@link #collect(LivingEntity, TriggerContext)};
     * sources that can resolve one attribute more cheaply should override this.
     *
     * @param entity  the living entity to collect contributions for
     * @param context the trigger context influencing attribute collection
     * @param only    the attribute to collect, or {@code null} for all attributes
     * @return a collection of matching {@link AttributeContribution contributions}; may be empty
     */
    default Collection<AttributeContribution> collect(LivingEntity entity, TriggerContext context, NamespacedKey only) {
        Collection<AttributeContribution> all = collect(entity, context);
        if (only == null) {
            return all;
        }
        List<AttributeContribution> filtered = new ArrayList<>();
        for (AttributeContribution contribution : all) {
            if (only.equals(contribution.attribute())) {
                filtered.add(contribution);
            }
        }
        return filtered;
    }
}
