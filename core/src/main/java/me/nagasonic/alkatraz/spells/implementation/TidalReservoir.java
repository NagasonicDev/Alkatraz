package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.spells.configuration.SpellOption;
import me.nagasonic.alkatraz.spells.configuration.requirement.implementation.NumberStatRequirement;
import me.nagasonic.alkatraz.spells.spellbooks.Spellbook;
import me.nagasonic.alkatraz.spells.types.AttackSpell;
import me.nagasonic.alkatraz.spells.types.BarrierSpell;
import me.nagasonic.alkatraz.spells.util.SpellTargeting;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import me.nagasonic.alkatraz.spells.vfx.FakeWaterVfx;
import me.nagasonic.alkatraz.spells.vfx.SpellVfx;
import me.nagasonic.alkatraz.util.ParticleCaster;
import me.nagasonic.alkatraz.util.Utils;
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
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Circle 8 WATER BURST: Leviathan's Wake.
 *
 * <p>The caster gathers a suspended body of water (Undertow), shapes it into a colossal
 * aquatic leviathan and sends it surging forward (Leviathan), then lets the whole mass
 * crash down at the end of its run (Breaker). Enemies caught by the advance are carried
 * along and hit once; the crash hits everything in a wider radius with the spell's
 * heaviest damage and a radial knockback.
 *
 * <p>Only client-side water is used ({@link FakeWaterVfx}), with a short lifetime per
 * block. No block is ever written, so there is no terrain to restore: on cancel, quit,
 * death, world change or plugin disable the surge task stops and the shared library's
 * revert (and {@code FakeWaterVfx.shutdown()} on disable) clears the shown water.
 */
public class TidalReservoir extends AttackSpell {

    private static final ElementPalette.Palette PALETTE = ElementPalette.of(Element.WATER);

    /** Ticks the water gathers before the leviathan begins its advance. */
    private static final int GATHER_TICKS = 10;
    /** Ring segments drawn behind the head to form the body. */
    private static final int BODY_SEGMENTS = 6;
    /** Client-side water blocks shown along the leviathan per tick. */
    private static final int WATER_SAMPLES = 6;
    /** Vertical tolerance of the wave's hit volume, in blocks. */
    private static final double HIT_HEIGHT = 4.0;

    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    /** Live surges keyed by caster, so one caster's recast cannot cancel another's wave. */
    private final Map<UUID, BukkitTask> surges = new ConcurrentHashMap<>();

    private int waveLength;
    private double waveRadius;
    private double waveSpeed;
    private double breakerPower;
    private double pvpDamageCap;

    public TidalReservoir(String type) {
        super(type);
    }

    @Override
    public void loadConfiguration() {
        Alkatraz.getInstance().saveConfig("spells/tidal_reservoir_options.yml");
        Alkatraz.getInstance().save("spells/tidal_reservoir.yml");
        YamlConfiguration spellConfig = ConfigManager.getConfig("spells/tidal_reservoir.yml").get();
        loadCommonConfig(spellConfig);
        this.waveLength = Math.max(4, spellConfig.getInt("wave_length", 30));
        this.waveRadius = Math.max(1.0, spellConfig.getDouble("wave_radius", 5.0));
        this.waveSpeed = Math.max(0.25, spellConfig.getDouble("wave_speed", 1.0));
        this.breakerPower = Math.max(0.0, spellConfig.getDouble("breaker_power", 32.0));
        this.pvpDamageCap = Math.max(0.0, spellConfig.getDouble("pvp_damage_cap", 10.0));
        loadOptions();
    }

    @Override
    public void castAction(Player p, ItemStack wand) {
        if (p.isDead() || !p.isOnline() || p.getWorld() == null) {
            cancelCast(p);
            return;
        }
        Vector direction = p.getEyeLocation().getDirection().clone();
        direction.setY(0);
        if (direction.lengthSquared() < 1.0E-6) {
            cancelCast(p);
            return;
        }
        direction = Utils.safeNormalize(direction);
        int reach = (int) Math.round(getModifiedStat(p, "wave_reach", option(p, "reach", waveLength)));
        double breadth = Math.max(1.0,
                getModifiedStat(p, "wave_breadth", option(p, "breadth", waveRadius)));
        startSurge(p, wand, p.getLocation().clone(), direction, Math.max(4, reach), breadth);
    }

    @Override
    public void mobCastAction(Mob caster, ItemStack wand) {
        if (caster.isDead() || caster.getWorld() == null) return;
        LivingEntity target = caster.getTarget();
        Vector direction = (target == null
                ? caster.getLocation().getDirection().clone()
                : target.getLocation().toVector().subtract(caster.getLocation().toVector()));
        direction.setY(0);
        if (direction.lengthSquared() < 1.0E-6) return;
        direction = Utils.safeNormalize(direction);
        startSurge(caster, wand, caster.getLocation().clone(), direction, waveLength, waveRadius);
    }

