package me.nagasonic.alkatraz.commands;

import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.progression.AffinityCurveMigrationNotice;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Builds the paginated chat pages of /alkatraz profile.
 * Text comes from a resolver so the class stays unit-testable without a running server.
 */
public final class ProfilePages {

    public static final int MAX_LINES_PER_PAGE = 16;
    private static final int MAX_VALUE_CHARS = 96;
    private static final Element[] ELEMENTS = {
            Element.FIRE, Element.WATER, Element.EARTH, Element.AIR, Element.LIGHT, Element.DARK
    };

    public record Page(String sectionKey, List<String> lines) {}

    private final Function<String, String> lang;

    public ProfilePages(Function<String, String> lang) {
        this.lang = lang;
    }

    public List<Page> build(MagicProfile profile) {
        List<Page> pages = new ArrayList<>();
        Set<String> shown = new HashSet<>();

        // Overview
        List<String> overview = new ArrayList<>();
        overview.add(stat("stats.circle_level", profile.getCircleLevel()));
        overview.add(stat("stats.arcane_knowledge", decimal(profile.getArcaneKnowledge())));
        overview.add(stat("stats.research_points", profile.getResearchPoints()));
        overview.add(stat("stats.stat_points", profile.getStatPoints()));
        overview.add(stat("commands.profile.reset_tokens", profile.getResetTokens()));
        overview.add(stat("commands.profile.cast_mode", profile.getCastMode()));
        String disguise = profile.getDisguise();
        overview.add(stat("commands.profile.disguise", disguise == null || disguise.isEmpty()
                ? lang.apply("commands.profile.none") : disguise));
        overview.add(stat("commands.profile.experience", decimal(profile.getExperience())));
        overview.add(stat("commands.profile.equipment_circle", profile.getEquipmentMaxCircle()));
        shown.addAll(List.of("circleLevel", "equipmentMaxCircle", "arcaneKnowledge", "researchPoints",
                "statPoints", "resetTokens", "castMode", "disguise", "experience"));
        addSection(pages, "commands.profile.section.overview", overview);

        // Mana & Focus
        List<String> mana = new ArrayList<>();
        mana.add(stat("stats.mana", whole(profile.getMana()) + "/" + whole(profile.getMaxMana())));
        mana.add(stat("stats.mana_regen", decimal(profile.getManaRegeneration()) + "/s"));
        mana.add(stat("commands.profile.focus", whole(profile.getFocus()) + "/" + whole(profile.getMaxFocus())));
        mana.add(stat("commands.profile.spell_power", decimal(profile.getSpellPower())));
        mana.add(stat("commands.profile.cast_time", String.format(Locale.ROOT, "%.2fx", profile.getCastTimeMultiplier())));
        shown.addAll(List.of("mana", "maxMana", "manaRegeneration", "focus", "maxFocus",
                "spellPower", "castTimeMultiplier"));
        addSection(pages, "commands.profile.section.mana", mana);

        // Attributes
        List<String> attributes = new ArrayList<>();
        attributes.add(stat("commands.profile.magic_affinity", decimal(profile.getMagicAffinity())));
        attributes.add(stat("commands.profile.magic_resistance", decimal(profile.getMagicResistance())));
        shown.addAll(List.of("magicAffinity", "magicResistance"));
        for (Element element : ELEMENTS) {
            String name = element.name().toLowerCase(Locale.ROOT);
            attributes.add(line("commands.profile.element_line",
                    "element", lang.apply("stats.element_" + name),
                    "affinity", line("stats.affinity", "value", decimal(profile.getAffinity(element))),
                    "resistance", line("stats.resistance", "value", decimal(profile.getResistance(element)))));
            shown.add(name + "Affinity");
            shown.add(name + "Resistance");
        }
        addSection(pages, "commands.profile.section.attributes", attributes);

        // Element Investment
        List<String> elements = new ArrayList<>();
        int totalPoints = 0;
        for (Element element : ELEMENTS) {
            String name = element.name().toLowerCase(Locale.ROOT);
            int points = profile.getPoints(element);
            totalPoints += points;
            elements.add(stat("stats.element_" + name, points));
            shown.add(name + "Points");
        }
        elements.add(stat("commands.profile.total", totalPoints));
        addSection(pages, "commands.profile.section.elements", elements);

        // Spells
        List<String> spells = new ArrayList<>();
        spells.add(line("commands.profile.discovered", "count",
                String.valueOf(profile.getAllDiscoveredSpellTypes().size())));
        addSetLines(spells, "commands.profile.discovered_list", profile.getAllDiscoveredSpellTypes());
        Map<Integer, String> hotbar = new TreeMap<>(profile.getHotbarSpellIds());
        if (!hotbar.isEmpty()) {
            List<String> entries = new ArrayList<>();
            hotbar.forEach((slot, spellId) -> entries.add(slot + " -> " + spellId));
            spells.add(line("commands.profile.hotbar", "value", String.join(", ", entries)));
        }
        addSetLines(spells, "commands.profile.options", profile.getStringSet("spellOptions"));
        addSetLines(spells, "commands.profile.tags", profile.getStringSet("spellTags"));
        for (String key : new TreeSet<>(profile.getInts())) {
            if (!key.startsWith("mastery_") || profile.getInt(key) <= 0) continue;
            spells.add(line("commands.profile.mastery",
                    "spell", humanize(key.substring("mastery_".length())),
                    "value", String.valueOf(profile.getInt(key))));
            shown.add(key);
        }
        for (String key : new TreeSet<>(profile.getLongs())) {
            if (!key.endsWith("_cooldown") || profile.getLong(key) <= 0) continue;
            spells.add(line("commands.profile.cooldown",
                    "spell", humanize(key.substring(0, key.length() - "_cooldown".length())),
                    "value", String.valueOf(profile.getLong(key))));
            shown.add(key);
        }
        shown.addAll(List.of("discoveredSpells", "hotbarSpells", "spellOptions", "spellTags"));
        addSection(pages, "commands.profile.section.spells", spells);

        // Research & Unlocks
        List<String> research = new ArrayList<>();
        addSetLines(research, "commands.profile.research_started", profile.getStringSet("researchStarted"));
        addSetLines(research, "commands.profile.research_completed", profile.getStringSet("researchCompleted"));
        addSetLines(research, "commands.profile.research_progress", profile.getStringSet("researchProgress"));
        addSetLines(research, "commands.profile.research_progress", profile.getStringSet("researchObjectiveProgress"));
        addSetLines(research, "commands.profile.research_rewards", profile.getStringSet("researchRewardsApplied"));
        addSetLines(research, "commands.profile.research_rewards", profile.getStringSet("researchRewardVersions"));
        addSetLines(research, "commands.profile.recipes", profile.getStringSet("unlockedRecipes"));
        shown.addAll(List.of("researchStarted", "researchCompleted", "researchProgress",
                "researchObjectiveProgress", "researchRewardsApplied", "researchRewardVersions",
                "unlockedRecipes"));
        addSection(pages, "commands.profile.section.research", research);

        // World & State
        List<String> state = new ArrayList<>();
        addSetLines(state, "commands.profile.warp_points", profile.getStringSet("warpPoints"));
        for (String flag : List.of("casting", "stealth", "canCast", "starterSpellGranted",
                "tutorialSeen", AffinityCurveMigrationNotice.SEEN_FLAG)) {
            state.add(line("commands.profile.flag",
                    "label", humanize(flag), "value", String.valueOf(profile.getBool(flag))));
            shown.add(flag);
        }
        shown.add("warpPoints");
        addSection(pages, "commands.profile.section.state", state);

        // Debug: everything not presented above, so no stat is ever lost.
        TreeMap<String, List<String>> remaining = new TreeMap<>();
        for (String key : profile.getInts()) {
            if (!shown.contains(key)) remaining.put(key, List.of(String.valueOf(profile.getInt(key))));
        }
        for (String key : profile.getDoubles()) {
            if (!shown.contains(key)) remaining.put(key, List.of(decimal(profile.getDouble(key))));
        }
        for (String key : profile.getFloats()) {
            if (!shown.contains(key)) remaining.put(key, List.of(decimal(profile.getFloat(key))));
        }
        for (String key : profile.getLongs()) {
            if (!shown.contains(key)) remaining.put(key, List.of(String.valueOf(profile.getLong(key))));
        }
        for (String key : profile.getBools()) {
            if (!shown.contains(key)) remaining.put(key, List.of(String.valueOf(profile.getBool(key))));
        }
        for (String key : profile.getStrings()) {
            if (shown.contains(key)) continue;
            String value = profile.getString(key);
            if (value == null || value.isEmpty()) continue;
            remaining.put(key, List.of(value));
        }
        for (String key : profile.getStringSets()) {
            if (shown.contains(key)) continue;
            Collection<String> value = profile.getStringSet(key);
            if (value.isEmpty()) continue;
            remaining.put(key, chunkEntries(new TreeSet<>(value)));
        }
        List<String> debug = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : remaining.entrySet()) {
            List<String> chunks = entry.getValue();
            debug.add(line("commands.profile.debug_line",
                    "stat", humanize(entry.getKey()), "value", chunks.get(0)));
            for (int i = 1; i < chunks.size(); i++) {
                debug.add(line("commands.profile.continuation", "value", chunks.get(i)));
            }
        }
        addSection(pages, "commands.profile.section.debug", debug);

