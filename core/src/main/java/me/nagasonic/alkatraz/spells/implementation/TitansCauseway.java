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
import me.nagasonic.alkatraz.spells.util.SpellMarks;
import me.nagasonic.alkatraz.spells.util.SpellTargeting;
import me.nagasonic.alkatraz.spells.util.TemporaryTerrain;
import me.nagasonic.alkatraz.spells.vfx.CastCircle;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import me.nagasonic.alkatraz.spells.vfx.SpellVfx;
import me.nagasonic.alkatraz.util.ParticleCaster;
import me.nagasonic.alkatraz.util.Utils;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Circle 8 EARTH BURST: Tectonic Verdict.
 *
 * <p>One concentrated geological catastrophe at the aimed ground, in four stages:
 * a glowing amber faultline warns, jagged pillars erupt and launch, the pillars
 * converge and collapse into a seismic shockwave, then rubble dust settles. It is a
 * single event, not a domain: nothing persists after the dust fades.
 *
 * <p>Every temporary pillar block belongs to a {@link TemporaryTerrain} owned by the
 * cast. It is restored at the collapse, and also on cancellation, quit, death, world
 * change and reload, so the attack can never leave terrain behind.
 */
public class TitansCauseway extends AttackSpell implements Listener {

    private static final ElementPalette.Palette PALETTE = ElementPalette.of(Element.EARTH);

    /** Ticks the faultline glows as a warning before the eruption. */
    private static final int FAULTLINE_TICKS = 30;
    /** Ticks the pillars take to erupt. */
    private static final int UPHEAVAL_TICKS = 12;
    /** Ticks the pillars take to converge before the collapse. */
    private static final int COLLAPSE_TICKS = 10;
    /** Ticks of dust and rubble after the collapse; no blocks remain. */
    private static final int RUBBLE_TICKS = 20;
    private static final int TOTAL_TICKS = FAULTLINE_TICKS + UPHEAVAL_TICKS + COLLAPSE_TICKS + RUBBLE_TICKS;

    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    private final List<Verdict> live = new ArrayList<>();
    private final Random random = new Random();

    private double range;
    private int blockBudget;
    private double collapsePower;
    private double pvpDamageCap;
    private List<Material> pillarMaterials;

    public TitansCauseway(String type) {
        super(type);
    }

    @Override
    public void loadConfiguration() {
        Alkatraz.getInstance().saveConfig("spells/titans_causeway_options.yml");
        Alkatraz.getInstance().save("spells/titans_causeway.yml");
        YamlConfiguration spellConfig = ConfigManager.getConfig("spells/titans_causeway.yml").get();
        loadCommonConfig(spellConfig);
        loadOptions();
        this.range = spellConfig.getDouble("range", 28);
        this.blockBudget = spellConfig.getInt("block_budget", 260);
        this.collapsePower = spellConfig.getDouble("collapse_power", 12.5);
        this.pvpDamageCap = Math.max(0.0, ConfigManager.getConfig("spells/titans_causeway_options.yml").get()
                .getDouble("pvp_damage_cap", 9.0));

        List<Material> materials = new ArrayList<>();
        for (String name : spellConfig.getStringList("materials")) {
            if (name == null || name.isBlank()) continue;
            materials.add(Utils.materialFromString(name).getType());
        }
        if (materials.isEmpty()) materials.add(Material.TUFF);
        this.pillarMaterials = List.copyOf(materials);
        Alkatraz.getInstance().getServer().getPluginManager().registerEvents(this, Alkatraz.getInstance());
    }

    /** The scheduler is cancelled on shutdown before any task could restore, so restore here. */
    @EventHandler
    private void onPluginDisable(PluginDisableEvent event) {
        if (event.getPlugin() != Alkatraz.getInstance()) return;
        cancelTasks();
    }

    @Override
    public void castAction(Player p, ItemStack wand) {
        if (p.isDead()) {
            cancelCast(p);
            return;
        }
        Location centre = groundAt(Utils.resolveTarget(p, (int) Math.round(range)));
        if (centre == null || centre.getWorld() == null) {
            cancelCast(p);
            return;
        }
        double radius = Math.max(2.0, getModifiedStat(p, "verdict_radius", option(p, "radius", 6.5)));
        int pillars = (int) Math.round(getModifiedStat(p, "verdict_pillars", option(p, "pillars", 12)));
        Verdict verdict = new Verdict(p, centre, wand, radius, Math.max(4, pillars),
                new TemporaryTerrain(p, blockBudget));
        live.add(verdict);
        SpellMarks.mark(p, centre.clone().add(0, 1.0, 0), PALETTE, lang().get("spells.titanscauseway.mark"));
        verdict.start();
    }

