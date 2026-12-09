package me.nagasonic.alkatraz.mobs;

import de.tr7zw.changeme.nbtapi.NBT;
import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.config.Config;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.api.mobs.MagicEntityType;
import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Loads per-mob-type elemental stats from {@code mobs/<entity_type>.yml} and
 * stamps them onto <em>vanilla</em> entities as persistent NBT the moment they
 * spawn, so every downstream system (damage calculation, spell targeting, etc.)
 * can read affinities and resistances via {@link #getEntityAffinity} and
 * {@link #getEntityResistance} without touching config again.
 *
 * <p>Magic entities are first stamped with their unscaled profile by
 * {@link MagicEntity#initMagic} during NMS construction — too early to scan
 * for nearby players, because the entity has no final position yet. This
 * listener (and {@link MagicEntities#spawn}) re-stamps them once placed,
 * always recomputed from the base {@link MobProfile}, so re-applying is
 * idempotent rather than cumulative.
 *
 * <h3>NBT keys written</h3>
 * <pre>
 *   &lt;element&gt;_affinity    double  bonus multiplier when the mob casts spells
 *   &lt;element&gt;_resistance  double  damage reduction when the mob is hit
 *   mob_spells            String  comma-separated spell ids
 * </pre>
 *
 * <h3>Player-strength scaling</h3>
 * At spawn, each elemental affinity/resistance gains a configured fraction
 * of the strongest nearby player's matching stat (per element, clamped at
 * zero), so mobs rise to the level of the players around them. With no
 * player nearby the profile values are stamped unchanged. Tuned by
 * {@code mobs.strength_scaling} in config.yml.
 */
public class MobModifier implements Listener {

    /** Default half-extent of the spawn box used for the nearby-player scan. */
    static final double DEFAULT_RADIUS = 50;

    /** Default fraction of the strongest nearby player's affinity added to a spawning mob. */
    static final double DEFAULT_AFFINITY_FACTOR = 0.25;

    /** Default fraction of the strongest nearby player's resistance added to a spawning mob. */
    static final double DEFAULT_RESISTANCE_FACTOR = 0.25;

    /** Resolved {@code mobs.strength_scaling} config; defaults when the key/config is absent. */
    record ScalingConfig(boolean enabled, double radius, double affinityFactor, double resistanceFactor) {}

    /** Strongest per-element player stats seen at spawn; zero when nobody is nearby. */
    record StrongestStats(Map<Element, Double> affinity, Map<Element, Double> resistance) {
        static StrongestStats none() {
            Map<Element, Double> affinity = new EnumMap<>(Element.class);
            Map<Element, Double> resistance = new EnumMap<>(Element.class);
            for (Element element : Element.values()) {
                affinity.put(element, 0.0);
                resistance.put(element, 0.0);
            }
            return new StrongestStats(affinity, resistance);
        }
    }

    /** Cache parsed configs so we only hit disk once per entity type per session. */
    private static final Map<EntityType, MobProfile> PROFILE_CACHE =
            Collections.synchronizedMap(new HashMap<>());

    /** Drops cached profiles so edited mob YAML takes effect on /alkatraz reload. */
    public static void clearProfiles() {
        PROFILE_CACHE.clear();
    }

    // -------------------------------------------------------------------------
    // Spawn handler
    // -------------------------------------------------------------------------

    @EventHandler(ignoreCancelled = true)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        LivingEntity entity = event.getEntity();

        // Magic entities were stamped unscaled by initMagic before placement;
        // re-stamp from their registry profile now that they are in the world.
        if (MagicEntities.isMagicEntity(entity)) {
            applyMagicStrengthScaling(entity);
            return;
        }

        MobProfile profile = getProfile(entity.getType());
        if (profile == null) {
            return; // no config for this mob type — leave it vanilla
        }

        applyProfile(entity, profile);
    }

    // -------------------------------------------------------------------------
    // Profile loading
    // -------------------------------------------------------------------------

    /**
     * Returns the cached {@link MobProfile} for this entity type, loading it
     * from disk on the first call. Returns {@code null} if no config file exists
     * (intentional — most mob types won't have one).
     */
    private MobProfile getProfile(EntityType type) {
        if (PROFILE_CACHE.containsKey(type)) {
            return PROFILE_CACHE.get(type);
        }

        String name = type.name().toLowerCase();
        // Pre-1.20.5 enum names differ from the vanilla ids the files are named after.
        name = switch (name) {
            case "mushroom_cow" -> "mooshroom";
            case "snowman" -> "snow_golem";
            default -> name;
        };
        String path = "mobs/" + name + ".yml";

        // The files live in the data folder, not inside config.yml; checking the
        // plugin config for this path always failed and disabled every profile.
        java.io.File mobFile = new java.io.File(Alkatraz.getInstance().getDataFolder(), path);
        if (!mobFile.isFile()) {
            PROFILE_CACHE.put(type, null);
            return null;
        }

        Config configOpt = ConfigManager.getConfig(path);
        if (configOpt == null) {
            PROFILE_CACHE.put(type, null);
            return null;
        }

        YamlConfiguration cfg = configOpt.get();
        MobProfile profile = new MobProfile(cfg);

        PROFILE_CACHE.put(type, profile);
        return profile;
    }

    // -------------------------------------------------------------------------
    // NBT application
    // -------------------------------------------------------------------------

    /**
     * Writes all profile values onto the entity's persistent NBT, scaled by
     * nearby player strength.
     *
     * <p>The nearby-player scan is computed <em>before</em> entering the NBT
     * lambda (NBT lambdas run synchronously but must not call Bukkit world
     * queries for clarity and future safety).
     */
    private void applyProfile(LivingEntity entity, MobProfile profile) {
        writeScaledStats(entity, profile, true);
    }

    /**
     * Re-stamps a magic entity's affinity/resistance NBT from its registry
     * profile plus nearby player strength. {@code initMagic} stamped the
     * unscaled profile before the entity had a final position, and
     * {@link MagicEntities#spawn} calls this after placement in case no
     * {@code CreatureSpawnEvent} fired for the NMS spawn. Recomputed from the
     * base profile every time, so applying twice yields the same values.
     * Spell ids and the magic type key stamped by {@code initMagic} are left
     * untouched. No-op for non-magic entities or unregistered profiles.
     */
    public static void applyMagicStrengthScaling(LivingEntity entity) {
        Optional<MagicEntityType> type = MagicEntities.getType(entity);
        if (type.isEmpty()) return;
        Optional<MobProfile> profile = MagicEntityRegistry.getProfile(type.get());
        if (profile.isEmpty()) return;
        writeScaledStats(entity, profile.get(), false);
    }

    private static void writeScaledStats(LivingEntity entity, MobProfile profile, boolean includeSpells) {
        ScalingConfig cfg = scalingConfig();
        StrongestStats strongest = strongestNearby(entity, cfg);

        Map<Element, Double> affinities = new EnumMap<>(Element.class);
        Map<Element, Double> resistances = new EnumMap<>(Element.class);
        for (Element element : Element.values()) {
            affinities.put(element, scaledStat(profile.getAffinity(element),
                    strongest.affinity().getOrDefault(element, 0.0), cfg.affinityFactor()));
            resistances.put(element, scaledStat(profile.getResistance(element),
                    strongest.resistance().getOrDefault(element, 0.0), cfg.resistanceFactor()));
        }

        NBT.modifyPersistentData(entity, nbt -> {
            for (Element element : Element.values()) {
                String key = elementKey(element);
                nbt.setDouble(key + "_affinity", affinities.get(element));
                nbt.setDouble(key + "_resistance", resistances.get(element));
            }
            if (includeSpells) {
                nbt.setString("mob_spells", String.join(",", profile.getSpellIds()));
            }
        });
    }

    /**
     * One scaled stat: {@code base + factor * strongest}, with the player stat
     * and the factor each clamped at zero so a negative value can never turn
     * into a penalty. The base is preserved as-is (weaknesses stay weaknesses
     * until the bonus outweighs them).
     */
    static double scaledStat(double base, double strongestPlayerStat, double factor) {
        return base + Math.max(0.0, factor) * Math.max(0.0, strongestPlayerStat);
    }

    /**
     * Strongest affinity and resistance per element across the given
     * profiles, each clamped at zero. Null profiles (player data not loaded
     * yet) are skipped.
     */
    static StrongestStats strongestOf(Collection<MagicProfile> profiles) {
        StrongestStats strongest = StrongestStats.none();
        if (profiles == null) return strongest;
        for (MagicProfile profile : profiles) {
            if (profile == null) continue;
            for (Element element : Element.values()) {
                strongest.affinity().merge(element,
                        Math.max(0.0, profile.getAffinity(element)), Math::max);
                strongest.resistance().merge(element,
                        Math.max(0.0, profile.getResistance(element)), Math::max);
            }
        }
        return strongest;
    }

    private static StrongestStats strongestNearby(LivingEntity entity, ScalingConfig cfg) {
        if (!cfg.enabled()) return StrongestStats.none();
        List<MagicProfile> profiles = new ArrayList<>();
        for (Player player : nearbyPlayers(entity, cfg.radius())) {
            MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
            if (profile != null) profiles.add(profile);
        }
        return strongestOf(profiles);
    }

    /** Reads {@code mobs.strength_scaling} from the reload-safe plugin config snapshot. */
    static ScalingConfig scalingConfig() {
        YamlConfiguration cfg = Alkatraz.getPluginConfig();
        if (cfg == null) {
            return new ScalingConfig(true, DEFAULT_RADIUS, DEFAULT_AFFINITY_FACTOR, DEFAULT_RESISTANCE_FACTOR);
        }
        return new ScalingConfig(
                cfg.getBoolean("mobs.strength_scaling.enabled", true),
                Math.max(0.0, cfg.getDouble("mobs.strength_scaling.radius", DEFAULT_RADIUS)),
                Math.max(0.0, cfg.getDouble("mobs.strength_scaling.affinity_factor", DEFAULT_AFFINITY_FACTOR)),
                Math.max(0.0, cfg.getDouble("mobs.strength_scaling.resistance_factor", DEFAULT_RESISTANCE_FACTOR)));
    }

    /**
     * Collects players inside the spawn box. This reproduces the old
     * {@code Utils.getNearbyLivingEntities(location, 50)} filter exactly — same
     * world, and the same axis-aligned box (a box, not a sphere, which is what
     * {@code CraftWorld.getNearbyEntities(Location, x, y, z)} runs) — but walks
     * the online player list instead of every chunk section in the box and
     * materialising every entity inside it.
     *
     * <p>{@code Entity.getX()} only exists from the 1.20 API onwards, so one
     * {@code Location} per candidate is the floor on this 1.19 baseline.
     */
    private static List<Player> nearbyPlayers(LivingEntity entity, double radius) {
        World world = entity.getWorld();
        List<Player> nearby = new ArrayList<>();
        if (world == null) return nearby;
        Location origin = entity.getLocation();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!world.equals(player.getWorld())) continue;
            Location at = player.getLocation();
            if (Math.abs(at.getX() - origin.getX()) > radius) continue;
            if (Math.abs(at.getY() - origin.getY()) > radius) continue;
            if (Math.abs(at.getZ() - origin.getZ()) > radius) continue;
            nearby.add(player);
        }
        return nearby;
    }

    // -------------------------------------------------------------------------
    // Static NBT readers  (called by damage pipeline etc.)
    // -------------------------------------------------------------------------

    /**
     * Returns the list of spell ids this mob is allowed to cast.
     * Returns an empty list for unmodified mobs.
     */
    public static List<String> getMobSpellIds(LivingEntity entity) {
        String raw = NBT.getPersistentData(entity, nbt -> nbt.getString("mob_spells"));
        if (raw == null || raw.isBlank()) {
            return Collections.emptyList();
        }
        List<String> ids = new ArrayList<>();
        for (String id : raw.split(",")) {
            String trimmed = id.trim();
            if (!trimmed.isEmpty()) {
                ids.add(trimmed);
            }
        }
        return ids;
    }

    /** Reads a stored affinity value directly from NBT. */
    public static double getEntityAffinity(Element element, LivingEntity entity) {
        String key = elementKey(element) + "_affinity";
        Double val = NBT.getPersistentData(entity, nbt -> nbt.getDouble(key));
        return val != null ? val : 0.0;
    }

    /** Reads a stored resistance value directly from NBT. */
    public static double getEntityResistance(Element element, LivingEntity entity) {
        String key = elementKey(element) + "_resistance";
        Double val = NBT.getPersistentData(entity, nbt -> nbt.getDouble(key));
        return val != null ? val : 0.0;
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static String elementKey(Element element) {
        return (element == Element.NONE) ? "magic" : element.name().toLowerCase();
    }
}
