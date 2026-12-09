package me.nagasonic.alkatraz.mobs.goals;

import de.tr7zw.changeme.nbtapi.NBT;
import me.nagasonic.alkatraz.api.mobs.Goal;
import me.nagasonic.alkatraz.api.mobs.GoalFlag;
import me.nagasonic.alkatraz.api.mobs.MobBrainContext;
import me.nagasonic.alkatraz.util.SummonSpawnLocation;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Follows whatever entity is recorded in a configurable persistent-NBT UUID key
 * (default {@code summoner_uuid}), tame-pet style: path toward it when beyond
 * follow-range, teleport to a nearby spot beside it when beyond teleport-range
 * or in another world, and never treat the followed entity as an attack target.
 *
 * <p>A single goal instance is shared by every mob that gets the brain, so the
 * resolved follower is memoised per mob in a weak map rather than on the goal:
 * {@code canStart}, {@code shouldContinue} and {@code tick} would otherwise each
 * re-read the same NBT tag three times per tick. The tag is re-read at most once
 * every {@value #RESOLVE_INTERVAL_TICKS} ticks, and immediately whenever the
 * cached follower is dead.
 */
public class FollowEntityGoal implements Goal {

    private static final double TELEPORT_OFFSET = 1.5;
    private static final double CROSS_WORLD_OFFSET_X = 1.0;
    private static final double CROSS_WORLD_OFFSET_Z = 1.0;
    private static final int UUID_CACHE_LIMIT = 4096;
    private static final Map<String, UUID> UUID_CACHE = new ConcurrentHashMap<>();
    private static final int RESOLVE_INTERVAL_TICKS = 20;
    private static final Map<Mob, FollowCacheEntry> FOLLOW_CACHE =
            Collections.synchronizedMap(new WeakHashMap<>());

    private final FollowEntityConfig config;

    public FollowEntityGoal(FollowEntityConfig config) {
        this.config = config;
    }

    @Override
    public EnumSet<GoalFlag> flags() {
        return EnumSet.of(GoalFlag.MOVE);
    }

    @Override
    public boolean canStart(MobBrainContext ctx) {
        LivingEntity followed = resolveFollowed(ctx);
        if (followed == null) return false;
        if (config.clearTargetWhenFollowed() && ctx.getTarget() == followed) return true;
        return isFar(ctx, followed);
    }

    @Override
    public boolean shouldContinue(MobBrainContext ctx) {
        return canStart(ctx);
    }

    @Override
    public void stop(MobBrainContext ctx) {
        ctx.stopNavigating();
    }

    @Override
    public void tick(MobBrainContext ctx) {
        LivingEntity followed = resolveFollowed(ctx);
        if (followed == null) return;
        if (config.clearTargetWhenFollowed() && ctx.getTarget() == followed) {
            ctx.setTarget(null);
        }
        if (shouldTeleport(ctx, followed)) {
            Location safe = teleportTarget(ctx, followed);
            if (safe != null) {
                ctx.self().teleport(safe);
                ctx.stopNavigating();
                return;
            }
            // No safe surface near the followed entity: do not teleport into a
            // wall or hazard; fall through and path toward them instead.
            if (!sameWorld(ctx, followed)) return;
        }
        if (isFar(ctx, followed) && sameWorld(ctx, followed)) {
            ctx.moveTo(followed.getLocation(), config.speed());
        }
    }

    private boolean isFar(MobBrainContext ctx, LivingEntity followed) {
        if (!sameWorld(ctx, followed)) return true;
        return ctx.self().getLocation().distanceSquared(followed.getLocation())
                > config.followRange() * config.followRange();
    }

    private boolean shouldTeleport(MobBrainContext ctx, LivingEntity followed) {
        if (!sameWorld(ctx, followed)) return true;
        return ctx.self().getLocation().distanceSquared(followed.getLocation())
                > config.teleportRange() * config.teleportRange();
    }

    private static boolean sameWorld(MobBrainContext ctx, LivingEntity followed) {
        return Objects.equals(ctx.self().getWorld(), followed.getWorld());
    }

    @Nullable
    private static Location teleportTarget(MobBrainContext ctx, LivingEntity followed) {
        Location base = followed.getLocation();
        Location desired;
        if (sameWorld(ctx, followed)) {
            Vector v = ctx.self().getLocation().toVector().subtract(base.toVector());
            if (v.lengthSquared() > 0) {
                v.normalize().multiply(TELEPORT_OFFSET);
                desired = base.clone().add(v.getX(), 0, v.getZ());
            } else {
                desired = base.clone().add(CROSS_WORLD_OFFSET_X, 0, CROSS_WORLD_OFFSET_Z);
            }
        } else {
            desired = base.clone().add(CROSS_WORLD_OFFSET_X, 0, CROSS_WORLD_OFFSET_Z);
        }
        return SummonSpawnLocation.closestSurface(desired);
    }

    private LivingEntity resolveFollowed(MobBrainContext ctx) {
        Mob self = ctx.self();
        if (self == null) return null;
        int now = worldTime(self);

        FollowCacheEntry cached = FOLLOW_CACHE.get(self);
        if (cached != null
                && cached.uuidKey.equals(config.followEntityUuidKey())
                && isFresh(now, cached.resolvedAtTime)
                && (cached.entity == null || !cached.entity.isDead())) {
            return cached.entity;
        }

        String rawUuid = NBT.<String>getPersistentData(self, nbt -> nbt.getString(config.followEntityUuidKey()));
        LivingEntity resolved = resolveEntity(rawUuid);
        if (cached != null && cached.uuidKey.equals(config.followEntityUuidKey())) {
            cached.entity = resolved;
        } else {
            cached = new FollowCacheEntry(config.followEntityUuidKey(), resolved, now);
            FOLLOW_CACHE.put(self, cached);
        }
        cached.resolvedAtTime = now;
        return resolved;
    }

    /**
     * World time stands in for the tick counter; a backwards jump (a {@code /time
     * set}) counts as stale so the tag is re-read immediately rather than pinning
     * the entry until the clock catches back up.
     */
    private static boolean isFresh(int now, int resolvedAt) {
        int delta = now - resolvedAt;
        return delta >= 0 && delta < RESOLVE_INTERVAL_TICKS;
    }

    private static int worldTime(Mob self) {
        World world = self.getWorld();
        return world == null ? 0 : (int) world.getTime();
    }

    private static LivingEntity resolveEntity(String rawUuid) {
        if (rawUuid == null || rawUuid.isBlank()) return null;
        UUID followed = parseUuid(rawUuid);
        if (followed == null) return null;
        Entity entity = Bukkit.getEntity(followed);
        if (entity instanceof LivingEntity living && !living.isDead()) return living;
        return null;
    }

    /** Mutable per-mob memo of the last resolution; entries die with the mob. */
    private static final class FollowCacheEntry {
        final String uuidKey;
        LivingEntity entity;
        int resolvedAtTime;

        FollowCacheEntry(String uuidKey, @Nullable LivingEntity entity, int resolvedAtTime) {
            this.uuidKey = uuidKey;
            this.entity = entity;
            this.resolvedAtTime = resolvedAtTime;
        }
    }

    /**
     * Parses (and memoises) the followed UUID. The cache holds strings only, so
     * the goal stays stateless per mob and safe to share between mobs; entries
     * are bounded by the number of distinct followers and the cache is dropped
     * wholesale if it ever grows past a sane limit.
     */
    private static UUID parseUuid(String rawUuid) {
        UUID cached = UUID_CACHE.get(rawUuid);
        if (cached != null) return cached;
        try {
            UUID parsed = UUID.fromString(rawUuid);
            if (UUID_CACHE.size() >= UUID_CACHE_LIMIT) UUID_CACHE.clear();
            UUID_CACHE.put(rawUuid, parsed);
            return parsed;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    /** Immutable per-goal configuration; safe to share across mobs. */
    public record FollowEntityConfig(
            String followEntityUuidKey,
            double followRange,
            double teleportRange,
            double speed,
            boolean clearTargetWhenFollowed) {}
}