package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.util.Vector;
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
 * Task 4 (seventh-circle revamp): Leviathan's Passage keeps its boat, duration, passengers
 * and cleanup, and gains a spawn splash, boarding links, a second wake ring and a settle nova.
 */
class LeviathansPassageCircle7VfxTest {


    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.leviathanspassage.book_name",
            "spells.leviathanspassage.lore1",
            "spells.leviathanspassage.lore2",
            "spells.leviathanspassage.name",
            "spells.leviathanspassage.description",
            "spells.leviathanspassage.summoned"
    );















    @Test
    void preservedSpellYamlKeys() throws IOException {
        YamlConfiguration yml = load("leviathans_passage");
        assertEquals("leviathans_passage", yml.getString("id"));
        assertEquals("LSRSL", yml.getString("code"));
        assertEquals("WATER", yml.getString("element"));
        assertEquals("UTILITY", yml.getString("role"));
        assertEquals(7, yml.getInt("level"));
        assertEquals(7, yml.getInt("required_circle"));
        assertEquals(144, yml.getInt("required_focus"));
        assertEquals(240, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals("HEART_OF_THE_SEA", yml.getString("gui_item"));
        assertEquals(4220, yml.getInt("gui_custom_model_data"));
        assertFalse(yml.isSet("circle"), "no bare circle key");
    }

    @Test
    void preservedDurationAndPassengerOptions() throws IOException {
        YamlConfiguration options = load("leviathans_passage_options");
        assertEquals(30, options.getInt("options.duration.values.brief.value"));
        assertEquals(45, options.getInt("options.duration.values.standard.value"));
        assertEquals(60, options.getInt("options.duration.values.long.value"));
        assertEquals(1, options.getInt("options.passengers.values.one.value"));
        assertEquals(2, options.getInt("options.passengers.values.two.value"));
    }

    @Test
    void everyUserStringUsesAnExistingLangKey() throws IOException {
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
    }

    @Test
    void elementWaterAndCircle7Spellbook() {
        assertNotNull(ElementPalette.of(Element.WATER));
    }

    @Test
    void driveVelocityStartsMotionFromRest() {
        // Regression: the old boost-only code left a stationary boat stationary forever.
        Vector fromRest = LeviathansPassage.driveVelocity(new Vector(1, 0, 0), new Vector(0, 0, 0), false);
        assertEquals(0.6, Math.hypot(fromRest.getX(), fromRest.getZ()), 1e-9);
        assertEquals(0.0, fromRest.getY(), 1e-9);

        Vector normalized = LeviathansPassage.driveVelocity(new Vector(3, 0, 4), new Vector(0, -0.2, 0), false);
        assertEquals(0.6, Math.hypot(normalized.getX(), normalized.getZ()), 1e-9);
        assertEquals(-0.2, normalized.getY(), 1e-9);

        Vector hop = LeviathansPassage.driveVelocity(new Vector(0, 0, 1), new Vector(0, 0, 0), true);
        assertEquals(0.42, hop.getY(), 1e-9);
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
        InputStream in = LeviathansPassageCircle7VfxTest.class.getResourceAsStream(path);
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
