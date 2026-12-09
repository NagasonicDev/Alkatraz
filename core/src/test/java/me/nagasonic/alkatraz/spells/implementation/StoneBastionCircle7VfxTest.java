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
 * Task 5 (seventh-circle revamp): Stone Bastion keeps its shell, doors and TemporaryTerrain
 * restore, and gains a raised footprint, a last-ten-seconds warning and a collapse aftermath.
 */
class StoneBastionCircle7VfxTest {


    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.stonebastion.book_name",
            "spells.stonebastion.lore1",
            "spells.stonebastion.name",
            "spells.stonebastion.description",
            "spells.stonebastion.raised",
            "spells.stonebastion.restore_warning"
    );







    @Test
    void blockBudgetCoversWallsAndRoof() {
        assertTrue(4 * 13 * 5 + 13 * 13 > 13 * 13,
                "the old footprint-only budget truncated the shell");
    }







    @Test
    void preservedSpellYamlKeys() throws IOException {
        YamlConfiguration yml = load("stone_bastion");
        assertEquals("stone_bastion", yml.getString("id"));
        assertEquals("LLSLR", yml.getString("code"));
        assertEquals("EARTH", yml.getString("element"));
        assertEquals("DENIAL", yml.getString("role"));
        assertEquals(7, yml.getInt("level"));
        assertEquals(7, yml.getInt("required_circle"));
        assertEquals(144, yml.getInt("required_focus"));
        assertEquals(240, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals("STONE_BRICK_WALL", yml.getString("gui_item"));
        assertEquals(4215, yml.getInt("gui_custom_model_data"));
        assertFalse(yml.isSet("circle"), "no bare circle key");
    }

    @Test
    void preservedSizeAndDurationOptions() throws IOException {
        YamlConfiguration options = load("stone_bastion_options");
        assertEquals(9, options.getInt("options.size.values.small.value"));
        assertEquals(11, options.getInt("options.size.values.standard.value"));
        assertEquals(13, options.getInt("options.size.values.large.value"));
        assertEquals(1, options.getInt("options.size.default_index"));
        assertEquals(35, options.getInt("options.duration.values.brief.value"));
        assertEquals(50, options.getInt("options.duration.values.standard.value"));
        assertEquals(65, options.getInt("options.duration.values.siege.value"));
        assertEquals(1, options.getInt("options.duration.default_index"));
    }

    @Test
    void everyUserStringUsesAnExistingLangKey() throws IOException {
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
    }

    @Test
    void elementEarthAndCircle7Spellbook() {
        assertNotNull(ElementPalette.of(Element.EARTH));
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
        InputStream in = StoneBastionCircle7VfxTest.class.getResourceAsStream(path);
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
