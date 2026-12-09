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
    void sectionReadsAllowedWorlds() throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("""
                limits:
                  allowed_worlds: [world_nether]
                """);

        SpellLimits limits = SpellLimits.from(yaml.getConfigurationSection("limits"));

        assertEquals(Set.of("world_nether"), limits.allowedWorlds());
        assertTrue(limits.allowsWorld("WORLD_NETHER"));
        assertFalse(limits.allowsWorld("world"));
    }
}
