package me.nagasonic.alkatraz.spells.modifier;

import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.spells.Spell;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

/**
 * Applies a {@link MagicProfile.SpellModifier} while an effect is active (players only).
 */
public class StatAppliedModifier extends AppliedModifier {

    private final String statId;
    private final double value;

    public StatAppliedModifier(String statId, double value, String description) {
        super(description);
        this.statId = statId;
        this.value = value;
    }

    @Override
    public void apply(LivingEntity entity, Spell source) {
        if (!(entity instanceof Player player) || source == null) return;
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return;
        profile.setSpellModifier(new MagicProfile.SpellModifier(source, statId, value));
    }

    @Override
    public void remove(LivingEntity entity, Spell source) {
        if (!(entity instanceof Player player) || source == null) return;
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return;
        // Remove only the exact modifier this instance applied; other modifiers
        // for the same spell+stat (e.g. option-chosen ones) must survive.
        profile.removeSpellModifier(new MagicProfile.SpellModifier(source, statId, value));
    }
}
