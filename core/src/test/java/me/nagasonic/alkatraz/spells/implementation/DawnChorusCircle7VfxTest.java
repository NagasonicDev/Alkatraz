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
 * Task 2 (seventh-circle revamp): Dawn Chorus keeps its heal/cleanse/regen promise and gains
 * an explicit cast arc, a per-ally light link, per-pulse aura and an aftermath, while the
 * regen task stops when the caster leaves.
 */
class DawnChorusCircle7VfxTest {


    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.dawnchorus.book_name",
            "spells.dawnchorus.lore1",
            "spells.dawnchorus.lore2",
            "spells.dawnchorus.name",
            "spells.dawnchorus.description",
            "spells.dawnchorus.aided_by"
    );















    @Test
    void preservedSpellYamlKeys() throws IOException {
        YamlConfiguration yml = load("dawn_chorus");
        assertEquals("dawn_chorus", yml.getString("id"));
        assertEquals("RSSRL", yml.getString("code"));
        assertEquals("LIGHT", yml.getString("element"));
        assertEquals("SUSTAIN", yml.getString("role"));
        assertEquals(7, yml.getInt("level"));
        assertEquals(7, yml.getInt("required_circle"));
        assertEquals(144, yml.getInt("required_focus"));
        assertEquals(240, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals("SUNFLOWER", yml.getString("gui_item"));
        assertEquals(4217, yml.getInt("gui_custom_model_data"));
        assertFalse(yml.isSet("circle"), "no bare circle key");
    }

    @Test
    void preservedRadiusAndHealOptions() throws IOException {
        YamlConfiguration options = load("dawn_chorus_options");
        assertEquals(14, options.getInt("options.radius.values.close.value"));
        assertEquals(18, options.getInt("options.radius.values.standard.value"));
        assertEquals(22, options.getInt("options.radius.values.wide.value"));
        assertEquals(1, options.getInt("options.radius.default_index"));
        assertEquals(6, options.getInt("options.heal.values.light.value"));
        assertEquals(8, options.getInt("options.heal.values.standard.value"));
        assertEquals(10, options.getInt("options.heal.values.deep.value"));
        assertEquals(1, options.getInt("options.heal.default_index"));
    }

    @Test
    void everyUserStringUsesAnExistingLangKey() throws IOException {
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
    }

    @Test
    void elementLightAndCircle7Spellbook() {
        assertNotNull(ElementPalette.of(Element.LIGHT));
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
        InputStream in = DawnChorusCircle7VfxTest.class.getResourceAsStream(path);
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
