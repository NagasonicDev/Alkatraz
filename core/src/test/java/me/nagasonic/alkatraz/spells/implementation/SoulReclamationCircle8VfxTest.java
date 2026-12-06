package me.nagasonic.alkatraz.spells.implementation;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Soul Reclamation circle-8 redesign guard: identity preserved, ordered multi-stage VFX
 * (death mark -> soul tether ring -> portal pull -> reclaim nova), owned-drop-only pull,
 * no teleport-safety own teleport, cleanup, no raw particles / NMS / hardcoded strings / power change.
 *
 * <p>Source-text assertions are used because constructing {@link SoulReclamation} would
 * initialise {@code Utils}'s static chain, which needs a live server; bundled YAML checks need no Bukkit mock.
 */
class SoulReclamationCircle8VfxTest {

    private static final String SOURCE = "SoulReclamation";

    // ================================================================
    // Identity + YAML parity - no power change
    // ================================================================

    @Test
    void identityKeysArePreserved() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertEquals("soul_reclamation", yml.getString("id"));
        assertEquals("SLSSS", yml.getString("code"));
        assertEquals("DARK", yml.getString("element"));
        assertEquals("UTILITY", yml.getString("role"));
        assertEquals(8, yml.getInt("level"));
        assertEquals(8, yml.getInt("required_circle"));
        assertEquals(153, yml.getInt("required_focus"));
        assertEquals(450, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertFalse(yml.contains("circle"), "must use required_circle, never a `circle` key");
        assertFalse(yml.contains("power"), "no power rebalance");
    }

    @Test
    void reclaimOptionsAndPullRadiusPreserved() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("reclaim_range"), "reclaim_range stat preserved");
        assertTrue(source.contains("reclaim_minutes"), "reclaim_minutes stat preserved");
        assertTrue(source.contains("pull_radius"), "pull_radius preserved");
    }

    // ================================================================
    // Refusal reasons preserved
    // ================================================================

    @Test
    void refusalReasonsPreserved() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("\"no_death\""), "no_death");
        assertTrue(source.contains("\"wrong_world\""), "wrong_world");
        assertTrue(source.contains("\"chunk_unloaded\""), "chunk_unloaded");
        assertTrue(source.contains("\"too_far\""), "too_far");
        assertTrue(source.contains("\"too_old\""), "too_old");
        assertTrue(source.contains("spells.soulreclamation."), "lang keys under spells.soulreclamation.*");
    }

    // ================================================================
    // Multi-stage VFX: death mark -> soul tether ring -> portal pull -> reclaim nova
    // ================================================================

    @Test
    void multiStageVfxOrderedDeathMarkTetherPullReclaimNova() throws IOException {
        String source = sourceOf(SOURCE);
        int mark = source.indexOf("SpellMarks.mark(");
        int ring = source.indexOf("SpellVfx.ring(");
        int portal = source.indexOf("Utils.PORTAL");
        int nova = source.indexOf("SpellVfx.nova(");
        assertTrue(mark >= 0, "death mark stage");
        assertTrue(ring > mark, "soul tether ring after death mark");
        assertTrue(portal > mark, "portal pull particles");
        assertTrue(nova > ring, "reclaim nova after pull");
    }

    @Test
    void reclaimNovaAdded() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("SpellVfx.nova("), "reclaim SpellVfx.nova added");
    }

    @Test
    void sharedSpellVfxParticleCasterMarksKept() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("SpellVfx.ring("), "ring");
        assertTrue(source.contains("SpellVfx.column("), "column");
        assertTrue(source.contains("SpellVfx.nova("), "nova");
        assertTrue(source.contains("ParticleCaster.spawn"), "ParticleCaster used");
        assertTrue(source.contains("Utils.PORTAL"), "PORTAL alias used");
        assertTrue(source.contains("SpellMarks.mark("), "SpellMarks marks");
        assertTrue(source.contains("SpellMarks.clear("), "SpellMarks cleared");
        assertTrue(source.contains("drawCastMotif("), "drawCastMotif kept");
        assertTrue(source.contains("drawAftermath("), "drawAftermath kept");
    }

    // ================================================================
    // Owned-drop-only pull; no own teleport safety
    // ================================================================

    @Test
    void ownedDropOnlyPullAndNoOwnTeleportSafety() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("ownedBy("), "owned-drop check");
        assertTrue(source.contains("item.getOwner()"), "Item.getOwner used");
        assertFalse(source.contains("TeleportSafety"), "no TeleportSafety own teleport");
        assertFalse(source.contains("Protection.teleport"), "no Protection.teleport");
        assertTrue(source.contains("p.getLastDeathLocation()"), "Player.getLastDeathLocation used");
        assertTrue(source.contains("DEATH_AT"), "death timestamps tracked");
    }

    // ================================================================
    // Cleanup
    // ================================================================

    @Test
    void cleanupCancelTasksClearsMarksAndDeathAt() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("void cancelTasks()"), "cancelTasks kept");
        assertTrue(source.contains("SpellMarks.clear("), "marks cleared");
        assertTrue(source.contains("DEATH_AT"), "DEATH_AT present");
        assertTrue(source.contains("settle("), "settle clears marks");
    }

    // ================================================================
    // No raw particles / NMS / hardcoded strings / no power change
    // ================================================================

    @Test
    void noRawParticleNoNmsNoSpawnParticleNoHardcodedStrings() throws IOException {
        String source = sourceOf(SOURCE);
        assertFalse(source.contains("org.bukkit.Particle"), "no raw org.bukkit.Particle import");
        assertFalse(source.contains("Particle."), "no raw Particle.* constant; use Utils aliases + ParticleCaster");
        assertFalse(source.contains("spawnParticle"), "no raw world.spawnParticle; use ParticleCaster");
        assertFalse(source.contains("new Particle.DustOptions"), "no hand-built dust; use ElementPalette");
        assertFalse(source.contains("net.minecraft"), "no NMS");
        assertFalse(source.contains("org.bukkit.craftbukkit"), "no NMS");
        assertFalse(source.contains("Color.fromRGB"), "no hardcoded colours; use ElementPalette");
        assertTrue(source.contains("lang().get(\"spells.soulreclamation."), "lang keys used");
    }

    @Test
    void noSustainNoPowerChangeCircle8Spellbook() throws IOException {
        String source = sourceOf(SOURCE);
        assertFalse(source.contains("SustainEffect"), "no SustainEffect");
        assertFalse(source.contains("damageWithSpell"), "no damage");
        assertFalse(source.contains("SpellBudgets"), "no SpellBudgets change");
        assertTrue(source.contains("new NumberStatRequirement<>(\"circleLevel\", 8)"), "circle-8 spellbook");
    }

    // ================================================================
    // Helpers
    // ================================================================

    private static YamlConfiguration loadSpell() throws IOException {
        return loadResource("/spells/soul_reclamation.yml");
    }

    private static YamlConfiguration loadResource(String path) throws IOException {
        try (InputStream in = SoulReclamationCircle8VfxTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "missing bundled resource " + path);
            return YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
    }

    private static String sourceOf(String simpleName) throws IOException {
        String relative = "src/main/java/me/nagasonic/alkatraz/spells/implementation/" + simpleName + ".java";
        Path[] candidates = {
                Paths.get(relative),
                Paths.get("core").resolve(relative),
                Paths.get("..").resolve("core").resolve(relative),
        };
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return Files.readString(candidate, StandardCharsets.UTF_8);
            }
        }
        throw new IOException("could not locate " + simpleName + ".java from " + Path.of("").toAbsolutePath());
    }
}
