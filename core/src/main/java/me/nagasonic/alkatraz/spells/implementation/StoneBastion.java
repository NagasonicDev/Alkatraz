package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import me.nagasonic.alkatraz.hooks.Protection;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.configuration.SpellOption;
import me.nagasonic.alkatraz.spells.configuration.requirement.implementation.NumberStatRequirement;
import me.nagasonic.alkatraz.spells.spellbooks.Spellbook;
import me.nagasonic.alkatraz.spells.util.BossGuard;
import me.nagasonic.alkatraz.spells.util.SpellTargeting;
import me.nagasonic.alkatraz.spells.util.SummonLimits;
import me.nagasonic.alkatraz.spells.util.TeleportSafety;
import me.nagasonic.alkatraz.spells.vfx.CastCircle;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import me.nagasonic.alkatraz.spells.vfx.SpellVfx;
import me.nagasonic.alkatraz.util.AttributeCompat;
import me.nagasonic.alkatraz.util.Utils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Monster;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Circle 7 EARTH DENIAL: raises a living stone guardian (an iron golem with AI off, so it
 * never attacks) that escorts or anchors beside the caster. It periodically taunts hostile
 * mobs that are hunting protected players onto itself and intercepts their projectiles
 * passing near it, taking the damage itself. One guardian per caster, finite by timer
 * and health; {@link SummonLimits} registration is only a shared backstop, the map here
 * enforces one-per-caster by settling the old guardian once a new cast has validated.
 */
public class StoneBastion extends Spell implements Listener {

    private static final ElementPalette.Palette PALETTE = ElementPalette.of(Element.EARTH);
    /** Scoreboard tag marking a mob that must never be taunted (scripted/named encounters). */
    private static final String TAUNT_IMMUNE_TAG = "alkatraz_taunt_immune";
    /** Horizontal chase speed in blocks per tick (~5.6 blocks/second, a brisk walk). */
    private static final double FOLLOW_SPEED = 0.28;
    /** Stop chasing once this close (horizontal, squared) to the follow point. */
    private static final double FOLLOW_TOLERANCE_SQ = 2.25;
    private static final long WATCH_PERIOD = 5L;

    private static final Map<UUID, Guardian> LIVE = new ConcurrentHashMap<>();
    private volatile boolean listenerRegistered = false;

    // Server-side balance tuning, loaded from spells/stone_bastion.yml (summon:/protection:).
    private int durationSeconds = 45;
    private int spawnRange = 12;
    private double followDistance = 3.0;
    private double leashDistance = 14.0;
    private int maxActiveGlobal = 20;
    private double tauntRadius = 10.0;
    private int tauntIntervalTicks = 40;
    private int maxTaunted = 6;
    private int maxProtected = 5;
    private double interceptRadius = 3.0;
    private boolean interceptHostileMobProjectiles = true;
    private boolean interceptBossProjectiles = false;
    private boolean tauntBosses = false;

    private static final class Guardian {
        final UUID guardianId;
        final UUID ownerId;
        final boolean escort;
        final Location anchor;
        final double guardRadius;
        final double maxHp;
        final Set<UUID> taunted = new HashSet<>();
        BukkitTask task;
        int ticks;
        int ticksSincePulse;
        Location lastLoc;
        int stuckTicks;
        boolean warned50;
        boolean warned25;

        Guardian(UUID guardianId, UUID ownerId, boolean escort, Location anchor,
                 double guardRadius, double maxHp) {
            this.guardianId = guardianId;
            this.ownerId = ownerId;
            this.escort = escort;
            this.anchor = anchor;
            this.guardRadius = guardRadius;
            this.maxHp = maxHp;
        }
    }

    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    public StoneBastion(String type) {
        super(type);
        ensureListener();
    }

    private void ensureListener() {
        if (listenerRegistered) return;
        synchronized (StoneBastion.class) {
            if (!listenerRegistered) {
                Bukkit.getPluginManager().registerEvents(this, Alkatraz.getInstance());
                listenerRegistered = true;
            }
        }
    }

