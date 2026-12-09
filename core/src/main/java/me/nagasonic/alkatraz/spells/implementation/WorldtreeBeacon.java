package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.configuration.requirement.implementation.NumberStatRequirement;
import me.nagasonic.alkatraz.spells.spellbooks.Spellbook;
import me.nagasonic.alkatraz.spells.util.SpellTargeting;
import me.nagasonic.alkatraz.spells.vfx.CastCircle;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import me.nagasonic.alkatraz.spells.vfx.SpellVfx;
import me.nagasonic.alkatraz.util.ParticleCaster;
import me.nagasonic.alkatraz.util.Utils;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Circle 8 LIGHT SUSTAIN: plants a luminous worldtree that heals up to eight allies inside
 * its radius and holds four absorption on each of them. It never damages anything, and every
 * participant's prior absorption is restored when the aura ends or they leave it.
 *
 * <p>The tree is built from the shared {@link SpellVfx} shapes and grows over the aura's
 * lifetime: a sapling takes root, branches radiate outward and upward into a canopy, the
 * canopy rains green healing motes that are deliberately a different particle from the
 * LIGHT dust forming the tree itself, and every player actually mended gets a green aura,
 * a heart and a beam from the canopy.
 */
public class WorldtreeBeacon extends Spell implements Listener {

    private static final ElementPalette.Palette PALETTE = ElementPalette.of(Element.LIGHT);

    /** Healing-rain and per-player aura colour; deliberately not the tree's LIGHT yellow. */
    private static final Color HEAL_COLOR = Color.fromRGB(126, 255, 158);
    private static final ElementPalette.Palette HEAL_PALETTE = ElementPalette.of(HEAL_COLOR);

    private static final int MAX_ALLIES = 8;
    private static final double TRUNK_HEIGHT = 9.0;
    private static final int BRANCHES = 8;
    private static final int BRANCH_STEPS = 5;
    private static final int RAIN_DROPS = 18;
    private static final double TAU = Math.PI * 2.0;

    private static final Map<UUID, Beacon> LIVE = new HashMap<>();
    private volatile boolean listenerRegistered;

    private static final class Beacon {
        final UUID owner;
        final World world;
        final Location center;
        final double radius;
        final int durationTicks;
        final double healPerSecond;
        final double absorption;
        final Set<UUID> inside = new HashSet<>();
        final Map<UUID, Double> priorAbsorption = new HashMap<>();
        /** Current height of each healing-rain drop; they fall one pulse at a time. */
        final double[] rainHeight = new double[RAIN_DROPS];
        BukkitTask task;
        int elapsedTicks;

        Beacon(UUID owner, World world, Location center, double radius, int durationTicks,
               double healPerSecond, double absorption) {
            this.owner = owner;
            this.world = world;
            this.center = center;
            this.radius = radius;
            this.durationTicks = durationTicks;
            this.healPerSecond = healPerSecond;
            this.absorption = absorption;
        }
    }

    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    public WorldtreeBeacon(String type) {
        super(type);
    }

    @Override
    public void loadConfiguration() {
        Alkatraz.getInstance().saveConfig("spells/worldtree_beacon_options.yml");
        Alkatraz.getInstance().save("spells/worldtree_beacon.yml");
        YamlConfiguration spellConfig = ConfigManager.getConfig("spells/worldtree_beacon.yml").get();
        loadCommonConfig(spellConfig);
        loadOptions();
        registerListenerOnce();
    }

    private synchronized void registerListenerOnce() {
        if (listenerRegistered) return;
        Bukkit.getPluginManager().registerEvents(this, Alkatraz.getInstance());
        listenerRegistered = true;
    }

    /** Cast-phase animation is the shared circle-8 {@link CastCircle}; per-spell motif rides on top. */
    @Override
    public int circleAction(LivingEntity caster, SpellPrepareEvent e) {
        return CastCircle.start(this, caster, e);
    }

