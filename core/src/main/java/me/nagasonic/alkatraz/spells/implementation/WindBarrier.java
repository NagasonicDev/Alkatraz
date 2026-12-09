package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.spells.components.SpellComponentHandler;
import me.nagasonic.alkatraz.spells.components.SpellComponentType;
import me.nagasonic.alkatraz.spells.components.SpellParticleComponent;
import me.nagasonic.alkatraz.spells.configuration.requirement.implementation.NumberStatRequirement;
import me.nagasonic.alkatraz.spells.spellbooks.Spellbook;
import me.nagasonic.alkatraz.spells.types.AttackSpell;
import me.nagasonic.alkatraz.spells.types.BarrierSpell;
import me.nagasonic.alkatraz.spells.types.BarrierType;
import me.nagasonic.alkatraz.spells.types.properties.implementation.BarrierProperties;
import me.nagasonic.alkatraz.spells.vfx.CastCircle;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import me.nagasonic.alkatraz.spells.vfx.SpellVfx;
import me.nagasonic.alkatraz.util.ParticleCaster;
import me.nagasonic.alkatraz.util.Utils;
import org.bukkit.Color;
import org.bukkit.*;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class WindBarrier extends BarrierSpell implements Listener {

    /**
     * This spell's colour, handed to every shared VFX builder it calls.
     *
     * <p>Seeded with the `AIR` element's core shade so the spell looks unchanged, but
     * it is now a value you own: edit this one line to re-tint the whole spell, and the
     * two supporting shades follow automatically.
     */
    private static final Color CAST_COLOR = Color.fromRGB(234, 246, 255);

    /** The AIR palette, resolved once so a 5-tickly barrier shell allocates no colour objects. */
    private static final ElementPalette.Palette PALETTE = ElementPalette.of(Element.AIR);

    /**
     * Shell geometry. The barrier drew a 100 point sphere on every frame; that count is now named
     * here so the two call sites cannot drift apart, and {@link SpellVfx#nova} draws it as a
     * {@code core} shell over a {@code deep} inner ring so the dome reads as a surface with
     * thickness rather than as one flat ring of motes.
     */
    private static final int SHELL_POINTS = 100;

    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    public WindBarrier(String type) {
        super(type);
    }

    private double radius;
    private double duration;

    /** Live wards, so a reload or disable can stop their tasks and boss bars. */
    private final Map<BarrierProperties, BukkitTask> activeBarriers = new HashMap<>();

    @Override
    public void loadConfiguration() {
        Alkatraz.getInstance().saveConfig("spells/wind_barrier_options.yml");
        Alkatraz.getInstance().save("spells/wind_barrier.yml");
        YamlConfiguration spellConfig = ConfigManager.getConfig("spells/wind_barrier.yml").get();
        this.radius = spellConfig.getDouble("radius");
        this.duration = spellConfig.getDouble("duration");
        loadCommonConfig(spellConfig);
        loadOptions();
        Alkatraz.getInstance().getServer().getPluginManager().registerEvents(this, Alkatraz.getInstance());
    }

    @Override
    public void castAction(Player p, ItemStack wand) {
        Location center = p.getLocation().clone().add(0, 1, 0);
        double activeRadius = option(p, "barrier_size", 3.0);
        double activeDuration = option(p, "barrier_duration", 15.0);
        double activeHitpoints = maxHitpoints;
        boolean followPlayer = option(p, "follow_player", 0.0) > 0;
        BarrierProperties properties = new BarrierProperties(p, center, activeHitpoints, BarrierType.COMBINED, activeRadius);
        properties.getHealthBar().addPlayer(p);

        BukkitRunnable ward = new BukkitRunnable() {
            int ticksPassed = 0;

            @Override
            public void run() {
                // The caster may quit, die or change world while the ward runs.
                if (!p.isOnline() || p.isDead() || !p.getWorld().equals(center.getWorld())) {
                    removeBarrier(properties);
                    cancel();
                    return;
                }
                if (followPlayer) {
                    Location newCenter = p.getLocation().clone().add(0, 1, 0);
                    center.setX(newCenter.getX());
                    center.setY(newCenter.getY());
                    center.setZ(newCenter.getZ());
                    properties.setCastLocation(center);
                }

                if (properties.isBroken() || ticksPassed >= activeDuration * 20 / 4) {
                    onBarrierBreak(center, activeRadius);
                    removeBarrier(properties);
                    cancel();
                    return;
                }

                // Push nearby entities away (for PHYSICAL/COMBINED barriers)
                if (properties.getType() == BarrierType.PHYSICAL || properties.getType() == BarrierType.COMBINED) {
                    for (Entity entity : center.getWorld().getNearbyEntities(center, activeRadius, activeRadius, activeRadius)) {
                        if (!(entity instanceof LivingEntity living)) continue;
                        if (entity == p) continue;
                        if (SummonCombatGuard.isSummon(entity)) continue;

                        Vector push = entity.getLocation().toVector().subtract(center.toVector());
                        push.setY(0);
                        if (push.lengthSquared() < 0.01) continue;
                        push = Utils.safeNormalize(push).multiply(0.3);
                        living.setVelocity(living.getVelocity().add(push));
                    }
                }

                SpellVfx.nova(CAST_COLOR, p, center, activeRadius, SHELL_POINTS);

                SpellParticleComponent particle = new SpellParticleComponent(
                        WindBarrier.this,
                        properties,
                        p,
                        wand,
                        SpellComponentType.DEFENSE,
                        center,
                        activeRadius,
                        4
                );
                SpellComponentHandler.register(particle);

                ticksPassed++;
            }
        };
        activeBarriers.put(properties, ward.runTaskTimer(Alkatraz.getInstance(), 0, 4));
    }

    @Override
    public void mobCastAction(Mob caster, ItemStack wand) {
        Location center = caster.getLocation().clone().add(0, 1, 0);
        BarrierProperties properties = new BarrierProperties(caster, center, maxHitpoints, BarrierType.COMBINED, radius);

        BukkitRunnable task = new BukkitRunnable() {
            int ticksPassed = 0;

            @Override
            public void run() {
                if (!caster.isValid()) {
                    removeBarrier(properties);
                    cancel();
                    return;
                }
                if (properties.isBroken() || ticksPassed >= duration * 20 / 4) {
                    onBarrierBreak(center);
                    removeBarrier(properties);
                    cancel();
                    return;
                }

                SpellVfx.nova(CAST_COLOR, caster, center, radius, SHELL_POINTS);

                SpellParticleComponent particle = new SpellParticleComponent(
                        WindBarrier.this,
                        properties,
                        caster,
                        wand,
                        SpellComponentType.DEFENSE,
                        center,
                        radius,
                        4
                );
                SpellComponentHandler.register(particle);

                ticksPassed++;
            }
        };
        activeBarriers.put(properties, task.runTaskTimer(Alkatraz.getInstance(), 0, 4));
    }

    /** Stops one ward and drops its boss bar. */
    private void removeBarrier(BarrierProperties properties) {
        activeBarriers.remove(properties);
        properties.getHealthBar().removeAll();
    }

    @Override
    public void cancelTasks() {
        for (Map.Entry<BarrierProperties, BukkitTask> entry : new ArrayList<>(activeBarriers.entrySet())) {
            try {
                entry.getValue().cancel();
            } catch (Exception ignored) {
            }
            try {
                entry.getKey().getHealthBar().removeAll();
            } catch (Exception ignored) {
            }
        }
        activeBarriers.clear();
    }

    @Override
    public int circleAction(LivingEntity caster, SpellPrepareEvent e) {
        return CastCircle.start(this, caster, e, 3.0, 0);
    }

    /** Numeric option value, falling back when the option file is absent. */
    private double option(Player p, String id, double fallback) {
        return SpellOptionValues.number(getOption(id), p, fallback);
    }

    @Override
    public ItemStack getSpellBook() {
        return new Spellbook(getId())
                .setDisplayName(lang().get("spells.windbarrier.book_name"))
                .addCustomLoreLine(lang().get("spells.windbarrier.lore1"))
                .addCustomLoreLine("")
                .addRequirement(new NumberStatRequirement<>("circleLevel", 4))
                .build();
    }

    @Override
    public void onHit(double damage, AttackSpell source) {
    }

    @Override
    public void onBarrierBreak(Location center) {
        onBarrierBreak(center, radius);
    }

    private void onBarrierBreak(Location center, double breakRadius) {
        ParticleCaster.spawn(null, center.getWorld(), Utils.CLOUD, center, 50, breakRadius, 1, breakRadius, 0.2);
        ParticleCaster.spawn(null, center.getWorld(), Utils.DUST, center, 0, PALETTE.coreDust());
        ParticleCaster.spawn(null, center.getWorld(), Utils.EXPLOSION, center, 1);
        center.getWorld().playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.2f);
    }
}
