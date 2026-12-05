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
 * Task 7 (seventh-circle revamp): Veil of the Unseen Court keeps its concealment,
 * break rules and listener cleanup, and gains a shadow column, ally beams,
 * a periodic court ring, and break/settle novas.
 */
class VeilOfTheUnseenCourtCircle7VfxTest {

    private static final Pattern RAW_PARTICLE = Pattern.compile("Particle\\.(?!DustOptions\\b)[A-Z_]");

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
    void explicitCastCircleAndAftermath() {
        String code = code();
        assertTrue(code.contains("CastCircle.start(this, caster, e)"),
                "cast-phase animation delegates to the shared CastCircle");
        assertTrue(code.contains("drawCastMotif"), "per-spell cast motif stage present");
        assertTrue(code.contains("drawAftermath"), "settle stage present");
    }

    @Test
    void castDrawsShadowColumnAndAllyBeams() {
        String body = body("public void castAction");
        assertTrue(body.contains("SpellVfx.column"), "shadow column at the caster");
        assertTrue(body.contains("SpellVfx.beam"), "beam to each cloaked ally");
    }

    @Test
    void tickDrawsPeriodicCourtRing() {
        String body = body("private boolean tick");
        assertTrue(body.contains("SpellVfx.ring"), "periodic court ring");
        assertTrue(body.contains("SpellVfx.selfAura"), "per-bearer aura preserved");
    }

    @Test
    void breakRulesActOnTheTickingState() {
        String cast = body("public void castAction");
        assertTrue(cast.contains("veils.put(p.getUniqueId(), state)"),
                "the ticking task and the break rules share one state");
        assertFalse(cast.contains("VeilState running"),
                "a copied protectedUntil map lets a broken bearer keep being ticked");
        String worldChange = body("public void onWorldChange");
        assertTrue(worldChange.contains("settle("), "world change settles the caster's veil");
    }

    @Test
    void settleDrawsNova() {
        String body = body("private void settle");
        assertTrue(body.contains("SpellVfx.nova"), "settle nova");
    }

    @Test
    void breakingTheVeilDrawsNova() {
        String body = body("private void removeProtected");
        assertTrue(body.contains("broken") && body.contains("SpellVfx.nova"),
                "a broken veil shows a nova");
    }

    @Test
    void cleanupPathsStillPresent() {
        String code = code();
        assertTrue(code.contains("onQuit(PlayerQuitEvent"), "quit cleanup");
        assertTrue(code.contains("onDeath(PlayerDeathEvent"), "death cleanup");
        assertTrue(code.contains("onWorldChange(PlayerChangedWorldEvent"), "world-change cleanup");
        assertTrue(code.contains("HandlerList.unregisterAll(this)"), "listener unregistered on reload/disable");
        assertTrue(code.contains("cancelTasks"), "task cleanup");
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
        String code = code();
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
        Pattern read = Pattern.compile("lang\\(\\)\\.get\\(\"([^\"]+)\"");
        Matcher m = read.matcher(code);
        while (m.find()) {
            String key = m.group(1);
            assertTrue(key.startsWith("spells.veiloftheunseencourt.")
                            || key.equals("spells.recipient_notice_veil"),
                    "lang key " + key + " not owned by the veil");
            assertTrue(resolve(lang, key) != null, key + " read by spell missing from english.lang");
        }
    }

    @Test
    void elementDarkAndCircle7Spellbook() {
        String code = code();
        assertTrue(code.contains("ElementPalette.of(Element.DARK)"), "Element.DARK");
        assertTrue(code.contains("new NumberStatRequirement<>(\"circleLevel\", 7)"), "circle 7 spellbook requirement");
        assertNotNull(ElementPalette.of(Element.DARK));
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
        Path source = sourceOf("VeilOfTheUnseenCourt");
        assertNotNull(source, "VeilOfTheUnseenCourt.java source must be reachable");
        try {
            return stripComments(Files.readString(source, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError("VeilOfTheUnseenCourt.java found at " + source + " but not readable", e);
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
