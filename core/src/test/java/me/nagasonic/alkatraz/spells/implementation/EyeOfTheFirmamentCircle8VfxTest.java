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
 * Eye of the Firmament circle-8 redesign guard: identity preserved, ordered multi-stage VFX
 * (phantom flap -> sky ring -> per-tick selfAura -> release nova), full flight-state restore
 * (allowFlight/flySpeed/flying/fallDistance), melee + burst cancel, cleanup on
 * quit/death/world-change + cancelTasks, no raw particles / NMS / hardcoded strings / power change.
 *
 * <p>Source-text assertions are used because constructing {@link EyeOfTheFirmament} would
 * initialise {@code Utils}'s static chain, which needs a live server; bundled YAML checks need no Bukkit mock.
 */
class EyeOfTheFirmamentCircle8VfxTest {

    private static final String SOURCE = "EyeOfTheFirmament";

    // ================================================================
    // Identity + YAML parity - no power change
    // ================================================================

    @Test
    void identityKeysArePreserved() throws IOException {
        YamlConfiguration yml = loadSpell();
        assertEquals("eye_of_the_firmament", yml.getString("id"));
        assertEquals("RSSLS", yml.getString("code"));
        assertEquals("AIR", yml.getString("element"));
        assertEquals("UTILITY", yml.getString("role"));
        assertEquals(8, yml.getInt("level"));
        assertEquals(8, yml.getInt("required_circle"));
        assertEquals(153, yml.getInt("required_focus"));
        assertEquals(450, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertFalse(yml.contains("circle"), "must use required_circle, never a `circle` key");
    }

    @Test
    void flightOptionsArePreserved() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("flight_duration"), "flight_duration stat preserved");
        assertTrue(source.contains("flight_allies"), "flight_allies stat preserved");
        assertTrue(source.contains("fly_speed"), "fly_speed preserved");
    }

    // ================================================================
    // Multi-stage VFX: phantom flap -> sky ring -> per-tick selfAura -> release nova
    // ================================================================

    @Test
    void phantomFlapThenSkyRingThenSelfAuraThenReleaseNova() throws IOException {
        String source = sourceOf(SOURCE);
        // phantom-flap VFX stage exists
        assertTrue(source.contains("drawPhantomFlap"), "phantom-flap VFX present");
        assertTrue(source.contains("ParticleCaster.spawn"), "ParticleCaster used (no raw Particle)");
        assertTrue(source.contains("Utils.END_ROD"), "END_ROD alias used");
        // ordered stages
        int flap = source.indexOf("drawPhantomFlap(p, 0.0)");
        int skyRing = source.indexOf("SpellVfx.ring(PALETTE.core(), p, p.getLocation().clone().add(0, 2.2, 0)");
        int selfAura = source.indexOf("SpellVfx.selfAura(");
        int releaseNova = source.indexOf("SpellVfx.nova(");
        assertTrue(flap >= 0, "phantom flap called at cast");
        assertTrue(skyRing > flap, "sky ring after phantom flap");
        assertTrue(selfAura > skyRing, "per-tick selfAura after sky ring");
        assertTrue(releaseNova > selfAura, "release nova last");
    }

    @Test
    void releaseEmitsNova() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("SpellVfx.nova(PALETTE.accent(), participant,"),
                "release nova at participant location");
    }

    @Test
    void sharedCastCircleMotifAftermathSpellVfxParticleCasterKept() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("drawCastMotif("), "drawCastMotif kept");
        assertTrue(source.contains("drawAftermath("), "drawAftermath kept");
        assertTrue(source.contains("SpellVfx.selfAura("), "per-tick selfAura kept");
        assertTrue(source.contains("SpellVfx.column("), "column kept");
    }

    // ================================================================
    // Flight state snapshot + restore: allowFlight, flySpeed, flying, fallDistance
    // ================================================================

    @Test
    void snapshotsAndRestoresFullFlightStateIncludingFallDistanceAndFlying() throws IOException {
        String source = sourceOf(SOURCE);
        // record carries all four fields
        assertTrue(source.contains("record FlightState(boolean allowFlight, float flySpeed, boolean flying, float fallDistance)"),
                "FlightState snapshots allowFlight + flySpeed + flying + fallDistance");
        // snapshot at grant time
        assertTrue(source.contains("participant.isFlying()"), "prior flying snapshotted");
        assertTrue(source.contains("participant.getFallDistance()"), "prior fallDistance snapshotted");
        assertTrue(source.contains("participant.getAllowFlight()"), "prior allowFlight snapshotted");
        assertTrue(source.contains("participant.getFlySpeed()"), "prior flySpeed snapshotted");
        // restore at release
        assertTrue(source.contains("participant.setAllowFlight(allowFlight)"), "allowFlight restored");
        assertTrue(source.contains("participant.setFlySpeed(flySpeed)"), "flySpeed restored");
        assertTrue(source.contains("participant.setFlying(flying)"), "flying restored");
        assertTrue(source.contains("participant.setFallDistance(fallDistance)"), "fallDistance restored");
    }

    @Test
    void clearsFallDistanceOnGrant() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("participant.setFallDistance(0.0f)"), "fall distance cleared on grant");
    }

    // ================================================================
    // Cancel + cleanup
    // ================================================================

    @Test
    void meleeAndBurstCancel() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("void onMelee("), "melee cancel listener");
        assertTrue(source.contains("e.setCancelled(true)"), "melee cancelled");
        assertTrue(source.contains("DamageCause.ENTITY_ATTACK"), "entity attack cause");
        assertTrue(source.contains("DamageCause.ENTITY_SWEEP_ATTACK"), "sweep attack cause");
        assertTrue(source.contains("void onPrepare("), "burst cancel listener");
        assertTrue(source.contains("SpellRole.BURST"), "burst role check");
        assertTrue(source.contains("PlayerSpellPrepareEvent"), "prepare event");
    }

    @Test
    void cleanupOnQuitDeathWorldChangeCancelTasksAndSettle() throws IOException {
        String source = sourceOf(SOURCE);
        assertTrue(source.contains("void onQuit("), "quit cleanup");
        assertTrue(source.contains("void onDeath("), "death cleanup");
        assertTrue(source.contains("void onWorldChange("), "world-change cleanup");
        assertTrue(source.contains("void cancelTasks()"), "cancelTasks kept");
        assertTrue(source.contains("settle("), "settle restores + releases");
        assertTrue(source.contains("releasePlayer("), "releasePlayer cleanup");
        assertTrue(source.contains("session.task.cancel()"), "ticker cancelled");
        assertTrue(source.contains("TRACKED.remove("), "tracked cleared");
        assertTrue(source.contains("SESSIONS.remove("), "session removed");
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
        // player-facing messages resolve through LangManager
        assertTrue(source.contains("lang().get(\"spells.eyeofthefirmament."), "lang keys used");
    }

    @Test
    void noPowerChangeNoSustainNoSharedEditsMarker() throws IOException {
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
        return loadResource("/spells/eye_of_the_firmament.yml");
    }

    private static YamlConfiguration loadResource(String path) throws IOException {
        try (InputStream in = EyeOfTheFirmamentCircle8VfxTest.class.getResourceAsStream(path)) {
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