    @Override
    public void loadConfiguration() {
        Alkatraz.getInstance().saveConfig("spells/stone_bastion_options.yml");
        Alkatraz.getInstance().save("spells/stone_bastion.yml");
        YamlConfiguration spellConfig = ConfigManager.getConfig("spells/stone_bastion.yml").get();
        loadCommonConfig(spellConfig);
        loadOptions();
        durationSeconds = clampInt(spellConfig.getInt("summon.duration", 45), 5, 300);
        spawnRange = clampInt(spellConfig.getInt("summon.spawn_range", 12), 1, 32);
        followDistance = clampDouble(spellConfig.getDouble("summon.follow_distance", 3.0), 0.0, 6.0);
        leashDistance = clampDouble(spellConfig.getDouble("summon.leash_distance", 14.0), 4.0, 64.0);
        maxActiveGlobal = clampInt(spellConfig.getInt("summon.max_active_global", 20), 1, 200);
        tauntRadius = clampDouble(spellConfig.getDouble("protection.taunt_radius", 10.0), 1.0, 32.0);
        tauntIntervalTicks = clampInt(spellConfig.getInt("protection.taunt_interval_ticks", 40), 10, 400);
        maxTaunted = clampInt(spellConfig.getInt("protection.max_taunted_hostiles", 6), 0, 32);
        maxProtected = clampInt(spellConfig.getInt("protection.max_protected_party_members", 5), 1, 10);
        interceptRadius = clampDouble(spellConfig.getDouble("protection.projectile_intercept_radius", 3.0), 0.5, 8.0);
        interceptHostileMobProjectiles = spellConfig.getBoolean("protection.intercept_hostile_mob_projectiles", true);
        interceptBossProjectiles = spellConfig.getBoolean("protection.intercept_boss_projectiles", false);
        tauntBosses = spellConfig.getBoolean("protection.taunt_bosses", false);
    }

    @Override
    public int circleAction(LivingEntity caster, SpellPrepareEvent e) {
        return CastCircle.start(this, caster, e);
    }

    @Override
    public void castAction(Player p, ItemStack wand) {
        if (p.isDead() || p.getWorld() == null) {
            cancelCast(p);
            return;
        }
        boolean escort = !"anchor".equalsIgnoreCase(stringOption(p, "formation", "escort"));
        double guardRadius = clampDouble(option(p, "guard_radius", 8), 1.0, 16.0);
        double hp = clampDouble(option(p, "guardian_health", 48), 16.0, 96.0);

        // Resolve and validate the spawn point first; the old guardian is only
        // dismissed once the new cast is known to commit.
        Location spawn;
        Location anchor = null;
        if (escort) {
            spawn = safeSpotNear(p.getLocation());
            if (spawn == null) {
                Utils.sendActionBar(p, lang().get("spells.stonebastion.unsafe_spawn"));
                cancelCast(p);
                return;
            }
        } else {
            Block target = p.getTargetBlockExact(spawnRange);
            if (target == null) {
                Utils.sendActionBar(p, lang().get("spells.stonebastion.anchor_failed"));
                cancelCast(p);
                return;
            }
            spawn = target.getLocation().add(0.5, 1.0, 0.5);
            spawn.setYaw(p.getLocation().getYaw());
            spawn.setPitch(0.0f);
            if (!isSafeSpawn(spawn) || !Protection.spawnMob(p, spawn)) {
                Utils.sendActionBar(p, lang().get("spells.stonebastion.anchor_failed"));
                cancelCast(p);
                return;
            }
            anchor = spawn.clone();
        }
        if (LIVE.size() >= maxActiveGlobal) {
            Utils.sendActionBar(p, lang().get("spells.stonebastion.limit_reached"));
            cancelCast(p);
            return;
        }

        settle(p.getUniqueId());

        IronGolem golem = spawn.getWorld().spawn(spawn, IronGolem.class, g -> {
            g.setAI(false);
            g.setPersistent(false);
            g.setSilent(true);
            g.setRemoveWhenFarAway(false);
            g.setCollidable(false);
            g.setPlayerCreated(true);
            AttributeCompat.setBase(g, "max_health", hp);
            AttributeCompat.setBase(g, "attack_damage", 0);
        });
        double maxHp = AttributeCompat.maxHealth(golem);
        try {
            golem.setHealth(Math.min(hp, maxHp));
        } catch (IllegalArgumentException ignored) {
            // Attribute absent on this version; the spawned health stands.
        }
        if (!SummonLimits.register(p, golem, 64)) {
            golem.remove();
            return;
        }

        Guardian guardian = new Guardian(golem.getUniqueId(), p.getUniqueId(), escort, anchor,
                guardRadius, maxHp > 0 ? maxHp : hp);
        LIVE.put(p.getUniqueId(), guardian);

        SpellVfx.column(PALETTE.deep(), p, spawn, 2.8, 0.9, 3, 10, 0.5);
        SpellVfx.ring(PALETTE.accent(), p, spawn, 2.5, 28, 0, 0.2);
        SpellVfx.nova(PALETTE.core(), p, spawn.clone().add(0, 0.8, 0), 1.4, 20);
        spawn.getWorld().playSound(spawn, Sound.BLOCK_STONE_PLACE, 1.2f, 0.6f);
        spawn.getWorld().playSound(spawn, Sound.BLOCK_STONE_BREAK, 0.8f, 0.7f);

        guardian.task = new BukkitRunnable() {
            @Override
            public void run() {
                tickGuardian(guardian);
            }
        }.runTaskTimer(Alkatraz.getInstance(), WATCH_PERIOD, WATCH_PERIOD);

        Utils.sendActionBar(p, lang().get("spells.stonebastion.summoned")
                .replace("{seconds}", String.valueOf(durationSeconds)));
    }