    @Override
    public void mobCastAction(Mob caster, ItemStack wand) {
        LivingEntity target = caster.getTarget();
        if (target == null) return;
        Location centre = groundAt(target.getLocation().clone());
        if (centre == null) return;
        SpellVfx.ground(PALETTE.deep(), caster, centre.clone().add(0, 0.1, 0), 8.0, 8.0, 10, 4,
                caster.getLocation().getYaw(), 1.0);
        SpellVfx.column(PALETTE.accent(), caster, centre, 5.0, 1.2, 5, 8, 0.3);
        SpellVfx.nova(PALETTE.core(), caster, centre.clone().add(0, 0.6, 0), 6.0, 32);
        caster.getWorld().playSound(centre, Sound.ENTITY_GENERIC_EXPLODE, 1.0f, 0.7f);
        for (Entity entity : caster.getWorld().getNearbyEntities(centre, 5.0, 3.0, 5.0)) {
            if (!(entity instanceof LivingEntity hit) || hit.equals(caster)) continue;
            if (SpellTargeting.isAlly(caster, hit)) continue;
            damageArea(caster, hit, getBasePower() + collapsePower, pvpDamageCap, wand);
            hit.setVelocity(new Vector(0, 0.9, 0));
        }
    }

    /** Shared cast circle, keeping the circle-8 layers; the per-spell stages are {@link #drawCastMotif}. */
    @Override
    public int circleAction(LivingEntity caster, SpellPrepareEvent e) {
        return CastCircle.start(this, caster, e);
    }

    @Override
    public void drawCastMotif(LivingEntity caster, Location origin, int frame, double scale,
                              ElementPalette.Palette palette) {
        double phase = (frame % 24) / 24.0;
        SpellVfx.ring(palette.accent(), caster, origin.clone().add(0, 0.15 + phase * 1.5, 0),
                scale * 1.5, 32, frame * 0.3, 0.2);
        SpellVfx.column(palette.deep(), caster, origin, scale * 2.0, scale * 0.4, 4, 8, 0.5);
    }

    @Override
    public void onHitBarrier(BarrierSpell barrier, Location location, LivingEntity caster) {
    }

    @Override
    public void onCountered(Location location) {
    }

    @Override
    public void cancelTasks() {
        for (Verdict verdict : new ArrayList<>(live)) {
            verdict.finish();
        }
        live.clear();
    }

    @Override
    public ItemStack getSpellBook() {
        return new Spellbook(getId())
                .setDisplayName(lang().get("spells.titanscauseway.book_name"))
                .addCustomLoreLine(lang().get("spells.titanscauseway.lore1"))
                .addCustomLoreLine("")
                .addRequirement(new NumberStatRequirement<>("circleLevel", 8))
                .build();
    }

