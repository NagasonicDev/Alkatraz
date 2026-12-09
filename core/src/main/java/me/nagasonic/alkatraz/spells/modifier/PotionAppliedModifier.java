package me.nagasonic.alkatraz.spells.modifier;

import me.nagasonic.alkatraz.spells.Spell;
import org.bukkit.entity.LivingEntity;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

/**
 * Applies a potion effect for the duration of a pooled modifier spell (used for mobs
 * when profile stats are unavailable).
 */
public class PotionAppliedModifier extends AppliedModifier {

    private final PotionEffectType effectType;
    private final int amplifier;
    private int durationTicks;

    public PotionAppliedModifier(PotionEffectType effectType,
                                 int amplifier,
                                 String description) {
        super(description);
        this.effectType = effectType;
        this.amplifier = amplifier;
    }

    public void setDurationTicks(int durationTicks) {
        this.durationTicks = durationTicks;
    }

    /**
     * @return the potion type this modifier applies
     */
    public PotionEffectType getEffectType() {
        return effectType;
    }

    /**
     * @return the potion level this modifier applies, where 0 is level I
     */
    public int getAmplifier() {
        return amplifier;
    }

    /**
     * @return how long the effect runs in ticks, or 0 if the owning spell has not
     *         set it yet — in which case it applies nothing at all
     */
    public int getDurationTicks() {
        return durationTicks;
    }

    @Override
    public void apply(LivingEntity entity, Spell source) {
        if (durationTicks <= 0) return;
        entity.addPotionEffect(new PotionEffect(
                effectType, durationTicks, amplifier, false, true, true));
    }

    @Override
    public void remove(LivingEntity entity, Spell source) {
        if (entity == null || effectType == null) return;
        // Only remove the effect this modifier applied: a vanilla potion of the
        // same type at a different amplifier must survive.
        PotionEffect current = entity.getPotionEffect(effectType);
        if (current != null && current.getAmplifier() == amplifier) {
            entity.removePotionEffect(effectType);
        }
    }
}
