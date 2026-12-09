package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Assumptions;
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
 * Task 8 (eighth-circle redesign), second pass: Worldtree Beacon rides the shared presentation
 * policy (CastCircle + drawCastMotif + drawAftermath) and grows a real radiating tree
 * (sapling -> trunk/branches/canopy -> per-second growth + healing rain + per-healed-player
 * auras -> settle), while preserving every spell key, lang key, heal/absorption number,
 * cleanup guarantee and "no damage".
 *
 * <p>The old repeated "Worldtree" mark label is gone: the tree itself and the per-player
 * healing aura are the feedback now.
 *
 * <p>Source assertions strip comments first, in the FireVfxMigrationTest style. No Bukkit
 * mock is needed: source is read from disk, YAML from bundled resources.
 */
class WorldtreeBeaconCircle8VfxTest {

    /** A raw Particle.X where X is not DustOptions. */
    private static final Pattern RAW_PARTICLE = Pattern.compile("Particle\\.(?!DustOptions\\b)[A-Z_]");

    /** Every language key WorldtreeBeacon reads; all must ship in english.lang. */
    private static final List<String> EXISTING_LANG_KEYS = List.of(
            "spells.worldtreebeacon.book_name",
            "spells.worldtreebeacon.lore1",
            "spells.worldtreebeacon.name",
            "spells.worldtreebeacon.description",
            "spells.worldtreebeacon.aided_by",
            "spells.worldtreebeacon.expired",
            "spells.worldtreebeacon.planted"
    );

    // ================================================================
    // Shared presentation policy + VFX libraries
    // ================================================================

    @Test
    void ridesTheSharedSpellVfxLibraryAndCastCircle() {
        String code = code();
        assertTrue(code.contains("CastCircle"), "must reference the shared CastCircle");
        assertTrue(code.contains("CastCircle.start(this, caster, e)"),
                "cast-phase animation must delegate to the shared CastCircle");
        assertFalse(code.contains("ParticleUtils.magicCircle"), "must not reimplement the cast circle");
        assertTrue(code.contains("drawCastMotif"), "per-spell cast motif stage present");
        assertTrue(code.contains("drawAftermath"), "settle stage on top of shared CastAftermath present");
        assertTrue(code.contains("SpellVfx.orbit"), "sapling buds through SpellVfx.orbit");
        assertTrue(code.contains("SpellVfx.column"), "trunk through SpellVfx.column");
        assertTrue(code.contains("SpellVfx.field"), "canopy through SpellVfx.field");
        assertTrue(code.contains("SpellVfx.beam"), "branches and player beams through SpellVfx.beam");
        assertTrue(code.contains("SpellVfx.selfAura"), "per-player aura through SpellVfx.selfAura");
        assertTrue(code.contains("SpellVfx.nova"), "sapling/settle pulses through SpellVfx.nova");
        assertTrue(code.contains("SpellVfx.ring"), "ground rings through SpellVfx.ring");
        assertTrue(code.contains("ParticleCaster.spawn"), "extra particles through ParticleCaster");
        assertTrue(code.contains("ParticleCaster.spawnForPlayer"), "the healed player sees their own heart");
        assertTrue(code.contains("ElementPalette.of(Element.LIGHT)"), "colours from ElementPalette LIGHT");
        assertTrue(Pattern.compile("static final ElementPalette\\.Palette PALETTE\\b").matcher(code).find(),
                "PALETTE resolved once");
        assertTrue(code.contains("extends Spell"), "extends Spell, not a shared VFX class");
    }

    // ================================================================
    // Multi-stage order: sapling -> canopy -> per-second heart -> settle
    // ================================================================

    @Test
    void multiStageOrderSaplingCanopyHeartSettle() {
        String code = code();
        int sapling = code.indexOf("sapling(p, beacon.center);");
        int canopy = code.indexOf("orbitCanopy(p, beacon.center, beacon.radius);");
        int heart = code.indexOf("heartPulse(owner, beacon);");
        int settle = code.indexOf("private void settle(UUID ownerId)");
        assertTrue(sapling >= 0, "Stage 1 sapling called at cast");
        assertTrue(canopy > sapling, "Stage 2 canopy after sapling");
        assertTrue(heart >= 0, "Stage 3 per-second heart called in the aura ticker");
        assertTrue(settle >= 0, "Stage 4 settle present");
        assertTrue(code.contains("private void sapling"), "named sapling stage");
        assertTrue(code.contains("private void orbitCanopy"), "named orbitCanopy stage");
        assertTrue(code.contains("private void heartPulse"), "named heartPulse stage");
    }

