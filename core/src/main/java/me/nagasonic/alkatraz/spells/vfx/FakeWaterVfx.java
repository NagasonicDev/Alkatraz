package me.nagasonic.alkatraz.spells.vfx;

import me.nagasonic.alkatraz.Alkatraz;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Client-only water blocks used to give water spells a visible shape without particles. */
public final class FakeWaterVfx {
    private static final BlockData WATER = Material.WATER.createBlockData();
    /** Immutable block identity; {@code Location} is mutable, so it cannot be a safe map key. */
    private record BlockPos(String world, int x, int y, int z) {}
    private record Entry(long expiresAtTick) {}
    private static final Map<BlockPos, Entry> LAST = new ConcurrentHashMap<>();
    private static BukkitTask sweeper;
    private static volatile long tickCounter;

    private FakeWaterVfx() {}

    /** Briefly shows water at an otherwise empty block to players who can see the location. */
    public static void show(Location location, long durationTicks) {
        if (location == null) return;
        showAll(List.of(location), durationTicks);
    }

    /**
     * Batch form of {@link #show}: registers every block first, then scans each involved
     * world's players once instead of once per block.
     */
    public static void showAll(Collection<Location> locations, long durationTicks) {
        if (locations == null || locations.isEmpty() || durationTicks < 1) return;
        Map<World, List<Location>> byWorld = new LinkedHashMap<>();
        for (Location location : locations) {
            if (location == null || location.getWorld() == null) continue;
            World world = location.getWorld();
            Block block = world.getBlockAt(location);
            if (!block.isEmpty()) continue;
            Location blockLocation = block.getLocation();
            BlockPos key = new BlockPos(world.getName(), blockLocation.getBlockX(), blockLocation.getBlockY(), blockLocation.getBlockZ());
            LAST.put(key, new Entry(tickCounter + durationTicks));
            byWorld.computeIfAbsent(world, w -> new ArrayList<>()).add(blockLocation);
        }
        if (byWorld.isEmpty()) return;
        ensureSweeper();
        for (Map.Entry<World, List<Location>> entry : byWorld.entrySet()) {
            for (Player player : entry.getKey().getPlayers()) {
                Location playerLocation = player.getLocation();
                for (Location blockLocation : entry.getValue()) {
                    if (playerLocation.distanceSquared(blockLocation) <= 64 * 64) {
                        player.sendBlockChange(blockLocation, WATER);
                    }
                }
            }
        }
    }

    /** One shared task reverting expired entries, instead of a delayed task per block. */
    private static void ensureSweeper() {
        if (sweeper != null) return;
        sweeper = Bukkit.getScheduler().runTaskTimer(Alkatraz.getInstance(), () -> {
            long now = ++tickCounter;
            for (Map.Entry<BlockPos, Entry> entry : new ArrayList<>(LAST.entrySet())) {
                if (entry.getValue().expiresAtTick() <= now) {
                    if (LAST.remove(entry.getKey(), entry.getValue())) {
                        revert(entry.getKey());
                    }
                }
            }
            if (LAST.isEmpty()) {
                sweeper.cancel();
                sweeper = null;
            }
        }, 1L, 1L);
    }

    private static void revert(BlockPos key) {
        World world = Bukkit.getWorld(key.world());
        if (world == null) return;
        Location blockLocation = new Location(world, key.x(), key.y(), key.z());
        BlockData data = world.getBlockAt(blockLocation).getBlockData();
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distanceSquared(blockLocation) <= 64 * 64) {
                player.sendBlockChange(blockLocation, data);
            }
        }
    }

    /** Revert any in-flight client-side water blocks, e.g. on plugin disable. */
    public static void shutdown() {
        if (sweeper != null) {
            sweeper.cancel();
            sweeper = null;
        }
        for (BlockPos key : new ArrayList<>(LAST.keySet())) {
            revert(key);
            LAST.remove(key);
        }
    }
}
