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
    private static final Pattern RAW_PARTICLE = Pattern.compile("Particle\\.(?!DustOptions\\b)[A-Z_]");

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

    @Test
    void ridesTheSharedSpellVfxLibrary() {
        String code = code();
        assertTrue(code.contains("SpellVfx.ring"), "must draw ground rings through SpellVfx.ring");
        assertTrue(code.contains("SpellVfx.column"), "must draw pillars through SpellVfx.column");
        assertTrue(code.contains("SpellVfx.nova"), "must draw the recall pulse through SpellVfx.nova");
        assertTrue(code.contains("SpellVfx.orbit"), "must draw the spiral bloom / orbit mark through SpellVfx.orbit");
        assertTrue(code.contains("SpellVfx.channelGlyphs"), "must draw the anchor glyph through SpellVfx.channelGlyphs");
        assertTrue(code.contains("SpellVfx.beam"), "must draw the portal rim / chain through SpellVfx.beam");
        assertTrue(code.contains("SpellMarks.mark"), "must place the persistent anchor mark through SpellMarks");
        assertTrue(code.contains("SpellMarks.clear"), "must clear the persistent anchor mark through SpellMarks");
        assertTrue(code.contains("ElementPalette.of(Element.NONE)"),
                "colours must come from ElementPalette's NONE palette, not hardcoded colours");
        assertTrue(Pattern.compile("static final ElementPalette\\.Palette PALETTE\\b").matcher(code).find(),
                "PALETTE must be a static final resolved once per class");
    }

    @Test
    void usesSharedCastCircleAndNeverReimplementsIt() {
        String code = code();
        assertTrue(code.contains("CastCircle.start(this, caster, e)"),
                "cast-phase animation must delegate to the shared CastCircle");
        assertTrue(code.contains("CastCircle"), "must reference the shared CastCircle");
        assertFalse(code.contains("ParticleUtils.magicCircle"),
                "must not reimplement the cast circle; CastCircle owns scheduling and cancellation");
    }

    @Test
    void usesSharedCastAftermath() {
        String code = code();
        assertTrue(code.contains("CastAftermath"), "post-payload spectacle must ride the shared CastAftermath");
        assertTrue(code.contains("CastAftermath.cancel"), "cleanup must cancel the shared aftermath");
        assertTrue(code.contains("drawAftermath"),
                "the settle stage is the per-spell drawAftermath tail on top of shared CastAftermath");
        assertFalse(code.contains("CastAftermath.shutdown"),
                "one spell's cleanup must not shut down everyone's aftermath");
    }

    @Test
    void noSharedPolicyClassIsModifiedByThisSpell() {
        // This spell only consumes shared classes; it cannot be one. Compilation would catch a
        // subclass, but pin the import shape cheaply.
        String code = code();
        assertTrue(code.contains("extends Spell"), "ChronicleAnchor extends Spell, not a shared VFX class");
    }

    // ================================================================
    // VFX stages: anchor glyph -> spiral bloom -> recall pulse -> paired ally pillars -> settle
    // ================================================================

    @Test
    void anchorGlyphAtPlacement() {
        String code = code();
        assertTrue(code.contains("spiralBloom"), "placement must run the spiral bloom stage");
        // Stage 1 anchor glyph: ring + glyph strokes + column at the anchor, plus persistent mark.
        assertTrue(code.contains("SpellVfx.channelGlyphs(PALETTE.deep()"), "anchor glyph strokes at the anchor");
    }

    @Test
    void spiralBloomStage() {
        String code = code();
        int start = code.indexOf("private void spiralBloom");
        assertTrue(start >= 0, "must have a named spiralBloom stage");
        String body = code.substring(start, code.indexOf('}', start));
        assertTrue(body.contains("SpellVfx.orbit"), "spiral bloom must be drawn from shared orbit points");
        assertTrue(body.contains("Math.PI"), "spiral bloom must rotate each layer's phase to read as a spiral");
    }

    @Test
    void recallPulseStage() {
        String code = code();
        int start = code.indexOf("private void recallPulse");
        assertTrue(start >= 0, "must have a named recallPulse stage");
        String body = code.substring(start, code.indexOf('}', start));
        assertTrue(body.contains("SpellVfx.nova"), "recall pulse nova");
        assertTrue(body.contains("SpellVfx.ring"), "recall pulse shock ring");
        assertTrue(body.contains("SpellVfx.column"), "recall pulse column");
    }

    @Test
    void pairedAllyPillarsStage() {
        String code = code();
        int start = code.indexOf("private void allyPillars");
        assertTrue(start >= 0, "must have a named paired-ally-pillars stage");
        String body = code.substring(start, code.indexOf('}', start));
        int columns = countOccurrences(body, "SpellVfx.column");
        assertEquals(2, columns, "exactly two pillars per ally, one on each side");
        assertTrue(body.contains("-0.6") && body.contains("0.6"), "pillars flank the landing spot symmetrically");
    }

    @Test
    void multiStageOrderPlacementOrbitRecallSettle() {
        String code = code();
        int placement = code.indexOf("spiralBloom(p, loc);");
        int recall = code.indexOf("recallPulse(p, dest);");
        int settle = code.indexOf("public void drawAftermath");
        assertTrue(placement >= 0, "placement stage present");
        assertTrue(recall > placement, "recall pulse comes after placement");
        assertTrue(settle >= 0, "settle stage (drawAftermath) present");
    }

    // ================================================================
    // Custom wind-up: portal -> chain -> anchor, private to this spell
    // ================================================================

    @Test
    void customWindUpDrawsPortalChainAndAnchor() {
        String code = code();
        String motif = methodBody(code, "public void drawCastMotif");
        assertTrue(motif.contains("drawPortal"), "wind-up opens a portal in front of the caster");
        assertTrue(motif.contains("drawChain"), "wind-up flies a chain out of the portal");
        assertTrue(motif.contains("teleportPoint"), "the chain aims at the teleportation point");
        assertTrue(motif.indexOf("drawPortal") < motif.indexOf("drawChain"),
                "the portal opens before the chain flies out of it");

        String portal = methodBody(code, "private void drawPortal");
        assertTrue(portal.contains("SpellVfx.beam"), "portal rim from shared beam segments");
        assertTrue(portal.contains("SpellVfx.column"), "portal interior from the shared column");
        assertTrue(portal.contains("SpellVfx.orbit"), "portal swirl from the shared orbit");
        assertTrue(portal.contains("getDirection"), "portal faces the caster");

        String chain = methodBody(code, "private void drawChain");
        assertTrue(chain.contains("SpellVfx.beam"), "chain spine from the shared beam");
        assertTrue(chain.contains("SpellVfx.ring"), "chain links from the shared ring");
        assertTrue(chain.contains("drawAnchorHead"), "the anchor rides the chain head");
        assertTrue(chain.contains("CHAIN_REACH"), "chain length is capped");

        String anchor = methodBody(code, "private void drawAnchorHead");
        assertTrue(anchor.contains("SpellVfx.column"), "anchor shaft from the shared column");
        assertTrue(anchor.contains("SpellVfx.ring"), "anchor crown from the shared ring");

        // Private to this spell: no shared wind-up class touched or reimplemented.
        assertFalse(code.contains("WindUp.begin"), "must not start a second framework wind-up");
        assertFalse(code.contains("new BukkitRunnable"), "no hand-rolled task; the motif hook is reused");
    }

    // ================================================================
    // No raw particles, no NMS, no hardcoded user-facing strings
    // ================================================================

    @Test
    void noRawParticleConstantsAndNoDirectSpawning() {
        String code = code();
        assertFalse(RAW_PARTICLE.matcher(code).find(),
                "no raw Particle constant; MC 1.19-1.26 renames them, use the shared SpellVfx library");
        assertFalse(code.contains("spawnParticle"), "no raw world.spawnParticle; particles go through SpellVfx/ParticleCaster");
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
        // Every action-bar message must come from lang(), keyed under spells.chronicleanchor.
        assertFalse(Pattern.compile("sendActionBar\\([^,]+,\\s*\"").matcher(code).find(),
                "actionbar text must be a lang key, never a hardcoded string");
    }

    // ================================================================
    // Existing language keys
    // ================================================================

    @Test
    void everyUserStringUsesAnExistingLangKey() throws IOException {
        String code = code();
        String lang = readResource("/lang/english.lang");
        for (String key : EXISTING_LANG_KEYS) {
            assertTrue(resolve(lang, key) != null, key + " must ship in english.lang");
        }
        // Every key the spell reads is an existing chronicleanchor key.
        Pattern read = Pattern.compile("lang\\(\\)\\.get\\(\"([^\"]+)\"");
        java.util.regex.Matcher m = read.matcher(code);
        while (m.find()) {
            String key = m.group(1);
            assertTrue(key.startsWith("spells.chronicleanchor."),
                    "lang key " + key + " is not an existing chronicleanchor key");
            assertTrue(resolve(lang, key) != null, key + " read by the spell is missing from english.lang");
        }
    }

    @Test
    void anchorMarkShowsNoRepeatedLabel() {
        String code = code();
        assertTrue(code.contains("SpellMarks.mark(viewer, a.location(), PALETTE, null)"),
                "the repeated anchor label is gone; the outline mark stays");
        assertFalse(code.contains("lang().get(\"spells.chronicleanchor.mark\")"),
                "the mark label is no longer displayed");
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
        String code = code();
        // anchor_duration stat, read from the duration option with a fallback.
        assertTrue(code.contains("getModifiedStat(p, \"anchor_duration\""), "anchor_duration stat preserved");
        assertTrue(code.contains("option(p, \"duration\", 120)"), "duration option preserved");
        // anchor_allies stat, read from the allies option with a fallback.
        assertTrue(code.contains("getModifiedStat(p, \"anchor_allies\""), "anchor_allies stat preserved");
        assertTrue(code.contains("option(p, \"allies\", 3)"), "allies option preserved");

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
        String code = code();
        assertTrue(code.contains("ElementPalette.of(Element.NONE)"), "Element.NONE");
        assertTrue(code.contains("new NumberStatRequirement<>(\"circleLevel\", 8)"), "circle 8 spellbook requirement");
        assertNotNull(ElementPalette.of(Element.NONE));
    }

    // ================================================================
    // Safe teleport + consenting allies
    // ================================================================

    @Test
    void safeDestinationAndConsentingAlliesPreserved() {
        String code = code();
        assertTrue(code.contains("TeleportSafety.isSafePlayerDestination"), "safe destination checks");
        assertTrue(code.contains("TeleportSafety.canTeleportAlly"), "ally teleport safety + Protection");
        assertTrue(code.contains("SpellTargeting.consenting"), "only consenting allies travel");
        assertTrue(code.contains("isChunkLoaded"), "destination chunk must be loaded");
        // No power change / no damage on a UTILITY spell.
        assertFalse(code.contains("damageWithSpell"), "Chronicle Anchor deals no damage");
        assertFalse(code.contains("getPower"), "no power scaling added");
    }

    // ================================================================
    // Cleanup: tasks, marks, quit/death/world change, cancelTasks
    // ================================================================

    @Test
    void cancelTasksClearsEverything() {
        String code = code();
        int start = code.indexOf("public void cancelTasks");
        assertTrue(start >= 0, "cancelTasks override present");
        String body = code.substring(start, code.indexOf('}', start));
        assertTrue(body.contains("clearAll"), "cancelTasks drains every anchor");
        assertTrue(code.contains("markTask") && code.contains("expiryTask"), "both tasks tracked");
    }

    @Test
    void clearAnchorCancelsBothTasksAndClearsMarksAndAftermath() {
        String code = code();
        int start = code.indexOf("private static void clearAnchor");
        assertTrue(start >= 0, "clearAnchor present");
        String body = code.substring(start, code.indexOf("private static void clearAll"));
        assertTrue(body.contains("markTask().cancel()"), "markTask cancelled");
        assertTrue(body.contains("expiryTask().cancel()"), "expiryTask cancelled");
        assertTrue(body.contains("SpellMarks.clear"), "SpellMarks cleared");
        assertTrue(body.contains("CastAftermath.cancel"), "shared aftermath cancelled");
    }

    @Test
    void cleanupOnQuitDeathAndWorldChange() {
        String code = code();
        assertTrue(code.contains("onQuit(PlayerQuitEvent"), "quit cleanup");
        assertTrue(code.contains("onDeath(PlayerDeathEvent"), "death cleanup");
        assertTrue(code.contains("onWorldChange(PlayerChangedWorldEvent"), "world-change cleanup");
        // every handler clears the anchor
        int quit = code.indexOf("onQuit(PlayerQuitEvent");
        int death = code.indexOf("onDeath(PlayerDeathEvent");
        int world = code.indexOf("onWorldChange(PlayerChangedWorldEvent");
        assertTrue(code.substring(quit, quit + 200).contains("clearAnchor"), "quit clears anchor");
        assertTrue(code.substring(death, death + 200).contains("clearAnchor"), "death clears anchor");
        assertTrue(code.substring(world, world + 200).contains("clearAnchor"), "world change clears anchor");
    }

    @Test
    void cancelCastOnUnsafeStillCleansUp() {
        String code = code();
        // placeAnchor refuses unsafe ground with an existing key and cancels the cast.
        assertTrue(code.contains("spells.chronicleanchor.no_safe_location"), "existing no_safe_location key");
        assertTrue(code.contains("spells.chronicleanchor.destination_unsafe"), "existing destination_unsafe key");
        // recall clears the anchor before it returns, and unsafe recall clears it too.
        assertTrue(code.contains("clearAnchor(p.getUniqueId());"), "anchor cleared on recall");
    }

    // ================================================================
    // Grimoire GUI: chest menu, not the NMS lectern
    // ================================================================

    @Test
    void grimoireRightClickOpensTheChestMenuInsteadOfTheLectern() {
        String handler = grimoireCode();
        String interact = methodBody(handler, "public void onInteract");
        assertTrue(interact.contains("new GrimoirePageMenu"), "plain right-click opens the chest GUI");
        assertFalse(interact.contains("openLectern"), "the grimoire click no longer routes to the NMS lectern");
        assertFalse(interact.contains("isSneaking"), "sneaking is no longer needed to reach the chest GUI");
    }

    // ================================================================
    // Source access (FireVfxMigrationTest style)
    // ================================================================

    private static String code() {
        return readSource("src/main/java/me/nagasonic/alkatraz/spells/implementation/ChronicleAnchor.java",
                "ChronicleAnchor");
    }

    private static String grimoireCode() {
        return readSource("src/main/java/me/nagasonic/alkatraz/items/magic/component/handler/grimoire/GrimoireComponentHandler.java",
                "GrimoireComponentHandler");
    }

    private static String readSource(String relative, String className) {
        Path source = source(relative);
        Assumptions.assumeTrue(source != null,
                className + ".java source not reachable; source guards skipped");
        try {
            return stripComments(Files.readString(source, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new AssertionError(className + ".java found at " + source + " but not readable", e);
        }
    }

    private static Path source(String relative) {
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

    /** The body of a method, brace-balanced, so nested loops and conditionals do not truncate it. */
    private static String methodBody(String code, String signature) {
        int start = code.indexOf(signature);
        assertTrue(start >= 0, signature + " present");
        int open = code.indexOf('{', start);
        int depth = 0;
        for (int i = open; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return code.substring(open + 1, i);
        }
        throw new AssertionError("unbalanced method " + signature);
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

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + needle.length())) count++;
        return count;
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
