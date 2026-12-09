package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.spells.configuration.requirement.implementation.NumberStatRequirement;
import me.nagasonic.alkatraz.spells.spellbooks.Spellbook;
import me.nagasonic.alkatraz.spells.types.AttackSpell;
import me.nagasonic.alkatraz.spells.types.BarrierSpell;
import me.nagasonic.alkatraz.spells.util.SpellTargeting;
import me.nagasonic.alkatraz.spells.vfx.CastCircle;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import me.nagasonic.alkatraz.spells.vfx.SpellVfx;
import me.nagasonic.alkatraz.util.ParticleCaster;
import me.nagasonic.alkatraz.util.Utils;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Circle 7 FIRE BURST targeting spell: launches two dragons along the caster's aim, pitch
 * included. Each dragon flies at constant speed, curves toward the nearest enemy near it, and
 * pierces through everything it passes until its flight time runs out. The fire never lands on
 * a block, so nothing burns after the dragons fade.
 */
public class DragonsWake extends AttackSpell {

    private static final ElementPalette.Palette PALETTE = ElementPalette.of(Element.FIRE);
    /** Dragons launched per cast; also the max times one entity can be struck by a cast. */
    private static final int DRAGONS = 2;
    /** Constant flight speed, blocks per tick. Steering only changes direction, never speed. */
    private static final double SPEED = 1.0;
    /** Highest turn rate, radians per tick (~7 degrees), so curves read as flight, not snapping. */
    private static final double MAX_TURN = 0.12;
    /** Distance from a dragon at which it starts curving toward an enemy. */
    private static final double SENSE_RADIUS = 10.0;
    /** Drawn body length behind the head, in blocks. */
    private static final double BODY_LENGTH = 10.0;
    /** Published total PvP damage for one cast, split across the two dragons. */
    private static final double DEFAULT_PVP_TOTAL = 4.0;

    private static final Map<UUID, BukkitTask> DRAGON_TASKS = new HashMap<>();

    /** Total PvP budget for one cast, from the options YAML. */
    private double pvpTotal = DEFAULT_PVP_TOTAL;

    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    public DragonsWake(String type) {
        super(type);
    }

    @Override
    public void loadConfiguration() {
        Alkatraz.getInstance().saveConfig("spells/dragons_wake_options.yml");
        Alkatraz.getInstance().save("spells/dragons_wake.yml");
        YamlConfiguration spellConfig = ConfigManager.getConfig("spells/dragons_wake.yml").get();
        loadCommonConfig(spellConfig);
        pvpTotal = ConfigManager.getConfig("spells/dragons_wake_options.yml").get()
                .getDouble("pvp_damage_cap", DEFAULT_PVP_TOTAL);
        loadOptions();
    }

    @Override
    public int circleAction(LivingEntity caster, SpellPrepareEvent e) {
        return CastCircle.start(this, caster, e);
    }

