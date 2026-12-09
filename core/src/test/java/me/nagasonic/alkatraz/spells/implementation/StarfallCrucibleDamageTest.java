package me.nagasonic.alkatraz.spells.implementation;

import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
    void cometsLaunchFromAboveTheCasterAndFollowAnArc() throws IOException {
        String source = source();

        assertTrue(source.contains("cometOrigin("), "comets start above the caster");
        assertTrue(source.contains("caster.getEyeLocation()"), "origin sits above the caster's head");
        assertTrue(source.contains("arcPoint("), "comets travel along an arc");
        assertTrue(source.contains("Math.sin(Math.PI * p)"), "the arc rises then falls");
        assertTrue(source.contains("arcDirection("), "the trail follows the arc's travel direction");
    }

    @Test
    void cometTiersAreTenFifteenAndTwentyAtFiftyMastery() {
        YamlConfiguration options = optionsYaml();
        ConfigurationSection comets = options.getConfigurationSection("options.comets");
        assertNotNull(comets, "comets option");
        ConfigurationSection values = comets.getConfigurationSection("values");
        assertNotNull(values, "comets values");

        List<Integer> counts = values.getKeys(false).stream()
                .map(key -> values.getInt(key + ".value"))
                .toList();
        assertEquals(List.of(10, 15, 20), counts, "lowest tier 10, default 15, mastery tier 20");
        assertEquals(1, comets.getInt("default_index"), "the default tier is 15");
        assertEquals(15, counts.get(comets.getInt("default_index")));

        String masteryTier = values.getKeys(false).stream()
                .filter(key -> values.getInt(key + ".value") == 20)
                .findFirst().orElseThrow();
        List<Map<?, ?>> requirements = values.getMapList(masteryTier + ".requirements");
        assertEquals(1, requirements.size(), "the twenty-comet tier gates on one requirement");
        assertEquals("mastery_starfall_crucible", requirements.get(0).get("stat"));
        assertEquals(50, ((Number) requirements.get(0).get("minimum")).intValue());
    }

    @Test
    void cometCountFollowsThePlayersSelectedTier() throws IOException {
        String source = source();

        assertTrue(source.contains("optionInt(caster, \"comets\""));
        assertTrue(source.contains("option.getSelectedValue(caster)"));
        assertFalse(source.contains("option.getDefIndex()"),
                "the count must follow the player's selection, not the default index");
    }

    @Test
    void castCircleStartsFromCircleActionWithThePrepareEvent() throws IOException {
        String source = source();

        // Starting the repeating circle in castAction with a null event NPE'd every tick and,
        // with its task id discarded, could never be cancelled.
        assertTrue(source.contains("public int circleAction(LivingEntity caster, SpellPrepareEvent e)"),
                "the wind-up circle must start from circleAction, where Spell owns its task id");
        assertTrue(source.contains("return CastCircle.start(this, caster, e, 7.0, 0);"));
        assertFalse(source.contains("CastCircle.start(this, caster, null"));

        String castCircle = Files.readString(Path.of(
                "src/main/java/me/nagasonic/alkatraz/spells/vfx/CastCircle.java"), StandardCharsets.UTF_8);
        assertTrue(castCircle.contains("event != null && event.isCancelled()"),
                "a null prepare event must not NPE the repeating circle task");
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

    private static YamlConfiguration optionsYaml() {
        try (InputStream in = StarfallCrucibleDamageTest.class.getResourceAsStream(
                "/spells/starfall_crucible_options.yml")) {
            assertNotNull(in, "shipped options yml is on the classpath");
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(reader);
            }
        } catch (IOException e) {
            throw new AssertionError("could not read shipped options yml", e);
        }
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
