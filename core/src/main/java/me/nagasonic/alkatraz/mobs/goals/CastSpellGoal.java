package me.nagasonic.alkatraz.mobs.goals;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.mobs.Goal;
import me.nagasonic.alkatraz.api.mobs.GoalFlag;
import me.nagasonic.alkatraz.api.mobs.MobBrainContext;
import me.nagasonic.alkatraz.api.mobs.SpellCastConfig;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import me.nagasonic.alkatraz.mobs.MagicEntities;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.util.WandUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.inventory.ItemStack;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class CastSpellGoal implements Goal {

    private static final int WIND_UP_TICKS = 15;

    /** One goal instance is shared by every mob of a brain, so mutable state lives per mob. */
    private static final Map<Mob, CastState> STATES = Collections.synchronizedMap(new WeakHashMap<>());

    private final double castRange;
    private final int globalCooldownTicks;

    public CastSpellGoal(SpellCastConfig config) {
        this.castRange = config.castRange();
        this.globalCooldownTicks = config.cooldownTicks();
    }

    @Override
    public EnumSet<GoalFlag> flags() {
        return EnumSet.of(GoalFlag.LOOK);
    }

    @Override
    public boolean canStart(MobBrainContext ctx) {
        CastState state = state(ctx);
        if (state.cooldownTimer > 0) {
            state.cooldownTimer--;
            return false;
        }
        LivingEntity target = ctx.getTarget();
        if (target == null || target.isDead()) return false;
        if (ctx.distanceSq(target) > castRange * castRange) return false;
        if (!ctx.hasLineOfSight(target)) return false;
        state.selectedSpell = selectSpell(ctx, MagicEntities.getSpells(ctx.self()));
        return state.selectedSpell != null;
    }

    @Override
    public boolean shouldContinue(MobBrainContext ctx) {
        LivingEntity target = ctx.getTarget();
        if (target == null || target.isDead()) return false;
        double range = castRange * 1.2;
        if (ctx.distanceSq(target) > range * range) return false;
        return state(ctx).windUpTimer < WIND_UP_TICKS;
    }

    @Override
    public void start(MobBrainContext ctx) {
        state(ctx).windUpTimer = 0;
    }

    @Override
    public void stop(MobBrainContext ctx) {
        CastState state = state(ctx);
        state.selectedSpell = null;
        state.windUpTimer = 0;
        if (state.castTaskId != -1) {
            Bukkit.getScheduler().cancelTask(state.castTaskId);
            state.castTaskId = -1;
        }
    }

    @Override
    public void tick(MobBrainContext ctx) {
        LivingEntity target = ctx.getTarget();
        if (target == null) return;
        CastState state = state(ctx);
        ctx.lookAt(target.getEyeLocation());
        state.windUpTimer++;
        if (state.windUpTimer >= WIND_UP_TICKS) {
            if (state.selectedSpell == null) {
                state.selectedSpell = selectSpell(ctx, MagicEntities.getSpells(ctx.self()));
            }
            if (state.selectedSpell == null) return;
            fireCast(ctx, state.selectedSpell);
            state.cooldownTimer = globalCooldownTicks;
        }
    }

    private static CastState state(MobBrainContext ctx) {
        return STATES.computeIfAbsent(ctx.self(), mob -> new CastState());
    }

    private Spell selectSpell(MobBrainContext ctx, List<Spell> spells) {
        if (spells == null || spells.isEmpty()) return null;
        int size = spells.size();
        int start = ThreadLocalRandom.current().nextInt(size);
        for (int i = 0; i < size; i++) {
            Spell spell = spells.get((start + i) % size);
            if (spell.canMobCast(ctx.self())) return spell;
        }
        return null;
    }

    private void fireCast(MobBrainContext ctx, Spell spell) {
        if (spell == null) return;
        ItemStack item = ctx.getMainHandItem();
        ItemStack wand = (item != null && item.getType() != Material.AIR && WandUtils.isWand(item)) ? item : null;
        SpellPrepareEvent event = new SpellPrepareEvent(ctx.self(), spell, wand);
        Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return;
        int circleTaskId = spell.circleAction(ctx.self(), event);
        float baseCastTime = spell.getFullCastTime(wand, spell.getCastTime());
        long finalCastTime = (long) (baseCastTime * 20.0f);
        CastState state = state(ctx);
        org.bukkit.scheduler.BukkitTask castTask = Bukkit.getScheduler().runTaskLater(Alkatraz.getInstance(), () -> {
            state.castTaskId = -1;
            Bukkit.getScheduler().cancelTask(circleTaskId);
            if (ctx.self() == null || ctx.self().isDead() || !ctx.self().isValid()) return;
            spell.mobCast(ctx.self(), wand);
        }, finalCastTime);
        state.castTaskId = castTask != null ? castTask.getTaskId() : -1;
    }

    private static final class CastState {
        int cooldownTimer;
        int windUpTimer;
        int castTaskId = -1;
        Spell selectedSpell;
    }
}
