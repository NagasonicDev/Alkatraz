package me.nagasonic.alkatraz.api;

import me.nagasonic.alkatraz.api.events.SpellPrepareEvent;
import me.nagasonic.alkatraz.api.playerdata.MagicProfileView;
import me.nagasonic.alkatraz.api.playerdata.ProfileProvider;
import me.nagasonic.alkatraz.api.spells.Spell;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpellAPITest {

    @AfterEach
    void resetProviders() {
        SpellAPI.setStatsProvider(null);
        SpellAPI.setProfileProvider(null);
    }

    @Test
    void statsBelowRequiredCircleCannotCast() {
        SpellAPI.setStatsProvider(player -> new FakeStats(1));
        SpellAPI.setProfileProvider(profileWithCircle(5));
        assertFalse(SpellAPI.canCast(null, new FakeSpell(3, true)));
    }

    @Test
    void nullStatsFallsBackToPassingProfile() {
        SpellAPI.setStatsProvider(player -> null);
        SpellAPI.setProfileProvider(profileWithCircle(3));
        assertTrue(SpellAPI.canCast(null, new FakeSpell(3, true)));
    }

    @Test
    void bothNullCannotCast() {
        SpellAPI.setStatsProvider(player -> null);
        SpellAPI.setProfileProvider(profileWithCircle(null));
        assertFalse(SpellAPI.canCast(null, new FakeSpell(1, true)));
    }

    @Test
    void disabledSpellCannotCast() {
        SpellAPI.setStatsProvider(player -> new FakeStats(9));
        SpellAPI.setProfileProvider(profileWithCircle(9));
        assertFalse(SpellAPI.canCast(null, new FakeSpell(1, false)));
    }

    private static ProfileProvider profileWithCircle(Integer circle) {
        MagicProfileView profile = circle == null ? null : (MagicProfileView) Proxy.newProxyInstance(
                SpellAPITest.class.getClassLoader(), new Class<?>[]{MagicProfileView.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getCircleLevel")) return circle;
                    Class<?> type = method.getReturnType();
                    if (type == int.class) return 0;
                    if (type == double.class) return 0d;
                    if (type == boolean.class) return false;
                    if (Collection.class.isAssignableFrom(type)) return List.of();
                    return null;
                });
        return new ProfileProvider() {
            @Override public MagicProfileView getProfile(OfflinePlayer player) { return profile; }
            @Override public MagicProfileView getProfile(UUID uuid) { return profile; }
            @Override public void saveProfile(MagicProfileView profile) { }
        };
    }

    private static final class FakeSpell extends Spell {
        FakeSpell(int requiredCircle, boolean enabled) {
            super("test");
            this.requiredCircle = requiredCircle;
            this.enabled = enabled;
        }

        @Override public void loadConfiguration() { }
        @Override public void castAction(Player caster, ItemStack wand) { }
        @Override public void mobCastAction(Mob caster, ItemStack wand) { }
        @Override public int circleAction(LivingEntity caster, SpellPrepareEvent event) { return 0; }
        @Override public ItemStack getSpellBook() { return null; }
    }

    private record FakeStats(int circleLevel) implements PlayerStats {
        @Override public double getMana() { return 0; }
        @Override public double getMaxMana() { return 0; }
        @Override public double getManaRegeneration() { return 0; }
        @Override public int getCircleLevel() { return circleLevel; }
        @Override public int getStatPoints() { return 0; }
        @Override public int getPoints(Element element) { return 0; }
        @Override public double getAffinity(Element element) { return 0; }
        @Override public double getResistance(Element element) { return 0; }
        @Override public double getArcaneKnowledge() { return 0; }
        @Override public int getResearchPoints() { return 0; }
        @Override public boolean hasDiscoveredSpell(String spellId) { return false; }
        @Override public Set<String> getDiscoveredSpells() { return Set.of(); }
        @Override public int getSpellMastery(String spellId) { return 0; }
    }
}