    @Override
    public void mobCastAction(Mob caster, ItemStack wand) {
    }

    private void tickGuardian(Guardian guardian) {
        guardian.ticks += (int) WATCH_PERIOD;
        Entity entity = Bukkit.getEntity(guardian.guardianId);
        Player owner = Bukkit.getPlayer(guardian.ownerId);
        if (!(entity instanceof IronGolem golem) || !golem.isValid() || golem.isDead()
                || golem.getHealth() <= 0
                || owner == null || !owner.isOnline() || owner.isDead()
                || owner.getWorld() != golem.getWorld()
                || guardian.ticks >= durationSeconds * 20) {
            settle(guardian.ownerId);
            return;
        }

        if (guardian.escort) {
            driveEscort(guardian, owner, golem);
        } else {
            driveAnchor(guardian, golem);
        }

        guardian.ticksSincePulse += (int) WATCH_PERIOD;
        if (guardian.ticksSincePulse >= tauntIntervalTicks) {
            guardian.ticksSincePulse = 0;
            pulseTaunt(guardian, owner, golem);
        }

        double fraction = guardian.maxHp > 0 ? golem.getHealth() / guardian.maxHp : 1.0;
        Location at = golem.getLocation();
        if (!guardian.warned50 && fraction <= 0.5) {
            guardian.warned50 = true;
            damageCue(owner, golem, at);
        }
        if (!guardian.warned25 && fraction <= 0.25) {
            guardian.warned25 = true;
            damageCue(owner, golem, at);
        }
        if (guardian.ticks % 20 == 0) {
            SpellVfx.ring(PALETTE.deep(), owner, at.clone().add(0, 0.2, 0), 0.9, 10,
                    guardian.ticks * 0.2, 0.15);
        }
    }

