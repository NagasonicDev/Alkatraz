package me.nagasonic.alkatraz.spells.implementation;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.configuration.requirement.implementation.NumberStatRequirement;
import me.nagasonic.alkatraz.spells.spellbooks.Spellbook;
import me.nagasonic.alkatraz.spells.util.SpellMarks;
import me.nagasonic.alkatraz.spells.util.SpellTargeting;
import me.nagasonic.alkatraz.spells.util.TeleportSafety;
import me.nagasonic.alkatraz.spells.vfx.CastAftermath;
import me.nagasonic.alkatraz.spells.vfx.CastCircle;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import me.nagasonic.alkatraz.spells.vfx.SpellVfx;
import me.nagasonic.alkatraz.util.Utils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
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
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Circle 8 NONE UTILITY: records a safe location as an anchor, then returns the caster and a
 * handful of consenting allies to it on recast within the window. Consumed on return and cleaned
 * up on quit, death, world change and plugin disable.
 */
public class ChronicleAnchor extends Spell implements Listener {

    private static final ElementPalette.Palette PALETTE = ElementPalette.of(Element.NONE);
    private static final double ALLY_RADIUS = 8.0;
    private static final long MARK_REFRESH_TICKS = 180L;
    private static final int PORTAL_SEGMENTS = 12;
    private static final int PORTAL_OPEN_FRAMES = 6;
    private static final double CHAIN_REACH = 6.0;
    private static final double CHAIN_LINK_SPACING = 0.5;

    private static final Map<UUID, Anchor> ANCHORS = new ConcurrentHashMap<>();
    private volatile boolean listenerRegistered;

    private record Anchor(Location location, long expiresAtMillis, BukkitTask expiryTask, BukkitTask markTask) {}

    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    public ChronicleAnchor(String type) {
        super(type);
    }

    @Override
    public void loadConfiguration() {
        Alkatraz.getInstance().saveConfig("spells/chronicle_anchor_options.yml");
        Alkatraz.getInstance().save("spells/chronicle_anchor.yml");
        YamlConfiguration spellConfig = ConfigManager.getConfig("spells/chronicle_anchor.yml").get();
        loadCommonConfig(spellConfig);
        loadOptions();
        registerListenerOnce();
    }

    private synchronized void registerListenerOnce() {
        if (listenerRegistered) return;
        Bukkit.getPluginManager().registerEvents(this, Alkatraz.getInstance());
        listenerRegistered = true;
    }