    private void startSurge(LivingEntity caster, ItemStack wand, Location origin, Vector direction,
                            int reach, double breadth) {
        World world = origin.getWorld();
        if (world == null) return;
        UUID casterId = caster.getUniqueId();
        BukkitTask previous = surges.remove(casterId);
        if (previous != null) previous.cancel();

        double wandPower = caster instanceof Player player
                ? getWandPower(wand, player)
                : getWandPowerOrDefault(wand);
        double advancePower = getBasePower() * wandPower;
        double crashPower = breakerPower * wandPower;
        Set<UUID> engulfed = new HashSet<>();
        int maxTicks = GATHER_TICKS + (int) Math.ceil(reach / waveSpeed) + 4;

        final BukkitTask[] taskHolder = new BukkitTask[1];
        taskHolder[0] = new BukkitRunnable() {
            int ticks;
            double travelled;

            @Override
            public void run() {
                if (caster.isDead() || (caster instanceof Player player && !player.isOnline())
                        || caster.getWorld() != world || ticks++ > maxTicks) {
                    cancel();
                    surges.remove(casterId, taskHolder[0]);
                    return;
                }
                if (ticks <= GATHER_TICKS) {
                    drawUndertow(caster, origin, ticks, breadth);
                    return;
                }
                if (ticks == GATHER_TICKS + 1) {
                    world.playSound(origin, Sound.ENTITY_DROWNED_SWIM, 1.5f, 0.5f);
                }
                travelled = Math.min(reach, travelled + waveSpeed);
                Location head = origin.clone().add(direction.clone().multiply(travelled));
                drawLeviathan(caster, head, direction, travelled, breadth, ticks);
                engulf(caster, wand, head, direction, breadth, engulfed, advancePower);
                if (travelled >= reach) {
                    breaker(caster, wand, head, breadth, crashPower);
                    cancel();
                    surges.remove(casterId, taskHolder[0]);
                }
            }
        }.runTaskTimer(Alkatraz.getInstance(), 0L, 1L);
        surges.put(casterId, taskHolder[0]);
    }

    /** Stage 1 - Undertow: ribbons of water spiral in and gather in front of the caster. */
    private void drawUndertow(LivingEntity caster, Location origin, int tick, double radius) {
        World world = origin.getWorld();
        if (world == null) return;
        double progress = tick / (double) GATHER_TICKS;
        double spin = tick * 0.45;

        SpellVfx.channelGlyphs(PALETTE.core(), caster, origin.clone().add(0, 0.05, 0),
                Math.max(1.0, radius * 0.8), 30, 6, spin);
        SpellVfx.orbit(PALETTE.accent(), caster, origin.clone().add(0, 0.8 + progress * 0.8, 0),
                0.8, Math.max(1.2, radius * 0.9), 8, -spin);
        SpellVfx.column(PALETTE.deep(), caster, origin, 1.2 + progress * 2.2, radius * 0.35,
                3, 8, 0.5);
        SpellVfx.ring(PALETTE.accent(), caster, origin.clone().add(0, 0.2, 0),
                Math.max(1.0, radius * (1.1 - progress * 0.4)), 28, -spin, 0.1);
        ParticleCaster.spawn(caster, world, Utils.SPLASH, origin.clone().add(0, 1.2, 0), 8,
                radius * 0.5, 0.8, radius * 0.5, 0.05);
        if (tick == 1) {
            world.playSound(origin, Sound.ENTITY_ELDER_GUARDIAN_AMBIENT, 1.5f, 0.6f);
        }
    }

