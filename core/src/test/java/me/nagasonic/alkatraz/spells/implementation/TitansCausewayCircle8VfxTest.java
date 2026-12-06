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
 * Titans Causeway circle-8 redesign guard: identity preserved, terrain restoration safe,
 * multi-stage VFX present, no raw particles / NMS / hardcoded strings / power change.
 *
 * <p>Source-text assertions are used because constructing {@link TitansCauseway} would
 * initialise {@code Utils}'s static chain, which needs a live server; the bundled YAML
 * checks need no Bukkit mock.
 */
class TitansCausewayCircle8VfxTest {

    private static final String SOURCE = "TitansCauseway";
    private static final String TERRAIN = "me/nagasonic/alkatraz/spells/util/TemporaryTerrain";

    // ================================================================
    // Identity + YAML parity - no power change
    // ================================================================

    @Test
    void identityKeysArePreserved() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertEquals("titans_causeway", yml.getString("id"));
        assertEquals("SSLSL", yml.getString("code"));
        assertEquals("EARTH", yml.getString("element"));
        assertEquals("TERRAIN", yml.getString("role"));
        assertEquals(8, yml.getInt("level"));
        assertEquals(8, yml.getInt("required_circle"));
        assertEquals(153, yml.getInt("required_focus"));
        assertEquals(75, yml.getInt("cooldown"));
        assertEquals(3.00, yml.getDouble("cast_time"), 1e-9);
        assertEquals(450, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals("GREEN", yml.getString("mastery_bar_color"));
        assertEquals("POLISHED_ANDESITE", yml.getString("material"));
        assertEquals("POLISHED_ANDESITE", yml.getString("gui_item"));
        assertEquals(4222, yml.getInt("gui_custom_model_data"));
        assertEquals(120, yml.getInt("duration"));
        assertEquals(420, yml.getInt("block_budget"));
    }