    @Test
    void saplingStageDrawsASapling() {
        String body = body("private void sapling");
        assertTrue(body.contains("SpellVfx.column"), "trunk");
        assertTrue(body.contains("SpellVfx.orbit"), "canopy buds");
        assertTrue(body.contains("SpellVfx.nova"), "planting pulse");
        assertTrue(body.contains("SpellVfx.ring"), "root ring");
    }

    @Test
    void canopyStageDrawsTrunkBranchesAndCanopy() {
        String canopy = body("private void orbitCanopy");
        assertTrue(canopy.contains("SpellVfx.column"), "trunk column");
        assertTrue(canopy.contains("SpellVfx.field"), "canopy dome");
        assertTrue(canopy.contains("branch("), "branches radiate from the trunk");
        String branch = body("private void branch");
        assertTrue(branch.contains("SpellVfx.beam"), "each branch is a tapered beam");
        assertTrue(branch.indexOf("Math.cos(angle)") >= 0 && branch.indexOf("Math.sin(angle)") >= 0,
                "branches spread around the trunk");
        assertTrue(branch.contains("height + 0.4"), "branches rise above their trunk anchor");
    }

    @Test
    void perSecondHeartGrowsTheTreeAndRainsHealing() {
        String body = body("private void heartPulse");
        assertTrue(body.contains("SpellVfx.column"), "trunk redrawn every second");
        assertTrue(body.contains("SpellVfx.field"), "canopy redrawn every second");
        assertTrue(body.contains("branch("), "branches redrawn every second");
        assertTrue(body.contains("healingRain("), "canopy rains healing particles");
        assertTrue(body.contains("SpellVfx.ring"), "aura ring pulse");
        String code = code();
        assertTrue(code.indexOf("beacon.elapsedTicks = elapsed;") < code.indexOf("aura(beacon, owner);"),
                "elapsed time is recorded before the pulse so the tree can grow");
    }

    @Test
    void healingRainUsesDifferentParticlesThanTheTree() {
        String rain = body("private void healingRain");
        assertTrue(rain.contains("Utils.ENTITY_EFFECT"), "green healing swirls");
        assertTrue(rain.contains("Utils.HEART"), "occasional falling hearts");
        assertTrue(rain.contains("HEAL_PALETTE.core()"), "rain colour is the healing palette, not the tree palette");
        assertFalse(rain.contains("Utils.DUST"), "rain must not reuse the tree's dust");
        assertFalse(rain.contains("PALETTE.accent()"), "rain must not reuse the LIGHT tree colour");
        String tree = body("private void heartPulse");
        assertTrue(tree.contains("PALETTE.core()"), "the tree itself is LIGHT dust");
        assertTrue(tree.contains("PALETTE.accent()"), "canopy detail is LIGHT dust");
    }

    @Test
    void perHealedPlayerAura() {
        String aura = body("private void healAura");
        assertTrue(aura.contains("SpellVfx.selfAura"), "green rings around the healed player");
        assertTrue(aura.contains("SpellVfx.beam"), "beam from the canopy to the healed player");
        assertTrue(aura.contains("Utils.HEART"), "rising heart on the healed player");
        assertTrue(aura.contains("ParticleCaster.spawnForPlayer"), "the healed player is guaranteed to see it");
        assertTrue(aura.contains("HEAL_COLOR"), "aura uses the healing colour");
        String code = code();
        assertTrue(code.contains("if (healed || absorbed)"), "aura only for players actually mended");
        assertTrue(code.contains("healAura(owner, participant, canopy, pulse);"), "aura is called per healed player");
    }

    @Test
    void repeatedWorldtreeSubtitleIsGone() {
        String code = code();
        assertFalse(code.contains("SpellMarks"), "no mark label display");
        assertFalse(code.contains("worldtreebeacon.mark"), "no repeated 'Worldtree' label");
        assertFalse(code.contains("markTask"), "no mark refresh task");
        assertFalse(code.contains("MARK_REFRESH_TICKS"), "no mark refresh constant");
    }

    @Test
    void settleStageEmitsSettleSpectacle() {
        String code = code();
        int start = code.indexOf("private void settle(UUID ownerId)");
        String body = code.substring(start);
        assertTrue(body.contains("SpellVfx.nova"), "settle nova");
        assertTrue(body.contains("SpellVfx.ring"), "settle ring");
        assertTrue(body.contains("ParticleCaster.spawn"), "settle END_ROD motes");
    }

    // ================================================================
    // Center self + allies + per-second heal + absorption restore
    // ================================================================

    @Test
    void centerSelfPlusAlliesUpToEight() {
        String code = code();
        assertTrue(code.contains("private static final int MAX_ALLIES = 8"), "MAX_ALLIES=8");
        assertTrue(code.contains("participants.add(owner);"), "center self first");
        assertTrue(code.contains("SpellTargeting.allies(owner, beacon.center, beacon.radius,")
                && code.contains("Math.max(0, MAX_ALLIES - 1)"), "allies through SpellTargeting.allies, capped");
        assertTrue(code.contains("isInside(participant, beacon.center, radiusSq)"), "radius filter on center");
        assertTrue(code.contains("p.getLocation().clone()"), "beacon centered on the caster");
    }

