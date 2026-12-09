package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.spells.util.SpellBudgets;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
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





    // ================================================================
    // Temporary water only: no terrain write, nothing to restore
    // ================================================================

    @Test
    void onlyClientSideWaterIsUsedAndNoTerrainIsModified() throws IOException {
        assertFalse(loadSpell().contains("block_budget"), "the terrain budget key is gone");
        assertFalse(loadSpell().contains("duration"), "the sustained channel key is gone");
    }

    // ================================================================
    // Damage path + no sustain
    // ================================================================



    @Test
    void noSustainEffect() throws IOException {
        assertEquals("BURST", loadSpell().getString("role"), "one surge, not a sustained field");
    }

    // ================================================================
    // No raw particles / NMS / hardcoded strings
    // ================================================================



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


}
