package me.nagasonic.alkatraz.spells.util;

import me.nagasonic.alkatraz.Alkatraz;
import org.bukkit.entity.Boss;
import org.bukkit.entity.LivingEntity;

/**
 * Applies boss resistance to spell damage in the central damage funnel.
 * Bosses (Ender Dragon, Wither) take a fraction of incoming spell damage.
 */
public final class BossGuard {

    private static final double DEFAULT_MULTIPLIER = 0.6;

    private BossGuard() {}

    public static boolean isBoss(LivingEntity entity) {
        return entity instanceof Boss;
    }

    /**
     * Pure scaling used by tests and callers that already resolved the multiplier.
     * The multiplier is clamped to {@code [0, 1]} so a bad config value can never
     * heal a boss or amplify spell damage.
     */
    public static double scaleDamage(LivingEntity target, double damage, double multiplier) {
        if (!isBoss(target)) {
            return damage;
        }
        return damage * Math.max(0.0, Math.min(1.0, multiplier));
    }

    /**
     * Scales damage using {@code combat.boss_damage_multiplier} from config.yml.
     * Reads the reload-safe plugin config snapshot, falling back to the default
     * when the key is missing.
     */
    public static double scaleDamage(LivingEntity target, double damage) {
        return scaleDamage(target, damage,
                Alkatraz.getPluginConfig().getDouble("combat.boss_damage_multiplier", DEFAULT_MULTIPLIER));
    }
}