    /** Cast-phase animation is the shared circle-8 {@link CastCircle}; nothing bespoke here. */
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
        UUID id = p.getUniqueId();
        Anchor existing = ANCHORS.get(id);
        if (existing != null && System.currentTimeMillis() <= existing.expiresAtMillis()) {
            recall(p, existing);
            return;
        }
        if (existing != null) {
            clearAnchor(id);
        }
        placeAnchor(p);
    }

    private void placeAnchor(Player p) {
        Location loc = p.getLocation().clone();
        if (!TeleportSafety.isSafePlayerDestination(loc)) {
            Utils.sendActionBar(p, lang().get("spells.chronicleanchor.no_safe_location"));
            cancelCast(p);
            return;
        }
        int durationSec = (int) Math.round(getModifiedStat(p, "anchor_duration", option(p, "duration", 120)));
        long expiresAt = System.currentTimeMillis() + durationSec * 1000L;
        UUID id = p.getUniqueId();

        BukkitTask expiry = Bukkit.getScheduler().runTaskLater(Alkatraz.getInstance(), () -> {
            Anchor a = ANCHORS.get(id);
            if (a != null && System.currentTimeMillis() >= a.expiresAtMillis()) {
                clearAnchor(id);
            }
        }, durationSec * 20L);

        BukkitTask mark = Bukkit.getScheduler().runTaskTimer(Alkatraz.getInstance(), () -> {
            Player viewer = Bukkit.getPlayer(id);
            Anchor a = ANCHORS.get(id);
            if (viewer == null || !viewer.isOnline() || a == null) return;
            // Orbiting mark on top of the persistent anchor glyph. The repeated actionbar
            // label was removed on request; the outline and orbit stay.
            SpellMarks.mark(viewer, a.location(), PALETTE, null);
            SpellVfx.orbit(PALETTE.accent(), viewer, a.location().clone().add(0, 0.3, 0), 1.1, 1.6, 4, 0.0);
        }, 0L, MARK_REFRESH_TICKS);

        ANCHORS.put(id, new Anchor(loc, expiresAt, expiry, mark));
        // Stage 1: anchor glyph - ring, glyph strokes, column; the mark task adds the orbiting mark.
        SpellVfx.ring(PALETTE.core(), p, loc, 1.4, 24, 0, 1.0);
        SpellVfx.channelGlyphs(PALETTE.deep(), p, loc, 1.4, 16, 8, 0.0);
        SpellVfx.column(PALETTE.accent(), p, loc, 2.0, 0.6, 3, 10, 0.4);
        // Stage 2: spiral bloom rising out of the anchor.
        spiralBloom(p, loc);
        Utils.sendActionBar(p, lang().get("spells.chronicleanchor.anchor_set")
                .replace("{seconds}", String.valueOf(durationSec)));
    }

    /** Rising spiral bloom drawn with shared orbit points; no extra task, nothing to cancel. */
    private void spiralBloom(Player p, Location base) {
        int segments = 10;
        for (int i = 0; i < segments; i++) {
            double t = (double) i / segments;
            double radius = 0.35 + t * 1.55;
            Location layer = base.clone().add(0.0, 0.15 + t * 1.4, 0.0);
            SpellVfx.orbit(PALETTE.accent(), p, layer, radius, radius + 0.12, 3, t * Math.PI * 3.0);
        }
    }

    private void recall(Player p, Anchor anchor) {
        Location dest = anchor.location().clone();
        if (dest.getWorld() == null || !dest.getWorld().isChunkLoaded(dest.getBlockX() >> 4, dest.getBlockZ() >> 4)
                || !TeleportSafety.isSafePlayerDestination(dest)) {
            Utils.sendActionBar(p, lang().get("spells.chronicleanchor.destination_unsafe"));
            clearAnchor(p.getUniqueId());
            cancelCast(p);
            return;
        }
        int allyCap = (int) Math.round(getModifiedStat(p, "anchor_allies", option(p, "allies", 3)));
        List<Player> allies = SpellTargeting.consenting(p, p.getLocation(), ALLY_RADIUS, allyCap);

        clearAnchor(p.getUniqueId());
        p.teleport(dest);
        for (int i = 0; i < allies.size(); i++) {
            Player ally = allies.get(i);
            Location beside = beside(dest, i);
            Location landing = TeleportSafety.isSafePlayerDestination(beside) ? beside : dest;
            if (!TeleportSafety.canTeleportAlly(p, ally, landing)) continue;
            ally.teleport(landing);
            Utils.sendActionBar(ally, lang().get("spells.chronicleanchor.ally_ack")
                    .replace("{caster}", p.getName()));
            SpellVfx.ring(PALETTE.deep(), p, ally.getLocation(), 1.0, 12, 0, 1.0);
            // Paired pillars flanking each recalled ally.
            allyPillars(p, landing);
        }
        // Stage 3: recall pulse at the anchor; Stage 4 (settle) is drawAftermath.
        recallPulse(p, dest);
        Utils.sendActionBar(p, lang().get("spells.chronicleanchor.returned"));
    }

    /** Recall pulse: nova shell, shock ring and a short column at the destination. */
    private void recallPulse(Player p, Location dest) {
        SpellVfx.nova(PALETTE.core(), p, dest, 2.2, 24);
        SpellVfx.ring(PALETTE.deep(), p, dest, 2.4, 28, 0.0, 0.8);
        SpellVfx.column(PALETTE.accent(), p, dest, 2.4, 0.5, 4, 10, 0.4);
    }

    /** Two pillars flanking an ally's landing spot. */
    private void allyPillars(Player caster, Location landing) {
        SpellVfx.column(PALETTE.core(), caster, landing.clone().add(-0.6, 0.0, 0.0), 2.2, 0.25, 5, 6, 0.3);
        SpellVfx.column(PALETTE.accent(), caster, landing.clone().add(0.6, 0.0, 0.0), 2.2, 0.25, 5, 6, -0.3);
    }

    private Location beside(Location anchor, int index) {
        double angle = index * Math.PI / 2.0;
        return anchor.clone().add(Math.cos(angle) * 1.5, 0, Math.sin(angle) * 1.5);
    }

    private static void clearAnchor(UUID id) {
        Anchor anchor = ANCHORS.remove(id);
        if (anchor == null) return;
        if (anchor.expiryTask() != null) anchor.expiryTask().cancel();
        if (anchor.markTask() != null) anchor.markTask().cancel();
        Player viewer = Bukkit.getPlayer(id);
        if (viewer != null) {
            SpellMarks.clear(viewer);
            CastAftermath.cancel(viewer);
        }
    }

    private static void clearAll() {
        for (UUID id : ANCHORS.keySet().toArray(new UUID[0])) {
            clearAnchor(id);
        }
    }

    @Override
    public void mobCastAction(Mob caster, ItemStack wand) {
    }

    @Override
    public void cancelTasks() {
        clearAll();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        clearAnchor(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        clearAnchor(e.getEntity().getUniqueId());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent e) {
        clearAnchor(e.getPlayer().getUniqueId());
    }

    /**
     * Custom wind-up, only for this spell: a portal tears open in front of the caster and a chain
     * with an anchor flies out of it toward the teleportation point. Drawn from the per-spell
     * {@link CastCircle} motif hook, so it shares the circle's scheduling and cancellation and
     * starts no task of its own.
     */
    @Override
    public void drawCastMotif(LivingEntity caster, Location origin, int frame, double scale,
                              ElementPalette.Palette palette) {
        double opening = Math.min(1.0, (frame + 1.0) / PORTAL_OPEN_FRAMES);
        Location mouth = origin.clone().add(0, 0.2, 0);
        drawPortal(caster, mouth, frame, scale * opening, palette);
        drawChain(caster, mouth, teleportPoint(caster), frame, opening, palette);
    }

    /** Where this cast will send the caster: the live anchor on a return, the feet on a placement. */
    private static Location teleportPoint(LivingEntity caster) {
        if (caster instanceof Player player) {
            Anchor anchor = ANCHORS.get(player.getUniqueId());
            if (anchor != null && System.currentTimeMillis() <= anchor.expiresAtMillis()
                    && player.getWorld().equals(anchor.location().getWorld())) {
                return anchor.location().clone().add(0, 0.5, 0);
            }
        }
        return caster.getLocation().clone().add(0, 0.5, 0);
    }

    /** The portal mouth: an upright ellipse facing the caster, filled with a swirling column. */
    private void drawPortal(LivingEntity caster, Location mouth, int frame, double scale,
                            ElementPalette.Palette palette) {
        Vector facing = caster.getLocation().getDirection().setY(0);
        if (facing.lengthSquared() < 1e-6) {
            facing = new Vector(0, 0, 1);
        }
        facing.normalize();
        Vector side = new Vector(-facing.getZ(), 0, facing.getX());
        double halfWidth = Math.max(0.4, scale * 0.35);
        double halfHeight = Math.max(0.6, scale * 0.5);

        Location previous = null;
        for (int i = 0; i <= PORTAL_SEGMENTS; i++) {
            double angle = Math.PI * 2.0 * i / PORTAL_SEGMENTS + frame * 0.12;
            Location rim = mouth.clone()
                    .add(side.clone().multiply(Math.cos(angle) * halfWidth))
                    .add(0, Math.sin(angle) * halfHeight, 0);
            if (previous != null) {
                SpellVfx.beam(palette.core(), caster, previous, rim, 1, 0.1, 0.1);
            }
            previous = rim;
        }
        SpellVfx.column(palette.accent(), caster, mouth.clone().add(0, -halfHeight, 0),
                halfHeight * 2.0, halfWidth * 0.45, 4, 8, frame * 0.5);
        SpellVfx.orbit(palette.deep(), caster, mouth.clone().add(0, -halfHeight + 0.1, 0),
                halfWidth * 0.3, halfWidth * 0.8, 5, frame * 0.3);
    }

    /** The chain pays out of the portal toward the teleportation point, anchor at its head. */
    private void drawChain(LivingEntity caster, Location mouth, Location target, int frame,
                           double opening, ElementPalette.Palette palette) {
        Vector offset = target.toVector().subtract(mouth.toVector());
        double distance = Math.min(CHAIN_REACH, offset.length());
        if (distance < 0.2) return;
        Vector direction = offset.normalize();
        double reach = distance * opening;
        if (reach < 0.2) return;
        Location head = mouth.clone().add(direction.clone().multiply(reach));

        SpellVfx.beam(palette.accent(), caster, mouth, head, Math.max(1, (int) Math.round(reach * 2.0)),
                0.05, 0.05);
        int links = (int) Math.floor(reach / CHAIN_LINK_SPACING);
        for (int i = 1; i <= links; i++) {
            Location link = mouth.clone().add(direction.clone().multiply(i * CHAIN_LINK_SPACING));
            SpellVfx.ring(palette.deep(), caster, link, 0.12, 4, frame * 0.2 + i * 0.7, 0.0);
        }
        drawAnchorHead(caster, head, frame, palette);
    }

    /** The anchor at the chain's head: a shaft, a stock ring and an orbiting crown. */
    private void drawAnchorHead(LivingEntity caster, Location head, int frame,
                                ElementPalette.Palette palette) {
        SpellVfx.column(palette.core(), caster, head.clone().add(0, -0.4, 0), 0.8, 0.12,
                2, 6, frame * 0.4);
        SpellVfx.ring(palette.core(), caster, head.clone().add(0, 0.4, 0), 0.3, 8, frame * 0.5, 0.0);
        SpellVfx.orbit(palette.accent(), caster, head, 0.1, 0.35, 4, frame * 0.3);
    }

    @Override
    public void drawAftermath(LivingEntity caster, Location origin, int tick, int totalTicks,
                              ElementPalette.Palette palette) {
        double t = totalTicks <= 0 ? 1.0 : (double) tick / totalTicks;
        double r = 0.8 + t * 2.6;
        if (tick % 4 == 0) {
            SpellVfx.ring(palette.deep(), caster, origin, r, 24, tick, 0.0);
        }
        if (tick < 40 && tick % 2 == 0) {
            SpellVfx.column(palette.accent(), caster, origin, 2.4 - t * 1.6, 0.4, 4, 6, 0.6);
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
                .setDisplayName(lang().get("spells.chronicleanchor.book_name"))
                .addCustomLoreLine(lang().get("spells.chronicleanchor.lore1"))
                .addCustomLoreLine("")
                .addRequirement(new NumberStatRequirement<>("circleLevel", 8))
                .build();
    }
}
