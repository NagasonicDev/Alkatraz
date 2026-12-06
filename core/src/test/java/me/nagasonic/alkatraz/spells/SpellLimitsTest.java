package me.nagasonic.alkatraz.spells;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SpellLimitsTest {

    @Test
    void missingSectionUsesDefaults() {
        assertEquals(SpellLimits.DEFAULT, SpellLimits.from(null));
        assertTrue(SpellLimits.DEFAULT.allowsWorld("world"));
    }

    @Test
    void sectionOverridesEveryField() throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                limits:
                  max_targets: 4
                  max_active_per_caster: 2
                  max_blocks_changed: 64
                  allowed_worlds: [world_nether]
                  require_line_of_sight: true
                """);

        SpellLimits limits = SpellLimits.from(yaml.getConfigurationSection("limits"));

        assertEquals(4, limits.maxTargets());
        assertEquals(2, limits.maxActivePerCaster());
        assertEquals(64, limits.maxBlocksChanged());
        assertEquals(Set.of("world_nether"), limits.allowedWorlds());
        assertTrue(limits.requireLineOfSight());
        assertTrue(limits.allowsWorld("WORLD_NETHER"));
        assertFalse(limits.allowsWorld("world"));
    }
}
