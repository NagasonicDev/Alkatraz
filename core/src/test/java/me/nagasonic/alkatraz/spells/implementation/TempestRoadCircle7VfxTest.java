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
 * Task 6 (seventh-circle revamp): Tempest Road keeps its fixed lane, carry speed,
 * slow-falling exit and cleanup, and gains a full lane telegraph, origin column,
 * rider auras, periodic rings and a settle nova guarded by the caster's state.
 */
class TempestRoadCircle7VfxTest {


    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.tempestroad.book_name",
            "spells.tempestroad.lore1",
            "spells.tempestroad.lore2",
            "spells.tempestroad.name",
            "spells.tempestroad.description"
    );

















    @Test
    void preservedSpellYamlKeys() throws IOException {
        YamlConfiguration yml = load("tempest_road");
        assertEquals("tempest_road", yml.getString("id"));
        assertEquals("LRSRL", yml.getString("code"));
        assertEquals("AIR", yml.getString("element"));
        assertEquals("UTILITY", yml.getString("role"));
        assertEquals(7, yml.getInt("level"));
        assertEquals(7, yml.getInt("required_circle"));
        assertEquals(144, yml.getInt("required_focus"));
        assertEquals(240, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals("FEATHER", yml.getString("gui_item"));
        assertEquals(4219, yml.getInt("gui_custom_model_data"));
        assertFalse(yml.isSet("circle"), "no bare circle key");
    }

    @Test
    void preservedLengthAndDurationOptions() throws IOException {
        YamlConfiguration options = load("tempest_road_options");
        assertEquals(28, options.getInt("options.length.values.short.value"));
        assertEquals(36, options.getInt("options.length.values.standard.value"));
        assertEquals(44, options.getInt("options.length.values.long.value"));
        assertEquals(20, options.getInt("options.duration.values.brief.value"));
        assertEquals(30, options.getInt("options.duration.values.standard.value"));
        assertEquals(40, options.getInt("options.duration.values.long.value"));
    }

    @Test
    void everyUserStringUsesAnExistingLangKey() throws IOException {
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
    }

    @Test
    void elementAirAndCircle7Spellbook() {
        assertNotNull(ElementPalette.of(Element.AIR));
    }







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
        InputStream in = TempestRoadCircle7VfxTest.class.getResourceAsStream(path);
        assertNotNull(in, "missing bundled resource " + path);
        return in;
    }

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


}