    @Override
    public void castAction(Player p, ItemStack wand) {
        if (p.isDead()) {
            cancelCast(p);
            return;
        }
        double length = getModifiedStat(p, "wake_length", option(p, "length", 30));
        double width = Math.max(1.0, option(p, "width", 6));
        // Aim is snapshotted at cast time, pitch included. The dragons start either side of
        // that ray, flying along it; steering bends them toward nearby enemies from there.
        Location eye = p.getEyeLocation();
        Vector direction = Utils.safeNormalize(eye.getDirection());
        if (direction.lengthSquared() < 1e-4) return;
        Vector side = perpendicularTo(direction);
        Vector up = side.clone().crossProduct(direction);
        Vector eyePos = eye.toVector();
        // Constant speed, so the length option is a flight-time budget: ticks = distance.
        int lifetime = Math.max(1, (int) Math.ceil(length / SPEED));
        double hitRadius = width * 0.5;

        UUID id = p.getUniqueId();
        BukkitTask previous = DRAGON_TASKS.remove(id);
        if (previous != null) previous.cancel();
        World world = p.getWorld();
        List<Vector> heads = new ArrayList<>(DRAGONS);
        List<Vector> velocities = new ArrayList<>(DRAGONS);
        List<Set<UUID>> hitSets = new ArrayList<>(DRAGONS);
        for (int i = 0; i < DRAGONS; i++) {
            double sgn = i == 0 ? 1.0 : -1.0;
            heads.add(eyePos.clone().add(side.clone().multiply(0.9 * sgn)).add(up.clone().multiply(0.2)));
            velocities.add(direction.clone().multiply(SPEED));
            hitSets.add(new HashSet<>());
        }
        BukkitTask flight = new BukkitRunnable() {
            int ticks;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead() || p.getWorld() != world || ticks >= lifetime) {
                    if (p.isOnline() && p.getWorld() == world && ticks >= lifetime) {
                        for (Vector head : heads) {
                            SpellVfx.nova(PALETTE.core(), p, new Location(world, head.getX(), head.getY(), head.getZ()), hitRadius, 20);
                        }
                    }
                    cancel();
                    DRAGON_TASKS.remove(id);
                    return;
                }
                for (int i = 0; i < DRAGONS; i++) {
                    Vector head = heads.get(i);
                    Vector velocity = velocities.get(i);
                    LivingEntity target = nearestEnemy(p, world, head, hitSets.get(i));
                    if (target != null) {
                        Vector center = target.getLocation().toVector().add(new Vector(0, target.getHeight() * 0.5, 0));
                        velocity = steer(velocity, center.subtract(head), SPEED, MAX_TURN);
                        velocities.set(i, velocity);
                    }
                    head.add(velocity);
                    strike(p, wand, world, head, hitRadius, hitSets.get(i));
                    drawDragon(world, p, head, velocity.clone().normalize(), width, ticks + i * 3);
                }
                ticks++;
            }
        }.runTaskTimer(Alkatraz.getInstance(), 0L, 1L);
        DRAGON_TASKS.put(id, flight);
    }

    @Override
    public void mobCastAction(Mob caster, ItemStack wand) {
        Vector direction = Utils.safeNormalize(caster.getLocation().getDirection());
        caster.setVelocity(direction.multiply(0.6));
    }

    /** Nearest enemy this dragon has not struck yet, within sense range of its head. */
    private LivingEntity nearestEnemy(Player caster, World world, Vector head, Set<UUID> alreadyHit) {
        Location headLoc = new Location(world, head.getX(), head.getY(), head.getZ());
        LivingEntity nearest = null;
        double best = SENSE_RADIUS * SENSE_RADIUS;
        for (LivingEntity entity : Utils.getNearbyLivingEntities(headLoc, SENSE_RADIUS)) {
            if (!isTargetable(caster, entity) || alreadyHit.contains(entity.getUniqueId())) continue;
            Vector center = entity.getLocation().toVector().add(new Vector(0, entity.getHeight() * 0.5, 0));
            double d = head.distanceSquared(center);
            if (d < best) {
                best = d;
                nearest = entity;
            }
        }
        return nearest;
    }

    /** Enemies a dragon may curve toward: not the caster, allies, stands, or creative/spectator players. */
    private static boolean isTargetable(Player caster, LivingEntity entity) {
        if (entity == caster || entity.isDead() || !entity.isValid()) return false;
        if (entity instanceof ArmorStand) return false;
        if (SpellTargeting.isAlly(caster, entity)) return false;
        return !(entity instanceof Player player
                && (player.getGameMode() == GameMode.SPECTATOR || player.getGameMode() == GameMode.CREATIVE));
    }

    /** Damage everything the dragon's head passes through this tick. Piercing: a hit never
     *  stops or slows the dragon, and each dragon strikes each entity at most once. */
    private void strike(Player caster, ItemStack wand, World world, Vector head, double hitRadius, Set<UUID> alreadyHit) {
        Location headLoc = new Location(world, head.getX(), head.getY(), head.getZ());
        for (LivingEntity target : Utils.getNearbyLivingEntities(headLoc, hitRadius)) {
            if (target == caster || target.isDead() || !target.isValid()) continue;
            if (alreadyHit.contains(target.getUniqueId())) continue;
            Vector center = target.getLocation().toVector().add(new Vector(0, target.getHeight() * 0.5, 0));
            if (!withinRadius(head, center, hitRadius)) continue;
            alreadyHit.add(target.getUniqueId());
            damageArea(caster, target, getBasePower(), pvpTotal / DRAGONS, wand);
        }
    }

    static boolean withinRadius(Vector head, Vector center, double radius) {
        return head.distanceSquared(center) <= radius * radius;
    }

    /** Turns {@code velocity} toward {@code toTarget} by at most {@code maxTurnRadians}, keeping
     *  the speed exactly constant, so a dragon curves through a target instead of sticking to it. */
    static Vector steer(Vector velocity, Vector toTarget, double speed, double maxTurnRadians) {
        Vector desired = Utils.safeNormalize(toTarget.clone());
        if (desired.lengthSquared() < 1e-8) return velocity.clone();
        Vector current = Utils.safeNormalize(velocity.clone());
        if (current.lengthSquared() < 1e-8) return desired.multiply(speed);
        double dot = Math.max(-1.0, Math.min(1.0, current.dot(desired)));
        double angle = Math.acos(dot);
        if (angle <= maxTurnRadians) return desired.multiply(speed);
        double sin = Math.sin(angle);
        // Exactly opposite headings have no unique turn axis; hold course this tick.
        if (sin < 1e-6) return current.multiply(speed);
        double t = maxTurnRadians / angle;
        Vector turned = current.multiply(Math.sin((1.0 - t) * angle) / sin)
                .add(desired.multiply(Math.sin(t * angle) / sin));
        return Utils.safeNormalize(turned).multiply(speed);
    }

    private void drawDragon(World world, Player caster, Vector head, Vector unitDirection, double width, int tick) {
        Vector tailOrigin = head.clone().subtract(unitDirection.clone().multiply(BODY_LENGTH));
        for (DragonPoint point : dragonPoints(tailOrigin, unitDirection, BODY_LENGTH, width, tick)) {
            Vector pos = point.position();
            Location loc = new Location(world, pos.getX(), pos.getY(), pos.getZ());
            switch (point.kind()) {
                case 0 -> ParticleCaster.spawn(caster, world, Utils.DUST, loc, 0, PALETTE.coreDust());
                case 1 -> ParticleCaster.spawn(caster, world, Utils.DUST, loc, 0, PALETTE.accentDust());
                case 2 -> ParticleCaster.spawn(caster, world, Utils.DUST, loc, 0, PALETTE.deepDust());
                default -> ParticleCaster.spawn(caster, world, Utils.DRAGON_BREATH, loc, 1);
            }
        }
    }

    /** One plotted dragon: snout/jaw/eyes/horns on the head, an undulating spine trailing to the
     *  tail, swept wings flapping from the shoulders, and breath ahead of the snout. Kinds:
     *  0 core spine/head, 1 accent wings/breath glow, 2 deep tail/wings, 3 dragon-breath particles. */
    record DragonPoint(Vector position, int kind) {
    }

    static List<DragonPoint> dragonPoints(Vector origin, Vector direction, double headAlong, double width, int tick) {
        List<DragonPoint> points = new ArrayList<>();
        Vector side = perpendicularTo(direction);
        Vector up = side.clone().crossProduct(direction);
        double bodyLength = Math.min(headAlong, 10.0);
        double tailAlong = headAlong - bodyLength;
        // Spine and tail: tapers toward the tail, sways side to side as it travels.
        for (double s = tailAlong; s <= headAlong; s += 0.75) {
            double t = bodyLength < 1e-4 ? 1.0 : (s - tailAlong) / bodyLength;
            double sway = Math.sin(s * 0.8 - tick * 0.6) * 0.3 * (1.0 - t * 0.5);
            Vector p = at(origin, direction, side, up, s, sway, 0);
            points.add(new DragonPoint(p, t < 0.35 ? 2 : 0));
            if (t > 0.15 && t < 0.85) {
                points.add(new DragonPoint(p.clone().add(up.clone().multiply(0.45)), 1));
            }
        }
        // Head: snout and jaw ahead, eyes and horns at the skull.
        Vector head = at(origin, direction, side, up, headAlong, 0, 0);
        points.add(new DragonPoint(at(origin, direction, side, up, headAlong + 1.5, 0, -0.2), 0));
        points.add(new DragonPoint(at(origin, direction, side, up, headAlong + 1.2, 0, -0.65), 1));
        for (double sgn : new double[]{-1.0, 1.0}) {
            points.add(new DragonPoint(head.clone().add(side.clone().multiply(0.45 * sgn)).add(direction.clone().multiply(0.7)).add(up.clone().multiply(0.25)), 0));
            points.add(new DragonPoint(head.clone().add(side.clone().multiply(0.5 * sgn)).add(direction.clone().multiply(-0.8)).add(up.clone().multiply(0.6)), 2));
        }
        // Breath streaming ahead of the snout.
        for (double ahead = 2.0; ahead <= 4.0; ahead += 0.7) {
            Vector b = at(origin, direction, side, up, headAlong + ahead, Math.sin(tick * 1.3 + ahead) * 0.4, -0.3);
            points.add(new DragonPoint(b, 3));
        }
        // Wings: swept back from the shoulders, tips rising and falling with the flap.
        double halfSpan = Math.max(1.5, width * 0.5);
        double flap = Math.sin(tick * 0.9);
        double shoulderAlong = headAlong - 2.0;
        for (double sgn : new double[]{-1.0, 1.0}) {
            Vector root = at(origin, direction, side, up, shoulderAlong, 0.3 * sgn, 0.4);
            Vector joint = at(origin, direction, side, up, shoulderAlong - 0.6, halfSpan * 0.55 * sgn, 0.2 + flap * 0.8);
            Vector tip = at(origin, direction, side, up, shoulderAlong - 1.5, halfSpan * sgn, 0.4 + flap * 1.4);
            addSegment(points, root, joint, 5, 1);
            addSegment(points, joint, tip, 5, 2);
        }
        return points;
    }

    private static Vector at(Vector origin, Vector direction, Vector side, Vector up, double along, double sideOff, double upOff) {
        return origin.clone()
                .add(direction.clone().multiply(along))
                .add(side.clone().multiply(sideOff))
                .add(up.clone().multiply(upOff));
    }

    private static void addSegment(List<DragonPoint> points, Vector from, Vector to, int count, int kind) {
        for (int i = 1; i <= count; i++) {
            double t = (double) i / count;
            points.add(new DragonPoint(from.clone().add(to.clone().subtract(from).multiply(t)), kind));
        }
    }

    /** Same basis choice as SpellVfx.perpendicularTo (package-private there): a stable side axis
     *  for any aim direction, including looking straight up or down. */
    private static Vector perpendicularTo(Vector direction) {
        Vector reference = Math.abs(direction.getY()) > 0.9 ? new Vector(1, 0, 0) : new Vector(0, 1, 0);
        Vector side = direction.clone().crossProduct(reference);
        if (side.lengthSquared() < 1e-6) return new Vector(1, 0, 0);
        return side.normalize();
    }

    @Override
    public void cancelTasks() {
        for (BukkitTask task : DRAGON_TASKS.values()) {
            if (task != null) task.cancel();
        }
        DRAGON_TASKS.clear();
    }

    @Override
    public void drawCastMotif(LivingEntity caster, Location origin, int frame, double scale,
                              ElementPalette.Palette palette) {
        double phase = (frame % 20) / 20.0;
        Vector direction = Utils.safeNormalize(caster.getLocation().getDirection());
        SpellVfx.ground(palette.deep(), caster, origin, scale * 30, scale * 6, 20, 5,
                yaw(direction), 0.35 + phase * 0.65);
        SpellVfx.column(palette.accent(), caster, origin.clone().add(0, 0.6, 0),
                scale * (1.2 + phase * 1.2), scale * 0.45, 3, 8, 1.2);
        SpellVfx.ring(palette.core(), caster, origin.clone().add(0, 0.2, 0), scale * 1.1, 20, frame * 5, 0.1);
    }

    @Override
    public void drawAftermath(LivingEntity caster, Location origin, int tick, int totalTicks,
                              ElementPalette.Palette palette) {
        double phase = totalTicks <= 1 ? 1.0 : (double) tick / totalTicks;
        Vector direction = Utils.safeNormalize(caster.getLocation().getDirection());
        SpellVfx.ground(palette.deep(), caster, origin, 14, 6, 12, 4, yaw(direction), 1.0 - phase);
        SpellVfx.ring(palette.accent(), caster, origin, 1.5 + phase * 3.0, 20, tick * 0.3, 0.1);
        for (double along = 2.0; along <= 14.0; along += 4.0) {
            Location point = origin.clone().add(direction.clone().multiply(along)).add(0, 0.2, 0);
            ParticleCaster.spawn(caster, origin.getWorld(), Utils.FLAME, point, 1);
        }
    }

    private static double yaw(Vector direction) {
        return Math.toDegrees(Math.atan2(direction.getZ(), direction.getX()));
    }

    @Override
    public void onHitBarrier(BarrierSpell barrier, Location location, LivingEntity caster) {
    }

    @Override
    public void onCountered(Location location) {
    }

    /** Numeric option value, falling back when the option file is absent. */
    private double option(Player p, String id, double fallback) {
        return SpellOptionValues.number(getOption(id), p, fallback);
    }

    @Override
    public ItemStack getSpellBook() {
        return new Spellbook(getId())
                .setDisplayName(lang().get("spells.dragonswake.book_name"))
                .addCustomLoreLine(lang().get("spells.dragonswake.lore1"))
                .addCustomLoreLine("")
                .addRequirement(new NumberStatRequirement<>("circleLevel", 7))
                .build();
    }
}