    // shortcut: velocity steering + one-block hop instead of Paper's Pathfinder API,
    // which is absent from the Spigot 1.19 API core compiles against. Upgrade when
    // core targets a Paper-only API baseline; stuck guardians fall back to leash reposition.
    private void driveEscort(Guardian guardian, Player owner, IronGolem golem) {
        Location at = golem.getLocation();
        Location ownerLoc = owner.getLocation();
        Vector facing = ownerLoc.getDirection().setY(0);
        if (facing.lengthSquared() < 1e-4) facing = new Vector(0, 0, 1);
        facing.normalize().multiply(followDistance);
        Location desired = ownerLoc.clone().add(-facing.getX(), 0, -facing.getZ());
        double dx = desired.getX() - at.getX();
        double dz = desired.getZ() - at.getZ();
        double horizontalSq = dx * dx + dz * dz;
        Vector current = golem.getVelocity();

        boolean stuck = guardian.lastLoc != null && guardian.lastLoc.getWorld() == at.getWorld()
                && at.distanceSquared(guardian.lastLoc) < 0.02;
        guardian.lastLoc = at.clone();

        if (horizontalSq <= FOLLOW_TOLERANCE_SQ) {
            golem.setVelocity(new Vector(0, current.getY(), 0));
            guardian.stuckTicks = 0;
            return;
        }

        Vector dir = new Vector(dx, 0, dz).normalize();
        boolean hop = stuck && at.clone().add(0, -0.6, 0).getBlock().getType().isSolid();
        golem.setVelocity(new Vector(dir.getX() * FOLLOW_SPEED, hop ? 0.42 : current.getY(),
                dir.getZ() * FOLLOW_SPEED));
        golem.setRotation((float) Math.toDegrees(Math.atan2(-dir.getX(), dir.getZ())), 0f);

        guardian.stuckTicks = stuck ? guardian.stuckTicks + (int) WATCH_PERIOD : 0;
        if (guardian.stuckTicks >= 15 && at.distance(ownerLoc) > leashDistance) {
            guardian.stuckTicks = 0;
            Location spot = safeSpotNear(ownerLoc);
            if (spot != null) {
                golem.teleport(spot);
                SpellVfx.nova(PALETTE.accent(), owner, spot.clone().add(0, 0.8, 0), 2.0, 24);
                spot.getWorld().playSound(spot, Sound.BLOCK_STONE_BREAK, 1.0f, 0.8f);
            }
        }
    }

    private void driveAnchor(Guardian guardian, IronGolem golem) {
        Vector current = golem.getVelocity();
        golem.setVelocity(new Vector(0, current.getY(), 0));
        if (guardian.anchor != null && golem.getLocation().distanceSquared(guardian.anchor) > 16.0
                && isSafeSpawn(guardian.anchor)) {
            golem.teleport(guardian.anchor);
        }
    }

    private void pulseTaunt(Guardian guardian, Player owner, IronGolem golem) {
        Location at = golem.getLocation();
        Set<UUID> protectedIds = protectedIds(guardian, owner, at);

        guardian.taunted.removeIf(id -> {
            Entity entity = Bukkit.getEntity(id);
            return !(entity instanceof Mob mob) || !mob.isValid() || mob.isDead()
                    || mob.getTarget() != golem || mob.getWorld() != golem.getWorld();
        });
        if (guardian.taunted.size() >= maxTaunted) return;

        List<Monster> candidates = new ArrayList<>();
        for (Entity entity : golem.getWorld().getNearbyEntities(at, tauntRadius, tauntRadius, tauntRadius)) {
            if (!(entity instanceof Monster mob) || mob.getUniqueId().equals(golem.getUniqueId())) continue;
            if (!mob.isValid() || mob.isDead()) continue;
            if (!tauntBosses && BossGuard.isBoss(mob)) continue;
            if (mob.getScoreboardTags().contains(TAUNT_IMMUNE_TAG)) continue;
            if (mob.getScoreboardTags().contains(SummonLimits.TAG)) continue;
            LivingEntity target = mob.getTarget();
            boolean alreadyOnGuardian = target != null
                    && target.getUniqueId().equals(golem.getUniqueId());
            boolean huntingProtected = target instanceof Player player
                    && protectedIds.contains(player.getUniqueId());
            if (!alreadyOnGuardian && !huntingProtected) continue;
            candidates.add(mob);
        }
        candidates.sort(Comparator.comparingDouble(mob -> mob.getLocation().distanceSquared(at)));

        boolean redirected = false;
        for (Monster mob : candidates) {
            if (guardian.taunted.size() >= maxTaunted) break;
            if (mob.getTarget() != null && mob.getTarget().getUniqueId().equals(golem.getUniqueId())) {
                guardian.taunted.add(mob.getUniqueId());
                continue;
            }
            mob.setTarget(golem);
            guardian.taunted.add(mob.getUniqueId());
            redirected = true;
        }
        if (redirected) {
            SpellVfx.ring(PALETTE.accent(), owner, at.clone().add(0, 0.3, 0), 3.0, 28, 0, 0.2);
            at.getWorld().playSound(at, Sound.BLOCK_STONE_PLACE, 0.7f, 0.5f);
        }
    }

