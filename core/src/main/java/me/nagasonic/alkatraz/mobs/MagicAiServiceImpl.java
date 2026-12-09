package me.nagasonic.alkatraz.mobs;

import de.tr7zw.changeme.nbtapi.NBT;
import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.ai.task.MemoryKey;
import me.nagasonic.alkatraz.api.mobs.GoalBrain;
import me.nagasonic.alkatraz.api.mobs.MagicAiService;
import me.nagasonic.alkatraz.api.mobs.MagicEntityType;
import me.nagasonic.alkatraz.mobs.ai.task.TaskBrainEngine;
import me.nagasonic.alkatraz.mobs.ai.task.TaskBrainTicker;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Optional;

/**
 * Core {@link MagicAiService}: routes task-brain mobs through the
 * {@link TaskBrainTicker} so activities (not the flat brain) are applied.
 * (Folds in the former flat-brain base implementation, which was fully
 * overridden here and never instantiated.)
 */
public final class MagicAiServiceImpl implements MagicAiService {

    private static void ensureMainThread(Runnable task) {
        if (Bukkit.isPrimaryThread()) task.run();
        else Bukkit.getScheduler().runTask(Alkatraz.getInstance(), task);
    }

    private static @Nullable String resolveBrainId(LivingEntity entity) {
        String explicit = NBT.getPersistentData(entity, nbt -> nbt.getString(MagicBrains.BRAIN_KEY));
        if (explicit != null && !explicit.isBlank()) return explicit;
        String magicType = NBT.getPersistentData(entity, nbt -> nbt.getString(MagicEntityType.NBT_KEY));
        if (magicType != null && !magicType.isBlank()) return magicType;
        return null;
    }

    @Override
    public boolean setBrain(LivingEntity entity, String brainId) {
        if (entity == null || brainId == null || brainId.isBlank()) return false;
        if (!(entity instanceof Mob)) return false;
        if (!Bukkit.isPrimaryThread()) {
            ensureMainThread(() -> {
                if (entity != null && entity.isValid()) setBrain(entity, brainId);
            });
            return false;
        }
        GoalBrain brain = MagicBrains.brain(brainId);
        if (brain == null) {
            MagicBrains.reload(brainId);
            brain = MagicBrains.brain(brainId);
        }
        if (brain == null) return false;
        NBT.modifyPersistentData(entity, nbt -> { nbt.setString(MagicBrains.BRAIN_KEY, brainId); });
        if (MagicBrains.isTaskBrain(brainId)) {
            TaskBrainTicker.attach(entity);
        } else {
            TaskBrainTicker.detach(entity, true);
            Alkatraz.getNms().applyBrain(entity, brain);
            TaskBrainTicker.track(entity);
        }
        return true;
    }

    @Override
    public boolean reloadBrain(LivingEntity entity) {
        if (entity == null) return false;
        if (!(entity instanceof Mob)) return false;
        if (!Bukkit.isPrimaryThread()) {
            ensureMainThread(() -> {
                if (entity != null && entity.isValid()) reloadBrain(entity);
            });
            return false;
        }
        String brainId = resolveBrainId(entity);
        if (brainId == null) return false;
        MagicBrains.reload(brainId);
        GoalBrain brain = MagicBrains.brain(brainId);
        if (brain == null) return false;
        if (MagicBrains.isTaskBrain(brainId)) {
            TaskBrainTicker.attach(entity);
        } else {
            TaskBrainTicker.detach(entity, true);
            Alkatraz.getNms().applyBrain(entity, brain);
            TaskBrainTicker.track(entity);
        }
        return true;
    }

    @Override
    public int reloadBrains() {
        if (!Bukkit.isPrimaryThread()) {
            ensureMainThread(this::reloadBrains);
            return 0;
        }
        int count = 0;
        HashSet<String> reloaded = new HashSet<>();
        // Tracked mobs only (task-brain engines and flat brains applied via
        // setBrain/reloadBrain/initMagic): scanning every living entity in
        // every world on the main thread stalls the reload on large servers.
        for (LivingEntity entity : TaskBrainTicker.trackedEntities()) {
            if (!(entity instanceof Mob)) continue;
            String brainId = resolveBrainId(entity);
            if (brainId == null) continue;
            if (reloaded.add(brainId)) MagicBrains.reload(brainId);
            GoalBrain brain = MagicBrains.brain(brainId);
            if (brain == null) continue;
            if (MagicBrains.isTaskBrain(brainId)) {
                TaskBrainTicker.attach(entity);
            } else {
                TaskBrainTicker.detach(entity, true);
                Alkatraz.getNms().applyBrain(entity, brain);
                TaskBrainTicker.track(entity);
            }
            count++;
        }
        return count;
    }

