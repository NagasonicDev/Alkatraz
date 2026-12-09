package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.spells.configuration.requirement.implementation.NumberStatRequirement;
import me.nagasonic.alkatraz.spells.effect.EffectApplicator;
import me.nagasonic.alkatraz.spells.spellbooks.Spellbook;
import me.nagasonic.alkatraz.spells.types.AttackSpell;
import me.nagasonic.alkatraz.spells.types.BarrierSpell;
import me.nagasonic.alkatraz.spells.util.SpellMarks;
import me.nagasonic.alkatraz.spells.util.SpellTargeting;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import me.nagasonic.alkatraz.spells.vfx.SpellVfx;
import me.nagasonic.alkatraz.util.ParticleCaster;
import me.nagasonic.alkatraz.util.PotionEffectCompat;
import me.nagasonic.alkatraz.util.Utils;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Circle 8 DARK BURST: <b>Eventide Collapse</b>. The caster suspends a fragment of the abyss at
 * the aimed point, drags everything nearby into it, and lets it implode into an outward
 * shockwave.
 *
 * <p>Three stages: <b>Gloaming</b> (the sphere gathers and surrounding shadows stretch toward
 * it), <b>Convergence</b> (the anomaly widens and pulls victims inward while restricting their
 * movement), and <b>Eventide</b> (the sphere contracts to a point, holds one silent beat, then
 * detonates).
 *
 * <p>It is deliberately a brief, localised anomaly rather than a domain: it places no blocks,
 * changes no light level and leaves no field behind. The only lasting things it can touch are
 * a victim's velocity and a short Slowness effect, both of which expire on their own.
 *
 * <p>Every visual goes through {@link SpellVfx} with the shared DARK palette and every
 * particle through {@link ParticleCaster} with a {@link Utils} alias. Scheduled work is tracked
 * per caster in {@link #LIVE} and cancelled on quit, death, world change, reload and disable.
 */
public class SoulReclamation extends AttackSpell implements Listener {

    private static final ElementPalette.Palette PALETTE = ElementPalette.of(Element.DARK);

    /** Ticks the fading distortion at the implosion site outlives the blast. */
    private static final int LINGER_TICKS = 10;

    /** Radians the anomaly turns each tick. */
    private static final double SPIN_PER_TICK = 0.22;

    /** One live anomaly per caster; the handle quit/death/world-change cleanup goes through. */
    private static final Map<UUID, Collapse> LIVE = new HashMap<>();

    private volatile boolean listenerRegistered;

    private double radius = 8.0;
    private double pullStrength = 0.45;
    private double knockback = 1.6;
    private int gatherTicks = 20;
    private int convergenceTicks = 30;
    private int implosionTicks = 12;
    private int range = 26;
    private int slowTicks = 45;
    private double pvpDamageCap = DEFAULT_PVP_CAP;

    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    public SoulReclamation(String type) {
        super(type);
    }

    @Override
    public void loadConfiguration() {
        Alkatraz.getInstance().saveConfig("spells/soul_reclamation_options.yml");
        Alkatraz.getInstance().save("spells/soul_reclamation.yml");
        YamlConfiguration spellConfig = ConfigManager.getConfig("spells/soul_reclamation.yml").get();
        loadCommonConfig(spellConfig);
        loadOptions();

        this.radius = Math.max(1.0, spellConfig.getDouble("radius", radius));
        this.pullStrength = Math.max(0.0, spellConfig.getDouble("pull_strength", pullStrength));
        this.knockback = Math.max(0.0, spellConfig.getDouble("knockback", knockback));
        this.gatherTicks = Math.max(1, spellConfig.getInt("gather_ticks", gatherTicks));
        this.convergenceTicks = Math.max(1, spellConfig.getInt("convergence_ticks", convergenceTicks));
        this.implosionTicks = Math.max(2, spellConfig.getInt("implosion_ticks", implosionTicks));
        this.range = Math.max(1, spellConfig.getInt("range", range));
        this.slowTicks = Math.max(0, spellConfig.getInt("slow_ticks", slowTicks));
        this.pvpDamageCap = Math.max(0.0, spellConfig.getDouble("pvp_damage_cap", pvpDamageCap));

        registerListenerOnce();
    }

    private synchronized void registerListenerOnce() {
        if (listenerRegistered) return;
        Bukkit.getPluginManager().registerEvents(this, Alkatraz.getInstance());
        listenerRegistered = true;
    }

    @Override
    public void castAction(Player p, ItemStack wand) {
        if (p.isDead() || !p.isOnline()) {
            cancelCast(p);
            return;
        }
        Location center = resolveCenter(p, getModifiedStat(p, "collapse_range", range));
        if (center == null || center.getWorld() == null || center.getWorld() != p.getWorld()) {
            cancelCast(p);
            return;
        }

        double activeRadius = Math.max(2.0,
                getModifiedStat(p, "collapse_radius", option(p, "radius", radius)));
        double activePull = Math.max(0.0,
                getModifiedStat(p, "collapse_pull", option(p, "pull", pullStrength)));
        int activeConvergence = (int) Math.round(getModifiedStat(p, "convergence_ticks",
                option(p, "convergence", convergenceTicks)));

        // One anomaly per caster: recasting replaces only that caster's anomaly.
        settle(p.getUniqueId());

        Collapse collapse = new Collapse();
        LIVE.put(p.getUniqueId(), collapse);
        SpellMarks.mark(p, center, PALETTE, lang().get("spells.soulreclamation.mark"));
        collapse.task = new CollapseSequence(p, wand, center.clone(), activeRadius, activePull,
                Math.max(1, activeConvergence), collapse)
                .runTaskTimer(Alkatraz.getInstance(), 0L, 1L);
    }

    /**
     * The anomaly forms where the caster is aiming, one block above the first hit surface so
     * the sphere is visible rather than buried in the ground.
     */
    private static Location resolveCenter(Player caster, double range) {
        World world = caster.getWorld();
        if (world == null) return null;
        Location aimed = Utils.resolveTarget(caster, (int) Math.max(1.0, range));
        if (aimed == null) return null;
        if (aimed.getWorld() == null) aimed.setWorld(world);
        return aimed.add(0.0, 1.0, 0.0);
    }

    @Override
    public void mobCastAction(Mob caster, ItemStack wand) {
        // A mob cannot read the convergence point off a wand; the player path is the spell.
    }

    @Override
    public void onHitBarrier(BarrierSpell barrier, Location location, LivingEntity caster) {
        ParticleCaster.spawn(caster, location.getWorld(), Utils.SQUID_INK, location,
                20, 0.5, 0.5, 0.5, 0.02);
    }

    @Override
    public void onCountered(Location location) {
        ParticleCaster.spawn(null, location.getWorld(), Utils.SMOKE, location,
                20, 0.5, 0.5, 0.5, 0.02);
    }

    @Override
    public void drawCastMotif(LivingEntity caster, Location origin, int frame, double scale,
                              ElementPalette.Palette palette) {
        double phase = (frame % 32) / 32.0;
        Location heart = origin.clone().add(0.0, 2.2 + Math.sin(phase * Math.PI) * 0.6, 0.0);
        SpellVfx.orbit(palette.core(), caster, heart, 0.25, 0.9 + phase * 0.9, 6, frame * 0.35);
        SpellVfx.ring(palette.accent(), caster, origin.clone().add(0.0, 0.25, 0.0),
                scale * (1.8 - phase * 1.1), 24, -frame * 0.4, 0.0);
        SpellVfx.column(palette.deep(), caster, origin, 2.0 + phase * 1.5, scale * 0.25,
                3, 5, 0.7);
    }

    /** Numeric option value, falling back when the option file is absent. */
    private double option(Player p, String id, double fallback) {
        if (getOption(id) == null) return fallback;
        Object value = getOption(id).getSelectedValue(p).getValue();
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    @Override
    public ItemStack getSpellBook() {
        return new Spellbook(getId())
                .setDisplayName(lang().get("spells.soulreclamation.book_name"))
                .addCustomLoreLine(lang().get("spells.soulreclamation.lore1"))
                .addCustomLoreLine("")
                .addRequirement(new NumberStatRequirement<>("circleLevel", 8))
                .build();
    }

    // ================================================================
    // Lifecycle
    // ================================================================

    /** Idempotent: cancels one caster's anomaly and drops its marks. */
    private void settle(UUID id) {
        Collapse collapse = LIVE.remove(id);
        if (collapse == null) return;
        if (collapse.task != null) {
            collapse.task.cancel();
            collapse.task = null;
        }
        Player p = Bukkit.getPlayer(id);
        if (p != null) SpellMarks.clear(p);
    }

    @Override
    public void cancelTasks() {
        for (UUID id : new ArrayList<>(LIVE.keySet())) {
            settle(id);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        settle(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        settle(e.getEntity().getUniqueId());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        settle(e.getPlayer().getUniqueId());
    }

    // ================================================================
    // The anomaly
    // ================================================================

    /** One live anomaly: the handle that quit/death/world-change cleanup lives through. */
    private static final class Collapse {
        private BukkitTask task;
    }

    /**
     * Gloaming -> Convergence -> Eventide -> a brief fading distortion. Every frame is drawn
     * on the main thread and every stage is skipped once the caster is gone.
     */
    private final class CollapseSequence extends BukkitRunnable {

        private final Player caster;
        private final ItemStack wand;
        private final Location center;
        private final double activeRadius;
        private final double activePull;
        private final int convergence;
        private final Collapse handle;

        private final Set<UUID> slowed = new HashSet<>();

        private int elapsed;
        private double spin;

        private CollapseSequence(Player caster, ItemStack wand, Location center,
                                 double activeRadius, double activePull, int convergence,
                                 Collapse handle) {
            this.caster = caster;
            this.wand = wand;
            this.center = center;
            this.activeRadius = activeRadius;
            this.activePull = activePull;
            this.convergence = convergence;
            this.handle = handle;
        }

        @Override
        public void run() {
            if (!stillValid()) {
                finish();
                return;
            }
            elapsed++;
            spin += SPIN_PER_TICK;

            if (elapsed <= gatherTicks) {
                // Stage 1 - Gloaming: the sphere gathers, the shadows stretch inward.
                drawGloaming(elapsed / (double) gatherTicks);
                return;
            }
            if (elapsed <= gatherTicks + convergence) {
                // Stage 2 - Convergence: the anomaly widens and drags victims in.
                drawConvergence((elapsed - gatherTicks) / (double) convergence);
                return;
            }

            int into = elapsed - gatherTicks - convergence;
            if (into <= implosionTicks) {
                // Stage 3 - Eventide: contract to a point, hold the silence, detonate.
                drawImplosion(into / (double) implosionTicks);
                if (into == implosionTicks) {
                    detonate();
                }
                return;
            }
            if (into <= implosionTicks + LINGER_TICKS) {
                drawLinger((into - implosionTicks) / (double) LINGER_TICKS);
                return;
            }
            finish();
        }

        /** The caster, the world and this exact anomaly are still the live ones. */
        private boolean stillValid() {
            return caster.isOnline() && !caster.isDead()
                    && caster.getWorld() == center.getWorld()
                    && LIVE.get(caster.getUniqueId()) == handle;
        }

        private void finish() {
            cancel();
            if (LIVE.remove(caster.getUniqueId(), handle)) {
                SpellMarks.clear(caster);
            }
        }

        private void drawGloaming(double t) {
            World world = center.getWorld();
            if (world == null) return;
            double eased = t * t;
            Location heart = center.clone().add(0.0, 1.0, 0.0);

            SpellVfx.orbit(PALETTE.core(), caster, heart,
                    0.3 + eased * 0.5, 0.8 + eased * 1.4, 8, spin);
            SpellVfx.nova(PALETTE.core(), caster, heart, 0.3 + eased * 0.5, 12);
            SpellVfx.ring(PALETTE.accent(), caster, center,
                    Math.max(0.6, activeRadius * (1.0 - eased)), 28, -spin, 0.0);
            SpellVfx.column(PALETTE.deep(), caster, center,
                    1.2 + eased * 2.2, 0.25 + eased * 0.3, 3, 6, spin);
            ParticleCaster.spawn(caster, world, Utils.PORTAL, heart,
                    4 + (int) Math.round(eased * 8), 0.4, 0.4, 0.4, 0.01);

            if (elapsed % 8 == 0) {
                world.playSound(center, Sound.ENTITY_ENDERMAN_SCREAM, 0.4f,
                        0.5f + (float) t * 0.4f);
            }
        }

        private void drawConvergence(double t) {
            World world = center.getWorld();
            if (world == null) return;
            Location heart = center.clone().add(0.0, 1.0, 0.0);

            // The pull is gameplay and runs every tick; the heavy geometry is halved.
            pullTargets(t);
            if (elapsed % 2 == 0) {
                double pulse = 1.0 + Math.sin(elapsed * 0.6) * 0.08;
                SpellVfx.ring(PALETTE.core(), caster, center,
                        Math.max(0.4, activeRadius * (1.0 - t * 0.9)), 36, spin, 0.3);
                SpellVfx.field(PALETTE.deep(), caster, center,
                        activeRadius * pulse, 3.2, 20, 10, spin * 0.5);
                SpellVfx.nova(PALETTE.accent(), caster, heart, 0.5 + t * 1.0, 16);

                // Tendrils reaching from the rim into the heart, turning as the anomaly feeds.
                for (int i = 0; i < 4; i++) {
                    double angle = spin * 0.7 + i * (Math.PI * 0.5);
                    Location from = center.clone().add(
                            Math.cos(angle) * activeRadius,
                            0.4 + Math.sin(angle * 2.0) * 0.5,
                            Math.sin(angle) * activeRadius);
                    SpellVfx.beam(PALETTE.deep(), caster, from, heart, 8, 0.32, 0.04);
                }

                // Floating debris falling inward: each mote's reach shrinks with its phase.
                for (int i = 0; i < 6; i++) {
                    double phase = (elapsed * 0.06 + i * 0.17) % 1.0;
                    double angle = spin * 0.4 + i * (Math.PI * 2.0 / 6.0);
                    double reach = activeRadius * (1.0 - phase);
                    Location debris = center.clone().add(
                            Math.cos(angle) * reach,
                            0.4 + phase * 1.6,
                            Math.sin(angle) * reach);
                    ParticleCaster.spawn(caster, world, Utils.ASH, debris, 1, 0.0, 0.0, 0.0, 0.0);
                }
            }

            ParticleCaster.spawn(caster, world, Utils.DRAGON_BREATH, heart,
                    3, 0.5, 0.5, 0.5, 0.01);
            if (elapsed % 10 == 0) {
                world.playSound(center, Sound.ENTITY_WITHER_AMBIENT, 0.6f,
                        0.4f + (float) t * 0.4f);
            }
        }

        /** Drags every hostile living thing inward and pins it with Slowness. */
        private void pullTargets(double t) {
            Vector heart = center.toVector().add(new Vector(0.0, 1.0, 0.0));
            for (LivingEntity target : Utils.getNearbyLivingEntitiesSpherical(center, activeRadius)) {
                if (target.isDead() || target instanceof ArmorStand) continue;
                if (target instanceof Player player && player.getGameMode() == GameMode.SPECTATOR) {
                    continue;
                }
                if (SpellTargeting.isAlly(caster, target)) continue;

                Vector inward = heart.clone().subtract(target.getLocation().toVector());
                double distance = inward.length();
                if (distance < 0.5) continue;

                double grip = activePull * (1.0 - Math.min(1.0, distance / activeRadius))
                        * (0.5 + t);
                Vector drag = Utils.safeNormalize(inward).multiply(grip);
                drag.setY(Math.max(-0.1, drag.getY()) + 0.06);
                target.setVelocity(target.getVelocity().add(drag));

                if (slowed.add(target.getUniqueId())) {
                    EffectApplicator.applyPotion(caster, target,
                            new PotionEffect(PotionEffectCompat.slowness(), slowTicks, 1, false, true),
                            SoulReclamation.this);
                }
            }
        }

        private void drawImplosion(double t) {
            World world = center.getWorld();
            if (world == null) return;
            Location heart = center.clone().add(0.0, 1.0, 0.0);

            // The last beat is the silence: one suspended point, everything else gone.
            if (t >= 0.75) {
                ParticleCaster.spawn(caster, world, Utils.DUST, heart, 0, PALETTE.coreDust());
                return;
            }

            double remaining = 1.0 - t / 0.75;
            SpellVfx.ring(PALETTE.core(), caster, center,
                    Math.max(0.2, activeRadius * 0.3 * remaining), 24, spin * 2.0, 0.0);
            SpellVfx.orbit(PALETTE.accent(), caster, heart,
                    0.15, 0.3 + 0.9 * remaining, 6, -spin * 3.0);
            SpellVfx.beam(PALETTE.deep(), caster,
                    center.clone().add(0.0, 3.0, 0.0), heart, 10, 0.5, 0.02);
        }

        /** The final implosion: burst damage on everything caught, then an outward shockwave. */
        private void detonate() {
            World world = center.getWorld();
            if (world == null) return;
            Location heart = center.clone().add(0.0, 1.0, 0.0);

            for (LivingEntity target : Utils.getNearbyLivingEntitiesSpherical(center, activeRadius)) {
                if (target.isDead() || target instanceof ArmorStand) continue;
                if (target instanceof Player player && player.getGameMode() == GameMode.SPECTATOR) {
                    continue;
                }
                if (SpellTargeting.isAlly(caster, target)) continue;

                damageArea(caster, target, getBasePower(), pvpDamageCap, wand);
                if (target.isDead()) continue;

                Vector away = target.getLocation().toVector().subtract(center.toVector());
                if (away.lengthSquared() < 1e-6) {
                    away = new Vector(0.0, 1.0, 0.0);
                }
                Vector blast = Utils.safeNormalize(away).multiply(knockback);
                blast.setY(Math.max(0.35, blast.getY() * 0.5 + 0.35));
                target.setVelocity(target.getVelocity().add(blast));
            }

            SpellVfx.nova(PALETTE.core(), caster, heart, activeRadius, 72);
            SpellVfx.nova(PALETTE.accent(), caster, heart, activeRadius * 0.6, 40);
            SpellVfx.ring(PALETTE.core(), caster, center, activeRadius, 48, spin, 0.0);
            SpellVfx.column(PALETTE.deep(), caster, center, 5.0, 0.8, 5, 10, spin);
            ParticleCaster.spawn(caster, world, Utils.EXPLOSION_EMITTER, heart, 1);
            ParticleCaster.spawn(caster, world, Utils.SQUID_INK, heart,
                    40, 1.2, 1.2, 1.2, 0.05);
            ParticleCaster.spawn(caster, world, Utils.SOUL, heart,
                    20, 1.0, 0.8, 1.0, 0.03);

            world.playSound(center, Sound.ENTITY_ENDER_DRAGON_GROWL, 1.2f, 0.5f);
            world.playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 1.4f, 0.6f);
        }

        private void drawLinger(double t) {
            World world = center.getWorld();
            if (world == null) return;
            double fade = 1.0 - t;
            if (fade <= 0.0) return;
            if (elapsed % 2 == 0) {
                SpellVfx.ring(PALETTE.deep(), caster, center,
                        activeRadius * (0.35 + t * 0.65), 32, -spin * 0.5, 0.0);
            }
            ParticleCaster.spawn(caster, world, Utils.SQUID_INK,
                    center.clone().add(0.0, 1.0, 0.0),
                    (int) Math.ceil(6 * fade), 1.2, 0.8, 1.2, 0.02);
        }
    }
}
