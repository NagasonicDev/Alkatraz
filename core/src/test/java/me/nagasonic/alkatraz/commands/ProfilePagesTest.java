package me.nagasonic.alkatraz.commands;

import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfilePagesTest {

    private static ProfilePages pages() {
        // Stub resolver: only the templates the assertions read are expanded.
        return new ProfilePages(key -> switch (key) {
            case "commands.profile.line" -> "%label%&7: &f%value%";
            case "commands.profile.debug_line" -> "&8%stat%&7: &f%value%";
            case "commands.profile.continuation" -> "commands.profile.continuation %value%";
            default -> key;
        });
    }

    private static MagicProfile profile() {
        return new MagicProfile(UUID.randomUUID());
    }

    @Test
    void buildStartsWithTheOverviewSection() {
        List<ProfilePages.Page> pages = pages().build(profile());
        assertEquals("commands.profile.section.overview", pages.get(0).sectionKey());
    }

    @Test
    void noPageExceedsTheLineLimit() {
        for (ProfilePages.Page page : pages().build(profile())) {
            assertTrue(page.lines().size() <= ProfilePages.MAX_LINES_PER_PAGE,
                    page.sectionKey() + " has " + page.lines().size() + " lines");
        }
    }

    @Test
    void circleLevelAppearsOnTheOverviewPage() {
        MagicProfile p = profile();
        p.setInt("circleLevel", 3);
        List<String> lines = pages().build(p).get(0).lines();
        assertTrue(lines.stream().anyMatch(l -> l.contains("stats.circle_level") && l.contains("3")));
    }

    @Test
    void arcaneKnowledgeKeepsFractionalPrecision() {
        MagicProfile p = profile();
        p.setArcaneKnowledge(12.5);
        List<String> lines = pages().build(p).get(0).lines();
        assertTrue(lines.stream().anyMatch(l -> l.contains("stats.arcane_knowledge") && l.contains("12.5")));
    }

    @Test
    void curatedStatsDoNotRepeatInTheDebugSection() {
        String debug = debugText(pages().build(profile()));
        assertFalse(debug.contains("Casting"));               // shown on the state page
        assertTrue(debug.contains("Equip Sync Fire Affinity")); // shown nowhere else
        assertEquals(1, count(debug, "Equip Sync Fire Affinity"));
    }

    @Test
    void longSetValuesAreChunkedAcrossContinuationLines() {
        MagicProfile p = profile();
        for (int i = 0; i < 40; i++) p.getStringSet("discoveredSpells").add("spell_number_" + i);
        long continuations = pages().build(p).stream()
                .flatMap(pg -> pg.lines().stream())
                .filter(l -> l.startsWith("commands.profile.continuation"))
                .count();
        assertTrue(continuations > 0);
    }

    @Test
    void humanizeMakesStatKeysReadable() {
        assertEquals("Equip Sync Magic Affinity", ProfilePages.humanize("equipSyncMagicAffinity"));
        assertEquals("Mastery Fireball", ProfilePages.humanize("mastery_fireball"));
        assertEquals("Fireball Cooldown", ProfilePages.humanize("fireball_cooldown"));
    }

    private static String debugText(List<ProfilePages.Page> pages) {
        return pages.stream()
                .filter(p -> p.sectionKey().equals("commands.profile.section.debug"))
                .flatMap(p -> p.lines().stream())
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    private static int count(String haystack, String needle) {
        int n = 0;
        for (int i = haystack.indexOf(needle); i >= 0; i = haystack.indexOf(needle, i + needle.length())) n++;
        return n;
    }
}
