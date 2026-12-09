package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.configuration.OptionValue;
import me.nagasonic.alkatraz.spells.configuration.SpellOption;
import me.nagasonic.alkatraz.spells.configuration.requirement.implementation.NumberStatRequirement;
import me.nagasonic.alkatraz.spells.types.AttackSpell;
import me.nagasonic.alkatraz.spells.types.BarrierSpell;
import me.nagasonic.alkatraz.spells.spellbooks.Spellbook;
import me.nagasonic.alkatraz.spells.types.SpellRole;
import me.nagasonic.alkatraz.spells.util.SpellDamageUtil;
import me.nagasonic.alkatraz.spells.util.SpellTargeting;
import me.nagasonic.alkatraz.spells.vfx.CastCircle;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import me.nagasonic.alkatraz.spells.vfx.SpellVfx;
import me.nagasonic.alkatraz.util.ParticleCaster;
import me.nagasonic.alkatraz.util.Utils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class StarfallCrucible extends AttackSpell {

    private static final int STRIKE_WINDOW_TICKS = 120;
    private static final double AIM_RANGE = 40.0;
    private static final double IMPACT_RADIUS = 3.5;
    private static final double COMET_ORIGIN_LIFT = 2.0;
    private static final double COMET_ARC_LIFT = 10.0;
    private static final double FALLBACK_CENTER_DISTANCE = 18.0;
    private static final double DEFAULT_PVP_DAMAGE_CAP = 9.0;

    private final Random random = new Random();
    private final List<BukkitTask> tasks = new CopyOnWriteArrayList<>();

    private int hitCount = 15;
    private double pvpDamageCap = DEFAULT_PVP_DAMAGE_CAP;

    public StarfallCrucible(String type) {
        super(type);
    }

    @Override
    public void loadConfiguration() {
        Alkatraz.getInstance().saveConfig("spells/starfall_crucible_options.yml");
        Alkatraz.getInstance().save("spells/starfall_crucible.yml");
        YamlConfiguration spellConfig = ConfigManager.getConfig("spells/starfall_crucible.yml").get();
        loadCommonConfig(spellConfig);
        loadOptions();
        hitCount = Math.max(1, spellConfig.getInt("hit_count", 15));
        pvpDamageCap = Math.max(0.0, ConfigManager.getConfig("spells/starfall_crucible_options.yml").get()
                .getDouble("pvp_damage_cap", DEFAULT_PVP_DAMAGE_CAP));
    }

    @Override
    public int circleAction(LivingEntity caster, SpellPrepareEvent e) {
        return CastCircle.start(this, caster, e, 7.0, 0);
    }

    @Override
    public void castAction(Player caster, ItemStack wand) {
        World world = caster.getWorld();
        Location center = resolveCenter(caster);
        ElementPalette.Palette palette = ElementPalette.of(Element.FIRE);

        drawCastMotif(caster, caster.getLocation(), level, 7.0, palette);
        drawAimMarker(caster, center, palette);
        drawCastMotif(caster, center, level, 7.0, palette);

        schedule(caster, world, center, wand);
        drawAftermath(caster, center, level, 90, palette);
    }

    @Override
    public void mobCastAction(Mob caster, ItemStack wand) {
    }

    @Override
    public void cancelTasks() {
        for (BukkitTask task : tasks) {
            task.cancel();
        }
        tasks.clear();
    }

    private void schedule(Player caster, World world, Location center, ItemStack wand) {
        List<Location> strikePoints = strikePoints(caster, world, center);
        int comets = strikePoints.size();
        int stagger = comets <= 1 ? 0 : STRIKE_WINDOW_TICKS / (comets - 1);
        Location origin = cometOrigin(caster);
        Map<UUID, Double> pvpDealt = new ConcurrentHashMap<>();

        for (int i = 0; i < comets; i++) {
            Location strike = strikePoints.get(i);
            int delay = i * stagger;

            BukkitRunnable strikeTask = new BukkitRunnable() {
                @Override
                public void run() {
                    tasks.removeIf(task -> task.isCancelled());
                    drawCometLanding(caster, strike);
                    impact(caster, world, strike, wand, pvpDealt);
                    tasks.remove(this);
                }
            };
            tasks.add(strikeTask.runTaskLater(Alkatraz.getInstance(), delay));
            startCometTrail(caster, origin, strike, delay);
        }
    }

    private List<Location> strikePoints(Player caster, World world, Location center) {
        int comets = Math.max(1, optionInt(caster, "comets", hitCount));
        List<Location> points = new ArrayList<>(comets);
        points.add(groundAt(world, center.clone()));

        for (int i = 1; i < comets; i++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double distance = Math.sqrt(random.nextDouble()) * radius(caster);
            double x = center.getX() + Math.cos(angle) * distance;
            double z = center.getZ() + Math.sin(angle) * distance;
            points.add(groundAt(world, new Location(world, x, center.getY(), z)));
        }
        return points;
    }

    private double radius(Player caster) {
        return Math.max(0.0, optionInt(caster, "radius", 22));
    }

    private int optionInt(Player caster, String id, int fallback) {
        SpellOption option = getOption(id);
        if (option == null || option.getOptionValues().isEmpty()) return fallback;
        OptionValue<?> selected = option.getSelectedValue(caster);
        if (selected == null) return fallback;
        Object value = selected.getValue();
        if (value instanceof Number number) return number.intValue();
        try {
            return Integer.parseInt(value.toString());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private void startCometTrail(Player caster, Location origin, Location strike, int delay) {
        if (delay <= 0) {
            for (double progress = 0.0; progress <= 1.0; progress += 0.25) {
                drawCometTrail(caster, origin, strike, progress);
            }
            return;
        }

        drawCometTrail(caster, origin, strike, 0.0);
        BukkitRunnable trail = new BukkitRunnable() {
            int elapsed = 0;

            @Override
            public void run() {
                elapsed += 2;
                double progress = Math.min(1.0, (double) elapsed / delay);
                drawCometTrail(caster, origin, strike, progress);
                if (elapsed >= delay) {
                    cancel();
                    tasks.removeIf(task -> task.isCancelled());
                }
            }
        };
        tasks.add(trail.runTaskTimer(Alkatraz.getInstance(), 1L, 2L));
    }

    /** The comets launch from just above the caster's head. */
    private Location cometOrigin(Player caster) {
        return caster.getEyeLocation().add(0.0, COMET_ORIGIN_LIFT, 0.0);
    }

    /** Rise-then-fall arc: the straight origin-to-strike line lifted by a sine bump. */
    private Location arcPoint(Location origin, Location strike, double progress) {
        double p = Math.max(0.0, Math.min(1.0, progress));
        double lift = Math.sin(Math.PI * p) * COMET_ARC_LIFT;
        return new Location(
                strike.getWorld(),
                origin.getX() + (strike.getX() - origin.getX()) * p,
                origin.getY() + (strike.getY() - origin.getY()) * p + lift,
                origin.getZ() + (strike.getZ() - origin.getZ()) * p
        );
    }

    /** Unit travel direction of the arc at {@code progress}, so the tail follows the path. */
    private Vector arcDirection(Location origin, Location strike, double progress) {
        double p = Math.max(0.0, Math.min(1.0, progress));
        Vector direction = strike.toVector().subtract(origin.toVector())
                .add(new Vector(0.0, COMET_ARC_LIFT * Math.PI * Math.cos(Math.PI * p), 0.0));
        return direction.lengthSquared() > 1.0E-6 ? direction.normalize() : new Vector(0.0, -1.0, 0.0);
    }

    private void drawCometTrail(Player caster, Location origin, Location strike, double progress) {
        World world = strike.getWorld();
        if (world == null) return;

        double p = Math.max(0.0, Math.min(1.0, progress));
        Location point = arcPoint(origin, strike, p);
        ElementPalette.Palette palette = ElementPalette.of(Element.FIRE);
        SpellVfx.projectile(palette.core(), caster, point, arcDirection(origin, strike, p), 0.35, 3, 4, 0.8);
        ParticleCaster.spawn(caster, world, Utils.FLAME, point, 3);
        ParticleCaster.spawn(caster, world, Utils.LAVA, point, 1);
        ParticleCaster.spawn(caster, world, Utils.CLOUD, point.clone().add(0.0, 0.1, 0.0), 2, 0.03, 0.03, 0.03, 0.0);
    }

    private void drawCometLanding(Player caster, Location strike) {
        World world = strike.getWorld();
        if (world == null) return;
        ElementPalette.Palette palette = ElementPalette.of(Element.FIRE);
        SpellVfx.ring(palette.core(), caster, strike, IMPACT_RADIUS, 24, 0.0, 0.08);
        SpellVfx.column(palette.accent(), caster, strike, 4.0, 0.35, 4, 8, 0.2);
        SpellVfx.nova(palette.core(), caster, strike, IMPACT_RADIUS + 1.0, 28);
        SpellVfx.field(palette.accent(), caster, strike.clone().add(0.0, 0.5, 0.0), IMPACT_RADIUS, 2.0, 16, 8, 0.0);
        playCometSound(world, strike);
        ParticleCaster.spawn(caster, world, Utils.EXPLOSION_EMITTER, strike.clone().add(0.0, 0.2, 0.0), 1);
        ParticleCaster.spawn(caster, world, Utils.LAVA, strike.clone().add(0.0, 0.2, 0.0), 8, 0.4, 0.2, 0.4, 0.02);
        ParticleCaster.spawn(caster, world, Utils.TOTEM, strike.clone().add(0.0, 0.3, 0.0), 10, 0.35, 0.45, 0.35, 0.04);
    }

    /** One sound per comet impact, using the spell's configured cast sound; silently ignored if unknown. */
    private void playCometSound(World world, Location at) {
        if (world == null || at == null || castSound == null || castSound.isEmpty()) return;
        try {
            world.playSound(at, Sound.valueOf(castSound), castSoundVolume, castSoundPitch);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void drawAimMarker(Player caster, Location center, ElementPalette.Palette palette) {
        SpellVfx.ring(palette.core(), caster, center, IMPACT_RADIUS, 24, 0.0, 0.08);
        SpellVfx.column(palette.accent(), caster, center, 3.0, 0.25, 3, 8, 0.2);
        SpellVfx.ground(palette.core(), caster, center, radius(caster), radius(caster), 12, 3, caster.getLocation().getYaw(), 1.0);
    }

    private void impact(Player caster, World world, Location strike, ItemStack wand, Map<UUID, Double> pvpDealt) {
        double r2 = IMPACT_RADIUS * IMPACT_RADIUS;
        for (Entity entity : world.getNearbyEntities(strike, IMPACT_RADIUS, IMPACT_RADIUS, IMPACT_RADIUS)) {
            if (!(entity instanceof LivingEntity target)) continue;
            if (target.equals(caster) || SpellTargeting.isAlly(caster, target)) continue;
            if (target.getLocation().distanceSquared(strike) > r2) continue;
            applyDamage(caster, target, wand, pvpDealt);
        }
    }

    private void applyDamage(Player caster, LivingEntity target, ItemStack wand, Map<UUID, Double> pvpDealt) {
        double pvpCap = pvpDamageCap;
        if (target instanceof Player player) {
            double already = pvpDealt.getOrDefault(player.getUniqueId(), 0.0);
            pvpCap = Math.max(0.0, pvpDamageCap - already);
            if (pvpCap <= 0.0) return;
        }

        double amount = damageForCap(caster, target, getBasePower(), pvpCap);
        if (amount <= 0.0) return;

        SpellDamageUtil.damageWithSpell(target, amount, caster, wand, this);

        if (target instanceof Player player) {
            pvpDealt.merge(player.getUniqueId(), amount, Double::sum);
        }
    }

    private Location resolveCenter(Player caster) {
        World world = caster.getWorld();
        Location eye = caster.getEyeLocation();
        Vector direction = eye.getDirection().normalize();

        RayTraceResult entityHit = world.rayTraceEntities(eye, direction, AIM_RANGE, 0.5,
                entity -> entity instanceof LivingEntity living
                        && !living.equals(caster)
                        && !SpellTargeting.isAlly(caster, living));
        if (entityHit != null && entityHit.getHitEntity() instanceof LivingEntity hit) {
            return groundAt(world, hit.getLocation().clone());
        }

        RayTraceResult blockHit = world.rayTraceBlocks(eye, direction, AIM_RANGE);
        Location base = blockHit != null && blockHit.getHitPosition() != null
                ? blockHit.getHitPosition().toLocation(world)
                : eye.clone().add(direction.clone().multiply(FALLBACK_CENTER_DISTANCE));
        return groundAt(world, base);
    }

    private Location groundAt(World world, Location location) {
        int y = location.getBlockY();
        int min = Math.max(world.getMinHeight(), y - 8);
        for (int scan = y; scan >= min; scan--) {
            Location candidate = location.clone();
            candidate.setY(scan);
            if (candidate.getBlock().getType().isSolid()) {
                return candidate.add(0.0, 1.0, 0.0);
            }
        }
        return location.clone();
    }

    @Override
    public void onHitBarrier(BarrierSpell barrier, Location location, LivingEntity caster) {
    }

    @Override
    public void onCountered(Location location) {
    }

    @Override
    public ItemStack getSpellBook() {
        return new Spellbook(getId())
                .setDisplayName(Alkatraz.getLangManager().get("spells.starfallcrucible.book_name"))
                .addCustomLoreLine(Alkatraz.getLangManager().get("spells.starfallcrucible.lore1"))
                .addCustomLoreLine("")
                .addRequirement(new NumberStatRequirement<>("circleLevel", 8))
                .build();
    }

    public Spell createNewSpellInstance() {
        return new StarfallCrucible(id);
    }
}
