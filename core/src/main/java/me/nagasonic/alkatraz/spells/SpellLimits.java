package me.nagasonic.alkatraz.spells;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Optional per-spell limits, read from a {@code limits:} block in a spell YAML.
 * A spell without the block keeps {@link #DEFAULT}; an empty {@code allowed_worlds}
 * list allows every world.
 */
public record SpellLimits(Set<String> allowedWorlds) {

    public static final SpellLimits DEFAULT = new SpellLimits(Set.of());

    public SpellLimits {
        // World names are case-insensitive on both sides: lowercase once on parse.
        allowedWorlds = allowedWorlds == null ? Set.of()
                : allowedWorlds.stream()
                        .filter(world -> world != null && !world.isBlank())
                        .map(world -> world.toLowerCase(Locale.ROOT))
                        .collect(Collectors.toUnmodifiableSet());
    }

    public static SpellLimits from(ConfigurationSection section) {
        if (section == null) return DEFAULT;
        return new SpellLimits(Set.copyOf(section.getStringList("allowed_worlds")));
    }

    public boolean allowsWorld(String worldName) {
        return allowedWorlds.isEmpty()
                || (worldName != null && allowedWorlds.contains(worldName.toLowerCase(Locale.ROOT)));
    }
}