    /** Caster plus team allies inside the guard radius, capped at maxProtected-1 allies. */
    private Set<UUID> protectedIds(Guardian guardian, Player owner, Location guardianLoc) {
        Set<UUID> ids = new HashSet<>();
        if (owner != null && owner.isOnline() && !owner.isDead()) {
            ids.add(owner.getUniqueId());
            for (Player ally : SpellTargeting.allies(owner, guardianLoc, guardian.guardRadius,
                    Math.max(0, maxProtected - 1))) {
                ids.add(ally.getUniqueId());
            }
        }
        return ids;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onProjectileDamagePlayer(EntityDamageByEntityEvent event) {
        if (!interceptHostileMobProjectiles) return;
        if (!(event.getEntity() instanceof Player victim)) return;
        if (!(event.getDamager() instanceof Projectile projectile)) return;
        if (!(projectile.getShooter() instanceof LivingEntity shooter)) return;
        if (shooter instanceof Player) return;
        if (!(shooter instanceof Monster)) return;
        if (!interceptBossProjectiles && BossGuard.isBoss(shooter)) return;

        double reachSq = interceptRadius * interceptRadius;
        for (Guardian guardian : LIVE.values()) {
            Entity entity = Bukkit.getEntity(guardian.guardianId);
            if (!(entity instanceof IronGolem golem) || !golem.isValid() || golem.isDead()) continue;
            if (victim.getWorld() != golem.getWorld()) continue;
            Location guardianLoc = golem.getLocation();
            Location projectileLoc = projectile.getLocation();
            if (projectileLoc.distanceSquared(guardianLoc) > reachSq) continue;
            Player owner = Bukkit.getPlayer(guardian.ownerId);
            if (owner == null) continue;
            if (!protectedIds(guardian, owner, guardianLoc).contains(victim.getUniqueId())) continue;

            event.setCancelled(true);
            projectile.remove();
            SpellVfx.nova(PALETTE.accent(), owner, projectileLoc.clone().add(0, 0.3, 0), 1.4, 20);
            guardianLoc.getWorld().playSound(projectileLoc, Sound.BLOCK_STONE_BREAK, 1.0f, 1.2f);
            golem.damage(event.getDamage(), shooter);
            break;
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        settle(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        settle(event.getEntity().getUniqueId());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        settle(event.getPlayer().getUniqueId());
    }

    /** Idempotent: cancels one owner's guardian with a collapse cue and removes the golem. */
    private void settle(UUID ownerId) {
        Guardian guardian = LIVE.remove(ownerId);
        if (guardian == null) return;
        if (guardian.task != null) {
            guardian.task.cancel();
            guardian.task = null;
        }
        Entity entity = Bukkit.getEntity(guardian.guardianId);
        if (entity != null && entity.isValid()) {
            Player owner = Bukkit.getPlayer(ownerId);
            if (owner != null && entity.getWorld() != null) {
                Location at = entity.getLocation();
                SpellVfx.nova(PALETTE.accent(), owner, at.clone().add(0, 0.6, 0), 2.2, 24);
                SpellVfx.column(PALETTE.core(), owner, at, 2.4, 0.9, 3, 10, 0.4);
                at.getWorld().playSound(at, Sound.BLOCK_STONE_BREAK, 0.9f, 0.7f);
            }
            entity.remove();
        }
    }

    @Override
    public void cancelTasks() {
        for (UUID id : new ArrayList<>(LIVE.keySet())) {
            settle(id);
        }
    }

    @Override
    public void stopAll() {
        cancelTasks();
    }

    private void damageCue(Player owner, IronGolem golem, Location at) {
        SpellVfx.ring(PALETTE.accent(), owner, at.clone().add(0, 0.4, 0), 1.6, 20, 0, 0.2);
        at.getWorld().playSound(at, Sound.BLOCK_STONE_BREAK, 0.8f, 0.9f);
    }

    /** First safe standing spot at or near {@code origin}: centre, then rings at 2 and 3 blocks. */
    private Location safeSpotNear(Location origin) {
        if (origin == null || origin.getWorld() == null) return null;
        Location centre = origin.clone();
        centre.setPitch(0.0f);
        if (isSafeSpawn(centre)) return centre;
        double[] heights = {0, -1, 1};
        for (double radius : new double[]{2.0, 3.0}) {
            for (int i = 0; i < 8; i++) {
                double angle = i * Math.PI / 4.0;
                for (double yOffset : heights) {
                    Location candidate = origin.clone().add(Math.cos(angle) * radius, yOffset,
                            Math.sin(angle) * radius);
                    candidate.setPitch(0.0f);
                    if (isSafeSpawn(candidate)) return candidate;
                }
            }
        }
        return null;
    }

    /** Player-safe landing widened to a golem footprint, with chunk/world-border/hazard checks. */
    private boolean isSafeSpawn(Location loc) {
        if (!TeleportSafety.isSafePlayerDestination(loc)) return false;
        double[] corners = {-0.7, 0.7};
        for (double dx : corners) {
            for (double dz : corners) {
                for (int dy : new int[]{1, 2}) {
                    Block body = loc.getWorld().getBlockAt(
                            (int) Math.floor(loc.getX() + dx),
                            loc.getBlockY() + dy,
                            (int) Math.floor(loc.getZ() + dz));
                    if (!body.isPassable() || body.isLiquid()) return false;
                }
            }
        }
        return true;
    }

    /** Numeric option value, falling back when the option file is absent. */
    private double option(Player p, String id, double fallback) {
        return SpellOptionValues.number(getOption(id), p, fallback);
    }

    /** String option value, falling back when the option file is absent. */
    private String stringOption(Player p, String id, String fallback) {
        SpellOption option = getOption(id);
        if (option == null) return fallback;
        Object value = option.getSelectedValue(p).getValue();
        return value instanceof String text && !text.isBlank() ? text : fallback;
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clampDouble(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    @Override
    public void drawCastMotif(LivingEntity caster, Location origin, int frame, double scale,
                              ElementPalette.Palette palette) {
        double phase = (frame % 20) / 20.0;
        SpellVfx.ring(palette.accent(), caster, origin.clone().add(0, 0.2 + phase * 2.4, 0),
                scale * 1.3, 32, frame * 3, 0.2);
        SpellVfx.column(palette.deep(), caster, origin, scale * 1.4, scale * 0.4, 3, 8, 0.5);
    }

    @Override
    public void drawAftermath(LivingEntity caster, Location origin, int tick, int totalTicks,
                              ElementPalette.Palette palette) {
        double phase = totalTicks <= 1 ? 1.0 : (double) tick / totalTicks;
        SpellVfx.ring(palette.deep(), caster, origin.clone().add(0, 0.2 + phase * 2.0, 0),
                2.0 + phase * 4.0, 28, tick * 0.3, 0.2);
        SpellVfx.nova(palette.accent(), caster, origin.clone().add(0, 0.5, 0),
                1.0 + phase * 2.0, 20);
    }

    @Override
    public ItemStack getSpellBook() {
        return new Spellbook(getId())
                .setDisplayName(lang().get("spells.stonebastion.book_name"))
                .addCustomLoreLine(lang().get("spells.stonebastion.lore1"))
                .addCustomLoreLine("")
                .addRequirement(new NumberStatRequirement<>("circleLevel", 7))
                .build();
    }
}
