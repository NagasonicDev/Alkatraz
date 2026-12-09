package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.spells.util.SpellBudgets;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tidal Reservoir circle-8 redesign guard for Leviathan's Wake: identity preserved,
 * the three-stage Undertow -> Leviathan -> Breaker sequence, the AttackSpell damage
 * path, shared {@code SpellVfx} geometry, client-only {@link
 * me.nagasonic.alkatraz.spells.vfx.FakeWaterVfx} water (nothing to restore), task
 * cleanup on cancel/quit/death/world change/disable, no {@code SustainEffect}, and
 * no raw particles / NMS / hardcoded user-facing strings.
 *
 * <p>Source-text assertions are used because constructing {@link TidalReservoir} would
 * initialise {@code Utils}'s static chain, which needs a live server; bundled YAML checks need no Bukkit mock.
 */
class TidalReservoirCircle8VfxTest {

    private static final String SOURCE = "TidalReservoir";

    // ================================================================
    // Identity + YAML parity
    // ================================================================

    @Test
    void identityKeysArePreserved() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertEquals("tidal_reservoir", yml.getString("id"));
        assertEquals("LRLSL", yml.getString("code"));
        assertEquals("WATER", yml.getString("element"));
        assertEquals("BURST", yml.getString("role"));
        assertEquals(8, yml.getInt("level"));
        assertEquals(8, yml.getInt("required_circle"));
        assertEquals(153, yml.getInt("required_focus"));
        assertEquals(450, yml.getInt("mana_cost"));
        assertEquals(90, yml.getInt("cooldown"));
        assertEquals(3.0, yml.getDouble("cast_time"), 1e-9);
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals(4227, yml.getInt("gui_custom_model_data"));
        assertFalse(yml.contains("circle"), "must use required_circle, never a `circle` key");
    }

    @Test
    void twoHitsStayInsideTheCircleEightBurstBudget() throws IOException {
        YamlConfiguration yml = loadSpell();
        double advance = yml.getDouble("power");
        double breaker = yml.getDouble("breaker_power");
        assertTrue(advance > 0.0, "the advance deals damage");
        assertTrue(breaker > advance, "the breaker is the heaviest hit");
        assertTrue(advance + breaker <= SpellBudgets.burstBudget(8),
                "advance + breaker must stay inside the circle-8 BURST budget");
        assertEquals(30, yml.getInt("wave_length"));
        assertEquals(5.0, yml.getDouble("wave_radius"), 1e-9);
        assertEquals(1.0, yml.getDouble("wave_speed"), 1e-9);
    }

    // ================================================================
    // New mechanics: reach + breadth options feed modified stats
    // ================================================================

    @Test
    void reachAndBreadthOptionsDriveTheNewMechanics() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("wave_reach"), "reach is a modified stat");
        assertTrue(source.contains("wave_breadth"), "breadth is a modified stat");
        assertTrue(source.contains("option(p, \"reach\", waveLength)"), "reach option read");
        assertTrue(source.contains("option(p, \"breadth\", waveRadius)"), "breadth option read");

        YamlConfiguration options = loadResource("/spells/tidal_reservoir_options.yml");
        assertEquals(1, options.getInt("options.reach.default_index"), "default reach is the middle value");
        assertEquals(1, options.getInt("options.breadth.default_index"), "default breadth is the middle value");

        List<Map<?, ?>> reach = options.getMapList("options.reach.values.wake.impacts");
        assertEquals(1, reach.size(), "the default reach value carries one impact");
        assertEquals("wave_reach", reach.get(0).get("stat"));
        assertEquals(30, reach.get(0).get("value"));

        List<Map<?, ?>> breadth = options.getMapList("options.breadth.values.broad.impacts");
        assertEquals(1, breadth.size(), "the default breadth value carries one impact");
        assertEquals("wave_breadth", breadth.get(0).get("stat"));
        assertEquals(5, breadth.get(0).get("value"));
    }

    // ================================================================
    // Three-stage design: Undertow -> Leviathan -> Breaker
    // ================================================================

    @Test
    void undertowLeviathanBreakerAreAllPresentAndOrdered() throws IOException {
        String source = sourceOf(SOURCE);
        int undertow = source.indexOf("drawUndertow(");
        int leviathan = source.indexOf("drawLeviathan(");
        int engulf = source.indexOf("engulf(");
        int breaker = source.indexOf("private void breaker(");
        assertTrue(undertow >= 0, "Undertow gathering stage");
        assertTrue(leviathan > undertow, "Leviathan advance after Undertow");
        assertTrue(engulf > leviathan, "engulfing during the advance");
        assertTrue(breaker > engulf, "Breaker collision after the advance");
    }

    @Test
    void sharedSpellVfxParticleCasterKept() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("SpellVfx."), "SpellVfx used");
        assertTrue(source.contains("PALETTE"), "element palette used");
        assertTrue(source.contains("ParticleCaster.spawn"), "ParticleCaster used");
        assertTrue(source.contains("drawCastMotif("), "drawCastMotif kept");
        assertTrue(source.contains("drawAftermath("), "drawAftermath kept");
    }

    // ================================================================
    // Temporary water only: no terrain write, nothing to restore
    // ================================================================

    @Test
    void onlyClientSideWaterIsUsedAndNoTerrainIsModified() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("FakeWaterVfx.show("), "FakeWaterVfx used");
        assertTrue(source.contains("me.nagasonic.alkatraz.spells.vfx.FakeWaterVfx"), "FakeWaterVfx imported");
        assertTrue(source.contains("FakeWaterVfx.show(sample, 4L)"), "water blocks are short-lived");
        assertFalse(source.contains("TemporaryTerrain"), "no real terrain is touched");
        assertFalse(source.contains("setType("), "no block type writes");
        assertFalse(source.contains("setBlockData("), "no block data writes");
        assertFalse(source.contains("setBlock("), "no block writes");
        assertFalse(source.contains("createBlockData"), "no block data built");
        assertFalse(source.contains("Material.WATER"), "no real water material");
        assertFalse(loadSpell().contains("block_budget"), "the terrain budget key is gone");
        assertFalse(loadSpell().contains("duration"), "the sustained channel key is gone");
    }

    // ================================================================
    // Cleanup on cancel / quit / death / world change
    // ================================================================

    @Test
    void surgeTaskGuardsAndCancelTasksCleanUp() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("void cancelTasks()"), "cancelTasks kept");
        assertTrue(source.contains("surge.cancel()"), "surge cancelled");
        assertTrue(source.contains("surge = null"), "surge reference cleared");
        assertTrue(source.contains("caster.isDead()"), "death guard");
        assertTrue(source.contains("player.isOnline()"), "quit guard");
        assertTrue(source.contains("caster.getWorld() != world"), "world change guard");
        assertTrue(source.contains("ticks++ > maxTicks"), "runaway task guard");
    }

    // ================================================================
    // Damage path + no sustain
    // ================================================================

    @Test
    void damageGoesThroughTheAttackSpellPath() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("extends AttackSpell"), "offensive spell");
        assertTrue(source.contains("damageArea("), "ally-filtered, PvP-capped damage");
        assertTrue(source.contains("SpellTargeting.isAlly("), "ally filter for knockback");
        assertFalse(source.contains(".damage("), "no direct LivingEntity#damage");
        assertTrue(source.contains("new NumberStatRequirement<>(\"circleLevel\", 8)"), "circle-8 spellbook");
    }

    @Test
    void noSustainEffect() throws IOException {
        String source = sourceOf(SOURCE);
        assertFalse(source.contains("SustainEffect"), "no SustainEffect");
        assertEquals("BURST", loadSpell().getString("role"), "one surge, not a sustained field");
    }

    // ================================================================
    // No raw particles / NMS / hardcoded strings
    // ================================================================

    @Test
    void noRawParticleNoNmsNoSpawnParticleNoHardcodedStrings() throws IOException {
        String source = sourceOf(SOURCE);
        assertFalse(source.contains("org.bukkit.Particle"), "no raw org.bukkit.Particle import");
        assertFalse(source.contains("Particle."), "no raw Particle.* constant; use Utils aliases + ParticleCaster");
        assertFalse(source.contains("spawnParticle"), "no raw world.spawnParticle; use ParticleCaster");
        assertFalse(source.contains("new Particle.DustOptions"), "no hand-built dust; use ElementPalette");
        assertFalse(source.contains("net.minecraft"), "no NMS");
        assertFalse(source.contains("org.bukkit.craftbukkit"), "no NMS");
        assertFalse(source.contains("Color.fromRGB"), "no hardcoded colours; use ElementPalette");
        assertFalse(source.contains("sendMessage("), "no hardcoded user-facing text");
        assertTrue(source.contains("lang().get(\"spells.tidalreservoir."), "lang keys used");
    }

    // ================================================================
    // Helpers
    // ================================================================

    private static YamlConfiguration loadSpell() throws IOException {
        return loadResource("/spells/tidal_reservoir.yml");
    }

    private static YamlConfiguration loadResource(String path) throws IOException {
        try (InputStream in = TidalReservoirCircle8VfxTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "missing bundled resource " + path);
            return YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    private static String sourceOf(String simpleName) throws IOException {
        String relative = "src/main/java/me/nagasonic/alkatraz/spells/implementation/" + simpleName + ".java";
        Path[] candidates = {
                Paths.get(relative),
                Paths.get("core").resolve(relative),
                Paths.get("..").resolve("core").resolve(relative),
        };
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return Files.readString(candidate, StandardCharsets.UTF_8);
            }
        }
        throw new IOException("could not locate " + simpleName + ".java from " + Path.of("").toAbsolutePath());
    }
}
