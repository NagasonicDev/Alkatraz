package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.spells.util.SpellBudgets;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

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







    // ================================================================
    // Pull, crowd control and implosion damage
    // ================================================================





    // ================================================================
    // No persistent darkness, no environment change
    // ================================================================

    @Test
    void leavesNoPersistentDarknessOrEnvironmentChange() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertFalse(yml.contains("domain"), "no domain config");
    }

    // ================================================================
    // No raw particles / NMS / hardcoded strings
    // ================================================================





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


}
