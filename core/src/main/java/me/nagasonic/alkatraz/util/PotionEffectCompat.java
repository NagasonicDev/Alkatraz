package me.nagasonic.alkatraz.util;

import org.bukkit.potion.PotionEffectType;

/**
 * Cross-version potion effect resolution. 1.20.5 renamed several effects
 * (SLOW became SLOWNESS, INCREASE_DAMAGE became STRENGTH, DAMAGE_RESISTANCE
 * became RESISTANCE), so the modern name is tried first and the legacy name
 * is the fallback for older servers.
 */
public final class PotionEffectCompat {

    private PotionEffectCompat() {}

    public static PotionEffectType resolve(String modernName, String legacyName) {
        PotionEffectType type = PotionEffectType.getByName(modernName);
        return type != null ? type : PotionEffectType.getByName(legacyName);
    }

    public static PotionEffectType slowness() {
        return resolve("SLOWNESS", "SLOW");
    }

    public static PotionEffectType strength() {
        return resolve("STRENGTH", "INCREASE_DAMAGE");
    }

    public static PotionEffectType resistance() {
        return resolve("RESISTANCE", "DAMAGE_RESISTANCE");
    }
}