    /** Stage 2 - Leviathan: the water takes a serpentine shape and surges forward. */
    private void drawLeviathan(LivingEntity caster, Location head, Vector direction,
                               double travelled, double radius, int tick) {
        World world = head.getWorld();
        if (world == null) return;
        Vector side = new Vector(-direction.getZ(), 0, direction.getX());
        Location maw = head.clone().add(0, 1.0, 0);

        SpellVfx.projectile(PALETTE.core(), caster, maw.clone().add(direction.clone().multiply(1.0)),
                direction, 1.2, 10, 6, 3.0);
        Location jawLeft = maw.clone().add(direction.clone().multiply(2.2))
                .add(side.clone().multiply(1.3)).add(0, -0.1, 0);
        Location jawRight = maw.clone().add(direction.clone().multiply(2.2))
                .subtract(side.clone().multiply(1.3)).add(0, -0.1, 0);
        SpellVfx.beam(PALETTE.accent(), caster, maw, jawLeft, 4, 0.4, 0.1);
        SpellVfx.beam(PALETTE.accent(), caster, maw, jawRight, 4, 0.4, 0.1);

        for (int i = 1; i <= BODY_SEGMENTS; i++) {
            double back = i * Math.max(0.8, radius * 0.55);
            double sway = Math.sin(travelled * 0.55 + i * 0.9) * radius * 0.2;
            Location segment = head.clone().subtract(direction.clone().multiply(back))
                    .add(side.clone().multiply(sway));
            segment.add(0, 1.0 - i * 0.08, 0);
            double segmentRadius = Math.max(0.4, radius * (1.0 - i / (double) (BODY_SEGMENTS + 1)));
            SpellVfx.ring(i % 2 == 0 ? PALETTE.accent() : PALETTE.deep(), caster, segment,
                    segmentRadius * 0.7, 14, tick * 0.25 + i, 0.05);
            SpellVfx.column(PALETTE.deep(), caster, segment.clone().add(0, -0.5, 0),
                    segmentRadius * 0.6, segmentRadius * 0.2, 2, 6, 0.4);
        }

        Location finLeft = head.clone().subtract(direction.clone().multiply(radius * 0.8))
                .add(side.clone().multiply(radius * 1.3)).add(0, 1.4, 0);
        Location finRight = head.clone().subtract(direction.clone().multiply(radius * 0.8))
                .subtract(side.clone().multiply(radius * 1.3)).add(0, 1.4, 0);
        SpellVfx.beam(PALETTE.core(), caster, maw, finLeft, 5, 0.5, 0.08);
        SpellVfx.beam(PALETTE.core(), caster, maw, finRight, 5, 0.5, 0.08);
        SpellVfx.column(PALETTE.core(), caster, maw.clone().add(0, 0.4, 0), 1.8, 0.35,
                3, 6, 0.6);

        ParticleCaster.spawn(caster, world, Utils.SPLASH, head.clone().add(0, 0.7, 0), 10,
                radius * 0.6, 0.5, radius * 0.6, 0.05);
        ParticleCaster.spawn(caster, world, Utils.BUBBLE_POP, maw, 4, 0.8, 0.5, 0.8, 0.02);

        List<Location> samples = new ArrayList<>(WATER_SAMPLES + 1);
        for (int i = 0; i <= WATER_SAMPLES; i++) {
            Location sample = head.clone()
                    .subtract(direction.clone().multiply(i * Math.max(0.6, radius * 0.4)));
            sample.add(side.clone().multiply(Math.sin(travelled * 0.7 + i) * radius * 0.22));
            sample.add(0, 0.9, 0);
            samples.add(sample);
        }
        FakeWaterVfx.showAll(samples, 4L);
    }

    /** One hit per enemy as the wave passes; the current carries them along. */
    private void engulf(LivingEntity caster, ItemStack wand, Location head, Vector direction,
                        double radius, Set<UUID> engulfed, double power) {
        World world = head.getWorld();
        if (world == null) return;
        double reach = radius + 1.0;
        for (Entity entity : world.getNearbyEntities(head, reach, HIT_HEIGHT, reach)) {
            if (!(entity instanceof LivingEntity target) || target.isDead()) continue;
            if (target.getUniqueId().equals(caster.getUniqueId())) continue;
            if (Math.abs(target.getLocation().getY() - head.getY()) > HIT_HEIGHT) continue;
            if (!engulfed.add(target.getUniqueId())) continue;
            if (SpellTargeting.isAlly(caster, target)) continue;
            damageArea(caster, target, power, pvpDamageCap, wand);
            Vector carry = direction.clone().multiply(0.9);
            carry.setY(0.4);
            target.setVelocity(target.getVelocity().multiply(0.4).add(carry));
        }
    }

