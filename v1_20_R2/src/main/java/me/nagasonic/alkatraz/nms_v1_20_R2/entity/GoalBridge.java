package me.nagasonic.alkatraz.nms_v1_20_R2.entity;

import me.nagasonic.alkatraz.api.mobs.GoalFlag;
import me.nagasonic.alkatraz.api.mobs.MobBrainContext;
import net.minecraft.world.entity.ai.goal.Goal;

import java.util.EnumSet;

public final class GoalBridge extends Goal {

    private final me.nagasonic.alkatraz.api.mobs.Goal apiGoal;
    private final MobBrainContext ctx;

    public GoalBridge(me.nagasonic.alkatraz.api.mobs.Goal apiGoal, MobBrainContext ctx) {
        this.apiGoal = apiGoal;
        this.ctx = ctx;
        setFlags(mapFlags(apiGoal.flags()));
    }

    private static EnumSet<Flag> mapFlags(EnumSet<GoalFlag> apiFlags) {
        EnumSet<Flag> flags = EnumSet.noneOf(Flag.class);
        if (apiFlags.contains(GoalFlag.MOVE)) flags.add(Flag.MOVE);
        if (apiFlags.contains(GoalFlag.LOOK)) flags.add(Flag.LOOK);
        if (apiFlags.contains(GoalFlag.JUMP)) flags.add(Flag.JUMP);
        if (apiFlags.contains(GoalFlag.TARGET)) flags.add(Flag.TARGET);
        return flags;
    }

    private boolean failed;
    private boolean loggedFailure;

    @Override
    public boolean canUse() {
        if (failed) return false;
        try {
            return apiGoal.canStart(ctx);
        } catch (Exception e) {
            markFailed(e);
            return false;
        }
    }

    @Override
    public boolean canContinueToUse() {
        if (failed) return false;
        try {
            return apiGoal.shouldContinue(ctx);
        } catch (Exception e) {
            markFailed(e);
            return false;
        }
    }

    @Override
    public void start() {
        if (failed) return;
        try {
            apiGoal.start(ctx);
        } catch (Exception e) {
            markFailed(e);
        }
    }

    @Override
    public void stop() {
        try {
            apiGoal.stop(ctx);
        } catch (Exception e) {
            markFailed(e);
        }
    }

    @Override
    public void tick() {
        if (failed) return;
        try {
            apiGoal.tick(ctx);
        } catch (Exception e) {
            markFailed(e);
        }
    }

    private void markFailed(Exception e) {
        failed = true;
        if (!loggedFailure) {
            loggedFailure = true;
            java.util.logging.Logger.getLogger("Alkatraz").warning(
                    "Addon goal " + apiGoal.getClass().getSimpleName() + " failed; disabling it: " + e.getMessage());
        }
    }
}
