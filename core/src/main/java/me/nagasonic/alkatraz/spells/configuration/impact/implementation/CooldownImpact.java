package me.nagasonic.alkatraz.spells.configuration.impact.implementation;

import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.configuration.impact.ValueImpact;
import org.bukkit.entity.Player;

public class CooldownImpact implements ValueImpact {
    private final int cooldownChange;
    private final Spell parent;
    private final MagicProfile.SpellModifier spellModifier;

    public CooldownImpact(Spell spell, int changeSeconds) {
        this.cooldownChange = changeSeconds;
        this.parent = spell;
        this.spellModifier = new MagicProfile.SpellModifier(parent, "cooldown", changeSeconds);
    }

    @Override
    public void apply(Player player) {
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return;
        profile.setSpellModifier(spellModifier);
    }

    @Override
    public void unapply(Player player) {
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return;
        profile.removeSpellModifier(spellModifier);
    }

    @Override
    public String getDescription() {
        String change = (cooldownChange > 0 ? "+" : "") + cooldownChange;
        return ValueImpact.lang("spell_options.impacts.cooldown", change + " cooldown", "change", change);
    }
}
