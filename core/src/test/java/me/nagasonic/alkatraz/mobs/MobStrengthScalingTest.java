package me.nagasonic.alkatraz.mobs;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class MobStrengthScalingTest {

    @Test
    void scaledStatAddsFractionOfStrongestPlayerStat() {
        assertEquals(70.0, MobModifier.scaledStat(20.0, 200.0, 0.25), 1e-9);
        // Zero base (most profile entries) still gains from nearby players.
        assertEquals(25.0, MobModifier.scaledStat(0.0, 100.0, 0.25), 1e-9);
        // Negative base (a weakness) is preserved until the bonus outweighs it.
        assertEquals(0.0, MobModifier.scaledStat(-25.0, 100.0, 0.25), 1e-9);
    }

    @Test
    void scaledStatClampsNegativePlayerStatAndFactor() {
        assertEquals(20.0, MobModifier.scaledStat(20.0, -100.0, 0.25), 1e-9);
        assertEquals(20.0, MobModifier.scaledStat(20.0, 100.0, -1.0), 1e-9);
    }

    @Test
    void strongestOfTakesPerElementMaximumIndependently() {
        MagicProfile fireMage = profileWith(Element.FIRE, 100.0, 10.0);
        MagicProfile waterMage = profileWith(Element.WATER, 50.0, 80.0);

        MobModifier.StrongestStats strongest =
                MobModifier.strongestOf(List.of(fireMage, waterMage));

        assertEquals(100.0, strongest.affinity().get(Element.FIRE), 1e-9);
        assertEquals(50.0, strongest.affinity().get(Element.WATER), 1e-9);
        assertEquals(10.0, strongest.resistance().get(Element.FIRE), 1e-9);
        assertEquals(80.0, strongest.resistance().get(Element.WATER), 1e-9);
    }

    @Test
    void strongestOfClampsNegativesAndSkipsNullProfiles() {
        MagicProfile weak = profileWith(Element.FIRE, -40.0, -5.0);

        MobModifier.StrongestStats strongest =
                MobModifier.strongestOf(java.util.Arrays.asList(weak, null));

        assertEquals(0.0, strongest.affinity().get(Element.FIRE), 1e-9);
        assertEquals(0.0, strongest.resistance().get(Element.FIRE), 1e-9);
    }

    @Test
    void noNearbyPlayerStatsLeavesProfileUnchanged() {
        MobModifier.StrongestStats strongest = MobModifier.strongestOf(List.of());

        for (Element element : Element.values()) {
            assertEquals(0.0, strongest.affinity().get(element), 1e-9);
            assertEquals(0.0, strongest.resistance().get(element), 1e-9);
            assertEquals(15.0, MobModifier.scaledStat(15.0,
                    strongest.affinity().get(element), MobModifier.DEFAULT_AFFINITY_FACTOR), 1e-9);
        }
    }

    @Test
    void scalingConfigDefaultsWhenPluginConfigMissing() {
        try (MockedStatic<Alkatraz> alkatraz = mockStatic(Alkatraz.class)) {
            alkatraz.when(Alkatraz::getPluginConfig).thenReturn(null);

            MobModifier.ScalingConfig cfg = MobModifier.scalingConfig();

            assertTrue(cfg.enabled());
            assertEquals(MobModifier.DEFAULT_RADIUS, cfg.radius(), 1e-9);
            assertEquals(MobModifier.DEFAULT_AFFINITY_FACTOR, cfg.affinityFactor(), 1e-9);
            assertEquals(MobModifier.DEFAULT_RESISTANCE_FACTOR, cfg.resistanceFactor(), 1e-9);
        }
    }

    @Test
    void scalingConfigReadsConfiguredValues() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("mobs.strength_scaling.enabled", false);
        yaml.set("mobs.strength_scaling.radius", 30);
        yaml.set("mobs.strength_scaling.affinity_factor", 0.5);
        yaml.set("mobs.strength_scaling.resistance_factor", -1.0);

        try (MockedStatic<Alkatraz> alkatraz = mockStatic(Alkatraz.class)) {
            alkatraz.when(Alkatraz::getPluginConfig).thenReturn(yaml);

            MobModifier.ScalingConfig cfg = MobModifier.scalingConfig();

            assertFalse(cfg.enabled());
            assertEquals(30.0, cfg.radius(), 1e-9);
            assertEquals(0.5, cfg.affinityFactor(), 1e-9);
            // Negative factors are clamped to zero.
            assertEquals(0.0, cfg.resistanceFactor(), 1e-9);
        }
    }

    private static MagicProfile profileWith(Element element, double affinity, double resistance) {
        MagicProfile profile = mock(MagicProfile.class);
        when(profile.getAffinity(element)).thenReturn(affinity);
        when(profile.getResistance(element)).thenReturn(resistance);
        return profile;
    }
}
