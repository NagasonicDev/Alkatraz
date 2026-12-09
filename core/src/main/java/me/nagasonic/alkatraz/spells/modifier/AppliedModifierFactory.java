package me.nagasonic.alkatraz.spells.modifier;

import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;

import java.util.Locale;

/**
 * Builds {@link AppliedModifier} instances from YAML impact sections.
 *
 * Supported {@code kind} values:
 * <ul>
 *   <li>{@code attribute} — vanilla attribute (see {@link AttributeAppliedModifier})</li>
 *   <li>{@code stat} — MagicProfile spell modifier (see {@link StatAppliedModifier})</li>
 * </ul>
 */
public final class AppliedModifierFactory {

    private AppliedModifierFactory() {}

    public static AppliedModifier fromConfig(ConfigurationSection section) {
        String kind = section.getString("kind", section.getString("modifier_kind", ""))
                .toLowerCase();
        String description = section.getString("description", "");

        return switch (kind) {
            case "attribute" -> parseAttribute(section, description);
            case "stat" -> parseStat(section, description);
            default -> throw new IllegalArgumentException(
                    "Unknown cast modifier kind '" + kind + "'. Use 'attribute' or 'stat'.");
        };
    }

    private static AppliedModifier parseAttribute(ConfigurationSection section, String description) {
        String attrName = section.getString("attribute", "");
        Attribute attribute = me.nagasonic.alkatraz.util.AttributeCompat.resolve(attrName);
        if (attribute == null) {
            throw new IllegalArgumentException("Unknown attribute '" + attrName + "'.");
        }

        double amount = section.getDouble("amount", 0);
        String opStr = section.getString("operation", "ADD_SCALAR").toUpperCase(Locale.ROOT);
        AttributeModifier.Operation operation = parseOperation(opStr);

        if (description.isBlank()) {
            description = formatAttributeDescription(attribute, amount, operation);
        }
        return new AttributeAppliedModifier(attribute, amount, operation, description);
    }

    private static AppliedModifier parseStat(ConfigurationSection section, String description) {
        String stat = section.getString("stat", "");
        double value = section.getDouble("value", 0);
        if (description.isBlank()) {
            description = "+" + value + " " + stat;
        }
        return new StatAppliedModifier(stat, value, description);
    }

    /**
     * Maps a configured operation name onto the Bukkit enum. The enum was renamed
     * across supported versions: on 1.19/1.20.4 the base-value operation is
     * {@code MULTIPLY} and the final one is {@code MULTIPLY_SCALAR}; on 1.20.5+ they
     * are {@code ADD_SCALAR} and {@code MULTIPLY_SCALAR_1}. Both spellings of each
     * operation are accepted so the same YAML works on every supported version.
     */
    private static AttributeModifier.Operation parseOperation(String opStr) {
        switch (opStr) {
            case "ADD_NUMBER":
                return AttributeModifier.Operation.ADD_NUMBER;
            case "ADD_SCALAR":
            case "MULTIPLY":
                return firstSupported("ADD_SCALAR", "MULTIPLY");
            case "MULTIPLY_SCALAR_1":
            case "MULTIPLY_SCALAR":
                return firstSupported("MULTIPLY_SCALAR_1", "MULTIPLY_SCALAR");
            default:
                throw new IllegalArgumentException("Unsupported attribute operation '" + opStr
                        + "'. Use ADD_NUMBER, ADD_SCALAR or MULTIPLY_SCALAR_1.");
        }
    }

    private static AttributeModifier.Operation firstSupported(String... names) {
        IllegalArgumentException failure = null;
        for (String name : names) {
            try {
                return AttributeModifier.Operation.valueOf(name);
            } catch (IllegalArgumentException e) {
                failure = e;
            }
        }
        throw failure;
    }

    private static String formatAttributeDescription(Attribute attribute,
                                                       double amount,
                                                       AttributeModifier.Operation operation) {
        String name = attribute.name().toLowerCase().replace("generic_", "").replace('_', ' ');
        return switch (operation.name()) {
            case "ADD_NUMBER" -> (amount >= 0 ? "+" : "") + amount + " " + name;
            case "ADD_SCALAR", "MULTIPLY", "MULTIPLY_SCALAR", "MULTIPLY_SCALAR_1" ->
                    (int) (amount * 100) + "% " + name;
            default -> amount + " " + name;
        };
    }
}