    @Override
    public void castAction(Player p, ItemStack wand) {
        if (p.isDead() || !p.isOnline()) {
            cancelCast(p);
            return;
        }
        UUID id = p.getUniqueId();
        settle(id);

        YamlConfiguration spellConfig = ConfigManager.getConfig("spells/worldtree_beacon.yml").get();
        double radius = getModifiedStat(p, "beacon_radius", option(p, "radius", 20));
        int durationSeconds = (int) Math.round(getModifiedStat(p, "beacon_duration", option(p, "duration", 18)));
        double heal = spellConfig.getDouble("heal_per_second", 1.0);
        double absorption = spellConfig.getDouble("absorption", 4.0);

        Beacon beacon = new Beacon(id, p.getWorld(), p.getLocation().clone(), Math.max(1.0, radius),
                Math.max(20, durationSeconds * 20), Math.max(0.0, heal), Math.max(0.0, absorption));
        LIVE.put(id, beacon);
        startTicker(beacon);

        // Stage 1: a sapling takes root at the centre.
        sapling(p, beacon.center);
        // Stage 2: the trunk rises and the first branches open into a canopy.
        orbitCanopy(p, beacon.center, beacon.radius);
        // Stage 3 (the grown canopy, healing rain and per-player auras) runs every second
        // from the ticker; stage 4 (settle) runs from settle() when the aura ends.
        Utils.sendActionBar(p, lang().get("spells.worldtreebeacon.planted")
                .replace("{seconds}", String.valueOf(beacon.durationTicks / 20))
                .replace("{radius}", String.valueOf((int) Math.round(beacon.radius))));
    }

    // ================================================================
    // Stage 1: sapling
    // ================================================================

    /** Stage 1 sapling: ground ring + short trunk + buds + planting pulse + END_ROD. */
    private void sapling(Player caster, Location center) {
        SpellVfx.ring(PALETTE.core(), caster, center, 1.8, 28, 0, 0.2);
        SpellVfx.column(PALETTE.core(), caster, center, 2.6, 0.35, 7, 6, 0.5);
        SpellVfx.orbit(PALETTE.accent(), caster, center.clone().add(0, 2.4, 0), 0.4, 0.9, 4, 0.0);
        SpellVfx.nova(PALETTE.accent(), caster, center.clone().add(0, 1.0, 0), 1.4, 18);
        World world = center.getWorld();
        if (world != null) {
            ParticleCaster.spawn(caster, world, Utils.END_ROD, center.clone().add(0, 1.0, 0), 8, 0.25, 0.25, 0.25);
        }
    }

    // ================================================================
    // Stage 2: trunk + radiating branches + canopy
    // ================================================================

    /** Stage 2 canopy: a half-grown trunk, the first branches and a young canopy dome. */
    private void orbitCanopy(Player caster, Location center, double radius) {
        double canopy = canopyRadius(radius);
        double height = TRUNK_HEIGHT * 0.55;
        SpellVfx.column(PALETTE.core(), caster, center, height, 0.5, 9, 7, 0.5);
        SpellVfx.field(PALETTE.accent(), caster, center.clone().add(0, height, 0),
                canopy * 0.6, 2.4, 28, 12, 0.0);
        for (int i = 0; i < 3; i++) {
            branch(caster, center, canopy * 0.6, height, i);
        }
        SpellVfx.ring(PALETTE.deep(), caster, center, canopy * 0.75, 32, 0, 0.12);
    }

    /** One branch: a tapered beam from the trunk outward and upward into the canopy. */
    private void branch(Player caster, Location center, double canopy, double height, int index) {
        double angle = TAU * index / BRANCHES;
        double reach = canopy * (0.55 + 0.45 * ((index % 4) / 3.0));
        Location from = center.clone().add(0, height * 0.35 + (index % 3) * 0.8, 0);
        Location to = center.clone().add(Math.cos(angle) * reach,
                height + 0.4 + (index % 2) * 0.8, Math.sin(angle) * reach);
        SpellVfx.beam(PALETTE.accent(), caster, from, to, BRANCH_STEPS, 0.45, 0.05);
    }

    // ================================================================
    // Stage 3: grown canopy, healing rain, per-player auras
    // ================================================================

    /** Stage 3 per-second heart: the tree grows, its canopy rains healing motes. */
    private void heartPulse(Player owner, Beacon beacon) {
        double progress = progress(beacon);
        double growth = growth(beacon);
        double canopy = canopyRadius(beacon.radius) * (0.45 + 0.55 * growth);
        double height = crownHeight(beacon);

        SpellVfx.column(PALETTE.core(), owner, beacon.center, height, 0.45 + 0.15 * growth,
                Math.max(3, (int) Math.round(4 + growth * 12)), 7, 0.35 + progress);
        SpellVfx.field(PALETTE.accent(), owner, beacon.center.clone().add(0, height - 1.2, 0),
                canopy, 2.4, 30, 14, progress * TAU);
        for (int i = 0; i < BRANCHES; i++) {
            branch(owner, beacon.center, canopy, height, i);
        }
        SpellVfx.ring(PALETTE.accent(), owner, beacon.center.clone().add(0, 0.4, 0),
                beacon.radius, 40, beacon.inside.size() + progress * 6.0, 0.1);

        healingRain(owner, beacon, canopy, height, beacon.elapsedTicks / 20);
    }

