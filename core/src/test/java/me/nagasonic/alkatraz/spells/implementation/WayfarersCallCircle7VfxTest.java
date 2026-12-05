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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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

    private static final Pattern RAW_PARTICLE = Pattern.compile("Particle\\.(?!DustOptions\\b)[A-Z_]");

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
    void explicitCastCircleAndAftermath() {
        String code = code();
        assertTrue(code.contains("CastCircle.start(this, caster, e)"),
                "cast-phase animation delegates to the shared CastCircle");
        assertTrue(code.contains("drawCastMotif"), "per-spell cast motif stage present");
        assertTrue(code.contains("drawAftermath"), "settle stage present");
    }

    @Test
    void channelDrawsGlyphsColumnAndBeams() {
        String body = body("public void run()");
        assertTrue(body.contains("SpellVfx.channelGlyphs"), "channel glyphs while waiting");
        assertTrue(body.contains("SpellVfx.column"), "beacon column while waiting");
        assertTrue(body.contains("SpellVfx.beam"), "beam to each current ally");
        assertTrue(body.contains("SpellTargeting.consenting"), "ally list is recomputed each channel pulse");
    }

    @Test
    void channelRepeatsUntilTheGatherTickAndStopsWhenCasterIsGone() {
        String body = body("public void run()");
        assertTrue(body.contains("GATHER_TICKS"), "channel is bounded by the gather tick");
        assertTrue(body.contains("p.isOnline()") && body.contains("p.isDead()"),
                "channel stops when the caster logs out or dies");
        assertTrue(body.contains("gather("), "payload still gathers at the end");
    }

    @Test
    void gatherDrawsArrivalRingAndNova() {
        String body = body("private void gather");
        assertTrue(body.contains("SpellVfx.ring"), "arrival ring");
        assertTrue(body.contains("SpellVfx.nova"), "gather nova");
    }

    @Test
    void cleanupStillCancelsPendingGathers() {
        String code = code();
        assertTrue(code.contains("cancelGather"), "cancel helper");
        assertTrue(code.contains("cancelTasks"), "task cleanup");
        assertTrue(code.contains("GATHERS.clear()"), "map cleared on cleanup");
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
        String code = code();
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
        Pattern read = Pattern.compile("lang\\(\\)\\.get\\(\"([^\"]+)\"");
        Matcher m = read.matcher(code);
        while (m.find()) {
            String key = m.group(1);
            assertTrue(key.startsWith("spells.wayfarerscall."), "lang key " + key + " not a wayfarerscall key");
            assertTrue(resolve(lang, key) != null, key + " read by spell missing from english.lang");
        }
    }

    @Test
    void elementNoneAndCircle7Spellbook() {
        String code = code();
        assertTrue(code.contains("ElementPalette.of(Element.NONE)"), "Element.NONE");
        assertTrue(code.contains("new NumberStatRequirement<>(\"circleLevel\", 7)"), "circle 7 spellbook requirement");
        assertNotNull(ElementPalette.of(Element.NONE));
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
        Path source = sourceOf("WayfarersCall");
        assertNotNull(source, "WayfarersCall.java source must be reachable");
        try {
            return stripComments(Files.readString(source, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError("WayfarersCall.java found at " + source + " but not readable", e);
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
