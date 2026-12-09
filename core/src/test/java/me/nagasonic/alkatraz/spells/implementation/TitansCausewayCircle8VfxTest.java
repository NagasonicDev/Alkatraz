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
 * Tectonic Verdict (still {@code titans_causeway} internally) circle-8 guard: identity and
 * click code preserved, BURST role, faultline -> upheaval -> collapse -> rubble staging,
 * shared VFX library, and temporary terrain restored on every exit.
 *
 * <p>Source-text assertions are used because constructing {@link TitansCauseway} would
 * initialise {@code Utils}'s static chain, which needs a live server; the bundled YAML
 * checks need no Bukkit mock.
 */
class TitansCausewayCircle8VfxTest {

    private static final String SOURCE = "TitansCauseway";
    private static final String TERRAIN = "me/nagasonic/alkatraz/spells/util/TemporaryTerrain";

    // ================================================================
    // Identity + YAML
    // ================================================================

    @Test
    void identityKeysArePreserved() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertEquals("titans_causeway", yml.getString("id"), "internal id keys player mastery");
        assertEquals("SSLSL", yml.getString("code"), "click code is unchanged");
        assertEquals("EARTH", yml.getString("element"));
        assertEquals("BURST", yml.getString("role"), "a concentrated attack, not a domain");
        assertEquals(8, yml.getInt("level"));
        assertEquals(8, yml.getInt("required_circle"));
        assertEquals(153, yml.getInt("required_focus"));
        assertEquals(90, yml.getInt("cooldown"));
        assertEquals(3.00, yml.getDouble("cast_time"), 1e-9);
        assertEquals(450, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals("GREEN", yml.getString("mastery_bar_color"));
        assertEquals(4222, yml.getInt("gui_custom_model_data"));
    }

