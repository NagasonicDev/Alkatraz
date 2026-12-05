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
 * Task 4 (seventh-circle revamp): Leviathan's Passage keeps its boat, duration, passengers
 * and cleanup, and gains a spawn splash, boarding links, a second wake ring and a settle nova.
 */
class LeviathansPassageCircle7VfxTest {

    private static final Pattern RAW_PARTICLE = Pattern.compile("Particle\\.(?!DustOptions\\b)[A-Z_]");

    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.leviathanspassage.book_name",
            "spells.leviathanspassage.lore1",
            "spells.leviathanspassage.lore2",
            "spells.leviathanspassage.name",
            "spells.leviathanspassage.description",
            "spells.leviathanspassage.summoned"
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
    void spawnDrawsSplashAndBoardingLinks() {
        String body = body("public void castAction");
        assertTrue(body.contains("SpellVfx.column"), "spawn water column");
        assertTrue(body.contains("SpellVfx.nova"), "spawn splash nova");
        assertTrue(body.contains("SpellVfx.beam"), "beam to each boarding ally");
    }

    @Test
    void perTickBodyDrawsASecondWakeRing() {
        String body = body("private void drawBody");
        assertTrue(body.contains("getVelocity"), "wake uses the boat's direction");
        assertTrue(body.contains("SpellVfx.ring"), "wake rings through SpellVfx.ring");
        assertTrue(body.contains("add(0, 0.15, 0)") || body.contains("add(0, 0.2, 0)"),
                "second ring sits behind the boat");
    }

    @Test
    void settleDrawsNovaBeforeRemovingTheBoat() {
        String body = body("private static void removeMount");
        int nova = body.indexOf("SpellVfx.nova");
        int remove = body.indexOf("entity.remove()");
        assertTrue(nova >= 0, "settle nova present");
        assertTrue(remove > nova, "nova drawn before the boat is removed");
    }

    @Test
    void cleanupPathsStillPresent() {
        String code = code();
        assertTrue(code.contains("removeMount"), "removeMount helper");
        assertTrue(code.contains("stopAll"), "stopAll override");
        assertTrue(code.contains("sweepTagged"), "tagged entity sweep");
        assertTrue(code.contains("onQuit(PlayerQuitEvent"), "quit cleanup");
        assertTrue(code.contains("onDeath(PlayerDeathEvent"), "death cleanup");
        assertTrue(code.contains("onWorldChange(PlayerChangedWorldEvent"), "world-change cleanup");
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
        String code = code();
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
        Pattern read = Pattern.compile("lang\\(\\)\\.get\\(\"([^\"]+)\"");
        java.util.regex.Matcher m = read.matcher(code);
        while (m.find()) {
            String key = m.group(1);
            assertTrue(key.startsWith("spells.leviathanspassage."), "lang key " + key + " not a leviathanspassage key");
            assertTrue(resolve(lang, key) != null, key + " read by spell missing from english.lang");
        }
    }

    @Test
    void elementWaterAndCircle7Spellbook() {
        String code = code();
        assertTrue(code.contains("ElementPalette.of(Element.WATER)"), "Element.WATER");
        assertTrue(code.contains("new NumberStatRequirement<>(\"circleLevel\", 7)"), "circle 7 spellbook requirement");
        assertNotNull(ElementPalette.of(Element.WATER));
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
        Path source = sourceOf("LeviathansPassage");
        assertNotNull(source, "LeviathansPassage.java source must be reachable");
        try {
            return stripComments(Files.readString(source, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError("LeviathansPassage.java found at " + source + " but not readable", e);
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
