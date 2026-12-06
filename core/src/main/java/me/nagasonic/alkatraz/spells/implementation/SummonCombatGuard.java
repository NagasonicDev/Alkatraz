package me.nagasonic.alkatraz.spells.implementation;

import de.tr7zw.changeme.nbtapi.NBT;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

/**
 * Prevents summoned companions from being damaged by their own owner and from
 * harming each other. Summons are identified by the persistent NBT flags
 * {@code summoned_zombie}, {@code summoned_knight} and {@code summoned_mount};
 * their owner is the UUID stored under {@code summoner_uuid}.
 */
public final class SummonCombatGuard implements Listener {

    private static final String[] SUMMON_FLAGS = {"summoned_zombie", "summoned_knight", "summoned_mount"};

    /** Flag and owner read in a single persistent-compound lookup. */
    record SummonTag(String summonerUuid, boolean flagged) {}

    /** Any summon flag and owner read in a single persistent-compound lookup. */
    static SummonTag readAnySummonTag(Entity entity) {
        if (entity == null) return null;
        return NBT.getPersistentData(entity, nbt -> {
            boolean zombie = nbt.getBoolean(SUMMON_FLAGS[0]);
            boolean knight = nbt.getBoolean(SUMMON_FLAGS[1]);
            boolean mount = nbt.getBoolean(SUMMON_FLAGS[2]);
            return new SummonTag(nbt.getString("summoner_uuid"), zombie || knight || mount);
        });
    }

    /** True when the entity is any kind of summoned companion. */
    public static boolean isSummon(Entity entity) {
        SummonTag tag = readAnySummonTag(entity);
        return tag != null && tag.flagged();
    }

    /** Flag and owner read in a single persistent-compound lookup. */
    static SummonTag readSummonTag(Entity entity, String flag) {
        return NBT.getPersistentData(entity, nbt -> new SummonTag(nbt.getString("summoner_uuid"), nbt.getBoolean(flag)));
    }

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        if (shouldCancel(event.getDamager(), event.getEntity())) {
            event.setCancelled(true);
        }
    }

    private static boolean shouldCancel(Entity rawDamager, Entity victim) {
        SummonTag victimTag = readAnySummonTag(victim);
        if (victimTag == null || !victimTag.flagged()) return false;
        Entity damager = rawDamager;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Entity shooter) {
            damager = shooter;
        }
        if (damager instanceof Player player) {
            String ownerUuid = victimTag.summonerUuid();
            return ownerUuid != null && ownerUuid.equals(player.getUniqueId().toString());
        }
        SummonTag damagerTag = readAnySummonTag(damager);
        return damagerTag != null && damagerTag.flagged();
    }
}