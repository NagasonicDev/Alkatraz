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
public record SpellLimits(int maxTargets, int maxActivePerCaster, int maxBlocksChanged,
                          Set<String> allowedWorlds, boolean requireLineOfSight) {

    public static final SpellLimits DEFAULT = new SpellLimits(8, 1, 0, Set.of(), false);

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
        return new SpellLimits(
                section.getInt("max_targets", DEFAULT.maxTargets),
                section.getInt("max_active_per_caster", DEFAULT.maxActivePerCaster),
                section.getInt("max_blocks_changed", DEFAULT.maxBlocksChanged),
                Set.copyOf(section.getStringList("allowed_worlds")),
                section.getBoolean("require_line_of_sight", DEFAULT.requireLineOfSight));
    }

    public boolean allowsWorld(String worldName) {
        return allowedWorlds.isEmpty()
                || (worldName != null && allowedWorlds.contains(worldName.toLowerCase(Locale.ROOT)));
    }
}
