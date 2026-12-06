package me.nagasonic.alkatraz.spells.implementation;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tidal Reservoir circle-8 redesign guard: identity preserved, ordered multi-stage VFX
 * (channel glyphs -> water column -> splash field -> flow rings -> restore), added
 * {@code SpellVfx.channelGlyphs}/{@code field}/{@code ground} + {@code FakeWaterVfx},
 * safe {@link me.nagasonic.alkatraz.spells.util.TemporaryTerrain} restore, no
 * {@code SustainEffect}, no raw particles / NMS / hardcoded strings / power change.
 *
 * <p>Source-text assertions are used because constructing {@link TidalReservoir} would
 * initialise {@code Utils}'s static chain, which needs a live server; bundled YAML checks need no Bukkit mock.
 */
class TidalReservoirCircle8VfxTest {

    private static final String SOURCE = "TidalReservoir";

    // ================================================================
    // Identity + YAML parity - no power change
    // ================================================================

    @Test
    void identityKeysArePreserved() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertEquals("tidal_reservoir", yml.getString("id"));
        assertEquals("LRLSL", yml.getString("code"));
        assertEquals("WATER", yml.getString("element"));
        assertEquals("TERRAIN", yml.getString("role"));
        assertEquals(8, yml.getInt("level"));
        assertEquals(8, yml.getInt("required_circle"));
        assertEquals(153, yml.getInt("required_focus"));
        assertEquals(450, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals(90, yml.getInt("duration"));
        assertEquals(1400, yml.getInt("block_budget"));
        assertEquals(6, yml.getInt("width"));
        assertFalse(yml.contains("circle"), "must use required_circle, never a `circle` key");
        assertFalse(yml.contains("power"), "no power rebalance");
    }

    @Test
    void channelOptionsArePreserved() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("channel_length"), "channel_length stat preserved");
        assertTrue(source.contains("channel_duration"), "channel_duration stat preserved");
        assertTrue(source.contains("block_budget"), "block budget preserved");
        assertTrue(source.contains("duration"), "duration preserved");
        assertTrue(source.contains("width"), "width preserved");
    }

    // ================================================================
    // Added VFX: channelGlyphs + field + ground + FakeWaterVfx
    // ================================================================

    @Test
    void addsChannelGlyphsFieldGroundFakeWaterVfx() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("SpellVfx.channelGlyphs("), "SpellVfx.channelGlyphs added");
        assertTrue(source.contains("SpellVfx.field("), "SpellVfx.field added");
        assertTrue(source.contains("SpellVfx.ground("), "SpellVfx.ground added");
        assertTrue(source.contains("FakeWaterVfx.show("), "FakeWaterVfx added");
        assertTrue(source.contains("me.nagasonic.alkatraz.spells.vfx.FakeWaterVfx"), "FakeWaterVfx imported");
    }

    @Test
    void multiStageVfxOrderedChannelGlyphsColumnSplashFieldFlowRingsRestore() throws IOException {
        String source = sourceOf(SOURCE);
        // channel glyphs -> water column -> splash field -> flow rings -> restore
        int glyphs = source.indexOf("SpellVfx.channelGlyphs(");
        int column = source.indexOf("SpellVfx.column(");
        int field = source.indexOf("SpellVfx.field(");
        int flowRing = source.indexOf("SpellVfx.ring(PALETTE.accent(), owner,");
        int restore = source.indexOf("terrain.restore()");
        assertTrue(glyphs >= 0, "channel glyphs stage");
        assertTrue(column > glyphs, "water column after glyphs");
        assertTrue(field > column, "splash field after column");
        assertTrue(flowRing > field, "flow rings after field");
        assertTrue(restore > flowRing, "restore last");
        // ground run along the channel
        assertTrue(source.contains("SpellVfx.ground("), "ground run along channel");
        // splash particles
        assertTrue(source.contains("Utils.SPLASH"), "SPLASH alias used");
    }

    @Test
    void sharedSpellVfxParticleCasterKept() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("SpellVfx."), "SpellVfx used");
        assertTrue(source.contains("ParticleCaster.spawn"), "ParticleCaster used");
        assertTrue(source.contains("drawCastMotif("), "drawCastMotif kept");
        assertTrue(source.contains("drawAftermath("), "drawAftermath kept");
    }

    // ================================================================
    // Terrain restoration safe
    // ================================================================

    @Test
    void temporaryTerrainProtectionIrrigateRestoreCancelSettleSafe() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("TemporaryTerrain"), "TemporaryTerrain used");
        assertTrue(source.contains("new TemporaryTerrain(p, blockBudget)"), "block budget honoured");
        // isReplaceable-style: only empty or liquid cells receive water
        assertTrue(source.contains("block.isEmpty() || block.isLiquid()"), "only empty/liquid cells filled");
        assertTrue(source.contains("Material.WATER"), "water placed");
        // irrigate + restore
        assertTrue(source.contains("irrigate("), "farmland irrigation");
        assertTrue(source.contains("Material.FARMLAND"), "farmland irrigated");
        assertTrue(source.contains("farmland.setMoisture(7)"), "moisture raised");
        assertTrue(source.contains("entry.getValue()"), "prior moisture restored");
        // cancel sweep + settle + restore
        assertTrue(source.contains("void cancelTasks()"), "cancelTasks kept");
        assertTrue(source.contains("sweep.cancel()"), "sweep cancelled");
        assertTrue(source.contains("sweep = null"), "sweep reference cleared");
        assertTrue(source.contains("settle("), "settle restores");
        assertTrue(source.contains("terrain.restore()"), "terrain restored");
        // Protection is applied inside TemporaryTerrain/TerrainEditor, not re-implemented
        assertTrue(source.contains("Protection") || source.contains("TemporaryTerrain"),
                "writes gated through TemporaryTerrain/Protection");
    }

    // ================================================================
    // No SustainEffect / no raw particles / NMS / hardcoded strings / no power change
    // ================================================================

    @Test
    void noSustainEffect() throws IOException {
        String source = sourceOf(SOURCE);
        assertFalse(source.contains("SustainEffect"), "no SustainEffect");
    }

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
        assertTrue(source.contains("lang().get(\"spells.tidalreservoir."), "lang keys used");
    }

    @Test
    void noPowerChangeCircle8Spellbook() throws IOException {
        String source = sourceOf(SOURCE);
        assertFalse(source.contains("damageWithSpell"), "no damage");
        assertFalse(source.contains("SpellBudgets"), "no SpellBudgets change");
        assertTrue(source.contains("new NumberStatRequirement<>(\"circleLevel\", 8)"), "circle-8 spellbook");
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