    @Test
    void circleEightOffenseIsDeclared() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertFalse(yml.contains("circle"), "must use required_circle, never a `circle` key");
        assertFalse(rawSpell().contains("\ncircle: 8"), "must use required_circle: 8, not circle: 8");
        assertEquals(9.5, yml.getDouble("power"), 1e-9, "pillar eruption power");
        assertEquals(12.5, yml.getDouble("collapse_power"), 1e-9, "the finishing blow is heavier");
        assertTrue(yml.getDouble("collapse_power") > yml.getDouble("power"),
                "collapse out-damages the eruption");
        assertEquals(28, yml.getInt("range"), "medium-to-long casting range");
        assertEquals(260, yml.getInt("block_budget"));
        assertTrue(yml.getStringList("materials").contains("TUFF"), "layered geological materials");
        assertFalse(rawSpell().contains("duration:"), "no persistent terrain lifetime");
    }

    @Test
    void optionsDriveRadiusAndPillarCount() throws IOException {
        YamlConfiguration opts = loadOptions();
        assertEquals(1, opts.getInt("options.radius.default_index"));
        assertEquals(5.0, opts.getDouble("options.radius.values.focused.value"), 1e-9);
        assertEquals(6.5, opts.getDouble("options.radius.values.standard.value"), 1e-9);
        assertEquals(8.0, opts.getDouble("options.radius.values.cataclysmic.value"), 1e-9);
        assertEquals("verdict_radius", impactStat(opts, "options.radius.values.focused.impacts", 0));
        assertEquals("verdict_radius", impactStat(opts, "options.radius.values.cataclysmic.impacts", 0));
        assertTrue(opts.getMapList("options.radius.values.cataclysmic.impacts").toString()
                .contains("mana_cost"), "widest verdict costs more mana");

        assertEquals(1, opts.getInt("options.pillars.default_index"));
        assertEquals(8, opts.getInt("options.pillars.values.sparse.value"));
        assertEquals(12, opts.getInt("options.pillars.values.standard.value"));
        assertEquals(16, opts.getInt("options.pillars.values.cataclysmic.value"));
        assertEquals("verdict_pillars", impactStat(opts, "options.pillars.values.sparse.impacts", 0));
        assertEquals("verdict_pillars", impactStat(opts, "options.pillars.values.cataclysmic.impacts", 0));
        assertTrue(opts.getMapList("options.pillars.values.cataclysmic.impacts").toString()
                .contains("mana_cost"), "most pillars costs more mana");

        assertTrue(opts.getDouble("pvp_damage_cap") > 0, "PvP cap stays a configured value");
    }

    private static String impactStat(YamlConfiguration root, String listPath, int index) {
        java.util.List<java.util.Map<?, ?>> impacts = root.getMapList(listPath);
        assertTrue(impacts.size() > index, "missing impact at " + listPath);
        Object stat = impacts.get(index).get("stat");
        return stat == null ? null : stat.toString();
    }

    @Test
    void modifiedStatsAreVerdictRadiusAndPillars() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("getModifiedStat(p, \"verdict_radius\", option(p, \"radius\", 6.5))"),
                "verdict_radius stat, default 6.5");
        assertTrue(source.contains("getModifiedStat(p, \"verdict_pillars\", option(p, \"pillars\", 12))"),
                "verdict_pillars stat, default 12");
    }

    // ================================================================
    // Four-stage attack: faultline -> upheaval -> collapse -> rubble
    // ================================================================

    @Test
    void usesSharedCastCircleMotifSpellVfxParticleCasterAndMarks() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("extends AttackSpell"), "uses the shared damage path");
        assertTrue(source.contains("CastCircle.start(this, caster, e)"), "CastCircle shared cast circle");
        assertTrue(source.contains("int circleAction(LivingEntity caster, SpellPrepareEvent e)"), "circleAction kept");
        assertTrue(source.contains("void drawCastMotif(LivingEntity caster, Location origin, int frame, double scale"),
                "drawCastMotif kept");
        assertTrue(source.contains("SpellVfx."), "SpellVfx used");
        assertTrue(source.contains("ParticleCaster.spawn"), "ParticleCaster used");
        assertTrue(source.contains("SpellMarks.mark("), "SpellMarks marks the verdict");
        assertTrue(source.contains("SpellMarks.clear("), "SpellMarks cleared on cleanup");
        assertTrue(source.contains("damageArea(owner, target, getBasePower()"), "eruption damages");
        assertTrue(source.contains("damageArea(owner, target, collapsePower"), "collapse damages");
    }

    @Test
    void attackStagesAreOrderedFaultlineUpheavalCollapseRubble() throws IOException {
        String source = sourceOf(SOURCE);
        int s1 = source.indexOf("Stage 1 - faultline");
        int s2 = source.indexOf("Stage 2 - upheaval");
        int s3 = source.indexOf("Stage 3 - collapse");
        int s4 = source.indexOf("Stage 4 - rubble");
        assertTrue(s1 >= 0 && s1 < s2 && s2 < s3 && s3 < s4,
                "stage order: faultline -> upheaval -> collapse -> rubble");
        int fault = source.indexOf("private void drawFaultline");
        int raise = source.indexOf("private void raisePillar");
        int converge = source.indexOf("private void drawCollapse");
        int impact = source.indexOf("private void impact");
        int rubble = source.indexOf("private void drawRubble");
        assertTrue(fault >= 0 && fault < raise && raise < converge && converge < impact && impact < rubble,
                "stage helpers are declared in stage order");
    }

    @Test
    void everyStageUsesTheSharedVfxLibrary() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("SpellVfx.ground("), "faultline cracks the ground");
        assertTrue(source.contains("SpellVfx.channelGlyphs("), "faultline glows in glyphs");
        assertTrue(source.contains("SpellVfx.column("), "pillars rise as columns");
        assertTrue(source.contains("SpellVfx.ring("), "rings mark the fault and shockwave");
        assertTrue(source.contains("SpellVfx.beam("), "pillars converge toward the centre");
        assertTrue(source.contains("SpellVfx.nova("), "collapse releases a nova");
        assertTrue(source.contains("SpellVfx.field("), "collapse leaves a dust field");
        assertTrue(source.contains("Utils.BLOCK"), "pillars scatter block debris");
        assertTrue(source.contains("Utils.EXPLOSION_EMITTER"), "collapse reads as an impact");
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
        assertTrue(source.contains("lang().get(\"spells.titanscauseway."), "lang keys used");
        assertFalse(source.contains("&cAim at solid ground"), "no hardcoded message text");
        assertFalse(source.contains("Color.fromRGB"), "no hardcoded colours; use ElementPalette");
    }

    // ================================================================
    // Temporary terrain restoration safe
    // ================================================================

    @Test
    void temporaryTerrainRestorationIsSafe() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("TemporaryTerrain"), "TemporaryTerrain used");
        assertTrue(source.contains("new TemporaryTerrain(p, blockBudget)"), "block budget honoured");
        assertTrue(source.contains("private static boolean isReplaceable(Block block)"), "isReplaceable kept");
        assertTrue(source.contains("block.isEmpty() || block.isLiquid()"), "isReplaceable = empty or liquid");
        assertTrue(source.contains("terrain.place(cell, material)"), "placement goes through TemporaryTerrain");
        assertTrue(source.contains("terrain.restore()"), "hard restore");
        assertTrue(source.contains("private void restoreTerrain()"), "one idempotent restore owner");
        assertTrue(source.contains("if (restored) return;"), "restore is idempotent");
    }

    @Test
    void cancellationAndOwnerLossBothRestoreAndClear() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("implements Listener"), "listens for plugin disable");
        assertTrue(source.contains("onPluginDisable(PluginDisableEvent"), "disable restores live terrain");
        assertTrue(source.contains("void cancelTasks()"), "cancelTasks kept for reload/disable");
        assertTrue(source.contains("verdict.finish()"), "cancelTasks finishes every live verdict");
        assertTrue(source.contains("task.cancel()"), "timeline task cancelled");
        assertTrue(source.contains("live.clear()"), "live list cleared");
        assertTrue(source.contains("SpellMarks.clear(owner)"), "marks cleared on cleanup");

        // Owner quit/death/world change is checked every tick of the timeline.
        assertTrue(source.contains("!owner.isOnline()"), "quit stops the verdict");
        assertTrue(source.contains("owner.isDead()"), "death stops the verdict");
        assertTrue(source.contains("owner.getWorld() != world"), "world change stops the verdict");
    }

    @Test
    void temporaryTerrainStillRefusesPlayerOccupiedPlacement() throws IOException {
        String terrain = sourceOfClass(TERRAIN);
        assertTrue(terrain.contains("isPlayerOccupied("), "player-occupied blocks are refused");
        assertTrue(terrain.contains("if (isPlayerOccupied(key)) return 0;"),
                "a pillar may not rise inside a player");
        assertTrue(terrain.contains("public int restore()"), "restore API is the only restore path");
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
