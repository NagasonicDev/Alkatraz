package me.nagasonic.alkatraz.items.magic.lore;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.magic.attribute.AttributeType;
import me.nagasonic.alkatraz.api.magic.modifier.EngravingDefinition;
import me.nagasonic.alkatraz.api.magic.registry.MagicItemRegistries;
import me.nagasonic.alkatraz.api.magic.registry.MagicKeys;
import me.nagasonic.alkatraz.items.magic.config.SetBonusConfig;
import me.nagasonic.alkatraz.texturepack.TexturePackManager;
import me.nagasonic.alkatraz.util.StringUtils;
import org.bukkit.NamespacedKey;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Builds the detail lore sections shown on magic items, runes, and installed
 * engravings. All methods return raw {@code &}-code strings; callers must apply
 * {@link me.nagasonic.alkatraz.util.ColorFormat#format(String)} before use.
 *
 * <p>Debug/admin-only content is deliberately excluded: {@code command} effects,
 * {@code permission} and {@code event_parameter} conditions, and {@code always}
 * conditions are never rendered.</p>
 */
public final class LoreFormatter {

    private static final String HEADER_FORMAT = "&7&m---&r &6%s &7&m---";

    private LoreFormatter() {}

    /** Lang-backed text with an inline fallback until the key ships in english.lang; null manager (tests) uses the fallback. */
    private static String txt(String key, String fallback, Object... placeholders) {
        if (Alkatraz.getLangManager() != null) {
            String resolved = Alkatraz.getLangManager().get(key, placeholders);
            if (!key.equals(resolved)) {
                return resolved;
            }
        }
        String result = fallback;
        for (int i = 0; i < placeholders.length - 1; i += 2) {
            result = result.replace("%" + placeholders[i] + "%", String.valueOf(placeholders[i + 1]));
        }
        return result;
    }

    public static String formatNumber(double value) {
        if (value == Math.rint(value)) {
            return String.valueOf((long) value);
        }
        return StringUtils.trimTrailingZeroes(String.format(Locale.ROOT, "%.2f", value));
    }

    /** Stat font glyph + trailing space for an attribute key, or empty when none applies. */
    private static String glyphPrefix(String attributeKey) {
        String glyph = TexturePackManager.getStatGlyph(attributeKey);
        return glyph.isEmpty() ? "" : glyph + " ";
    }

    public static List<String> attributeLines(Map<NamespacedKey, Double> attributes) {
        List<String> lines = new ArrayList<>();
        for (Map.Entry<NamespacedKey, Double> entry : attributes.entrySet()) {
            double value = entry.getValue();
            if (value == 0) continue;
            String displayName = MagicItemRegistries.ATTRIBUTE_TYPES.get(entry.getKey())
                    .map(AttributeType::displayName)
                    .orElse(StringUtils.prettifyKey(entry.getKey().getKey()));
            String prefix = glyphPrefix(entry.getKey().getKey());
            lines.add(value > 0
                    ? prefix + "&7" + displayName + ": &a+" + formatNumber(value)
                    : prefix + "&7" + displayName + ": &c" + formatNumber(value));
        }
        return lines;
    }

    /**
     * Full detail block for an installed engraving.
     *
     * @param definition           the engraving definition
     * @param installedTriggerKey  the trigger key stored on the item instance
     */
    public static List<String> engravingBlock(EngravingDefinition definition, NamespacedKey installedTriggerKey) {
        List<String> lines = new ArrayList<>();
        boolean passive = isPassive(definition, installedTriggerKey);
        lines.add("");
        lines.add(String.format(HEADER_FORMAT, StringUtils.prettifyKey(definition.getKey().getKey())));
        if (!passive && installedTriggerKey != null) {
            lines.add(txt("magic_item.lore.trigger", "&7Trigger: &f%trigger%",
                    "trigger", StringUtils.prettifyKey(installedTriggerKey.getKey())));
            MagicItemRegistries.TRIGGER_TYPES.get(installedTriggerKey)
                    .ifPresent(trigger -> lines.add("&8&o" + trigger.description()));
        }
        lines.addAll(attributeLines(definition.attributes()));
        if (!passive) {
            addSections(lines, definition);
        }
        return lines;
    }

    /**
     * Full detail block for a physical rune item.
     */
    public static List<String> runeBlock(EngravingDefinition definition) {
        List<String> lines = new ArrayList<>();
        lines.add("");
        List<String> triggers = triggerKeys(definition.staticConfig());
        if (triggers.isEmpty()) {
            lines.add(txt("magic_item.lore.passive_trigger", "&7Trigger: &fPassive"));
        } else {
            lines.add(txt("magic_item.lore.triggers", "&7Triggers: &f%triggers%",
                    "triggers", triggers.stream()
                            .map(StringUtils::prettifyKey)
                            .collect(Collectors.joining("&7, &f"))));
        }
        lines.addAll(appliesToLines(definition));
        lines.addAll(attributeLines(definition.attributes()));
        addSections(lines, definition);
        return lines;
    }

    /**
     * Set-bonus section for a single set piece, showing every threshold.
     *
     * @param setName the prettified set name (e.g. "ember")
     * @param data    the loaded set data, or {@code null} if the set is unknown
     */
    public static List<String> setBonusBlock(String setName, SetBonusConfig.SetBonusData data) {
        List<String> lines = new ArrayList<>();
        if (data == null) {
            return lines;
        }
        lines.add("");
        lines.add(txt("magic_item.lore.set_bonus_header", "&7&m---&r &6Set Bonus: %set% &7&m---",
                "set", StringUtils.prettifyKey(setName)));
        for (int threshold : data.sortedThresholds()) {
            lines.add(txt("magic_item.lore.set_pieces", "&f(%threshold%) Pieces:", "threshold", threshold));
            for (SetBonusConfig.BonusEntry bonus : data.bonuses.get(threshold)) {
                String displayName = MagicItemRegistries.ATTRIBUTE_TYPES.get(bonus.attribute)
                        .map(AttributeType::displayName)
                        .orElse(StringUtils.prettifyKey(bonus.attribute.getKey()));
                String prefix = glyphPrefix(bonus.attribute.getKey());
                lines.add(bonus.value > 0
                        ? prefix + "&7  " + displayName + ": &a+" + formatNumber(bonus.value)
                        : prefix + "&7  " + displayName + ": &c" + formatNumber(bonus.value));
            }
        }
        return lines;
    }

    private static boolean isPassive(EngravingDefinition definition, NamespacedKey installedTriggerKey) {
        if (installedTriggerKey != null && installedTriggerKey.equals(MagicKeys.alkatraz("passive"))) {
            return true;
        }
        return triggerKeys(definition.staticConfig()).isEmpty();
    }

    private static List<String> appliesToLines(EngravingDefinition definition) {
        List<String> types = definition.allowedItemTypes();
        if (types.isEmpty()) {
            return List.of();
        }
        return List.of(txt("magic_item.lore.applies_to", "&7Applies to: &f%types%",
                "types", types.stream()
                        .map(StringUtils::prettifyKey)
                        .collect(Collectors.joining("&7, &f"))));
    }

    private static void addSections(List<String> lines, EngravingDefinition definition) {
        List<String> conditionLines = visibleLines(conditionLines(configList(definition.staticConfig(), "conditions")));
        if (!conditionLines.isEmpty()) {
            lines.add("");
            lines.add(txt("magic_item.lore.conditions_header", "&7Conditions:"));
            lines.addAll(conditionLines);
        }
        List<String> effectLines = visibleLines(effectLines(configList(definition.staticConfig(), "effects")));
        if (!effectLines.isEmpty()) {
            lines.add("");
            lines.add(txt("magic_item.lore.effects_header", "&7Effects:"));
            lines.addAll(effectLines);
        }
    }

    private static List<String> visibleLines(List<String> raw) {
        List<String> lines = new ArrayList<>(raw.size());
        for (String line : raw) {
            if (line != null) {
                lines.add(line);
            }
        }
        return lines;
    }

    private static List<String> conditionLines(List<?> conditions) {
        List<String> lines = new ArrayList<>();
        for (Object condition : conditions) {
            if (!(condition instanceof Map<?, ?> map)) continue;
            String line = conditionLine(castConfigMap(map));
            if (line != null) {
                lines.add("&7  &f• &r" + line);
            }
        }
        return lines;
    }

    private static List<String> effectLines(List<?> effects) {
        List<String> lines = new ArrayList<>();
        for (Object effect : effects) {
            if (!(effect instanceof Map<?, ?> map)) continue;
            String line = effectLine(castConfigMap(map));
            if (line != null) {
                lines.add("&7  &f• &r" + line);
            }
        }
        return lines;
    }

    private static String conditionLine(Map<String, Object> condition) {
        String type = String.valueOf(condition.get("type"));
        switch (type) {
            case "always", "permission", "event_parameter":
                return null;
            case "cooldown":
                return txt("magic_item.lore.cond_cooldown", "Cooldown of %seconds%s",
                        "seconds", formatNumber(doubleValue(condition, "seconds", 1.0)));
            case "circle_level":
                return txt("magic_item.lore.cond_circle_level", "Requires Circle Level %circle%",
                        "circle", condition.getOrDefault("min_circle", 1));
            case "mana":
                return txt("magic_item.lore.cond_mana", "Requires %comparison% &f%amount% &7mana",
                        "comparison", comparisonWord(String.valueOf(condition.getOrDefault("comparison", "GREATER_OR_EQUAL"))),
                        "amount", formatNumber(doubleValue(condition, "amount", 10.0)));
            case "random":
                return txt("magic_item.lore.cond_random", "%percent%% chance to activate",
                        "percent", formatNumber(doubleValue(condition, "chance", 1.0) * 100));
            case "compare_attribute":
                String attr = String.valueOf(condition.get("attribute"));
                String display = MagicItemRegistries.ATTRIBUTE_TYPES.get(MagicKeys.require(attr))
                        .map(AttributeType::displayName)
                        .orElse(StringUtils.prettifyKey(MagicKeys.require(attr).getKey()));
                return txt("magic_item.lore.cond_compare_attribute", "Requires %comparison% &f%value% &7%attribute%",
                        "comparison", comparisonWord(String.valueOf(condition.getOrDefault("comparison", "GREATER_OR_EQUAL"))),
                        "value", formatNumber(doubleValue(condition, "value", 0.0)),
                        "attribute", display);
            case "spell_element":
                return txt("magic_item.lore.cond_spell_element", "Requires &f%element% &7spells",
                        "element", StringUtils.prettifyKey(String.valueOf(condition.get("element"))));
            case "world":
                Object raw = condition.get("worlds");
                List<String> worlds = raw instanceof List<?> list
                        ? list.stream().map(String::valueOf).collect(Collectors.toList())
                        : List.of();
                return txt("magic_item.lore.cond_world", "Only works in &f%worlds%",
                        "worlds", String.join("&7, &f", worlds));
            case "arcane_knowledge":
                return txt("magic_item.lore.cond_arcane_knowledge", "Requires &f%amount% &7Arcane Knowledge",
                        "amount", formatNumber(doubleValue(condition, "amount", 0.0)));
            case "has_discovered_spell":
                return txt("magic_item.lore.cond_discovered_spell", "Requires discovering &f%spell%",
                        "spell", StringUtils.prettifyKey(String.valueOf(condition.getOrDefault("spell_id", ""))));
            default:
                return null;
        }
    }

    private static String effectLine(Map<String, Object> effect) {
        String type = String.valueOf(effect.get("type"));
        switch (type) {
            case "command":
                return null;
            case "ignite":
                return txt("magic_item.lore.fx_ignite", "Ignites the target for &f%seconds% &9seconds",
                        "seconds", formatNumber(ticksToSeconds(intValue(effect, "duration_ticks", 60))));
            case "heal":
                return txt("magic_item.lore.fx_heal", "Heals you for &f%amount% &9HP",
                        "amount", formatNumber(doubleValue(effect, "amount", 2.0)));
            case "explosion":
                StringBuilder explosion = new StringBuilder(txt("magic_item.lore.fx_explosion", "Creates an explosion of power &f%power%",
                        "power", formatNumber(doubleValue(effect, "power", 2.0))));
                if (boolValue(effect, "set_fire", false)) {
                    explosion.append(" ").append(txt("magic_item.lore.fx_explosion_fire", "(&9ignites fire&7)"));
                }
                if (!boolValue(effect, "break_blocks", true)) {
                    explosion.append(" ").append(txt("magic_item.lore.fx_explosion_no_blocks", "(&9no block damage&7)"));
                }
                return explosion.toString();
            case "damage":
                StringBuilder damage = new StringBuilder(txt("magic_item.lore.fx_damage", "Deals &f%damage% &9damage",
                        "damage", formatNumber(doubleValue(effect, "damage", 1.0))));
                if (boolValue(effect, "bypass_armor", false)) {
                    damage.append(" ").append(txt("magic_item.lore.fx_damage_ignore_armor", "(&9ignores armor&7)"));
                }
                return damage.toString();
            case "apply_potion":
                String potion = StringUtils.prettifyKey(String.valueOf(effect.getOrDefault("effect", "SPEED")));
                int amplifier = intValue(effect, "amplifier", 0);
                String target = "self".equalsIgnoreCase(String.valueOf(effect.get("target")))
                        ? txt("magic_item.lore.fx_target_self", "you")
                        : txt("magic_item.lore.fx_target_other", "the target");
                return txt("magic_item.lore.fx_potion", "Applies &f%potion% %level% &9for &f%seconds% &9seconds to %target%",
                        "potion", potion,
                        "level", StringUtils.toRoman(amplifier + 1),
                        "seconds", formatNumber(ticksToSeconds(intValue(effect, "duration_ticks", 100))),
                        "target", target);
            case "teleport":
                return txt("magic_item.lore.fx_teleport", "Teleports you &f%distance% &9blocks forward",
                        "distance", formatNumber(doubleValue(effect, "distance", 5.0)));
            case "particle":
                return txt("magic_item.lore.fx_particle", "Spawns &f%particle% &9particles",
                        "particle", StringUtils.prettifyKey(String.valueOf(effect.getOrDefault("particle", "FLAME"))));
            case "play_sound":
                return txt("magic_item.lore.fx_sound", "Plays the sound &f%sound%",
                        "sound", StringUtils.prettifyKey(String.valueOf(effect.get("sound"))));
            case "message":
                return txt("magic_item.lore.fx_message", "Displays a message");
            default:
                return null;
        }
    }

    private static double ticksToSeconds(int ticks) {
        return ticks / 20.0;
    }

    private static double doubleValue(Map<String, Object> map, String key, double fallback) {
        Object value = map.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static int intValue(Map<String, Object> map, String key, int fallback) {
        Object value = map.get(key);
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean boolValue(Map<String, Object> map, String key, boolean fallback) {
        Object value = map.get(key);
        return value != null ? Boolean.parseBoolean(String.valueOf(value)) : fallback;
    }

    private static String comparisonWord(String comparison) {
        return switch (comparison) {
            case "GREATER_THAN" -> txt("magic_item.lore.cmp_greater_than", "more than");
            case "LESS_THAN" -> txt("magic_item.lore.cmp_less_than", "less than");
            case "LESS_OR_EQUAL" -> txt("magic_item.lore.cmp_less_or_equal", "at most");
            case "EQUAL" -> txt("magic_item.lore.cmp_equal", "exactly");
            default -> txt("magic_item.lore.cmp_greater_or_equal", "at least");
        };
    }

    private static List<String> triggerKeys(Map<String, Object> staticConfig) {
        Object raw = staticConfig.get("triggers");
        if (raw instanceof List<?> list) {
            return list.stream().map(String::valueOf).collect(Collectors.toList());
        }
        return List.of();
    }

    private static List<?> configList(Map<String, Object> staticConfig, String key) {
        Object raw = staticConfig.get(key);
        if (raw instanceof List<?> list) {
            return list;
        }
        return List.of();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castConfigMap(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }
}
