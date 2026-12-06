package me.nagasonic.alkatraz.spells.configuration.impact;

import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.configuration.impact.implementation.CooldownImpact;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class CooldownImpactTest {

    @Test
    void cooldownImpactRegistersACooldownModifier() {
        Player player = mock(Player.class);
        MagicProfile profile = mock(MagicProfile.class);
        Spell spell = mock(Spell.class);

        try (MockedStatic<ProfileManager> profiles = mockStatic(ProfileManager.class)) {
            profiles.when(() -> ProfileManager.getProfile(player, MagicProfile.class)).thenReturn(profile);
            new CooldownImpact(spell, -2).apply(player);
        }

        ArgumentCaptor<MagicProfile.SpellModifier> captor =
                ArgumentCaptor.forClass(MagicProfile.SpellModifier.class);
        verify(profile).setSpellModifier(captor.capture());
        assertEquals("cooldown", captor.getValue().id());
    }
}
