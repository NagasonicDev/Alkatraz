package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Task 8 (eighth-circle redesign), second pass: Worldtree Beacon rides the shared presentation
 * policy (CastCircle + drawCastMotif + drawAftermath) and grows a real radiating tree
 * (sapling -> trunk/branches/canopy -> per-second growth + healing rain + per-healed-player
 * auras -> settle), while preserving every spell key, lang key, heal/absorption number,
 * cleanup guarantee and "no damage".
 *
 * <p>The old repeated "Worldtree" mark label is gone: the tree itself and the per-player
 * healing aura are the feedback now.
 *
 * <p>Source assertions strip comments first, in the FireVfxMigrationTest style. No Bukkit
 * mock is needed: source is read from disk, YAML from bundled resources.
 */
class WorldtreeBeaconCircle8VfxTest {

    /** A raw Particle.X where X is not DustOptions. */

    /** Every language key WorldtreeBeacon reads; all must ship in english.lang. */
    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.worldtreebeacon.book_name",
            "spells.worldtreebeacon.lore1",
            "spells.worldtreebeacon.name",
            "spells.worldtreebeacon.description",
            "spells.worldtreebeacon.aided_by",
            "spells.worldtreebeacon.expired",
            "spells.worldtreebeacon.planted"
    );

    // ================================================================
    // Shared presentation policy + VFX libraries
    // ================================================================



    // ================================================================
    // Multi-stage order: sapling -> canopy -> per-second heart -> settle
    // ================================================================

















    // ================================================================
    // Center self + allies + per-second heal + absorption restore
    // ================================================================





    // ================================================================
    // Config-driven stats (no power change)
    // ================================================================



    // ================================================================
    // No SustainEffect, no damage, no raw particles, no NMS, no hardcoded strings
    // ================================================================









    @Test
    void everyUserStringUsesAnExistingLangKey() throws IOException {
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
    }

    // ================================================================
    // Preserved YAML keys + options
    // ================================================================

    @Test
    void preservedSpellYamlKeys() throws IOException {
        YamlConfiguration yml = load("worldtree_beacon");
        assertEquals("worldtree_beacon", yml.getString("id"));
        assertEquals("RSSSS", yml.getString("code"));
        assertEquals("LIGHT", yml.getString("element"));
        assertEquals("SUSTAIN", yml.getString("role"));
        assertEquals(8, yml.getInt("level"));
        assertEquals(8, yml.getInt("required_circle"));
        assertEquals(153, yml.getInt("required_focus"));
        assertEquals(90, yml.getInt("cooldown"));
        assertEquals(2.75, yml.getDouble("cast_time"));
        assertEquals(450, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals("YELLOW", yml.getString("mastery_bar_color"));
        assertEquals("OAK_SAPLING", yml.getString("gui_item"));
        assertEquals(4224, yml.getInt("gui_custom_model_data"));
        assertEquals(1.0, yml.getDouble("heal_per_second"));
        assertEquals(4.0, yml.getDouble("absorption"));
        assertEquals("BLOCK_AMETHYST_BLOCK_CHIME", yml.getString("prepare_sound"));
        assertEquals(0.6, yml.getDouble("prepare_sound_volume"));
        assertEquals(1.2, yml.getDouble("prepare_sound_pitch"));
        assertEquals("BLOCK_BEACON_ACTIVATE", yml.getString("cast_sound"));
        assertEquals(0.8, yml.getDouble("cast_sound_volume"));
        assertEquals(1.2, yml.getDouble("cast_sound_pitch"));
        assertFalse(yml.isSet("circle"), "no bare circle key; required_circle: 8 is the requirement");
    }

    @Test
    void preservedRadiusAndDurationOptions() throws IOException {
        YamlConfiguration options = load("worldtree_beacon_options");
        // radius 16/20/24, default 20
        assertEquals(16, options.getInt("options.radius.values.small.value"));
        assertEquals(20, options.getInt("options.radius.values.standard.value"));
        assertEquals(24, options.getInt("options.radius.values.great.value"));
        assertEquals(1, options.getInt("options.radius.default_index"));
        assertTrue(options.saveToString().contains("beacon_radius"), "radius drives beacon_radius");
        // duration 14/18/22, default 18
        assertEquals(14, options.getInt("options.duration.values.brief.value"));
        assertEquals(18, options.getInt("options.duration.values.standard.value"));
        assertEquals(22, options.getInt("options.duration.values.lasting.value"));
        assertEquals(1, options.getInt("options.duration.default_index"));
        assertTrue(options.saveToString().contains("beacon_duration"), "duration drives beacon_duration");
    }

    @Test
    void elementLightAndCircle8Spellbook() {
        assertNotNull(ElementPalette.of(Element.LIGHT));
    }

    // ================================================================
    // Source access (FireVfxMigrationTest style)
    // ================================================================







    private static YamlConfiguration load(String id) throws IOException {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(resource("/spells/" + id + ".yml"), StandardCharsets.UTF_8));
    }

    private static String readResource(String path) throws IOException {
        InputStream in = resource(path);
        try (in) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static InputStream resource(String path) {
        InputStream in = WorldtreeBeaconCircle8VfxTest.class.getResourceAsStream(path);
        assertNotNull(in, "missing bundled resource " + path);
        return in;
    }

    /** Mirrors LangManager.loadFromReader: trim, skip blank/'#', split on first '='. */
    private static String resolve(String lang, String key) {
        for (String line : lang.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            int eq = trimmed.indexOf('=');
            if (eq <= 0) continue;
            if (trimmed.substring(0, eq).trim().equals(key)) {
                String value = trimmed.substring(eq + 1).trim();
                return value.isEmpty() || value.equals(key) ? null : value;
            }
        }
        return null;
    }

    /** Strips comments so a class documenting removed literals cannot fail its own grep. */

}
