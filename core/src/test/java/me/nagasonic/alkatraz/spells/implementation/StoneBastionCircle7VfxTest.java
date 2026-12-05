package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Task 5 (seventh-circle revamp): Stone Bastion keeps its shell, doors and TemporaryTerrain
 * restore, and gains a raised footprint, a last-ten-seconds warning and a collapse aftermath.
 */
class StoneBastionCircle7VfxTest {

    private static final Pattern RAW_PARTICLE = Pattern.compile("Particle\\.(?!DustOptions\\b)[A-Z_]");

    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.stonebastion.book_name",
            "spells.stonebastion.lore1",
            "spells.stonebastion.name",
            "spells.stonebastion.description",
            "spells.stonebastion.raised",
            "spells.stonebastion.restore_warning"
    );

    @Test
    void explicitCastCircleAndAftermath() {
        String code = code();
        assertTrue(code.contains("CastCircle.start(this, caster, e)"),
                "cast-phase animation delegates to the shared CastCircle");
        assertTrue(code.contains("drawCastMotif"), "per-spell cast motif stage present");
        assertTrue(code.contains("drawAftermath"), "settle stage present");
    }

    @Test
    void raiseDrawsCornerColumnsFootprintRingAndField() {
        String body = body("private void raise");
        assertTrue(body.contains("SpellVfx.column"), "corner columns");
        assertTrue(body.contains("SpellVfx.ring"), "footprint ring");
        assertTrue(body.contains("SpellVfx.field"), "refuge dome field");
    }

    @Test
    void lastTenSecondsWarnsAndCollapseDrawsNova() {
        String body = body("private void startSweep");
        assertTrue(body.contains("10_000") || body.contains("10000"), "last ten seconds");
        assertTrue(body.contains("restore_warning") || body.contains("warning"), "warning stage");
        String collapse = body("private void collapse");
        assertTrue(collapse.contains("SpellVfx.nova"), "collapse nova");
    }

    @Test
    void blockBudgetCoversWallsAndRoof() {
        String body = body("private void raise");
        assertTrue(body.contains("new TemporaryTerrain(p, 4 * edge * HEIGHT + edge * edge)"),
                "block budget must cover four walls and the roof, not just the footprint");
        assertTrue(4 * 13 * 5 + 13 * 13 > 13 * 13,
                "the old footprint-only budget truncated the shell");
    }

    @Test
    void temporaryTerrainSemanticsPreserved() {
        String code = code();
        assertTrue(code.contains("restoreWhenClear"), "deferred restore still used");
        assertTrue(code.contains("isDeferred"), "deferred check still used");
        assertTrue(code.contains("terrain().restore()"), "direct restore still used");
        assertTrue(code.contains("TemporaryTerrain"), "TemporaryTerrain still owns blocks");
        String cancel = body("public void cancelTasks");
        assertTrue(cancel.contains("live.clear()"), "cancelTasks drains live bastions");
    }

    @Test
    void noRawParticlesOrDirectSpawning() {
        String code = code();
        assertFalse(RAW_PARTICLE.matcher(code).find(), "no raw Particle constant");
        assertFalse(code.contains("spawnParticle"), "no raw world.spawnParticle");
    }

    @Test
    void noNmsOrSustainEffect() {
        String code = code();
        assertFalse(code.contains("net.minecraft."), "no net.minecraft.* in core");
        assertFalse(code.contains("org.bukkit.craftbukkit."), "no craftbukkit.* in core");
        assertFalse(code.contains("SustainEffect"), "no SustainEffect");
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
        String code = code();
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
        Pattern read = Pattern.compile("lang\\(\\)\\.get\\(\"([^\"]+)\"");
        java.util.regex.Matcher m = read.matcher(code);
        while (m.find()) {
            String key = m.group(1);
            assertTrue(key.startsWith("spells.stonebastion."), "lang key " + key + " not a stonebastion key");
            assertTrue(resolve(lang, key) != null, key + " read by spell missing from english.lang");
        }
    }

    @Test
    void elementEarthAndCircle7Spellbook() {
        String code = code();
        assertTrue(code.contains("ElementPalette.of(Element.EARTH)"), "Element.EARTH");
        assertTrue(code.contains("new NumberStatRequirement<>(\"circleLevel\", 7)"), "circle 7 spellbook requirement");
        assertNotNull(ElementPalette.of(Element.EARTH));
    }

    private static String body(String signature) {
        String code = code();
        int start = code.indexOf(signature);
        assertTrue(start >= 0, "missing " + signature);
        int open = code.indexOf('{', start);
        int depth = 0;
        for (int i = open; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c == '{') depth++;
            else if (c == '}') {
                depth--;
                if (depth == 0) return code.substring(open, i + 1);
            }
        }
        return code.substring(open);
    }

    private static String code() {
        Path source = sourceOf("StoneBastion");
        assertNotNull(source, "StoneBastion.java source must be reachable");
        try {
            return stripComments(Files.readString(source, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError("StoneBastion.java found at " + source + " but not readable", e);
        }
    }

    private static Path sourceOf(String className) {
        String relative = "src/main/java/me/nagasonic/alkatraz/spells/implementation/" + className + ".java";
        Path[] candidates = {
                Paths.get(relative),
                Paths.get("core").resolve(relative),
                Paths.get("..").resolve("core").resolve(relative),
        };
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) return candidate;
        }
        return null;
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

    private static String stripComments(String text) {
        StringBuilder out = new StringBuilder(text.length());
        boolean inBlock = false, inLine = false, inString = false, inChar = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            char next = (i + 1 < text.length()) ? text.charAt(i + 1) : '\0';
            if (inBlock) {
                if (c == '*' && next == '/') { inBlock = false; i++; }
                continue;
            }
            if (inLine) {
                if (c == '\n') { inLine = false; out.append(c); }
                continue;
            }
            if (inString) {
                out.append(c);
                if (c == '\\') { i++; if (i < text.length()) out.append(text.charAt(i)); }
                else if (c == '"') inString = false;
                continue;
            }
            if (inChar) {
                out.append(c);
                if (c == '\\') { i++; if (i < text.length()) out.append(text.charAt(i)); }
                else if (c == '\'') inChar = false;
                continue;
            }
            if (c == '/' && next == '*') { inBlock = true; i++; continue; }
            if (c == '/' && next == '/') { inLine = true; i++; continue; }
            if (c == '"') { inString = true; out.append(c); continue; }
            if (c == '\'') { inChar = true; out.append(c); continue; }
            out.append(c);
        }
        return out.toString();
    }
}
