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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Eventide Collapse circle-8 guard: the internal identity survives while the spell becomes an
 * offensive convergence/implosion, the three stages stay ordered, the pull and the burst use the
 * shared combat path, and the anomaly cleans up on quit, death, world change, reload and disable.
 *
 * <p>Source-text assertions are used because constructing {@link SoulReclamation} would
 * initialise {@code Utils}'s static chain, which needs a live server; the bundled YAML checks
 * need no Bukkit mock.
 */
class SoulReclamationCircle8VfxTest {

    private static final String SOURCE = "SoulReclamation";

    // ================================================================
    // Identity + circle-8 budgets
    // ================================================================

    @Test
    void identityIsPreservedWhileTheRoleBecomesBurst() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertEquals("soul_reclamation", yml.getString("id"), "player mastery is keyed by the id");
        assertEquals("SLSSS", yml.getString("code"), "the click code is unchanged");
        assertEquals("DARK", yml.getString("element"), "still a DARK spell");
        assertEquals("BURST", yml.getString("role"), "the reclamation utility is now an offensive burst");
        assertEquals(8, yml.getInt("level"), "still circle 8");
        assertEquals(8, yml.getInt("required_circle"));
        assertEquals(153, yml.getInt("required_focus"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertFalse(yml.contains("circle"), "must use required_circle, never a `circle` key");
    }

    @Test
    void circleEightBudgetsAreRespected() throws IOException {
        YamlConfiguration yml = loadSpell();
        int circle = yml.getInt("level");
        assertEquals(SpellBudgets.manaFor(circle), yml.getInt("mana_cost"), "circle-8 mana");
        int ticks = (int) Math.round(yml.getDouble("cast_time") * 20.0);
        assertTrue(SpellBudgets.castTimeRange(circle).contains(ticks),
                "cast_time " + yml.getDouble("cast_time") + "s is " + ticks
                        + " ticks, outside the circle-8 window");
        assertTrue(yml.getInt("cooldown") > 0, "a cooldown is declared");
        double power = yml.getDouble("power");
        assertTrue(power > 0.0 && power <= SpellBudgets.burstBudget(circle),
                "implosion power " + power + " must stay inside the circle-8 burst budget");
    }

    @Test
    void implosionMechanicsAreConfigured() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertEquals(8.0, yml.getDouble("radius"), 1e-9, "AoE radius");
        assertTrue(yml.getDouble("pull_strength") > 0.0, "inward pull");
        assertTrue(yml.getDouble("knockback") > 0.0, "outward shockwave");
        assertTrue(yml.getInt("gather_ticks") > 0, "Gloaming phase");
        assertTrue(yml.getInt("convergence_ticks") > 0, "Convergence phase");
        assertTrue(yml.getInt("implosion_ticks") > 0, "Eventide phase");
        assertTrue(yml.getInt("range") > 0 && yml.getInt("range") <= 32, "medium casting range");
        assertTrue(yml.getInt("slow_ticks") > 0, "crowd control");
        assertTrue(yml.getDouble("pvp_damage_cap") > 0.0, "player damage cap");
        assertFalse(yml.contains("pull_radius"), "the old drop pull radius is gone");
    }

    @Test
    void optionsDriveTheNewMechanics() throws IOException {
        YamlConfiguration opts = loadOptions();
        assertEquals(1, opts.getInt("options.radius.default_index"));
        assertEquals(6, opts.getInt("options.radius.values.tight.value"));
        assertEquals(8, opts.getInt("options.radius.values.standard.value"));
        assertEquals(10, opts.getInt("options.radius.values.wide.value"));
        assertEquals("collapse_radius", impactStat(opts, "options.radius.values.standard.impacts", 0));

        assertEquals(0.3, opts.getDouble("options.pull.values.gentle.value"), 1e-9);
        assertEquals(0.45, opts.getDouble("options.pull.values.standard.value"), 1e-9);
        assertEquals(0.6, opts.getDouble("options.pull.values.crushing.value"), 1e-9);
        assertEquals("collapse_pull", impactStat(opts, "options.pull.values.standard.impacts", 0));

        assertEquals(24, opts.getInt("options.convergence.values.brief.value"));
        assertEquals(30, opts.getInt("options.convergence.values.standard.value"));
        assertEquals(40, opts.getInt("options.convergence.values.prolonged.value"));
        assertEquals("convergence_ticks", impactStat(opts, "options.convergence.values.standard.impacts", 0));

        assertTrue(opts.getMapList("options.radius.values.wide.impacts").toString().contains("mana_cost"),
                "the widest anomaly pays extra mana");
        assertTrue(opts.getMapList("options.pull.values.crushing.impacts").toString().contains("mana_cost"),
                "the crushing grip pays extra mana");
    }