    @Test
    void perSecondHealAndAbsorptionRestore() {
        String code = code();
        // per-second ticker
        assertTrue(code.contains("runTaskTimer(Alkatraz.getInstance(), 20L, 20L)"), "every second");
        // heal up to max health
        assertTrue(code.contains("participant.getMaxHealth()"), "clamp heal to max health");
        assertTrue(code.contains("participant.setHealth("), "heal applied");
        assertTrue(code.contains("beacon.healPerSecond"), "heal_per_second amount");
        // absorption held + restored to prior
        assertTrue(code.contains("participant.setAbsorptionAmount(beacon.absorption)"), "hold absorption");
        assertTrue(code.contains("participant.getAbsorptionAmount() < beacon.absorption"), "never lower existing");
        assertTrue(code.contains("priorAbsorption"), "remember prior absorption");
        assertTrue(code.contains("beacon.priorAbsorption.computeIfAbsent(id, key -> participant.getAbsorptionAmount())"),
                "record prior absorption once");
        assertTrue(code.contains("releaseParticipant"), "restore absorption on leave/end");
        assertTrue(code.contains("participant.setAbsorptionAmount(prior);"), "restore prior absorption value");
    }

    // ================================================================
    // Config-driven stats (no power change)
    // ================================================================

    @Test
    void preservedModifiedStats() {
        String code = code();
        assertTrue(code.contains("getModifiedStat(p, \"beacon_radius\", option(p, \"radius\", 20))"), "beacon_radius stat");
        assertTrue(code.contains("getModifiedStat(p, \"beacon_duration\", option(p, \"duration\", 18))"), "beacon_duration stat");
        assertTrue(code.contains("getModifiedStat"), "uses getModifiedStat");
        assertTrue(code.contains("spellConfig.getDouble(\"heal_per_second\", 1.0)"), "heal_per_second config");
        assertTrue(code.contains("spellConfig.getDouble(\"absorption\", 4.0)"), "absorption config");
    }

    // ================================================================
    // No SustainEffect, no damage, no raw particles, no NMS, no hardcoded strings
    // ================================================================

    @Test
    void noSustainEffectAndNoDamage() {
        String code = code();
        assertFalse(code.contains("SustainEffect"), "not SustainEffect");
        assertFalse(code.contains("damageWithSpell"), "no damage");
        assertFalse(code.contains("SpellDamageUtil"), "no damage");
        assertFalse(code.contains("getPower"), "no power scaling");
        assertFalse(code.contains("setHealth(participant.getHealth()"), "heal only, never damage");
    }

    @Test
    void noRawParticleConstantsAndNoDirectSpawning() {
        String code = code();
        assertFalse(RAW_PARTICLE.matcher(code).find(), "no raw Particle constant");
        assertFalse(code.contains("spawnParticle"), "no raw world.spawnParticle; use SpellVfx/ParticleCaster");
    }

    @Test
    void noNms() {
        String code = code();
        assertFalse(code.contains("net.minecraft."), "no net.minecraft.* in core");
        assertFalse(code.contains("org.bukkit.craftbukkit."), "no org.bukkit.craftbukkit.* in core");
    }