    /**
     * The canopy's healing downpour. Uses green {@code ENTITY_EFFECT} and {@code HEART} -
     * never the LIGHT {@code DUST} the tree is made of - so the rain reads as a separate
     * healing layer rather than more leaves.
     */
    private void healingRain(Player owner, Beacon beacon, double canopy, double height, int pulse) {
        World world = beacon.world;
        for (int i = 0; i < RAIN_DROPS; i++) {
            double angle = TAU * ((i * 5 + pulse * 3) % RAIN_DROPS) / RAIN_DROPS;
            double reach = canopy * (0.15 + 0.85 * (((i * 7 + pulse) % 10) / 10.0));
            // Each drop keeps falling between pulses and respawns under the canopy at the top.
            double fall = beacon.rainHeight[i];
            if (fall <= 1.2 || fall > height) {
                fall = Math.max(1.2, height - ((i * 3 + pulse) % 6) * 0.6);
            }
            Location at = beacon.center.clone().add(Math.cos(angle) * reach, fall, Math.sin(angle) * reach);
            beacon.rainHeight[i] = fall - (0.9 + (i % 3) * 0.3);
            ParticleCaster.spawn(owner, world, Utils.ENTITY_EFFECT, at, 1, 0.0, -0.4, 0.0, 0.02,
                    HEAL_PALETTE.core());
            if (i % 3 == 0) {
                ParticleCaster.spawn(owner, world, Utils.HEART, at, 1, 0.0, -0.3, 0.0);
            }
        }
    }

    /** Per-healed-player VFX: green rings, a rising heart and a beam from the canopy. */
    private void healAura(Player owner, Player participant, Location canopy, int pulse) {
        World world = participant.getWorld();
        if (world == null) return;
        Location chest = participant.getLocation().clone().add(0, 1.0, 0);
        SpellVfx.selfAura(HEAL_COLOR, owner, participant, 0.9, 8, pulse * 0.35);
        SpellVfx.beam(HEAL_COLOR, owner, canopy, chest, 6, 0.16, 0.03);
        ParticleCaster.spawnForPlayer(participant, world, Utils.HEART, chest, 1);
    }

    // ================================================================
    // Growth helpers
    // ================================================================

    private static double progress(Beacon beacon) {
        return beacon.durationTicks <= 0 ? 1.0
                : Math.min(1.0, beacon.elapsedTicks / (double) beacon.durationTicks);
    }

    /** The tree reaches full size over the first 40% of its life, then holds. */
    private static double growth(Beacon beacon) {
        return Math.min(1.0, progress(beacon) / 0.4);
    }

    private static double crownHeight(Beacon beacon) {
        return 2.6 + (TRUNK_HEIGHT - 2.6) * growth(beacon);
    }

    /** Canopy radius: large for an eighth-circle spell, but never the whole aura radius. */
    private static double canopyRadius(double radius) {
        return Math.max(4.0, Math.min(12.0, radius * 0.45));
    }

    // ================================================================
    // Ticker + gameplay
    // ================================================================

    private void startTicker(Beacon beacon) {
        beacon.task = new BukkitRunnable() {
            int elapsed;

            @Override
            public void run() {
                if (elapsed >= beacon.durationTicks) {
                    settle(beacon.owner);
                    Player owner = Bukkit.getPlayer(beacon.owner);
                    if (owner != null) {
                        Utils.sendActionBar(owner, lang().get("spells.worldtreebeacon.expired"));
                    }
                    return;
                }
                Player owner = Bukkit.getPlayer(beacon.owner);
                if (owner == null || !owner.isOnline() || owner.isDead()
                        || owner.getWorld() != beacon.world) {
                    settle(beacon.owner);
                    return;
                }
                beacon.elapsedTicks = elapsed;
                aura(beacon, owner);
                elapsed += 20;
            }
        }.runTaskTimer(Alkatraz.getInstance(), 20L, 20L);
    }

    private void aura(Beacon beacon, Player owner) {
        List<Player> participants = new ArrayList<>();
        participants.add(owner);
        participants.addAll(SpellTargeting.allies(owner, beacon.center, beacon.radius,
                Math.max(0, MAX_ALLIES - 1)));

        double radiusSq = beacon.radius * beacon.radius;
        Location canopy = beacon.center.clone().add(0, crownHeight(beacon), 0);
        int pulse = beacon.elapsedTicks / 20;
        Set<UUID> now = new HashSet<>();
        for (Player participant : participants) {
            if (!isInside(participant, beacon.center, radiusSq)) continue;
            UUID id = participant.getUniqueId();
            now.add(id);
            if (!beacon.inside.contains(id)) {
                Utils.sendActionBar(participant, lang().get("spells.worldtreebeacon.aided_by")
                        .replace("{caster}", owner.getName()));
            }
            beacon.priorAbsorption.computeIfAbsent(id, key -> participant.getAbsorptionAmount());
            double before = participant.getHealth();
            double health = Math.min(participant.getMaxHealth(), before + beacon.healPerSecond);
            participant.setHealth(health);
            boolean healed = health > before;
            boolean absorbed = participant.getAbsorptionAmount() < beacon.absorption;
            if (absorbed) {
                participant.setAbsorptionAmount(beacon.absorption);
            }
            if (healed || absorbed) {
                healAura(owner, participant, canopy, pulse);
            }
        }

        for (UUID gone : new ArrayList<>(beacon.inside)) {
            if (!now.contains(gone)) releaseParticipant(beacon, gone);
        }
        beacon.inside.clear();
        beacon.inside.addAll(now);

        heartPulse(owner, beacon);
    }

