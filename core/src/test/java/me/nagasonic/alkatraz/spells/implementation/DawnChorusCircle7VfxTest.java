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
 * Task 2 (seventh-circle revamp): Dawn Chorus keeps its heal/cleanse/regen promise and gains
 * an explicit cast arc, a per-ally light link, per-pulse aura and an aftermath, while the
 * regen task stops when the caster leaves.
 */
class DawnChorusCircle7VfxTest {

    private static final Pattern RAW_PARTICLE = Pattern.compile("Particle\\.(?!DustOptions\\b)[A-Z_]");

    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.dawnchorus.book_name",
            "spells.dawnchorus.lore1",
            "spells.dawnchorus.lore2",
            "spells.dawnchorus.name",
            "spells.dawnchorus.description",
            "spells.dawnchorus.aided_by"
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
    void linksEveryHealedAllyAtCast() {
        String body = body("public void castAction");
        assertTrue(body.contains("SpellVfx.beam"), "a light link is drawn to each healed ally");
        assertTrue(body.contains("target != p") || body.contains("!target.equals(p)"),
                "caster link is skipped");
        assertTrue(body.contains("SpellVfx.ring"), "ally feet ring at cast");
    }

    @Test
    void regenPulseDrawsAuraAndHeals() {
        String body = body("public void castAction");
        assertTrue(body.contains("SpellVfx.selfAura"), "per-pulse aura on each healed target");
        assertTrue(body.contains("mend(living, 1.0)"), "one hit point per pulse preserved");
        assertTrue(body.contains("runTaskTimer(Alkatraz.getInstance(), REGEN_PERIOD, REGEN_PERIOD)"),
                "six-second regen task preserved");
    }

    @Test
    void regenTaskStopsWhenCasterLeaves() {
        String body = body("public void castAction");
        assertTrue(body.contains("p.isOnline()"), "offline caster stops the task");
        assertTrue(body.contains("p.isDead()"), "dead caster stops the task");
        assertTrue(body.contains("p.getWorld() != world"), "world change stops the task");
    }

    @Test
    void cancelTasksCancelsRegen() {
        String body = body("public void cancelTasks");
        assertTrue(body.contains("cancelRegen"), "cancelTasks drains every regen task");
        assertTrue(body.contains("REGEN"), "REGEN map is cleared");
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
        String code = code();
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
        Pattern read = Pattern.compile("lang\\(\\)\\.get\\(\"([^\"]+)\"");
        java.util.regex.Matcher m = read.matcher(code);
        while (m.find()) {
            String key = m.group(1);
            assertTrue(key.startsWith("spells.dawnchorus."), "lang key " + key + " not a dawnchorus key");
            assertTrue(resolve(lang, key) != null, key + " read by spell missing from english.lang");
        }
    }

    @Test
    void elementLightAndCircle7Spellbook() {
        String code = code();
        assertTrue(code.contains("ElementPalette.of(Element.LIGHT)"), "Element.LIGHT");
        assertTrue(code.contains("new NumberStatRequirement<>(\"circleLevel\", 7)"), "circle 7 spellbook requirement");
        assertNotNull(ElementPalette.of(Element.LIGHT));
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
        Path source = sourceOf("DawnChorus");
        assertNotNull(source, "DawnChorus.java source must be reachable");
        try {
            return stripComments(Files.readString(source, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError("DawnChorus.java found at " + source + " but not readable", e);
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
