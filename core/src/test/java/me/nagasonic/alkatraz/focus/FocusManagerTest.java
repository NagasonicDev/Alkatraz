package me.nagasonic.alkatraz.focus;

import me.nagasonic.alkatraz.spells.Spell;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Mid-cast focus latch: a cast is cancelled only when focus DROPS below the
 * casting spell's required focus. A rise never cancels, even while still
 * below the requirement. Exercises the pure predicate extracted from
 * {@link FocusManager#setFocus} (the real cancel path is final and its
 * effect is private spell state, so it cannot be observed from a stub).
 */
class FocusManagerTest {

    private static final class StubSpell extends Spell {
        StubSpell(double requiredFocus) {
            super("stub");
            this.requiredFocus = requiredFocus;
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

    @Test
    void dropBelowRequiredCancelsCast() {
        Spell spell = new StubSpell(50.0);
        assertTrue(FocusManager.shouldCancelCastOnFocusChange(80.0, 40.0, true, spell));
    }

    @Test
    void riseNeverCancelsCast() {
        Spell spell = new StubSpell(50.0);
        // Rise back above the requirement, and a rise that stays below it.
        assertFalse(FocusManager.shouldCancelCastOnFocusChange(40.0, 80.0, true, spell));
        assertFalse(FocusManager.shouldCancelCastOnFocusChange(40.0, 45.0, true, spell));
    }

    @Test
    void dropStayingAtOrAboveRequiredDoesNotCancel() {
        Spell spell = new StubSpell(50.0);
        assertFalse(FocusManager.shouldCancelCastOnFocusChange(80.0, 60.0, true, spell));
        assertFalse(FocusManager.shouldCancelCastOnFocusChange(80.0, 50.0, true, spell));
    }
}