    private static boolean isInside(Player participant, Location center, double radiusSq) {
        return participant.getWorld() == center.getWorld()
                && participant.getLocation().distanceSquared(center) <= radiusSq;
    }

    /** Restores one participant's absorption and forgets them. */
    private static void releaseParticipant(Beacon beacon, UUID id) {
        Double prior = beacon.priorAbsorption.remove(id);
        beacon.inside.remove(id);
        if (prior == null) return;
        Player participant = Bukkit.getPlayer(id);
        if (participant != null && participant.isOnline()) {
            participant.setAbsorptionAmount(prior);
        }
    }

    /** Idempotent: removes the beacon, cancels its ticker and restores every participant. */
    private void settle(UUID ownerId) {
        Beacon beacon = LIVE.remove(ownerId);
        if (beacon == null) return;
        if (beacon.task != null) {
            beacon.task.cancel();
            beacon.task = null;
        }
        for (UUID id : new ArrayList<>(beacon.priorAbsorption.keySet())) {
            releaseParticipant(beacon, id);
        }
        Player owner = Bukkit.getPlayer(ownerId);
        // Stage 4: settle spectacle.
        SpellVfx.nova(PALETTE.core(), owner, beacon.center.clone().add(0, 1.5, 0), 2.5, 32);
        SpellVfx.ring(PALETTE.accent(), owner, beacon.center, 2.5, 32, 0, 0.2);
        ParticleCaster.spawn(owner, beacon.world, Utils.END_ROD, beacon.center.clone().add(0, 1.0, 0), 12);
    }

    @Override
    public void mobCastAction(Mob caster, ItemStack wand) {
    }

    @Override
    public void cancelTasks() {
        for (UUID id : new ArrayList<>(LIVE.keySet())) {
            settle(id);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        releaseAll(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        releaseAll(e.getEntity().getUniqueId());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        releaseAll(e.getPlayer().getUniqueId());
    }

    private void releaseAll(UUID id) {
        if (LIVE.containsKey(id)) {
            settle(id);
            return;
        }
        for (Beacon beacon : LIVE.values()) {
            if (beacon.priorAbsorption.containsKey(id)) releaseParticipant(beacon, id);
        }
    }

    @Override
    public void drawCastMotif(LivingEntity caster, Location origin, int frame, double scale,
                              ElementPalette.Palette palette) {
        double phase = (frame % 28) / 28.0;
        SpellVfx.ring(palette.accent(), caster, origin.clone().add(0, 0.3 + phase * 3.0, 0),
                scale * (0.8 + phase * 0.8), 28, frame * 3, 0.15);
        SpellVfx.column(palette.core(), caster, origin, 5.0, scale * 0.5, 5, 8, 0.5);
    }

    @Override
    public void drawAftermath(LivingEntity caster, Location origin, int tick, int totalTicks,
                              ElementPalette.Palette palette) {
        double progress = totalTicks <= 0 ? 1.0 : (double) tick / totalTicks;
        double radius = 2.0 + progress * 5.0;
        if (tick % 6 == 0) {
            SpellVfx.ring(palette.accent(), caster, origin.clone().add(0, 0.2, 0), radius, 24,
                    tick * 3, 0.0);
        }
        if (tick % 4 == 0) {
            ParticleCaster.spawn(caster, origin.getWorld(), Utils.END_ROD,
                    origin.clone().add((Math.random() - 0.5) * 4, 3.0, (Math.random() - 0.5) * 4),
                    2, 0.1, -0.1, 0.1);
        }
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
                .setDisplayName(lang().get("spells.worldtreebeacon.book_name"))
                .addCustomLoreLine(lang().get("spells.worldtreebeacon.lore1"))
                .addCustomLoreLine("")
                .addRequirement(new NumberStatRequirement<>("circleLevel", 8))
                .build();
    }
}
