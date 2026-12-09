package me.nagasonic.alkatraz.spells.util;

import me.nagasonic.alkatraz.util.Utils;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Place-then-restore wrapper around {@link TerrainEditor}, and the only owner of a
 * temporary structure's restore ticket. {@link #restore()} is idempotent, and the
 * block budget truncates placement rather than overrunning it.
 *
 * <p>Writes still gate through {@link TerrainEditor#placeBlocks} (Protection) and
 * restore through {@link TerrainEditor#restoreAll} (Protection re-checked per
 * block), so this class adds no new block-writing path.
 */
public final class TemporaryTerrain {

    private static final long OCCUPIED_RESTORE_GRACE_MS = 5_000L;
    private static final double PLAYER_HALF_WIDTH = 0.8;
    private static final double PLAYER_HEIGHT = 1.8;

    private final LivingEntity caster;
    private final int maxBlocks;
    private final Map<Location, Material> originals = new LinkedHashMap<>();
    private boolean restored;
    private long deferUntilMs = -1L;
    private boolean warnedOccupied;

    public TemporaryTerrain(LivingEntity caster, int maxBlocks) {
        this.caster = caster;
        this.maxBlocks = Math.max(0, maxBlocks);
    }

    /** Places {@code material} if the budget allows. Returns the number of blocks placed (0 or 1). */
    public int place(Location loc, Material material) {
        return place(loc, material, null);
    }

    /** Places {@code material} at each target in order until the budget runs out. */
    public int place(Iterable<Location> targets, Material material) {
        if (targets == null) return 0;
        List<Location> locations = new java.util.ArrayList<>();
        for (Location target : targets) {
            if (target != null) locations.add(target);
        }
        // Prefilter players within the batch bounding box once, instead of
        // scanning every world player for every block.
        List<Player> candidates = nearbyPlayers(locations);
        int placed = 0;
        for (Location target : locations) {
            placed += place(target, material, candidates);
        }
        return placed;
    }

    private int place(Location loc, Material material, List<Player> candidates) {
        if (restored || loc == null || loc.getWorld() == null || material == null) return 0;
        Location key = blockKey(loc);
        if (originals.containsKey(key)) return 0;
        if (originals.size() >= maxBlocks) return 0;
        if (candidates == null ? isPlayerOccupied(key) : isPlayerOccupied(key, candidates)) return 0;
        Material original = key.getBlock().getType();
        int placed = TerrainEditor.placeBlocks(caster, List.of(key), material);
        if (placed > 0) originals.put(key, original);
        return placed;
    }

    /**
     * Players standing anywhere near {@code locations}: the per-world bounding
     * box of the locations, expanded, intersected with each world's player list.
     */
    private static List<Player> nearbyPlayers(java.util.Collection<Location> locations) {
        Map<org.bukkit.World, double[]> boundsByWorld = new LinkedHashMap<>();
        for (Location loc : locations) {
            if (loc == null || loc.getWorld() == null) continue;
            double[] bounds = boundsByWorld.computeIfAbsent(loc.getWorld(), world -> new double[]{
                    Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
                    Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
                    Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY});
            bounds[0] = Math.min(bounds[0], loc.getBlockX() - 2);
            bounds[1] = Math.max(bounds[1], loc.getBlockX() + 2);
            bounds[2] = Math.min(bounds[2], loc.getBlockY() - 2);
            bounds[3] = Math.max(bounds[3], loc.getBlockY() + 3);
            bounds[4] = Math.min(bounds[4], loc.getBlockZ() - 2);
            bounds[5] = Math.max(bounds[5], loc.getBlockZ() + 2);
        }
        List<Player> nearby = new java.util.ArrayList<>();
        boundsByWorld.forEach((world, bounds) -> {
            List<Player> players = world.getPlayers();
            if (players == null) return;
            for (Player player : players) {
                if (player == null || !player.isOnline() || player.isDead()) continue;
                Location feet = player.getLocation();
                if (feet.getX() >= bounds[0] && feet.getX() <= bounds[1]
                        && feet.getY() >= bounds[2] && feet.getY() <= bounds[3]
                        && feet.getZ() >= bounds[4] && feet.getZ() <= bounds[5]) {
                    nearby.add(player);
                }
            }
        });
        return nearby;
    }

    /** Restores every recorded block. Calling it twice is a no-op; the second call returns 0. */
    public int restore() {
        if (restored) return 0;
        restored = true;
        deferUntilMs = -1L;
        return TerrainEditor.restoreAll(caster, new TerrainEditor.RestoreTicket(originals));
    }

    /**
     * Timer-restores only when no player is standing in a recorded block. Occupancy
     * delays the restore for five seconds; once that grace expires the warning is
     * shown and the restore proceeds. {@code warningMessage} must already be resolved
     * from the language file by the caller.
     */
    public int restoreWhenClear(long nowMs, Player owner, String warningMessage) {
        if (restored) return 0;
        if (!hasOccupiedBlock()) {
            deferUntilMs = -1L;
            return restore();
        }
        if (deferUntilMs < 0L) deferUntilMs = nowMs + OCCUPIED_RESTORE_GRACE_MS;
        if (nowMs < deferUntilMs) return 0;
        if (!warnedOccupied && owner != null && warningMessage != null) {
            Utils.sendActionBar(owner, warningMessage);
            warnedOccupied = true;
        }
        return restore();
    }

    /** True while a timed restore is waiting for a player to step out of the structure. */
    public boolean isDeferred() {
        return !restored && deferUntilMs >= 0L && hasOccupiedBlock();
    }

    /** True when the block's volume overlaps a living player's body. */
    public static boolean isPlayerOccupied(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        List<Player> players = loc.getWorld().getPlayers();
        return players != null && isPlayerOccupied(loc, players);
    }

    private static boolean isPlayerOccupied(Location loc, List<Player> candidates) {
        if (loc == null || loc.getWorld() == null || candidates == null) return false;
        double centreX = loc.getBlockX() + 0.5;
        double centreZ = loc.getBlockZ() + 0.5;
        int blockY = loc.getBlockY();
        for (Player player : candidates) {
            if (player == null || !player.isOnline() || player.isDead()) continue;
            Location feet = player.getLocation();
            if (feet.getWorld() != null && feet.getWorld() != loc.getWorld()) continue;
            if (Math.abs(feet.getX() - centreX) > PLAYER_HALF_WIDTH
                    || Math.abs(feet.getZ() - centreZ) > PLAYER_HALF_WIDTH) continue;
            if (feet.getY() <= blockY + PLAYER_HEIGHT && feet.getY() + PLAYER_HEIGHT > blockY) return true;
        }
        return false;
    }

    private boolean hasOccupiedBlock() {
        if (originals.isEmpty()) return false;
        // One bounding-box prefilter for the whole structure, instead of a
        // full world-player scan per recorded block.
        List<Player> candidates = nearbyPlayers(originals.keySet());
        if (candidates.isEmpty()) return false;
        for (Location block : originals.keySet()) {
            if (isPlayerOccupied(block, candidates)) return true;
        }
        return false;
    }

    public int size() {
        return originals.size();
    }

    public boolean isRestored() {
        return restored;
    }

    public int remainingBudget() {
        return Math.max(0, maxBlocks - originals.size());
    }

    private static Location blockKey(Location loc) {
        return new Location(loc.getWorld(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }
}
