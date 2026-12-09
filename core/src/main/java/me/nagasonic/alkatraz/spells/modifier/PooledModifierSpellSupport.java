package me.nagasonic.alkatraz.spells.modifier;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.effect.ActiveEffect;
import me.nagasonic.alkatraz.spells.effect.EffectApplicator;
import me.nagasonic.alkatraz.spells.effect.EffectRegistry;
import me.nagasonic.alkatraz.util.ColorFormat;
import me.nagasonic.alkatraz.util.ParticleCaster;
import me.nagasonic.alkatraz.util.Utils;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Shared cast / expiry logic for Buff and Debuff spells.
 */
public final class PooledModifierSpellSupport {

    private static final Map<String, BukkitTask> expiryTasks = new java.util.concurrent.ConcurrentHashMap<>();

    private static String expiryKey(Spell spell, UUID id) {
        return spell.getId() + ":" + id;
    }

    /**
     * Cancels every pooled-modifier expiry task still pending. Intended for
     * {@code /alkatraz reload}, so old Buff/Debuff definitions do not fire
     * later against rebuilt state.
     */
    public static void clearAllExpiryTasks() {
        for (BukkitTask task : new java.util.ArrayList<>(expiryTasks.values())) {
            try { if (task != null) task.cancel(); } catch (Exception ignored) { }
        }
        expiryTasks.clear();
    }

    private PooledModifierSpellSupport() {}

    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    public static LivingEntity resolveBuffTarget(Player caster, int range) {
        if (caster.isSneaking()) {
            var entity = me.nagasonic.alkatraz.util.Utils.getTargetEntity(caster, range);
            if (entity instanceof Player target
                    && target.isValid()
                    && !target.isDead()
                    && !target.getUniqueId().equals(caster.getUniqueId())) {
                return target;
            }
            return null;
        }
        return caster;
    }

    public static LivingEntity resolveDebuffTarget(Player caster, int range) {
        var entity = me.nagasonic.alkatraz.util.Utils.getTargetEntity(caster, range);
        if (entity instanceof LivingEntity living
                && living.isValid()
                && !living.isDead()
                && !living.getUniqueId().equals(caster.getUniqueId())) {
            return living;
        }
        return null;
    }

    public static LivingEntity resolveMobDebuffTarget(Mob caster, double range) {
        LivingEntity living = caster.getTarget();
        if (living != null && living.isValid() && !living.isDead()) {
            return living;
        }
        return caster.getNearbyEntities(range, range, range).stream()
                .filter(e -> e instanceof LivingEntity entity
                        && !entity.getUniqueId().equals(caster.getUniqueId())
                        && entity.isValid()
                        && !entity.isDead())
                .map(e -> (LivingEntity) e)
                .findFirst()
                .orElse(null);
    }

    public static boolean applyConfiguredModifiers(Player caster,
                                                   LivingEntity target,
                                                   Spell spell,
                                                   String groupId,
                                                   int durationSeconds,
                                                   Map<UUID, List<AppliedModifier>> activeByTarget,
                                                   Color particleColor,
                                                   String casterMessage,
                                                   String targetMessage,
                                                   String expiredMessage) {
        List<AppliedModifier> modifiers =
                CastModifierCollector.fromGroup(spell, caster, groupId);

        if (modifiers.isEmpty()) {
            Utils.sendActionBar(caster, lang().get("pooled.no_effects"));
            return false;
        }

        clearActiveModifiers(target, spell, activeByTarget);

        int durationTicks = durationSeconds * 20;
        for (AppliedModifier modifier : modifiers) {
            if (modifier instanceof PotionAppliedModifier potion) {
                potion.setDurationTicks(durationTicks);
            }
            EffectApplicator.applyModifier(caster, target, modifier, spell, durationTicks);
        }

        activeByTarget.put(target.getUniqueId(), new ArrayList<>(modifiers));

        ModifierExpiry expiry = new ModifierExpiry(target, spell, activeByTarget, expiredMessage);
        BukkitTask task = expiry.runTaskLater(Alkatraz.getInstance(), durationTicks);
        expiryTasks.put(expiryKey(spell, target.getUniqueId()), task);

        spawnCastParticles(target, particleColor);
        float pitch = "debuff".equals(spell.getId()) ? 0.7f : 1.2f;
        target.getWorld().playSound(target.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 0.8f, pitch);

        Utils.sendActionBar(caster, ColorFormat.format(casterMessage));
        if (target instanceof Player targetPlayer
                && !targetPlayer.getUniqueId().equals(caster.getUniqueId())) {
            Utils.sendActionBar(targetPlayer, ColorFormat.format(targetMessage));
        }

        return true;
    }

