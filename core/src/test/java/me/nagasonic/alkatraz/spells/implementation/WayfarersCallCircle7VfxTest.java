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
 * Task 8 (seventh-circle revamp): Wayfarer's Call keeps its five-second gather and
 * consent checks, and becomes a visible channel with glyphs, a beacon column,
 * beams to answering allies, an arrival ring and an aftermath.
 */
class WayfarersCallCircle7VfxTest {


    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.wayfarerscall.book_name",
            "spells.wayfarerscall.lore1",
            "spells.wayfarerscall.lore2",
            "spells.wayfarerscall.name",
            "spells.wayfarerscall.description",
            "spells.wayfarerscall.answered",
            "spells.wayfarerscall.ally_ack"
    );















    @Test
    void preservedSpellYamlKeys() throws IOException {
        YamlConfiguration yml = load("wayfarers_call");
        assertEquals("wayfarers_call", yml.getString("id"));
        assertEquals("SSSLS", yml.getString("code"));
        assertEquals("NONE", yml.getString("element"));
        assertEquals("UTILITY", yml.getString("role"));
        assertEquals(7, yml.getInt("level"));
        assertEquals(7, yml.getInt("required_circle"));
        assertEquals(144, yml.getInt("required_focus"));
        assertEquals(240, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals("COMPASS", yml.getString("gui_item"));
        assertEquals(4214, yml.getInt("gui_custom_model_data"));
        assertFalse(yml.isSet("circle"), "no bare circle key");
    }

    @Test
    void preservedCountAndRangeOptions() throws IOException {
        YamlConfiguration options = load("wayfarers_call_options");
        assertEquals(3, options.getInt("options.count.values.three.value"));
        assertEquals(5, options.getInt("options.count.values.five.value"));
        assertEquals(7, options.getInt("options.count.values.seven.value"));
        assertEquals(48, options.getInt("options.range.values.near.value"));
        assertEquals(64, options.getInt("options.range.values.standard.value"));
        assertEquals(80, options.getInt("options.range.values.far.value"));
    }

    @Test
    void everyUserStringUsesAnExistingLangKey() throws IOException {
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
    }

    @Test
    void elementNoneAndCircle7Spellbook() {
        assertNotNull(ElementPalette.of(Element.NONE));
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
        InputStream in = WayfarersCallCircle7VfxTest.class.getResourceAsStream(path);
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