    @Test
    void noHardcodedUserFacingStrings() {
        String code = code();
        assertFalse(Pattern.compile("sendActionBar\\([^,]+,\\s*\"").matcher(code).find(),
                "actionbar text must be a lang key");
        assertFalse(Pattern.compile("SpellMarks\\.mark\\([^;]*,\\s*\"").matcher(code).find(),
                "no hardcoded mark label");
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
            assertTrue(key.startsWith("spells.worldtreebeacon."), "lang key " + key + " not a worldtreebeacon key");
            assertTrue(resolve(lang, key) != null, key + " read by spell missing from english.lang");
        }
    }

    // ================================================================
    // Preserved YAML keys + options
    // ================================================================

    @Test
    void preservedSpellYamlKeys() throws IOException {
        YamlConfiguration yml = load("worldtree_beacon");
        assertEquals("worldtree_beacon", yml.getString("id"));
        assertEquals("RSSSS", yml.getString("code"));
        assertEquals("LIGHT", yml.getString("element"));
        assertEquals("SUSTAIN", yml.getString("role"));
        assertEquals(8, yml.getInt("level"));
        assertEquals(8, yml.getInt("required_circle"));
        assertEquals(153, yml.getInt("required_focus"));
        assertEquals(90, yml.getInt("cooldown"));
        assertEquals(2.75, yml.getDouble("cast_time"));
        assertEquals(450, yml.getInt("mana_cost"));
        assertEquals(100, yml.getInt("maximum_mastery"));
        assertEquals("YELLOW", yml.getString("mastery_bar_color"));
        assertEquals("OAK_SAPLING", yml.getString("gui_item"));
        assertEquals(4224, yml.getInt("gui_custom_model_data"));
        assertEquals(1.0, yml.getDouble("heal_per_second"));
        assertEquals(4.0, yml.getDouble("absorption"));
        assertEquals("BLOCK_AMETHYST_BLOCK_CHIME", yml.getString("prepare_sound"));
        assertEquals(0.6, yml.getDouble("prepare_sound_volume"));
        assertEquals(1.2, yml.getDouble("prepare_sound_pitch"));
        assertEquals("BLOCK_BEACON_ACTIVATE", yml.getString("cast_sound"));
        assertEquals(0.8, yml.getDouble("cast_sound_volume"));
        assertEquals(1.2, yml.getDouble("cast_sound_pitch"));
        assertFalse(yml.isSet("circle"), "no bare circle key; required_circle: 8 is the requirement");
    }

    @Test
    void preservedRadiusAndDurationOptions() throws IOException {
        YamlConfiguration options = load("worldtree_beacon_options");
        // radius 16/20/24, default 20
        assertEquals(16, options.getInt("options.radius.values.small.value"));
        assertEquals(20, options.getInt("options.radius.values.standard.value"));
        assertEquals(24, options.getInt("options.radius.values.great.value"));
        assertEquals(1, options.getInt("options.radius.default_index"));
        assertTrue(options.saveToString().contains("beacon_radius"), "radius drives beacon_radius");
        // duration 14/18/22, default 18
        assertEquals(14, options.getInt("options.duration.values.brief.value"));
        assertEquals(18, options.getInt("options.duration.values.standard.value"));
        assertEquals(22, options.getInt("options.duration.values.lasting.value"));
        assertEquals(1, options.getInt("options.duration.default_index"));
        assertTrue(options.saveToString().contains("beacon_duration"), "duration drives beacon_duration");
    }

    @Test
    void elementLightAndCircle8Spellbook() {
        String code = code();
        assertTrue(code.contains("ElementPalette.of(Element.LIGHT)"), "Element.LIGHT");
        assertTrue(code.contains("new NumberStatRequirement<>(\"circleLevel\", 8)"), "circle 8 spellbook requirement");
        assertNotNull(ElementPalette.of(Element.LIGHT));
    }

    // ================================================================
    // Cleanup: cancel tasks, restore absorption, listeners
    // ================================================================

    @Test
    void cancelTasksSettlesEverything() {
        String code = code();
        int start = code.indexOf("public void cancelTasks");
        assertTrue(start >= 0, "cancelTasks override present");
        String body = code.substring(start, code.indexOf('}', start));
        assertTrue(body.contains("settle(id)"), "cancelTasks drains every beacon");
    }

    @Test
    void settleCancelsTaskRestoresAbsorption() {
        String code = code();
        int start = code.indexOf("private void settle(UUID ownerId)");
        String body = code.substring(start);
        assertTrue(body.contains("beacon.task.cancel()"), "ticker cancelled");
        assertTrue(body.contains("LIVE.remove(ownerId)"), "beacon removed");
        assertTrue(body.contains("releaseParticipant(beacon, id)"), "every participant released");
    }

    @Test
    void cleanupOnQuitDeathAndWorldChange() {
        String code = code();
        assertTrue(code.contains("onQuit(PlayerQuitEvent"), "quit cleanup");
        assertTrue(code.contains("onDeath(PlayerDeathEvent"), "death cleanup");
        assertTrue(code.contains("onWorldChange(PlayerChangedWorldEvent"), "world-change cleanup");
        assertTrue(code.contains("releaseAll(e.getPlayer().getUniqueId())")
                || code.contains("releaseAll(e.getEntity().getUniqueId())"), "cleanup drains");
    }

    @Test
    void participantReleasedOnLeaveAndOnSettle() {
        String code = code();
        assertTrue(code.contains("if (!now.contains(gone)) releaseParticipant(beacon, gone);"), "leaver released");
        assertTrue(code.contains("releaseParticipant"), "release helper");
    }

    // ================================================================
    // Source access (FireVfxMigrationTest style)
    // ================================================================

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
        Path source = sourceOf("WorldtreeBeacon");
        Assumptions.assumeTrue(source != null, "WorldtreeBeacon.java source not reachable; source guards skipped");
        try {
            return stripComments(Files.readString(source, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError("WorldtreeBeacon.java found at " + source + " but not readable", e);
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
        InputStream in = WorldtreeBeaconCircle8VfxTest.class.getResourceAsStream(path);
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