    public static void clearActiveModifiers(LivingEntity target,
                                            Spell spell,
                                            Map<UUID, List<AppliedModifier>> activeByTarget) {
        BukkitTask task = expiryTasks.remove(expiryKey(spell, target.getUniqueId()));
        if (task != null) task.cancel();
        List<AppliedModifier> previous = activeByTarget.remove(target.getUniqueId());
        if (previous == null) return;
        for (AppliedModifier modifier : previous) {
            for (ActiveEffect effect : EffectRegistry.effectsOn(target.getUniqueId())) {
                if (effect.handle() == modifier) EffectRegistry.remove(effect);
            }
            modifier.remove(target, spell);
        }
    }

    public static void spawnCastParticles(LivingEntity entity, Color color) {
        final Location loc = entity.getLocation().add(0, 1, 0);
        final World world = loc.getWorld();
        final Particle.DustOptions dust = new Particle.DustOptions(color, 0.6F);

        new BukkitRunnable() {
            double angle = 0;
            int ticks = 0;

            @Override
            public void run() {
                if (ticks++ >= 10 || !entity.isValid()) {
                    cancel();
                    return;
                }
                for (int i = 0; i < 3; i++) {
                    double a = angle + (Math.PI * 2 / 3) * i;
                    double x = Math.cos(a) * 0.8;
                    double z = Math.sin(a) * 0.8;
                    double y = ticks * 0.2;
                    var pLoc = loc.clone().add(x, y, z);
                    ParticleCaster.spawn(entity, world, Utils.DUST, pLoc, 0, dust);
                    ParticleCaster.spawn(entity, world, Particle.END_ROD, pLoc, 1, 0, 0, 0, 0.02);
                }
                angle += 0.8;
            }
        }.runTaskTimer(Alkatraz.getInstance(), 0L, 2L);
    }

    private static class ModifierExpiry extends BukkitRunnable {
        private final LivingEntity target;
        private final Spell spell;
        private final Map<UUID, List<AppliedModifier>> activeByTarget;
        private final String expiredMessage;

        ModifierExpiry(LivingEntity target,
                       Spell spell,
                       Map<UUID, List<AppliedModifier>> activeByTarget,
                       String expiredMessage) {
            this.target = target;
            this.spell = spell;
            this.activeByTarget = activeByTarget;
            this.expiredMessage = expiredMessage;
        }

        @Override
        public void run() {
            if (!target.isValid()) {
                List<AppliedModifier> active = activeByTarget.remove(target.getUniqueId());
                expiryTasks.remove(expiryKey(spell, target.getUniqueId()));
                if (active != null) {
                    for (AppliedModifier modifier : active) {
                        for (ActiveEffect effect : EffectRegistry.effectsOn(target.getUniqueId())) {
                            if (effect.handle() == modifier) EffectRegistry.remove(effect);
                        }
                    }
                }
                return;
            }

            List<AppliedModifier> active = activeByTarget.remove(target.getUniqueId());
            expiryTasks.remove(expiryKey(spell, target.getUniqueId()));
            if (active != null) {
                for (AppliedModifier modifier : active) {
                    for (ActiveEffect effect : EffectRegistry.effectsOn(target.getUniqueId())) {
                        if (effect.handle() == modifier) EffectRegistry.remove(effect);
                    }
                    modifier.remove(target, spell);
                }
                if (target instanceof Player player && player.isOnline()) {
                    Utils.sendActionBar(player, ColorFormat.format(expiredMessage));
                }
            }
        }
    }
}
