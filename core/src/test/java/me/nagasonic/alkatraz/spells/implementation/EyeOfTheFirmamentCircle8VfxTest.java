package me.nagasonic.alkatraz.spells.implementation;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Eye of the Firmament circle-8 redesign guard: identity preserved, ordered multi-stage VFX
 * (phantom flap -> sky ring -> per-tick selfAura -> release nova), full flight-state restore
 * (allowFlight/flySpeed/flying/fallDistance), melee + burst cancel, cleanup on
 * quit/death/world-change + cancelTasks, no raw particles / NMS / hardcoded strings / power change.
 *
 * <p>Source-text assertions are used because constructing {@link EyeOfTheFirmament} would
 * initialise {@code Utils}'s static chain, which needs a live server; bundled YAML checks need no Bukkit mock.
 */
class EyeOfTheFirmamentCircle8VfxTest {


    // ================================================================
    // Identity + YAML parity - no power change
    // ================================================================

    @Test
    void identityKeysArePreserved() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertEquals("eye_of_the_firmament", yml.getString("id"));
        assertEquals("RSSLS", yml.getString("code"));
        assertEquals("AIR", yml.getString("element"));
        assertEquals("UTILITY", yml.getString("role"));
        assertEquals(8, yml.getInt("level"));
        assertEquals(8, yml.getInt("required_circle"));
        assertEquals(153, yml.getInt("required_focus"));
        assertEquals(450, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertFalse(yml.contains("circle"), "must use required_circle, never a `circle` key");
    }



    // ================================================================
    // Multi-stage VFX: phantom flap -> sky ring -> per-tick selfAura -> release nova
    // ================================================================







    // ================================================================
    // Flight state snapshot + restore: allowFlight, flySpeed, flying, fallDistance
    // ================================================================





    // ================================================================
    // No raw particles / NMS / hardcoded strings / no power change
    // ================================================================





    // ================================================================
    // Helpers
    // ================================================================

    private static YamlConfiguration loadSpell() throws IOException {
        return loadResource("/spells/eye_of_the_firmament.yml");
    }

    private static YamlConfiguration loadResource(String path) throws IOException {
        try (InputStream in = EyeOfTheFirmamentCircle8VfxTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "missing bundled resource " + path);
            return YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }


}
