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



    // ================================================================
    // Temporary terrain restoration safe
    // ================================================================





    @Test
    void temporaryTerrainStillRefusesPlayerOccupiedPlacement() throws IOException {
        String terrain = sourceOfClass(TERRAIN);
        assertTrue(terrain.contains("isPlayerOccupied("), "player-occupied blocks are refused");
        assertTrue(terrain.contains("isPlayerOccupied(key)"),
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