        return pages;
    }

    private void addSetLines(List<String> out, String labelKey, Collection<String> values) {
        if (values == null || values.isEmpty()) return;
        List<String> chunks = chunkEntries(new TreeSet<>(values));
        out.add(line(labelKey, "value", chunks.get(0)));
        for (int i = 1; i < chunks.size(); i++) {
            out.add(line("commands.profile.continuation", "value", chunks.get(i)));
        }
    }

    private static List<String> chunkEntries(SortedSet<String> entries) {
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String entry : entries) {
            if (current.length() > 0 && current.length() + 2 + entry.length() > MAX_VALUE_CHARS) {
                chunks.add(current.toString());
                current.setLength(0);
            }
            if (current.length() > 0) current.append(", ");
            current.append(entry);
        }
        if (current.length() > 0) chunks.add(current.toString());
        return chunks;
    }

    static String humanize(String statKey) {
        String spaced = statKey.replace('_', ' ')
                .replaceAll("(?<=[a-z0-9])(?=[A-Z])", " ");
        List<String> words = new ArrayList<>();
        for (String word : spaced.trim().split("\\s+")) {
            if (word.isEmpty()) continue;
            words.add(Character.toUpperCase(word.charAt(0)) + word.substring(1));
        }
        return String.join(" ", words);
    }

    private void addSection(List<Page> pages, String sectionKey, List<String> lines) {
        for (int start = 0; start < lines.size(); start += MAX_LINES_PER_PAGE) {
            int end = Math.min(start + MAX_LINES_PER_PAGE, lines.size());
            pages.add(new Page(sectionKey, List.copyOf(lines.subList(start, end))));
        }
    }

    private String stat(String labelKey, Object value) {
        return line("commands.profile.line", "label", lang.apply(labelKey), "value", String.valueOf(value));
    }

    private String line(String key, String... placeholders) {
        String result = lang.apply(key);
        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            result = result.replace("%" + placeholders[i] + "%", placeholders[i + 1]);
        }
        return result;
    }

    private static String decimal(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static String whole(double value) {
        return String.valueOf((int) value);
    }
}
