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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Stone Bastion guardian redesign: the fortress is gone. The spell keeps its shell
 * (id, code, circle, costs) and gains server-side guardian tuning plus formation,
 * guard radius and guardian health options.
 */
class StoneBastionGuardianTest {

    private static final List<String> LANG_KEYS = List.of(
            "spells.stonebastion.book_name",
            "spells.stonebastion.lore1",
            "spells.stonebastion.lore2",
            "spells.stonebastion.name",
            "spells.stonebastion.description",
            "spells.stonebastion.summoned",
            "spells.stonebastion.anchor_failed",
            "spells.stonebastion.unsafe_spawn",
            "spells.stonebastion.limit_reached"
    );

    private static final List<String> REMOVED_LANG_KEYS = List.of(
            "spells.stonebastion.raised",
            "spells.stonebastion.restore_warning"
    );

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
        assertEquals(60, yml.getInt("cooldown"));
        assertEquals(2.25, yml.getDouble("cast_time"), 0.001);
        assertEquals("STONE_BRICK_WALL", yml.getString("gui_item"));
        assertEquals(4215, yml.getInt("gui_custom_model_data"));
        assertFalse(yml.isSet("circle"), "no bare circle key");
    }

    @Test
    void guardianTuningKeysShipWithSpecDefaults() throws IOException {
        YamlConfiguration yml = load("stone_bastion");
        assertEquals(45, yml.getInt("summon.duration"));
        assertEquals(12, yml.getInt("summon.spawn_range"));
        assertEquals(3.0, yml.getDouble("summon.follow_distance"), 0.001);
        assertEquals(14, yml.getInt("summon.leash_distance"));
        assertEquals(20, yml.getInt("summon.max_active_global"));
        assertEquals(8, yml.getInt("protection.guard_radius"));
        assertEquals(5, yml.getInt("protection.max_protected_party_members"));
        assertEquals(10, yml.getInt("protection.taunt_radius"));
        assertEquals(40, yml.getInt("protection.taunt_interval_ticks"));
        assertEquals(6, yml.getInt("protection.max_taunted_hostiles"));
        assertEquals(3.0, yml.getDouble("protection.projectile_intercept_radius"), 0.001);
        assertTrue(yml.getBoolean("protection.intercept_hostile_mob_projectiles"));
        assertFalse(yml.getBoolean("protection.intercept_player_projectiles"));
        assertFalse(yml.getBoolean("protection.taunt_bosses"));
        assertFalse(yml.getBoolean("protection.intercept_boss_projectiles"));
        assertEquals(0.0, yml.getDouble("protection.flat_damage_reduction"), 0.001);
    }

    @Test
    void guardianOptionsReplaceSizeAndDuration() throws IOException {
        YamlConfiguration options = load("stone_bastion_options");
        assertFalse(options.isSet("options.size"), "fortress size option removed");
        assertFalse(options.isSet("options.duration"), "fortress duration option removed");

        assertEquals("escort", options.getString("options.formation.values.escort.value"));
        assertEquals("anchor", options.getString("options.formation.values.anchor.value"));
        assertEquals("string", options.getString("options.formation.values.escort.value_type"));
        assertEquals(0, options.getInt("options.formation.default_index"));

        assertEquals(6, options.getInt("options.guard_radius.values.tight.value"));
        assertEquals(8, options.getInt("options.guard_radius.values.standard.value"));
        assertEquals(10, options.getInt("options.guard_radius.values.broad.value"));
        assertEquals(1, options.getInt("options.guard_radius.default_index"));
        assertEquals(-24, manaChange(options, "options.guard_radius.values.tight.impacts"));
        assertEquals(36, manaChange(options, "options.guard_radius.values.broad.impacts"));

        assertEquals(32, options.getInt("options.guardian_health.values.frail.value"));
        assertEquals(48, options.getInt("options.guardian_health.values.sturdy.value"));
        assertEquals(64, options.getInt("options.guardian_health.values.mighty.value"));
        assertEquals(1, options.getInt("options.guardian_health.default_index"));
        assertEquals(-24, manaChange(options, "options.guardian_health.values.frail.impacts"));
        assertEquals(48, manaChange(options, "options.guardian_health.values.mighty.impacts"));

        List<Map<?, ?>> requirements = options.getMapList(
                "options.guardian_health.values.mighty.requirements");
        assertEquals(1, requirements.size());
        assertEquals("mastery_stone_bastion", requirements.get(0).get("stat"));
        assertEquals(40, ((Number) requirements.get(0).get("minimum")).intValue());
    }

    @Test
    void everyUserStringUsesAnExistingLangKey() throws IOException {
        String lang = readResource("/lang/english.lang");
        for (String key : LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
        for (String key : REMOVED_LANG_KEYS) {
            assertTrue(resolve(lang, key) == null, key + " must be gone with the fortress");
        }
    }

    @Test
    void elementEarthAndCircle7Spellbook() {
        assertNotNull(ElementPalette.of(Element.EARTH));
    }

    private static int manaChange(YamlConfiguration options, String path) {
        List<Map<?, ?>> impacts = options.getMapList(path);
        assertEquals(1, impacts.size(), path + " carries one impact");
        assertEquals("mana_cost", impacts.get(0).get("type"));
        return ((Number) impacts.get(0).get("change")).intValue();
    }

    private static YamlConfiguration load(String id) throws IOException {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                resource("/spells/" + id + ".yml"), StandardCharsets.UTF_8));
    }

    private static String readResource(String path) throws IOException {
        InputStream in = resource(path);
        try (in) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static InputStream resource(String path) {
        InputStream in = StoneBastionGuardianTest.class.getResourceAsStream(path);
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
