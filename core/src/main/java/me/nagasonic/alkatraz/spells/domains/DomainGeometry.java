package me.nagasonic.alkatraz.spells.domains;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.ArrayList;
import java.util.List;

/** Pure radial math shared by domain expansion and opposing-border handling. */
public final class DomainGeometry {

    private DomainGeometry() {
    }

    /** A horizontal column coordinate. {@code y} is kept for tile snapshots. */
    public record Tile(int x, int y, int z) {
    }

    /** Result of arbitrating one tile between two active domain fronts. */
    public enum Claim {
        SELF, OTHER, BORDER, FREE
    }

    /**
     * Resolves one tile against a rival domain. Exact ties become neutral border
     * tiles; the strictly closer front claims it. Tiles beyond both radii are free.
     */
    public static Claim claim(double distanceSelf, double distanceOther,
                              int radiusSelf, int radiusOther, double epsilon) {
        if (distanceSelf > radiusSelf) return Claim.FREE;
        if (distanceOther > radiusOther) return Claim.SELF;
        if (isContested(distanceSelf, distanceOther, epsilon)) return Claim.BORDER;
        return distanceSelf < distanceOther ? Claim.SELF : Claim.OTHER;
    }

    /**
     * One spherical shell of blocks, ordered deterministically by x, y then z.
     * Shell 0 is the origin; consecutive shells fill the whole 3D volume.
     */
    public static List<Tile> ring(int centerX, int centerY, int centerZ, int radius) {
        List<Tile> tiles = new ArrayList<>();
        if (radius < 0) return tiles;
        int outer = radius * radius;
        int inner = radius == 0 ? -1 : (radius - 1) * (radius - 1);
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dy = -radius; dy <= radius; dy++) {
                int planar = dx * dx + dy * dy;
                if (planar > outer) continue;
                int maxDz = (int) Math.sqrt(outer - planar);
                for (int dz = -maxDz; dz <= maxDz; dz++) {
                    int distance = planar + dz * dz;
                    if (distance > inner && distance <= outer) {
                        tiles.add(new Tile(centerX + dx, centerY + dy, centerZ + dz));
                    }
                }
            }
        }
        return tiles;
    }

    /** Euclidean distance between two block coordinates. */
    public static double distance(Tile a, Tile b) {
        double dx = a.x() - b.x();
        double dy = a.y() - b.y();
        double dz = a.z() - b.z();
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /** Guards every block access: never force-load a chunk just to transform it. */
    public static boolean isLoaded(World world, Tile tile) {
        return world != null && tile != null
                && world.isChunkLoaded(tile.x() >> 4, tile.z() >> 4);
    }

    private static final BlockFace[] FACES = {
            BlockFace.DOWN, BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.WEST, BlockFace.EAST
    };

    /** Air is left empty; other non-solid blocks and solids touching one are exposed. */
    public static boolean exposed(Block block) {
        Material type = block.getType();
        if (type.isAir()) return false;
        if (!type.isSolid()) return true;
        for (BlockFace face : FACES) {
            if (!block.getRelative(face).getType().isSolid()) return true;
        }
        return false;
    }

    /** Exact ties and near-ties at a shared front are claimed by neither domain. */
    public static boolean isContested(double distanceA, double distanceB, double epsilon) {
        return Math.abs(distanceA - distanceB) <= epsilon;
    }

    /** Opposing elements dampen effects only inside the configured border band. */
    public static double dampen(double distanceToBorder, double band, double factor) {
        return distanceToBorder <= band ? factor : 1.0;
    }
}
