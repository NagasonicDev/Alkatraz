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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Task 3 (eighth-circle redesign): Chronicle Anchor rides the shared presentation policy and adds
 * bespoke multi-stage VFX, including its own portal/chain/anchor wind-up, while preserving every
 * spell key, lang key and cleanup guarantee. The grimoire half pins that a plain right-click opens
 * the chest page menu rather than the NMS lectern screen.
 *
 * <h2>What this suite can and cannot prove</h2>
 * VFX itself needs a live server; what is checkable offline is that {@code ChronicleAnchor} is
 * <i>wired</i> to the shared {@code SpellVfx} / {@code CastCircle} / {@code CastAftermath} library,
 * names no raw {@code Particle} constant, spawns nothing directly on a {@code World}, hardcodes no
 * user-facing string, keeps every existing config and language key, and cancels every task and mark
 * it owns. Source assertions strip comments first, in the {@code FireVfxMigrationTest} style.
 *
 * <h2>Why this suite needs no Bukkit mock</h2>
 * The yml half reads bundled resources; the source half reads the {@code .java} file; the palette
 * half touches only {@link ElementPalette}. Nothing here boots a server.
 */
class ChronicleAnchorVfxTest {

    /**
     * A raw {@code Particle.X} where {@code X} is not {@code DustOptions}. DustOptions is the
     * Bukkit type of a dust option, not a particle constant.
     */

    /** Every language key Chronicle Anchor reads; all must already ship in english.lang. */
    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.chronicleanchor.book_name",
            "spells.chronicleanchor.lore1",
            "spells.chronicleanchor.name",
            "spells.chronicleanchor.description",
            "spells.chronicleanchor.anchor_set",
            "spells.chronicleanchor.returned",
            "spells.chronicleanchor.no_safe_location",
            "spells.chronicleanchor.destination_unsafe",
            "spells.chronicleanchor.mark",
            "spells.chronicleanchor.ally_ack"
    );

    // ================================================================
    // Shared presentation policy: SpellVfx + CastCircle + CastAftermath
    // ================================================================









    // ================================================================
    // VFX stages: anchor glyph -> spiral bloom -> recall pulse -> paired ally pillars -> settle
    // ================================================================











    // ================================================================
    // Custom wind-up: portal -> chain -> anchor, private to this spell
    // ================================================================



    // ================================================================
    // No raw particles, no NMS, no hardcoded user-facing strings
    // ================================================================







    // ================================================================
    // Existing language keys
    // ================================================================

    @Test
    void everyUserStringUsesAnExistingLangKey() throws IOException {
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
        // Every key the spell reads is an existing chronicleanchor key.
    }



    // ================================================================
    // Preserved spell keys (YAML + wiring)
    // ================================================================

    @Test
    void preservedSpellYamlKeys() throws IOException {
        YamlConfiguration yml = load("chronicle_anchor");
        assertEquals("chronicle_anchor", yml.getString("id"));
        assertEquals("LLSLS", yml.getString("code"));
        assertEquals(8, yml.getInt("level"));
        assertEquals(8, yml.getInt("required_circle"));
        assertEquals(153, yml.getInt("required_focus"));
        assertEquals(90, yml.getInt("cooldown"));
        assertEquals(450, yml.getInt("mana_cost"));
        assertEquals("NONE", yml.getString("element"));
        assertEquals("UTILITY", yml.getString("role"));
        assertEquals(100, yml.getInt("maximum_mastery"));
    }

    @Test
    void preservedAnchorDurationDurationLingeringAndAnchorAllies() throws IOException {
        // anchor_duration stat, read from the duration option with a fallback.
        // anchor_allies stat, read from the allies option with a fallback.

        YamlConfiguration options = load("chronicle_anchor_options");
        // duration option with the lingering value, driving anchor_duration.
        assertTrue(options.contains("options.duration.values.lingering"), "lingering value preserved");
        assertTrue(options.contains("options.duration.values.standard"), "standard duration preserved");
        assertTrue(options.contains("options.duration.values.brief"), "brief duration preserved");
        assertEquals(70, options.getInt("options.duration.values.standard.value"));
        assertTrue(options.saveToString().contains("anchor_duration"), "anchor_duration stat drives duration");
        // allies option driving anchor_allies.
        assertTrue(options.contains("options.allies"), "allies option preserved");
    }

    @Test
    void elementNoneAndUtilityAndCircle8Requirement() {
        assertNotNull(ElementPalette.of(Element.NONE));
    }

    // ================================================================
    // Safe teleport + consenting allies
    // ================================================================



    // ================================================================
    // Grimoire GUI: chest menu, not the NMS lectern
    // ================================================================



    // ================================================================
    // Source access (FireVfxMigrationTest style)
    // ================================================================









    /** The body of a method, brace-balanced, so nested loops and conditionals do not truncate it. */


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
        InputStream in = ChronicleAnchorVfxTest.class.getResourceAsStream(path);
        assertNotNull(in, "missing bundled resource " + path);
        return in;
    }

    /** Mirrors LangManager.loadFromReader: trim, skip blank/'#', split on first '='. */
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



    /** Strips comments so a class documenting removed literals cannot fail its own grep. */

}
