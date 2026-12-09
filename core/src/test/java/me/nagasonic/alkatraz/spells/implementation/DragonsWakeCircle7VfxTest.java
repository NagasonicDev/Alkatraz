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
 * Task 3 (seventh-circle revamp): Dragon's Wake launches two piercing homing dragons, keeps
 * its PvP cap, raises power to 12.0, and steers at constant speed toward nearby enemies.
 */
class DragonsWakeCircle7VfxTest {


    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.dragonswake.book_name",
            "spells.dragonswake.lore1",
            "spells.dragonswake.name",
            "spells.dragonswake.description"
    );















    @Test
    void preservedSpellYamlKeys() throws IOException {
        YamlConfiguration yml = load("dragons_wake");
        assertEquals("dragons_wake", yml.getString("id"));
        assertEquals("SLRLR", yml.getString("code"));
        assertEquals("FIRE", yml.getString("element"));
        assertEquals("BURST", yml.getString("role"));
        assertEquals(7, yml.getInt("level"));
        assertEquals(7, yml.getInt("required_circle"));
        assertEquals(144, yml.getInt("required_focus"));
        assertEquals(240, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals(12.0, yml.getDouble("power"));
        assertEquals(2, yml.getInt("hit_count"));
        assertEquals("DRAGON_BREATH", yml.getString("gui_item"));
        assertFalse(yml.isSet("circle"), "no bare circle key");
    }

    @Test
    void preservedPvpCapOption() throws IOException {
        YamlConfiguration options = load("dragons_wake_options");
        assertEquals(4.0, options.getDouble("pvp_damage_cap"));
    }

    @Test
    void everyUserStringUsesAnExistingLangKey() throws IOException {
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
    }

    @Test
    void elementFireAndCircle7Spellbook() {
        assertNotNull(ElementPalette.of(Element.FIRE));
    }

    @Test
    void steerKeepsConstantSpeedAndLimitedTurn() {
        Vector velocity = new Vector(1.0, 0, 0);
        Vector turned = DragonsWake.steer(velocity, new Vector(0, 10.0, 0), 1.0, 0.12);
        assertEquals(1.0, turned.length(), 1e-6, "speed stays constant");
        double dot = turned.clone().normalize().dot(new Vector(1.0, 0, 0));
        assertTrue(dot >= Math.cos(0.12) - 1e-6,
                "turn per tick is capped, dot=" + dot);
        assertTrue(turned.getY() > 0.0, "turns toward the target");
    }

    @Test
    void steerSnapsWhenTargetIsWithinOneTurn() {
        Vector desired = new Vector(1.0, 0.04, 0).normalize();
        Vector turned = DragonsWake.steer(new Vector(1.0, 0, 0), desired.clone().multiply(5.0), 2.0, 0.12);
        assertEquals(2.0, turned.length(), 1e-6, "speed stays constant");
        double dot = turned.clone().normalize().dot(desired);
        assertTrue(dot > 0.999999, "aligned with the target, dot=" + dot);
    }

    @Test
    void steerIgnoresZeroLengthTarget() {
        Vector turned = DragonsWake.steer(new Vector(0, 0, 2.0), new Vector(0, 0, 0), 1.0, 0.12);
        assertEquals(new Vector(0, 0, 2.0), turned, "no target direction keeps the current velocity");
    }

    @Test
    void hitRadiusCatchesPassThroughButNotNearMiss() {
        assertTrue(DragonsWake.withinRadius(new Vector(0, 0, 0), new Vector(0, 3.0, 0), 3.0));
        assertFalse(DragonsWake.withinRadius(new Vector(0, 0, 0), new Vector(0, 3.5, 0), 3.0));
    }

    @Test
    void dragonPointsRiseWithPitchedAimAndSpanTheWidth() {
        Vector dir = new Vector(0, 1, 1).normalize();
        List<DragonsWake.DragonPoint> points = DragonsWake.dragonPoints(new Vector(0, 0, 0), dir, 10.0, 6.0, 0);
        assertFalse(points.isEmpty());
        double maxY = points.stream().mapToDouble(p -> p.position().getY()).max().orElse(0.0);
        double minX = points.stream().mapToDouble(p -> p.position().getX()).min().orElse(0.0);
        double maxX = points.stream().mapToDouble(p -> p.position().getX()).max().orElse(0.0);
        assertTrue(maxY > 5.0, "dragon climbs with the aim, maxY=" + maxY);
        assertTrue(maxX - minX >= 5.4, "wings span the lane width, span=" + (maxX - minX));
        assertTrue(points.stream().anyMatch(p -> p.kind() == 3), "breath points ahead of the snout");
        assertTrue(points.stream().anyMatch(p -> p.kind() == 1), "accent wing points");
    }

    @Test
    void dragonPointsHandleStraightUpAim() {
        List<DragonsWake.DragonPoint> points = DragonsWake.dragonPoints(
                new Vector(0, 0, 0), new Vector(0, 1, 0), 10.0, 6.0, 0);
        assertFalse(points.isEmpty());
        assertTrue(points.stream().allMatch(p -> Double.isFinite(p.position().getX())
                && Double.isFinite(p.position().getY()) && Double.isFinite(p.position().getZ())));
        double minX = points.stream().mapToDouble(p -> p.position().getX()).min().orElse(0.0);
        double maxX = points.stream().mapToDouble(p -> p.position().getX()).max().orElse(0.0);
        assertTrue(maxX - minX > 1.0, "wings still spread when aiming straight up");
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
        InputStream in = DragonsWakeCircle7VfxTest.class.getResourceAsStream(path);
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
