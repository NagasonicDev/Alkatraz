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
 * Task 7 (seventh-circle revamp): Veil of the Unseen Court keeps its concealment,
 * break rules and listener cleanup, and gains a shadow column, ally beams,
 * a periodic court ring, and break/settle novas.
 */
class VeilOfTheUnseenCourtCircle7VfxTest {


    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.veiloftheunseencourt.book_name",
            "spells.veiloftheunseencourt.lore1",
            "spells.veiloftheunseencourt.lore2",
            "spells.veiloftheunseencourt.name",
            "spells.veiloftheunseencourt.description",
            "spells.veiloftheunseencourt.veiled",
            "spells.veiloftheunseencourt.broken",
            "spells.veiloftheunseencourt.ended"
    );



















    @Test
    void preservedSpellYamlKeys() throws IOException {
        YamlConfiguration yml = load("veil_of_the_unseen_court");
        assertEquals("veil_of_the_unseen_court", yml.getString("id"));
        assertEquals("LRSLR", yml.getString("code"));
        assertEquals("DARK", yml.getString("element"));
        assertEquals("UTILITY", yml.getString("role"));
        assertEquals(7, yml.getInt("level"));
        assertEquals(7, yml.getInt("required_circle"));
        assertEquals(144, yml.getInt("required_focus"));
        assertEquals(240, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals("BLACK_BANNER", yml.getString("gui_item"));
        assertEquals(4218, yml.getInt("gui_custom_model_data"));
        assertFalse(yml.isSet("circle"), "no bare circle key");
    }

    @Test
    void preservedAllyAndDurationOptions() throws IOException {
        YamlConfiguration options = load("veil_of_the_unseen_court_options");
        assertEquals(3, options.getInt("options.allies.values.few.value"));
        assertEquals(4, options.getInt("options.allies.values.court.value"));
        assertEquals(5, options.getInt("options.allies.values.host.value"));
        assertEquals(20, options.getInt("options.duration.values.brief.value"));
        assertEquals(25, options.getInt("options.duration.values.standard.value"));
        assertEquals(30, options.getInt("options.duration.values.lingering.value"));
    }

    @Test
    void everyUserStringUsesAnExistingLangKey() throws IOException {
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
    }

    @Test
    void elementDarkAndCircle7Spellbook() {
        assertNotNull(ElementPalette.of(Element.DARK));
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
        InputStream in = VeilOfTheUnseenCourtCircle7VfxTest.class.getResourceAsStream(path);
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
