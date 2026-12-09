package me.nagasonic.alkatraz.spells.configuration;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import me.nagasonic.alkatraz.spells.Spell;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Covers {@link SpellOptionLoader#loadOptionsFromSection} with in-memory YAML:
 * malformed requirements fail closed, a bad {@code value_type} skips only that
 * value, and {@code inherit_values_from} clones pool values into a slot option.
 * Logging is mocked static because the loader dereferences the plugin instance.
 */
class SpellOptionLoaderTest {

    private MockedStatic<Alkatraz> alkatrazMock;

    @BeforeEach
    void setUp() {
        alkatrazMock = mockStatic(Alkatraz.class);
        Alkatraz plugin = mock(Alkatraz.class);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("SpellOptionLoaderTest"));
        alkatrazMock.when(Alkatraz::getInstance).thenReturn(plugin);
    }

    @AfterEach
    void tearDown() {
        alkatrazMock.close();
    }

    private static final class StubSpell extends Spell {
        StubSpell() {
            super("TEST_SPELL");
            this.id = "test_spell";
        }

        @Override
        public void loadConfiguration() {
        }

        @Override
        public void castAction(Player p, ItemStack wand) {
        }

        @Override
        public void mobCastAction(Mob caster, ItemStack wand) {
        }

        @Override
        public ItemStack getSpellBook() {
            return null;
        }
    }

    private static Spell load(String yaml) throws Exception {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(yaml);
        ConfigurationSection options = config.getConfigurationSection("options");
        assertNotNull(options);
        Spell spell = new StubSpell();
        SpellOptionLoader.loadOptionsFromSection(spell, options, "test.yml");
        return spell;
    }

    @Test
    void malformedRequirementFailsClosed() throws Exception {
        Spell spell = load("""
                options:
                  speed:
                    description: "Speed"
                    icon: BARRIER
                    requirements:
                      - "not-a-map"
                    values:
                      none:
                        value: 0
                        value_type: int
                """);

        SpellOption option = spell.getOption("speed");
        assertNotNull(option);
        assertEquals(1, option.getRequirements().size());
        assertFalse(option.getRequirements().get(0).isMet(null),
                "a malformed requirement entry must fail closed, not pass for everyone");
        assertFalse(option.meetsRequirements(null));
    }

    @Test
    void badValueTypeSkipsOnlyThatValue() throws Exception {
        Spell spell = load("""
                options:
                  speed:
                    values:
                      broken:
                        value: "not-a-number"
                        value_type: int
                      good:
                        value: 3
                        value_type: int
                """);

        SpellOption option = spell.getOption("speed");
        assertNotNull(option);
        assertEquals(1, option.getOptionValues().size(), "the bad value is skipped, loading continues");
        assertTrue(option.getValueById("broken").isEmpty());
        assertEquals(3, option.getValueById("good").orElseThrow().getValue());
    }

    @Test
    void inheritValuesFromClonesPoolValues() throws Exception {
        Spell spell = load("""
                options:
                  buff_pool:
                    option_role: pool
                    values:
                      alpha:
                        value: 1
                        value_type: int
                      beta:
                        value: 2
                        value_type: int
                  slot_one:
                    option_role: slot
                    inherit_values_from: buff_pool
                    values:
                      gamma:
                        value: 9
                        value_type: int
                """);

        SpellOption slot = spell.getOption("slot_one");
        assertNotNull(slot);
        assertEquals(3, slot.getOptionValues().size());
        assertEquals(1, slot.getValueById("alpha").orElseThrow().getValue());
        assertEquals(2, slot.getValueById("beta").orElseThrow().getValue());
        assertEquals(9, slot.getValueById("gamma").orElseThrow().getValue());
        assertNotSame(spell.getOption("buff_pool").getValueById("alpha").orElseThrow(),
                slot.getValueById("alpha").orElseThrow(), "pool values are cloned, not shared");
    }
}