    /** Stage 3 - Breaker: the leviathan collapses into a high-pressure blast. */
    private void breaker(LivingEntity caster, ItemStack wand, Location impact, double radius,
                         double power) {
        World world = impact.getWorld();
        if (world == null) return;
        double blast = Math.max(2.0, radius * 1.6);

        for (Entity entity : world.getNearbyEntities(impact, blast, blast * 0.8, blast)) {
            if (!(entity instanceof LivingEntity target) || target.isDead()) continue;
            if (target.getUniqueId().equals(caster.getUniqueId())) continue;
            if (target.getLocation().distanceSquared(impact) > blast * blast) continue;
            if (SpellTargeting.isAlly(caster, target)) continue;
            damageArea(caster, target, power, pvpDamageCap, wand);
            Vector push = Utils.safeNormalize(
                    target.getLocation().toVector().subtract(impact.toVector()));
            push.multiply(1.2);
            push.setY(0.9);
            target.setVelocity(target.getVelocity().multiply(0.3).add(push));
        }

        for (int ring = 0; ring < 4; ring++) {
            SpellVfx.ring(ring % 2 == 0 ? PALETTE.core() : PALETTE.accent(), caster,
                    impact.clone().add(0, 0.2 + ring * 0.25, 0),
                    radius * (0.9 + ring * 0.55), 40, ring * 0.5, 0.1);
        }
        SpellVfx.nova(PALETTE.core(), caster, impact.clone().add(0, 1.0, 0), blast, 56);
        SpellVfx.field(PALETTE.deep(), caster, impact, blast, blast * 0.6, 36, 18, 0.0);
        SpellVfx.column(PALETTE.core(), caster, impact, 6.0, radius * 0.7, 5, 10, 0.5);
        ParticleCaster.spawn(caster, world, Utils.EXPLOSION_EMITTER,
                impact.clone().add(0, 0.5, 0), 1);
        ParticleCaster.spawn(caster, world, Utils.SPLASH, impact.clone().add(0, 1.0, 0), 60,
                radius, 1.2, radius, 0.25);
        ParticleCaster.spawn(caster, world, Utils.RAIN, impact.clone().add(0, 2.0, 0), 40,
                radius, 1.5, radius, 0.2);
        world.playSound(impact, Sound.ENTITY_PLAYER_SPLASH, 2.0f, 0.6f);
        world.playSound(impact, Sound.ENTITY_GENERIC_EXPLODE, 1.6f, 0.7f);
        world.playSound(impact, Sound.ENTITY_ELDER_GUARDIAN_CURSE, 1.4f, 0.7f);
    }

    @Override
    public void cancelTasks() {
        for (BukkitTask task : surges.values()) {
            if (task != null) task.cancel();
        }
        surges.clear();
    }

    @Override
    public void drawCastMotif(LivingEntity caster, Location origin, int frame, double scale,
                              ElementPalette.Palette palette) {
        double phase = (frame % 24) / 24.0;
        double spin = frame * 0.35;
        SpellVfx.channelGlyphs(palette.core(), caster, origin.clone().add(0, 0.05, 0),
                scale * 1.6, 28, 6, spin);
        SpellVfx.orbit(palette.accent(), caster, origin.clone().add(0, 1.0 + phase, 0),
                scale * 0.6, scale * 2.2, 8, -spin);
        SpellVfx.column(palette.deep(), caster, origin, 1.0 + phase * 2.0, scale * 0.5,
                3, 8, 0.5);
        SpellVfx.ring(palette.accent(), caster, origin.clone().add(0, 0.2, 0),
                scale * (2.4 - phase), 24, -spin, 0.1);
    }

    @Override
    public void drawAftermath(LivingEntity caster, Location origin, int tick, int totalTicks,
                              ElementPalette.Palette palette) {
        World world = origin.getWorld();
        if (world == null || tick % 3 != 0) return;
        double progress = totalTicks <= 0 ? 1.0 : Math.min(1.0, (double) tick / totalTicks);
        SpellVfx.ring(palette.accent(), caster, origin.clone().add(0, 0.2, 0),
                1.0 + progress * 5.0, 24, tick * 0.3, 0.0);
        ParticleCaster.spawn(caster, world, Utils.SPLASH, origin.clone().add(0, 0.8, 0),
                8, 1.4, 0.6, 1.4, 0.06);
        ParticleCaster.spawn(caster, world, Utils.RAIN, origin.clone().add(0, 1.6, 0),
                6, 1.2, 0.8, 1.2, 0.04);
    }

    @Override
    public void onHitBarrier(BarrierSpell barrier, Location location, LivingEntity caster) {
        if (location.getWorld() == null) return;
        ParticleCaster.spawn(caster, location.getWorld(), Utils.SPLASH, location, 20,
                0.6, 0.4, 0.6, 0.05);
    }

    @Override
    public void onCountered(Location location) {
        if (location.getWorld() == null) return;
        ParticleCaster.spawn(null, location.getWorld(), Utils.SPLASH, location, 30,
                0.8, 0.5, 0.8, 0.05);
    }

    /** Numeric option value, falling back when the option file is absent or the caster is a mob. */
    private double option(LivingEntity caster, String id, double fallback) {
        SpellOption option = getOption(id);
        if (option == null || !(caster instanceof Player player)) return fallback;
        Object value = option.getSelectedValue(player).getValue();
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    @Override
    public ItemStack getSpellBook() {
        return new Spellbook(getId())
                .setDisplayName(lang().get("spells.tidalreservoir.book_name"))
                .addCustomLoreLine(lang().get("spells.tidalreservoir.lore1"))
                .addCustomLoreLine(lang().get("spells.tidalreservoir.lore2"))
                .addCustomLoreLine("")
                .addRequirement(new NumberStatRequirement<>("circleLevel", 8))
                .build();
    }
}