    @Override
    public boolean clearBrain(LivingEntity entity) {
        if (entity == null) return false;
        if (!(entity instanceof Mob)) return false;
        Runnable core = () -> {
            TaskBrainTicker.detach(entity, true);
            TaskBrainTicker.untrack(entity);
            NBT.modifyPersistentData(entity, nbt -> {
                nbt.removeKey(MagicBrains.BRAIN_KEY);
                nbt.removeKey(TaskBrainTicker.ACTIVITY_KEY);
                nbt.removeKey(TaskBrainTicker.MEMORY_KEY);
            });
            Alkatraz.getNms().applyBrain(entity, GoalBrain.builder().build());
        };
        if (Bukkit.isPrimaryThread()) {
            core.run();
        } else {
            ensureMainThread(() -> {
                if (entity != null && entity.isValid()) core.run();
            });
        }
        return true;
    }

    @Override
    public <T> boolean setMemory(LivingEntity entity, MemoryKey<T> key, T value) {
        if (entity == null || key == null || value == null) return false;
        if (!Bukkit.isPrimaryThread()) {
            ensureMainThread(() -> setMemory(entity, key, value));
            return false;
        }
        TaskBrainEngine engine = TaskBrainTicker.engine(entity);
        if (engine == null) return false;
        engine.setMemory(key, value);
        return true;
    }

    @Override
    public <T> boolean setMemoryWithExpiry(LivingEntity entity, MemoryKey<T> key, T value, long expireTicks) {
        if (entity == null || key == null || value == null) return false;
        if (!Bukkit.isPrimaryThread()) {
            ensureMainThread(() -> setMemoryWithExpiry(entity, key, value, expireTicks));
            return true;
        }
        TaskBrainEngine engine = TaskBrainTicker.engine(entity);
        if (engine == null) return false;
        engine.setMemoryWithExpiry(key, value, expireTicks);
        return true;
    }

    @Override
    public <T> Optional<T> getMemory(LivingEntity entity, MemoryKey<T> key) {
        if (entity == null || key == null) return Optional.empty();
        TaskBrainEngine engine = TaskBrainTicker.engine(entity);
        if (engine == null) return Optional.empty();
        return engine.getMemory(key);
    }

    @Override
    public boolean eraseMemory(LivingEntity entity, MemoryKey<?> key) {
        if (entity == null || key == null) return false;
        if (!Bukkit.isPrimaryThread()) {
            ensureMainThread(() -> eraseMemory(entity, key));
            return true;
        }
        TaskBrainEngine engine = TaskBrainTicker.engine(entity);
        if (engine == null) return false;
        engine.eraseMemory(key);
        return true;
    }

    @Override
    public boolean overrideActivity(LivingEntity entity, @Nullable String activityId) {
        if (entity == null) return false;
        if (!Bukkit.isPrimaryThread()) {
            ensureMainThread(() -> overrideActivity(entity, activityId));
            return false;
        }
        return TaskBrainTicker.setPinnedActivity(entity, activityId);
    }

    @Override
    public boolean setAttribute(LivingEntity entity, String name, double value) {
        if (entity == null || name == null || name.isBlank()) return false;
        if (!Bukkit.isPrimaryThread()) {
            ensureMainThread(() -> setAttribute(entity, name, value));
            return true;
        }
        Attribute attribute = null;
        String key = name.trim().toUpperCase().replace('-', '_');
        for (Attribute candidate : Attribute.values()) {
            if (candidate.name().equals(key)) {
                attribute = candidate;
                break;
            }
        }
        if (attribute == null) return false;
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) return false;
        instance.setBaseValue(value);
        return true;
    }

    @Override
    public @Nullable String getBrain(LivingEntity entity) {
        if (entity == null) return null;
        return resolveBrainId(entity);
    }

    @Override
    public Optional<String> currentActivity(LivingEntity entity) {
        if (entity == null) return Optional.empty();
        TaskBrainEngine engine = TaskBrainTicker.engine(entity);
        if (engine == null) return Optional.empty();
        return Optional.of(engine.currentActivity());
    }
}