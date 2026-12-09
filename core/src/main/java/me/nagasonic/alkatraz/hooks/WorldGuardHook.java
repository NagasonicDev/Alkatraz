package me.nagasonic.alkatraz.hooks;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.LocalPlayer;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.bukkit.WorldGuardPlugin;
import com.sk89q.worldguard.protection.flags.Flags;
import com.sk89q.worldguard.protection.flags.StateFlag;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import me.nagasonic.alkatraz.Alkatraz;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Compile-time hook into the WorldGuard v7 region flag API.
 *
 * <p>Every guard method returns {@code true} (allowed) when WorldGuard is absent,
 * so the plugin degrades gracefully without it. All flag checks are performed at
 * the location of the action, honouring WorldGuard's native bypass and the
 * {@link Flags} region state for the acting subject.</p>
 */
public final class WorldGuardHook extends PluginHook {

    private static final class Holder {
        private static final WorldGuardHook INSTANCE = new WorldGuardHook();
    }

    public static WorldGuardHook getInstance() {
        return Holder.INSTANCE;
    }

    private WorldGuardHook() {
        super("WorldGuard");
    }

    private volatile RegionContainer regionContainer;

    @Override
    public void ifPresent() {
        if (present) {
            this.regionContainer = WorldGuard.getInstance().getPlatform().getRegionContainer();
            Alkatraz.logInfo("WorldGuard hook registered successfully!");
        }
    }

    private static Player asPlayer(LivingEntity doer) {
        return (doer instanceof Player) ? (Player) doer : null;
    }

    private boolean allows(Location loc, Player subject, StateFlag flag) {
        if (!present) {
            return true;
        }
        RegionContainer container = regionContainer;
        if (container == null) {
            container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            regionContainer = container;
        }
        RegionQuery query = container.createQuery();
        LocalPlayer wgPlayer = subject == null ? null : WorldGuardPlugin.inst().wrapPlayer(subject);
        return query.testState(BukkitAdapter.adapt(loc), wgPlayer, flag);
    }

    /** IDs of the regions applicable at {@code loc}; empty when WorldGuard is absent. */
    public Set<String> regionsAt(Location loc) {
        if (!present || loc == null || loc.getWorld() == null) {
            return Collections.emptySet();
        }
        RegionContainer container = regionContainer;
        if (container == null) {
            container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            regionContainer = container;
        }
        Set<ProtectedRegion> regions = container.createQuery()
                .getApplicableRegions(BukkitAdapter.adapt(loc))
                .getRegions();
        if (regions.isEmpty()) {
            return Collections.emptySet();
        }
        Set<String> ids = new HashSet<>(Math.max(2, regions.size() << 1));
        for (ProtectedRegion region : regions) {
            ids.add(region.getId());
        }
        return ids;
    }

    public boolean canBuild(LivingEntity doer, Location loc) {
        if (!present) {
            return true;
        }
        return allows(loc, asPlayer(doer), Flags.BUILD);
    }

    public boolean canDamage(LivingEntity victim, LivingEntity doer, Location loc) {
        if (!present) {
            return true;
        }
        StateFlag flag = (victim instanceof Player) ? Flags.PVP : Flags.MOB_DAMAGE;
        return allows(loc, asPlayer(doer), flag);
    }

    public boolean canExplode(LivingEntity doer, Location loc) {
        if (!present) {
            return true;
        }
        return allows(loc, asPlayer(doer), Flags.OTHER_EXPLOSION);
    }

    public boolean canTeleport(Player player, Location to) {
        if (!present) {
            return true;
        }
        return allows(to, player, Flags.ENTRY);
    }

    public boolean canSpawnMob(LivingEntity doer, Location loc) {
        if (!present) {
            return true;
        }
        return allows(loc, asPlayer(doer), Flags.MOB_SPAWNING);
    }

    public boolean canIgnite(LivingEntity doer, Location loc) {
        if (!present) {
            return true;
        }
        RegionContainer container = regionContainer;
        if (container == null) {
            container = WorldGuard.getInstance().getPlatform().getRegionContainer();
            regionContainer = container;
        }
        RegionQuery query = container.createQuery();
        Player subject = asPlayer(doer);
        LocalPlayer wgPlayer = subject == null ? null : WorldGuardPlugin.inst().wrapPlayer(subject);
        com.sk89q.worldedit.util.Location adapted = BukkitAdapter.adapt(loc);
        return query.testState(adapted, wgPlayer, Flags.BUILD)
                && query.testState(adapted, wgPlayer, Flags.FIRE_SPREAD)
                && query.testState(adapted, wgPlayer, Flags.LAVA_FIRE);
    }
}