    /** Drops a point onto the first solid ground below it, so the verdict always erupts from terrain. */
    private static Location groundAt(Location location) {
        if (location == null || location.getWorld() == null) return location;
        World world = location.getWorld();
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

    private static boolean isReplaceable(Block block) {
        return block.isEmpty() || block.isLiquid();
    }

    /** Numeric option value, falling back when the option file is absent. */
    private double option(Player p, String id, double fallback) {
        if (getOption(id) == null) return fallback;
        Object value = getOption(id).getSelectedValue(p).getValue();
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    /**
     * One cast's live timeline: the temporary pillars, the aim point, the launched targets
     * and the task that drives the four stages. Owns the restore so no exit can leak terrain.
     */
    private final class Verdict {
        private final Player owner;
        private final World world;
        private final Location centre;
        private final ItemStack wand;
        private final double radius;
        private final TemporaryTerrain terrain;
        private final List<Location> pillarBases = new ArrayList<>();
        private final Set<UUID> launched = new HashSet<>();
        private BukkitTask task;
        private int tick;
        private boolean restored;

        Verdict(Player owner, Location centre, ItemStack wand, double radius, int pillars,
                TemporaryTerrain terrain) {
            this.owner = owner;
            this.world = owner.getWorld();
            this.centre = centre.clone();
            this.wand = wand;
            this.radius = radius;
            this.terrain = terrain;
            for (int i = 0; i < pillars; i++) {
                double angle = Math.PI * 2.0 * i / pillars + random.nextDouble() * 0.5;
                double distance = Math.sqrt(random.nextDouble()) * radius * 0.85;
                Location base = centre.clone().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
                pillarBases.add(groundAt(base));
            }
        }

        void start() {
            task = new BukkitRunnable() {
                @Override
                public void run() {
                    if (!owner.isOnline() || owner.isDead() || owner.getWorld() != world) {
                        finish();
                        return;
                    }
                    step();
                }
            }.runTaskTimer(Alkatraz.getInstance(), 0L, 1L);
        }

        private void step() {
            if (tick < FAULTLINE_TICKS) {
                // Stage 1 - faultline: the ground cracks and glows before anything erupts.
                drawFaultline(tick);
            } else if (tick < FAULTLINE_TICKS + UPHEAVAL_TICKS) {
                // Stage 2 - upheaval: pillars erupt, launch and scatter debris.
                int stage = tick - FAULTLINE_TICKS;
                if (stage == 0) world.playSound(centre, Sound.BLOCK_DEEPSLATE_BREAK, 1.3f, 0.5f);
                for (int i = stage; i < pillarBases.size(); i += UPHEAVAL_TICKS) {
                    raisePillar(i);
                }
            } else if (tick < FAULTLINE_TICKS + UPHEAVAL_TICKS + COLLAPSE_TICKS) {
                // Stage 3 - collapse: the pillars converge, then the shockwave lands.
                int stage = tick - FAULTLINE_TICKS - UPHEAVAL_TICKS;
                drawCollapse(stage);
                if (stage == COLLAPSE_TICKS - 1) impact();
            } else if (tick < TOTAL_TICKS) {
                // Stage 4 - rubble: dust settles over the restored crater; nothing persists.
                drawRubble(tick - FAULTLINE_TICKS - UPHEAVAL_TICKS - COLLAPSE_TICKS);
            } else {
                finish();
                return;
            }
            tick++;
        }

        private void drawFaultline(int step) {
            double progress = (double) step / Math.max(1, FAULTLINE_TICKS - 1);
            Location ground = centre.clone().add(0, 0.08, 0);
            SpellVfx.ground(PALETTE.deep(), owner, ground, radius * 2.0, radius * 2.0,
                    16, 5, owner.getLocation().getYaw(), progress);
            SpellVfx.ring(PALETTE.accent(), owner, ground, radius * (0.35 + 0.65 * progress),
                    28, step * 0.25, 0.1);
            if (step % 6 == 0) {
                SpellVfx.channelGlyphs(PALETTE.core(), owner, ground, radius * 0.8, 24, 8, step * 0.2);
                world.playSound(centre, Sound.BLOCK_GRAVEL_BREAK, 1.0f, 0.5f + (float) progress * 0.5f);
            }
            if (step % 10 == 0) {
                SpellVfx.column(PALETTE.core(), owner, ground, 2.0 + progress * 2.0, 0.6, 5, 8, 0.4);
                world.playSound(centre, Sound.BLOCK_STONE_BREAK, 1.0f, 0.6f);
            }
        }

        private void raisePillar(int index) {
            if (index < 0 || index >= pillarBases.size()) return;
            Location base = pillarBases.get(index);
            Material material = pillarMaterials.get(index % pillarMaterials.size());
            int height = 3 + random.nextInt(3);
            int placed = placeColumn(base, height, material);
            placed += placeColumn(base.clone().add(1, 0, 0), Math.max(1, height - 2), material);
            placed += placeColumn(base.clone().add(0, 0, 1), Math.max(1, height - 1), material);
            if (placed == 0) return;

            Location crown = base.clone().add(0, height, 0);
            SpellVfx.column(PALETTE.accent(), owner, base, height + 2.0, 1.1, 4, 8, 0.3);
            SpellVfx.ring(PALETTE.core(), owner, base.clone().add(0, 0.1, 0), 2.2, 14, 0, 0.1);
            ParticleCaster.spawn(owner, world, Utils.LARGE_SMOKE, crown, 6, 0.4, 0.3, 0.4, 0.02);
            world.playSound(base, Sound.BLOCK_STONE_BREAK, 1.2f, 0.5f + random.nextFloat() * 0.4f);
            launchNear(base, height);
        }

        /** Places one tapering stone column and returns how many blocks it actually placed. */
        private int placeColumn(Location base, int height, Material material) {
            int placed = 0;
            for (int dy = 0; dy < height; dy++) {
                Location cell = base.clone().add(0, dy, 0);
                Block block = cell.getBlock();
                if (!isReplaceable(block)) break;
                if (terrain.place(cell, material) == 0) break;
                placed++;
                ParticleCaster.spawn(owner, world, Utils.BLOCK, cell.clone().add(0.5, 0.5, 0.5),
                        2, material.createBlockData());
            }
            return placed;
        }

        private void launchNear(Location base, int height) {
            Location at = base.clone().add(0, height * 0.5, 0);
            for (Entity entity : world.getNearbyEntities(at, 1.8, height * 0.5 + 1.5, 1.8)) {
                if (!(entity instanceof LivingEntity target)) continue;
                if (target.equals(owner) || launched.contains(target.getUniqueId())) continue;
                if (SpellTargeting.isAlly(owner, target)) continue;
                launched.add(target.getUniqueId());
                damageArea(owner, target, getBasePower(), pvpDamageCap, wand);
                target.setVelocity(new Vector(0, 0.85, 0));
            }
        }

        private void drawCollapse(int step) {
            double progress = (double) (step + 1) / COLLAPSE_TICKS;
            Location ground = centre.clone().add(0, 0.2, 0);
            SpellVfx.ring(PALETTE.core(), owner, ground, radius * (1.0 - progress * 0.75),
                    36, step * 0.35, 0.1);
            SpellVfx.ring(PALETTE.deep(), owner, ground.clone().add(0, 0.05, 0), radius,
                    28, -step * 0.5, 0.0);
            int beams = Math.min(6, pillarBases.size());
            for (int i = 0; i < beams; i++) {
                Location base = pillarBases.get((step + i) % pillarBases.size());
                SpellVfx.beam(PALETTE.accent(), owner, base.clone().add(0, 1.0, 0),
                        ground.clone().add(0, 0.5, 0), 6, 0.4, 0.05);
            }
            if (step % 4 == 0) {
                world.playSound(centre, Sound.BLOCK_DEEPSLATE_BREAK, 1.2f, 0.5f + (float) progress * 0.4f);
            }
        }

        private void impact() {
            restoreTerrain();
            Location ground = centre.clone().add(0, 0.15, 0);
            SpellVfx.nova(PALETTE.core(), owner, ground.clone().add(0, 0.6, 0), radius + 3.0, 48);
            SpellVfx.ring(PALETTE.core(), owner, ground, radius + 2.0, 40, 0, 0.2);
            SpellVfx.ring(PALETTE.accent(), owner, ground.clone().add(0, 0.05, 0), radius,
                    32, Math.PI / 6, 0.1);
            SpellVfx.field(PALETTE.deep(), owner, ground.clone().add(0, 0.4, 0), radius,
                    3.0, 24, 12, 0.0);
            ParticleCaster.spawn(owner, world, Utils.EXPLOSION_EMITTER, ground.clone().add(0, 0.5, 0), 1);
            ParticleCaster.spawn(owner, world, Utils.CLOUD, ground.clone().add(0, 0.5, 0), 24,
                    radius * 0.4, 0.3, radius * 0.4, 0.02);
            world.playSound(centre, Sound.ENTITY_GENERIC_EXPLODE, 1.5f, 0.7f);
            world.playSound(centre, Sound.BLOCK_DEEPSLATE_BREAK, 1.4f, 0.5f);

            for (Entity entity : world.getNearbyEntities(centre, radius + 2.0, 4.0, radius + 2.0)) {
                if (!(entity instanceof LivingEntity target) || target.equals(owner)) continue;
                if (SpellTargeting.isAlly(owner, target)) continue;
                damageArea(owner, target, collapsePower, pvpDamageCap, wand);
                Vector push = target.getLocation().toVector().subtract(centre.toVector());
                push.setY(0);
                if (push.lengthSquared() < 1.0E-6) push = new Vector(0, 0, 1);
                push.normalize().multiply(1.2).setY(0.55);
                target.setVelocity(push);
            }
        }

        private void drawRubble(int step) {
            double fade = Math.max(0.0, 1.0 - (double) step / RUBBLE_TICKS);
            Location ground = centre.clone().add(0, 0.1, 0);
            if (step == 0) {
                ParticleCaster.spawn(owner, world, Utils.BLOCK, ground.clone().add(0, 0.4, 0),
                        24, pillarMaterials.get(0).createBlockData());
            }
            if (step % 3 != 0) return;
            SpellVfx.ring(PALETTE.deep(), owner, ground, radius * fade, 24, step * 0.2, 0.0);
            ParticleCaster.spawn(owner, world, Utils.CLOUD, ground.clone().add(0, 0.4, 0), 8,
                    radius * 0.3 * fade, 0.2, radius * 0.3 * fade, 0.01);
            ParticleCaster.spawn(owner, world, Utils.LARGE_SMOKE, ground.clone().add(0, 0.3, 0), 4,
                    radius * 0.2 * fade, 0.1, radius * 0.2 * fade, 0.01);
        }

        private void restoreTerrain() {
            if (restored) return;
            restored = true;
            terrain.restore();
        }

        private void finish() {
            if (task != null) {
                task.cancel();
                task = null;
            }
            restoreTerrain();
            SpellMarks.clear(owner);
            live.remove(this);
        }
    }
}
