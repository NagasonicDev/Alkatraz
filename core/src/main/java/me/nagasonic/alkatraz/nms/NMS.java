package me.nagasonic.alkatraz.nms;

import me.nagasonic.alkatraz.api.mobs.MagicEntityType;
import me.nagasonic.alkatraz.mobs.ai.AiApplier;
import me.nagasonic.alkatraz.util.Skin;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;

public interface NMS {
    /**
     * Short, collision-resistant team-name suffix derived from all 128 bits of a UUID.
     * UUID.hashCode() is only 32 bits and collides for realistic player counts.
     */
    static String teamSuffix(UUID id) {
        long mixed = id.getMostSignificantBits() ^ Long.rotateLeft(id.getLeastSignificantBits(), 31);
        return java.lang.Long.toUnsignedString(mixed, 36);
    }

    /**
     * Team name for one (viewer, entity) transparent pair. Mixing both UUIDs
     * keeps each pair on its own team, so adding/removing one entity never
     * wipes the viewer's other transparent entities. {@code "s_"} plus a
     * base-36 unsigned long is at most 15 chars.
     */
    static String transparentTeamName(UUID viewerId, UUID entityId) {
        long mixed = viewerId.getMostSignificantBits()
                ^ Long.rotateLeft(viewerId.getLeastSignificantBits(), 31)
                ^ Long.rotateLeft(entityId.getMostSignificantBits(), 17)
                ^ Long.rotateLeft(entityId.getLeastSignificantBits(), 47);
        return "s_" + java.lang.Long.toUnsignedString(mixed, 36);
    }

    default void setInvisible(org.bukkit.entity.Entity target, boolean invis) {
        if (!(target instanceof LivingEntity livingTarget)) return;

        if (invis) {
            livingTarget.addPotionEffect(new PotionEffect(
                    PotionEffectType.INVISIBILITY,
                    Integer.MAX_VALUE,
                    1,
                    false,
                    false,
                    false
            ));
        } else {
            livingTarget.removePotionEffect(PotionEffectType.INVISIBILITY);
        }
    }
    void setTransparent(org.bukkit.entity.Entity e, Player target, boolean trans);
    void fakeArmor(HumanEntity e, Player target, org.bukkit.inventory.ItemStack helmet, org.bukkit.inventory.ItemStack chest, org.bukkit.inventory.ItemStack legs, org.bukkit.inventory.ItemStack boots);
    void fakeExp(Player player, float progress, int level, int totalExp);
    void changeSkin(Player player, List<Player> viewers, Skin skin);
    void changeSkinElse(Player player, List<Player> viewers, Skin skin);
    void registerMagicEntities();
    Optional<Entity> spawnMagicEntity(String key, Location location);

    default Optional<Entity> spawnMagicEntity(MagicEntityType type, Location location) {
        return spawnMagicEntity(type.getId(), location);
    }

    /**
     * Applies a declarative goal brain to a living mob, replacing ALL current
     * goals. Vanilla mobs are supported. Core-driven: delegates to
     * {@link AiApplier#applyGoalBrain(LivingEntity, GoalBrain)}.
     *
     * @param entity the mob to re-wire (must be a {@link org.bukkit.entity.Mob})
     * @param brain  the brain to apply; an empty brain makes the mob passive
     */
    default void applyBrain(org.bukkit.entity.LivingEntity entity, me.nagasonic.alkatraz.api.mobs.GoalBrain brain) {
        AiApplier.applyGoalBrain(entity, brain);
    }

    // -----------------------------------------------------------------------
    // Core-driven AI primitives (implemented once per module, called by core)
    // -----------------------------------------------------------------------

    /**
     * Unwraps a Bukkit living entity into its native
     * {@code net.minecraft.world.entity.Mob} handle, returned as Object so core
     * stays NMS-free.
     */
    Object unwrapMob(org.bukkit.entity.LivingEntity entity);

    /** Removes every goal and target-goal from the native mob's selectors. */
    void wipeGoals(Object nativeMob);

    /** Adds a built native goal to the regular ({@code target=false}) or target selector. */
    void addGoal(Object nativeMob, Object nativeGoal, int priority, boolean target);

    /** Wraps an api {@code Goal} into a native goal using the module's own bridge + context. */
    Object bridgeCustomGoal(Object nativeMob, me.nagasonic.alkatraz.api.mobs.Goal apiGoal);
    default void onEnable(){
        // default: do nothing
    }

    // -----------------------------------------------------------------------
    // Per-player coloured glowing
    // -----------------------------------------------------------------------

