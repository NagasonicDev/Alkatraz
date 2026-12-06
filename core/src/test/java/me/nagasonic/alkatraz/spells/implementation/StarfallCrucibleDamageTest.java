package me.nagasonic.alkatraz.spells.implementation;

import org.bukkit.Sound;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StarfallCrucibleDamageTest {

    private static final Path SOURCE = Path.of(
            "src/main/java/me/nagasonic/alkatraz/spells/implementation/StarfallCrucible.java");

    @Test
    void configuredPowerIsNotSquared() {
        TestStarfallCrucible spell = new TestStarfallCrucible();
        spell.setPower(8.0);

        assertEquals(8.0, spell.getBasePower());
    }

    @Test
    void damageUsesAttackSpellScalingOnceAndPassesTheRealWand() throws IOException {
        String source = source();

        assertTrue(source.contains("getBasePower()"));
        assertTrue(source.contains("damageForCap(caster, target, getBasePower(), pvpCap)"));
        assertTrue(source.contains("SpellDamageUtil.damageWithSpell(target, amount, caster, wand, this)"));
        assertFalse(source.contains("getPower(caster, target"));
        assertFalse(source.contains("getPower(caster,"));
    }

    @Test
    void noHardcodedCometDamageOrMobCap() throws IOException {
        String source = source();

        assertFalse(source.contains("MOB_COMET_DAMAGE"));
        assertFalse(source.contains("PLAYER_COMET_DAMAGE"));
        assertFalse(source.contains("MOB_DAMAGE_CAP"));
        assertFalse(source.contains("wand=null"));
        assertFalse(source.contains("damageWithSpell(target, damage, caster, null"));
    }

    @Test
    void pvpCapComesFromYamlWithoutAHardcodedTotal() throws IOException {
        String source = source();

        assertTrue(source.contains("pvp_damage_cap"));
        assertTrue(source.contains("pvpDamageCap"));
        assertTrue(source.contains("Math.max(0.0, pvpDamageCap - already)"));
        assertFalse(source.contains("DEFAULT_PVP_TOTAL"));
    }

    @Test
    void singleEnemyAtCenterStillGetsACenteredCometAndInFlightVfx() throws IOException {
        String source = source();

        assertTrue(source.contains("rayTraceEntities"));
        assertTrue(source.contains("points.add(groundAt(world, center.clone()))") || source.contains("points.add(groundAt(world, center.clone()));"));
        assertTrue(source.contains("SpellVfx.projectile"));
        assertTrue(source.contains("ParticleCaster.spawn"));
        assertTrue(source.contains("SpellVfx.ring"));
    }

    @Test
    void areaFieldAdded() throws IOException {
        String source = source();

        assertTrue(source.contains("SpellVfx.field("), "area SpellVfx.field spectacle added");
    }

    @Test
    void perCometSoundAdded() throws IOException {
        String source = source();

        // one sound per comet impact, via the spell's configured cast sound (no hardcoded sound name)
        assertTrue(source.contains("playCometSound("), "per-comet sound helper");
        assertTrue(source.contains("world.playSound(at, Sound.valueOf(castSound), castSoundVolume, castSoundPitch)"),
                "uses configured cast_sound*, not a hardcoded sound");
        assertFalse(source.contains("Sound.ENTITY_GENERIC_EXPLODE"), "no hardcoded sound constant");
        // fired once per comet from drawCometLanding
        int landing = source.indexOf("private void drawCometLanding");
        int sound = source.indexOf("playCometSound(world, strike)");
        assertTrue(landing >= 0 && sound > landing, "per-comet sound emitted at impact");
    }

    private static String source() throws IOException {
        return Files.readString(SOURCE, StandardCharsets.UTF_8);
    }

    private static final class TestStarfallCrucible extends StarfallCrucible {
        private TestStarfallCrucible() {
            super("starfall_crucible");
        }

        private void setPower(double power) {
            this.basePower = power;
        }
    }
}
