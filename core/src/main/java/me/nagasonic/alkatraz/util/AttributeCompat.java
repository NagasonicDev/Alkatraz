package me.nagasonic.alkatraz.util;

import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;

import java.util.Locale;

/**
 * Cross-version attribute resolution. 1.21.3 dropped the {@code GENERIC_} prefix
 * from every attribute name (GENERIC_MAX_HEALTH became MAX_HEALTH), so a config
 * string is tried as given and then with the prefix added or removed.
 */
public final class AttributeCompat {

    private AttributeCompat() {}

    /** Resolves an attribute by name, or returns {@code null} if neither spelling exists. */
    public static Attribute resolve(String name) {
        if (name == null || name.isBlank()) return null;
        String upper = name.trim().toUpperCase(Locale.ROOT);
        Attribute attribute = tryValueOf(upper);
        if (attribute != null) return attribute;
        if (upper.startsWith("GENERIC_")) {
            return tryValueOf(upper.substring("GENERIC_".length()));
        }
        return tryValueOf("GENERIC_" + upper);
    }

    private static Attribute tryValueOf(String name) {
        try {
            return Attribute.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /** Max health of an entity, falling back to its current health when the attribute is missing. */
    public static double maxHealth(LivingEntity entity) {
        AttributeInstance instance = instance(entity, "max_health");
        return instance == null ? entity.getHealth() : instance.getValue();
    }

    /** Sets an attribute's base value when the running server has that attribute. */
    public static void setBase(LivingEntity entity, String name, double value) {
        AttributeInstance instance = instance(entity, name);
        if (instance != null) instance.setBaseValue(value);
    }

    private static AttributeInstance instance(LivingEntity entity, String name) {
        Attribute attribute = resolve(name);
        return attribute == null ? null : entity.getAttribute(attribute);
    }
}
