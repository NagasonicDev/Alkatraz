package me.nagasonic.alkatraz.spells;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mockStatic;

/**
 * Pins {@link SpellRegistry#validateSpellCode} rejection rules (duplicate, prefix,
 * short) and {@link SpellRegistry#getSpellByCode} lookup. Logging is mocked static
 * because {@link Alkatraz#logSevere} dereferences the plugin instance.
 */
class SpellCodeValidationTest {

    private MockedStatic<Alkatraz> alkatrazMock;

    @BeforeEach
    void setUp() {
        alkatrazMock = mockStatic(Alkatraz.class);
    }

    @AfterEach
    void tearDown() {
        alkatrazMock.close();
    }

    private static final class StubSpell extends Spell {
        StubSpell(String id, String code) {
            super(id.toUpperCase(java.util.Locale.ROOT));
            this.id = id;
            this.code = code;
            this.element = Element.LIGHT;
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
        public int circleAction(LivingEntity caster, SpellPrepareEvent e) {
            return 0;
        }

        @Override
        public ItemStack getSpellBook() {
            return null;
        }
    }

    @Test
    void duplicateCodeIsRejected() {
        Spell existing = new StubSpell("test_alpha", "RLSRS");
        Spell candidate = new StubSpell("test_beta", "RLSRS");
        assertFalse(SpellRegistry.validateSpellCode(candidate, List.of(existing)));
    }

    @Test
    void prefixConflictIsRejected() {
        Spell existing = new StubSpell("test_alpha", "RLS");
        Spell candidate = new StubSpell("test_beta", "RLSRS");
        assertFalse(SpellRegistry.validateSpellCode(candidate, List.of(existing)));
    }

    @Test
    void shortCodeIsRejected() {
        Spell candidate = new StubSpell("test_beta", "RLS");
        assertFalse(SpellRegistry.validateSpellCode(candidate, List.of()));
    }

    @Test
    void validUniqueCodeIsAccepted() {
        Spell existing = new StubSpell("test_alpha", "RLSRS");
        Spell candidate = new StubSpell("test_beta", "SSRLS");
        assertTrue(SpellRegistry.validateSpellCode(candidate, List.of(existing)));
    }

    @Test
    void blankCodeIsAcceptedWithWarning() {
        Spell candidate = new StubSpell("test_beta", "");
        assertTrue(SpellRegistry.validateSpellCode(candidate, List.of()));
    }

    @Test
    void getSpellByCodeFindsRegisteredSpellCaseInsensitively() {
        Spell spell = new StubSpell("test_alpha", "RLSRS");
        SpellRegistry.registerSpell(spell);
        assertSame(spell, SpellRegistry.getSpellByCode("RLSRS"));
        assertSame(spell, SpellRegistry.getSpellByCode("rlsrs"));
        assertNull(SpellRegistry.getSpellByCode("SSSSS"));
        assertNull(SpellRegistry.getSpellByCode(null));
        assertNull(SpellRegistry.getSpellByCode("  "));
    }
}
