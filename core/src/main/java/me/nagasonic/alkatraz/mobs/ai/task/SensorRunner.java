package me.nagasonic.alkatraz.mobs.ai.task;

import me.nagasonic.alkatraz.api.ai.task.MemoryKey;
import me.nagasonic.alkatraz.api.ai.task.Sensor;
import me.nagasonic.alkatraz.api.ai.task.TaskBrainContext;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Runs sensors against a {@link TaskBrainContext}, writing observations into the
 * blackboard. {@code HurtBy} is a marker sensor: the damage it records is
 * written by {@link TaskBrainTicker}'s damage listener (it cannot be polled).
 */
public final class SensorRunner {

    /** How long {@code IS_HURT} stays set after damage. */
    public static final long HURT_EXPIRE_TICKS = 200;

    /**
     * Players-only neighbourhood, kept separate from
     * {@link MemoryKey#NEAREST_HOSTILES} so a {@code nearest_players} sensor
     * never clobbers (or gets clobbered by) a {@code nearest_living} sensor
     * in the same brain.
     */
    public static final MemoryKey<List<LivingEntity>> NEAREST_PLAYERS = new MemoryKey<>("nearest_players");

    private SensorRunner() {}

    public static void run(List<Sensor> sensors, TaskBrainContext ctx) {
        for (Sensor sensor : sensors) {
            if (sensor instanceof Sensor.NearestLivingEntities nearest) {
                writeNearest(ctx, nearest.radius(), false);
            } else if (sensor instanceof Sensor.NearestPlayers nearest) {
                writeNearest(ctx, nearest.radius(), true);
            }
            // Sensor.HurtBy and CustomSensor have no polling behaviour in the core engine.
        }
    }

    private static void writeNearest(TaskBrainContext ctx, int radius, boolean playersOnly) {
        LivingEntity entity = ctx.getEntity();
        List<LivingEntity> nearby;
        List<UUID> nearbyIds;
        if (ctx instanceof TaskBrainEngine engine) {
            nearby = engine.nearbyScratch();
            nearbyIds = engine.nearbyScratchIds();
        } else {
            nearby = new ArrayList<>(16);
            nearbyIds = new ArrayList<>(16);
        }
        nearby.clear();
        nearbyIds.clear();
        org.bukkit.Location entityLoc = entity.getLocation();
        double entityX = entityLoc == null ? 0 : entityLoc.getX(),
                entityY = entityLoc == null ? 0 : entityLoc.getY(),
                entityZ = entityLoc == null ? 0 : entityLoc.getZ();
        double radiusSq = (double) radius * radius;
        for (Entity candidate : entity.getNearbyEntities(radius, radius, radius)) {
            if (candidate.equals(entity)) continue;
            if (!(candidate instanceof LivingEntity living)) continue;
            if (playersOnly && !(living instanceof Player)) continue;
            // The living scan feeds NEAREST_HOSTILES: passive creatures
            // (animals, ambient, water passives) must not count as hostiles.
            if (!playersOnly && isPassive(living)) continue;
            org.bukkit.Location candidateLoc = candidate.getLocation();
            if (entityLoc != null && candidateLoc != null) {
                double dx = candidateLoc.getX() - entityX, dy = candidateLoc.getY() - entityY,
                        dz = candidateLoc.getZ() - entityZ;
                if (dx * dx + dy * dy + dz * dz > radiusSq) continue;
            }
            nearby.add(living);
            nearbyIds.add(living.getUniqueId());
        }
        MemoryKey<List<LivingEntity>> key = playersOnly ? NEAREST_PLAYERS : MemoryKey.NEAREST_HOSTILES;
        if (nearby.isEmpty()) {
            ctx.eraseMemory(key);
            return;
        }
        if (unchanged(ctx, key, nearby, nearbyIds)) return;
        ctx.setMemory(key, List.copyOf(nearby));
    }

    private static boolean isPassive(LivingEntity living) {
        return living instanceof org.bukkit.entity.Animals
                || living instanceof org.bukkit.entity.Ambient
                || living instanceof org.bukkit.entity.Fish
                || living instanceof org.bukkit.entity.Squid;
    }

    /**
     * Whether the freshly scanned neighbourhood is the same one already on the
     * blackboard. Compared by id, not by identity: CraftBukkit hands out a new
     * wrapper per entity per tick, so reference equality would never match. The
     * stored list is refreshed every heartbeat anyway, so skipping a redundant
     * write only saves the copy and the blackboard churn.
     */
    private static boolean unchanged(TaskBrainContext ctx, MemoryKey<List<LivingEntity>> key, List<LivingEntity> scanned, List<UUID> scannedIds) {
        List<LivingEntity> stored = ctx.getMemory(key).orElse(null);
        if (stored == null || stored.size() != scanned.size()) return false;
        for (int i = 0; i < scanned.size(); i++) {
            if (!stored.get(i).getUniqueId().equals(scannedIds.get(i))) return false;
        }
        return true;
    }
}