    /** Last assigned glow colour per viewer/entity; weak viewer keys keep this tied to viewer lifetime. */
    Map<Player, Map<UUID, ChatColor>> GLOW_COLORS = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Makes an entity appear with a coloured glow outline for a specific player.
     * Uses one scoreboard team per (viewer, colour) pair - reused across every
     * entity glowing in that colour for that viewer - and a raw entity metadata
     * packet to set the glowing flag on only the viewer's client. Registering or
     * unregistering a scoreboard team is expensive and re-broadcasts to every
     * viewer, so the call is idempotent: it only touches the team when something
     * actually changed. Keying on the colour keeps distinct outline colours for
     * the same viewer while still bounding the team count to the palette in use.
     */
    default void setGlowing(Entity entity, Player viewer, ChatColor color) {
        Scoreboard scoreboard = viewer.getScoreboard();
        String teamName = glowTeamName(viewer, color);
        Team team = scoreboard.getTeam(teamName);
        if (team == null) {
            team = scoreboard.registerNewTeam(teamName);
            team.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
        }
        if (color != null && team.getColor() != color) {
            team.setColor(color);
        }
        String entry = glowEntry(entity);
        if (!team.hasEntry(entry)) {
            team.addEntry(entry);
        }
        synchronized (GLOW_COLORS) {
            GLOW_COLORS.computeIfAbsent(viewer, key -> new HashMap<>())
                    .put(entity.getUniqueId(), color);
        }
        sendGlowingPacket(entity, viewer, true);
    }

    /**
     * Removes the per-player glow effect from an entity for a specific viewer.
     */
    default void unsetGlowing(Entity entity, Player viewer) {
        Scoreboard scoreboard = viewer.getScoreboard();
        String entry = glowEntry(entity);
        ChatColor cached;
        synchronized (GLOW_COLORS) {
            Map<UUID, ChatColor> colors = GLOW_COLORS.get(viewer);
            cached = colors == null ? null : colors.remove(entity.getUniqueId());
        }
        if (cached != null) {
            Team cachedTeam = scoreboard.getTeam(glowTeamName(viewer, cached));
            if (cachedTeam != null) {
                if (cachedTeam.hasEntry(entry)) {
                    cachedTeam.removeEntry(entry);
                }
                if (cachedTeam.getEntries().isEmpty()) {
                    cachedTeam.unregister();
                }
            }
        } else {
            // No cached colour: the entry may sit in any colour team, so scan all.
            for (ChatColor color : GlowPalette.COLORS) {
                String teamName = glowTeamName(viewer, color);
                Team team = scoreboard.getTeam(teamName);
                if (team == null) continue;
                if (team.hasEntry(entry)) {
                    team.removeEntry(entry);
                }
                if (team.getEntries().isEmpty()) {
                    team.unregister();
                }
            }
        }
        sendGlowingPacket(entity, viewer, false);
    }

    /**
     * Team name for a viewer's glow teams. The colour is folded into the name so
     * each outline colour gets its own team (a team carries a single colour),
     * which keeps the per-viewer team count bounded by the palette in use rather
     * than by the number of glowing entities.
     */
    private static String glowTeamName(Player viewer, ChatColor color) {
        char colorCode = color == null ? 'f' : color.getChar();
        return "g" + colorCode + teamSuffix(viewer.getUniqueId());
    }

    /**
     * Drops the viewer's glow team entirely, clearing every glowing entry that
     * was registered through {@link #setGlowing(Entity, Player, ChatColor)}.
     * Safe to call when the viewer has no team.
     */
    default void clearGlowing(Player viewer) {
        Map<UUID, ChatColor> tracked;
        synchronized (GLOW_COLORS) {
            tracked = GLOW_COLORS.remove(viewer);
        }
        Scoreboard scoreboard = viewer.getScoreboard();
        for (ChatColor color : GlowPalette.COLORS) {
            Team team = scoreboard.getTeam(glowTeamName(viewer, color));
            if (team != null) {
                team.unregister();
            }
        }
        if (tracked == null) return;
        for (UUID entityId : tracked.keySet()) {
            Entity entity = org.bukkit.Bukkit.getEntity(entityId);
            if (entity != null) sendGlowingPacket(entity, viewer, false);
        }
    }

    /**
     * Sends a {@code ClientboundSetEntityDataPacket} to the viewer to toggle
     * the glowing flag on the given entity. The default implementation uses
     * the global Bukkit API; individual NMS modules may override this with
     * a per-player packet for stealthier glow.
     */
    default void sendGlowingPacket(Entity entity, Player viewer, boolean glowing) {
        // The Bukkit call flips the shared metadata flag for every viewer, so never
        // turn it off while someone else still tracks this entity.
        if (!glowing && trackedByOtherViewer(entity, viewer)) return;
        entity.setGlowing(glowing);
    }

    /** Scoreboard entry for an entity: players are listed by name, everything else by UUID. */
    static String glowEntry(Entity entity) {
        return entity instanceof Player player ? player.getName() : entity.getUniqueId().toString();
    }

    /** Whether any viewer other than {@code viewer} still has a glow registered for the entity. */
    static boolean trackedByOtherViewer(Entity entity, Player viewer) {
        synchronized (GLOW_COLORS) {
            for (Map.Entry<Player, Map<UUID, ChatColor>> entry : GLOW_COLORS.entrySet()) {
                if (entry.getKey() != viewer && entry.getValue().containsKey(entity.getUniqueId())) return true;
            }
        }
        return false;
    }
}

final class GlowPalette {
    private GlowPalette() {}

    static final ChatColor[] COLORS = java.util.Arrays.stream(ChatColor.values())
            .filter(ChatColor::isColor).toArray(ChatColor[]::new);
}
