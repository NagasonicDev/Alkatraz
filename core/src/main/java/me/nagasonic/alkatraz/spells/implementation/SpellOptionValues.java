package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.spells.configuration.SpellOption;
import org.bukkit.entity.Player;

/** Shared numeric spell-option lookup, formerly copied verbatim into every spell. */
final class SpellOptionValues {

    private SpellOptionValues() {
    }

    static double number(SpellOption option, Player player, double fallback) {
        if (option == null) return fallback;
        Object value = option.getSelectedValue(player).getValue();
        return value instanceof Number number ? number.doubleValue() : fallback;
    }
}