    private static String impactStat(YamlConfiguration root, String listPath, int index) {
        java.util.List<java.util.Map<?, ?>> impacts = root.getMapList(listPath);
        assertTrue(impacts.size() > index, "missing impact at " + listPath);
        Object stat = impacts.get(index).get("stat");
        return stat == null ? null : stat.toString();
    }

    // ================================================================
    // Three ordered stages, one shared visual library
    // ================================================================

    @Test
    void stagesAreNamedAndOrderedGloamingConvergenceEventide() throws IOException {
        String source = sourceOf(SOURCE);
        int gather = source.indexOf("Stage 1 - Gloaming");
        int converge = source.indexOf("Stage 2 - Convergence");
        int implode = source.indexOf("Stage 3 - Eventide");
        assertTrue(gather >= 0, "Gloaming stage named");
        assertTrue(converge > gather, "Convergence after Gloaming");
        assertTrue(implode > converge, "Eventide after Convergence");
    }

    @Test
    void sharedSpellVfxAndParticleCasterAreUsedAcrossStages() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("ElementPalette.of(Element.DARK)"), "shared DARK palette");
        assertTrue(source.contains("SpellVfx.orbit("), "gathering sphere / orbits");
        assertTrue(source.contains("SpellVfx.ring("), "ground rings");
        assertTrue(source.contains("SpellVfx.field("), "convergence dome");
        assertTrue(source.contains("SpellVfx.beam("), "inward tendrils");
        assertTrue(source.contains("SpellVfx.column("), "vertical structure");
        assertTrue(source.contains("SpellVfx.nova("), "implosion shell");
        assertTrue(source.contains("ParticleCaster.spawn"), "ParticleCaster used");
        assertTrue(source.contains("Utils.PORTAL"), "PORTAL alias used");
        assertTrue(source.contains("Utils.SQUID_INK"), "SQUID_INK alias used");
        assertTrue(source.contains("Utils.DRAGON_BREATH"), "DRAGON_BREATH alias used");
        assertTrue(source.contains("drawCastMotif("), "cast motif kept");
    }

    @Test
    void marksTheConvergencePointAndClearsIt() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("SpellMarks.mark("), "the convergence point is marked");
        assertTrue(source.contains("SpellMarks.clear("), "marks cleared on cleanup");
    }

    // ================================================================
    // Pull, crowd control and implosion damage
    // ================================================================

    @Test
    void pullAndImplosionUseTheSharedCombatPath() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("getNearbyLivingEntitiesSpherical("), "exact-radius target query");
        assertTrue(source.contains("setVelocity("), "inward pull and outward knockback move victims");
        assertTrue(source.contains("PotionEffectCompat.slowness()"), "movement restricted");
        assertTrue(source.contains("damageArea("), "burst damage through the shared path");
        assertTrue(source.contains("getBasePower()"), "power comes from the YAML");
        assertTrue(source.contains("pvpDamageCap"), "player damage cap applied");
        assertTrue(source.contains("SpellTargeting.isAlly("), "allies are spared");
        assertFalse(source.contains("target.damage("), "no raw damage bypassing SpellDamageUtil");
    }

    @Test
    void deathReclamationBehaviourIsGone() throws IOException {
        String source = sourceOf(SOURCE);
        assertFalse(source.contains("getLastDeathLocation"), "no death-site lookup");
        assertFalse(source.contains("p.teleport("), "no own teleport");
        assertFalse(source.contains("pullDrops("), "no drop reclamation");
        assertFalse(source.contains("ownedBy("), "no owned-drop filter");
        assertFalse(source.contains("DEATH_AT"), "no death timestamps");
        assertFalse(source.contains("no_death"), "no death-trail refusal messages");
        assertFalse(source.contains("wrong_world"), "no death-trail refusal messages");
        assertFalse(source.contains("chunk_unloaded"), "no death-trail refusal messages");
    }

    // ================================================================
    // Cleanup on quit / death / world change / disable
    // ================================================================

    @Test
    void scheduledAnomalyCleansUpOnQuitDeathWorldChangeAndDisable() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("void cancelTasks()"), "cancelTasks kept");
        assertTrue(source.contains("settle("), "one idempotent settle path");
        assertTrue(source.contains("onQuit(PlayerQuitEvent"), "quit cleanup");
        assertTrue(source.contains("onDeath(PlayerDeathEvent"), "death cleanup");
        assertTrue(source.contains("onWorldChange(PlayerChangedWorldEvent"), "world-change cleanup");
        assertTrue(source.contains("task.cancel()"), "the scheduled task is cancelled");
        assertTrue(source.contains("LIVE.remove("), "the live handle is dropped");
        assertTrue(source.contains("finish()"), "the runnable terminates itself");
    }

    // ================================================================
    // No persistent darkness, no environment change
    // ================================================================

    @Test
    void leavesNoPersistentDarknessOrEnvironmentChange() throws IOException {
        String source = sourceOf(SOURCE);
        YamlConfiguration yml = loadSpell();
        assertFalse(source.contains("DomainCastSpell"), "not a circle-9 domain");
        assertFalse(yml.contains("domain"), "no domain config");
        assertFalse(source.contains("setBlock"), "places no blocks");
        assertFalse(source.contains("TemporaryTerrain"), "owns no terrain");
        assertFalse(source.contains("setTime"), "changes no world time");
        assertFalse(source.contains("SustainEffect"), "no sustained field");
        assertFalse(source.contains("PotionEffectType.DARKNESS"), "no persistent darkness effect");
    }

    // ================================================================
    // No raw particles / NMS / hardcoded strings
    // ================================================================

    @Test
    void noRawParticleNoNmsNoHardcodedStrings() throws IOException {
        String source = sourceOf(SOURCE);
        assertFalse(source.contains("org.bukkit.Particle"), "no raw org.bukkit.Particle import");
        assertFalse(source.contains("Particle."), "no raw Particle constant; use Utils aliases");
        assertFalse(source.contains("spawnParticle"), "no raw world.spawnParticle; use ParticleCaster");
        assertFalse(source.contains("new Particle.DustOptions"), "no hand-built dust; use ElementPalette");
        assertFalse(source.contains("net.minecraft"), "no NMS");
        assertFalse(source.contains("org.bukkit.craftbukkit"), "no NMS");
        assertFalse(source.contains("Color.fromRGB"), "no hardcoded colours; use ElementPalette");
        assertTrue(source.contains("lang().get(\"spells.soulreclamation."), "lang keys used");
    }

    @Test
    void circleEightSpellbookRequirementKept() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("extends AttackSpell"), "offensive spell base");
        assertTrue(source.contains("new NumberStatRequirement<>(\"circleLevel\", 8)"),
                "circle-8 spellbook requirement");
    }

    // ================================================================
    // Helpers
    // ================================================================

    private static YamlConfiguration loadSpell() throws IOException {
        return loadResource("/spells/soul_reclamation.yml");
    }

    private static YamlConfiguration loadOptions() throws IOException {
        return loadResource("/spells/soul_reclamation_options.yml");
    }

    private static YamlConfiguration loadResource(String path) throws IOException {
        try (InputStream in = SoulReclamationCircle8VfxTest.class.getResourceAsStream(path)) {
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