    @Test
    void noCircleEightKeyNoHardcodedCircleNoPower() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertFalse(yml.contains("circle"), "must use required_circle, never a `circle` key");
        assertFalse(yml.contains("power"), "TERRAIN carries no power");
        String raw = rawSpell();
        assertFalse(raw.contains("\ncircle: 8"), "must use required_circle: 8, not circle: 8");
        assertFalse(raw.contains("\n" + "power:"), "no power rebalance");
    }

    @Test
    void optionsArePreserved() throws IOException {
        YamlConfiguration opts = loadOptions();
        // length option: 36 / 48 / 60, default 48, +mana on the long variant
        assertEquals(1, opts.getInt("options.length.default_index"));
        assertEquals(36, opts.getInt("options.length.values.short.value"));
        assertEquals(48, opts.getInt("options.length.values.standard.value"));
        assertEquals(60, opts.getInt("options.length.values.long.value"));
        assertEquals("causeway_length", impactStat(opts, "options.length.values.short.impacts", 0));
        assertEquals("causeway_length", impactStat(opts, "options.length.values.long.impacts", 0));
        assertTrue(opts.getMapList("options.length.values.long.impacts").toString().contains("mana_cost"),
                "long variant adds mana");
        // width option: 3 / 5 / 7, default 5, +mana on the wide variant
        assertEquals(1, opts.getInt("options.width.default_index"));
        assertEquals(3, opts.getInt("options.width.values.narrow.value"));
        assertEquals(5, opts.getInt("options.width.values.standard.value"));
        assertEquals(7, opts.getInt("options.width.values.wide.value"));
        assertEquals("causeway_width", impactStat(opts, "options.width.values.narrow.impacts", 0));
        assertEquals("causeway_width", impactStat(opts, "options.width.values.wide.impacts", 0));
        assertTrue(opts.getMapList("options.width.values.wide.impacts").toString().contains("mana_cost"),
                "wide variant adds mana");
    }

    private static String impactStat(YamlConfiguration root, String listPath, int index) {
        java.util.List<java.util.Map<?, ?>> impacts = root.getMapList(listPath);
        assertTrue(impacts.size() > index, "missing impact at " + listPath);
        Object stat = impacts.get(index).get("stat");
        return stat == null ? null : stat.toString();
    }

    @Test
    void modifiedStatsAreCausewayLengthAndWidth() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("getModifiedStat(p, \"causeway_length\", option(p, \"length\", 48))"),
                "causeway_length stat preserved, default 48");
        assertTrue(source.contains("getModifiedStat(p, \"causeway_width\", option(p, \"width\", 5))"),
                "causeway_width stat preserved, default 5");
    }

    // ================================================================
    // Multi-stage VFX: ground resonance -> block glyphs -> causeway nova -> restore warning
    // ================================================================

    @Test
    void usesSharedCastCircleMotifAftermathSpellVfxParticleCasterAndMarks() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("CastCircle.start(this, caster, e)"), "CastCircle shared cast circle");
        assertTrue(source.contains("int circleAction(LivingEntity caster, SpellPrepareEvent e)"), "circleAction kept");
        assertTrue(source.contains("void drawCastMotif(LivingEntity caster, Location origin, int frame, double scale"),
                "drawCastMotif kept");
        assertTrue(source.contains("void drawAftermath(LivingEntity caster, Location origin, int tick, int totalTicks"),
                "drawAftermath kept");
        assertTrue(source.contains("SpellVfx."), "SpellVfx used");
        assertTrue(source.contains("ParticleCaster.spawn"), "ParticleCaster used");
        assertTrue(source.contains("SpellMarks.mark("), "SpellMarks marks the causeway");
        assertTrue(source.contains("SpellMarks.clear("), "SpellMarks cleared on cleanup");
    }

    @Test
    void multiStageVfxOrderedGroundResonanceBlockGlyphsCausewayNovaRestoreWarning() throws IOException {
        String source = sourceOf(SOURCE);
        // named stages
        assertTrue(source.contains("Stage 1 - ground resonance"), "stage 1 named");
        assertTrue(source.contains("Stage 2 - block glyphs"), "stage 2 named");
        assertTrue(source.contains("Stage 3 - causeway nova"), "stage 3 named");
        assertTrue(source.contains("Stage 4 - restore warning"), "stage 4 named");
        // actual VFX per stage
        assertTrue(source.contains("SpellVfx.ground("), "ground resonance uses SpellVfx.ground");
        assertTrue(source.contains("SpellVfx.channelGlyphs("), "block glyphs uses SpellVfx.channelGlyphs");
        assertTrue(source.contains("Utils.BLOCK"), "block glyphs use Utils.BLOCK block dust");
        assertTrue(source.contains("SpellVfx.nova("), "causeway nova uses SpellVfx.nova");
        assertTrue(source.contains("spells.titanscauseway.restore_warning"), "restore warning lang key");
        // ordering
        int s1 = source.indexOf("Stage 1 - ground resonance");
        int s2 = source.indexOf("Stage 2 - block glyphs");
        int s3 = source.indexOf("Stage 3 - causeway nova");
        int s4 = source.indexOf("Stage 4 - restore warning");
        assertTrue(s1 >= 0 && s1 < s2 && s2 < s3 && s3 < s4,
                "stage order: ground resonance -> block glyphs -> causeway nova -> restore warning");
        int ground = source.indexOf("SpellVfx.ground(");
        int glyphs = source.indexOf("SpellVfx.channelGlyphs(");
        int nova = source.indexOf("SpellVfx.nova(");
        int warn = source.indexOf("spells.titanscauseway.restore_warning");
        assertTrue(ground >= 0 && ground < glyphs && glyphs < nova && nova < warn,
                "VFX order matches stage order");
    }

    @Test
    void noRawParticleNoNmsNoSpawnParticle() throws IOException {
        String source = sourceOf(SOURCE);
        assertFalse(source.contains("org.bukkit.Particle"), "no raw org.bukkit.Particle import");
        assertFalse(source.contains("Particle."), "no raw Particle.* constant; use Utils aliases + ParticleCaster");
        assertFalse(source.contains("spawnParticle"), "no raw world.spawnParticle; use ParticleCaster");
        assertFalse(source.contains("new Particle.DustOptions"), "no hand-built dust; use ElementPalette");
        assertFalse(source.contains("net.minecraft"), "no NMS");
        assertFalse(source.contains("org.bukkit.craftbukkit"), "no NMS");
    }

    @Test
    void noHardcodedUserFacingStrings() throws IOException {
        String source = sourceOf(SOURCE);
        // every player-facing message resolves through LangManager keys
        assertTrue(source.contains("lang().get(\"spells.titanscauseway."), "lang keys used");
        assertFalse(source.contains("&aThe causeway stands"), "no hardcoded message text");
        assertFalse(source.contains("collapsing - move clear"), "no hardcoded restore warning text");
        // no hardcoded colours
        assertFalse(source.contains("Color.fromRGB"), "no hardcoded colours; use ElementPalette");
    }

    // ================================================================
    // Terrain restoration safe
    // ================================================================

    @Test
    void temporaryTerrainRestorationIsSafe() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("TemporaryTerrain"), "TemporaryTerrain used");
        assertTrue(source.contains("new TemporaryTerrain(p, blockBudget)"), "block budget honoured");
        assertTrue(source.contains("private static boolean isReplaceable(Block block)"), "isReplaceable kept");
        assertTrue(source.contains("block.isEmpty() || block.isLiquid()"), "isReplaceable = empty or liquid");
        assertTrue(source.contains("restoreWhenClear("), "occupied-deferring restore used");
        assertTrue(source.contains("restore_warning"), "restore warning key");
        assertTrue(source.contains("isDeferred()"), "deferral respected");
        assertTrue(source.contains("terrain.restore()"), "hard restore on cancellation/gone");
        // cancellation safe
        assertTrue(source.contains("void cancelTasks()"), "cancelTasks kept");
        assertTrue(source.contains("sweep.cancel()"), "sweep cancelled");
        assertTrue(source.contains("BukkitTask sweep"), "sweep task field kept");
        assertTrue(source.contains("sweep = null"), "sweep reference cleared");
        assertTrue(source.contains("live.clear()"), "live list cleared");
        assertTrue(source.contains("clearMarks(causeway.owner)"), "marks cleared on cleanup");
    }

    @Test
    void occupiedGraceAndIsPlayerOccupiedPreservedInTemporaryTerrain() throws IOException {
        String source = sourceOfClass(TERRAIN);
        assertTrue(source.contains("OCCUPIED_RESTORE_GRACE_MS = 5_000L"), "5s occupied restore grace");
        assertTrue(source.contains("isPlayerOccupied("), "isPlayerOccupied check");
        assertTrue(source.contains("restoreWhenClear("), "restoreWhenClear API");
        // cancellation restore in TitansCauseway is immediate, not occupancy-gated
        assertTrue(sourceOf(SOURCE).contains("causeway.terrain.restore()"), "cancelTasks restores immediately");
    }

    // ================================================================
    // Helpers
    // ================================================================

    private static YamlConfiguration loadSpell() throws IOException {
        return loadResource("/spells/titans_causeway.yml");
    }

    private static YamlConfiguration loadOptions() throws IOException {
        return loadResource("/spells/titans_causeway_options.yml");
    }

    private static String rawSpell() throws IOException {
        try (InputStream in = TitansCausewayCircle8VfxTest.class.getResourceAsStream("/spells/titans_causeway.yml")) {
            assertNotNull(in, "missing bundled /spells/titans_causeway.yml");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static YamlConfiguration loadResource(String path) throws IOException {
        try (InputStream in = TitansCausewayCircle8VfxTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "missing bundled resource " + path);
            return YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    /** Reads one class from disk; candidates cover surefire's working directory and the repo root. */
    private static String sourceOf(String simpleName) throws IOException {
        return sourceOfClass("me/nagasonic/alkatraz/spells/implementation/" + simpleName);
    }

    private static String sourceOfClass(String fqPath) throws IOException {
        String relative = "src/main/java/" + fqPath + ".java";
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
        throw new IOException("could not locate " + fqPath + ".java from " + Path.of("").toAbsolutePath());
    }
}

