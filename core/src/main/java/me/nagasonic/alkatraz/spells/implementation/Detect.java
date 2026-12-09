package me.nagasonic.alkatraz.spells.implementation;

import com.google.common.util.concurrent.AtomicDouble;
import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.configuration.requirement.implementation.NumberStatRequirement;
import me.nagasonic.alkatraz.spells.spellbooks.Spellbook;
import me.nagasonic.alkatraz.spells.vfx.CastCircle;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import me.nagasonic.alkatraz.spells.vfx.SpellVfx;
import org.bukkit.Color;
import org.bukkit.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class Detect extends Spell implements org.bukkit.event.Listener {

    /**
     * This spell's colour, handed to every shared VFX builder it calls.
     *
     * <p>Seeded with the `NONE` element's core shade so the spell looks unchanged, but
     * it is now a value you own: edit this one line to re-tint the whole spell, and the
     * two supporting shades follow automatically.
     */
    private static final Color CAST_COLOR = Color.fromRGB(180, 180, 180);
    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    /**
     * The single NONE palette. The scan ring was hardcoded white, which was indistinguishable
     * from every other white ring in the plugin. It now takes {@code core} for the leading
     * edge and {@code deep} for the ground shadow the ring lays underneath itself.
     */
    private static final ElementPalette.Palette PALETTE = ElementPalette.of(Element.NONE);

    /** Ring density; {@link SpellVfx#ring} takes a fixed point count, not a frequency. */
    private static final int RING_POINTS = 40;
    /** Ground-shadow offset for the counter-rotating shadow ring, in blocks. */
    private static final double RING_SHADOW_OFFSET = 0.35;
    /** Largest scan radius, in blocks; drives how far the revealing ring travels. */
    private static final int SCAN_MAX_RADIUS = 20;
    /** Radius step per tick, in blocks. */
    private static final double SCAN_STEP = 0.5;

    public Detect(String type){
        super(type);
    }
    private Map<Integer, Double> ranges = new HashMap<>();
    private final Map<UUID, List<LivingEntity>> entitiesByCaster = new ConcurrentHashMap<>();
    private final Map<UUID, org.bukkit.scheduler.BukkitTask> scanTasks = new ConcurrentHashMap<>();
    /** Per-caster glow-off tasks, so a recast replaces (not races) the previous cast's expiry. */
    private final Map<UUID, org.bukkit.scheduler.BukkitTask> glowTasks = new ConcurrentHashMap<>();

    @Override
    public void loadConfiguration() {
        Alkatraz.getInstance().save("spells/detect.yml");
        Alkatraz.getInstance().saveConfig("spells/detect_options.yml");

        YamlConfiguration spellConfig = ConfigManager.getConfig("spells/detect.yml").get();
        for (int i = 2; i <= 9; i++){
            ranges.put(i, spellConfig.getDouble("range.circle_" + i));
        }
        loadCommonConfig(spellConfig);
        loadOptions();
        // Needed for the quit cleanup below; the reload path unregisters the old instance.
        Alkatraz.getInstance().getServer().getPluginManager().registerEvents(this, Alkatraz.getInstance());
    }

    /** Drops this viewer's glow teams and scan task when they leave. */
    @EventHandler
    private void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        Player p = e.getPlayer();
        org.bukkit.scheduler.BukkitTask task = scanTasks.remove(p.getUniqueId());
        if (task != null) task.cancel();
        org.bukkit.scheduler.BukkitTask glow = glowTasks.remove(p.getUniqueId());
        if (glow != null) glow.cancel();
        entitiesByCaster.remove(p.getUniqueId());
        try { Alkatraz.getNms().clearGlowing(p); } catch (Exception ignored) { }
    }

    @Override
    public void castAction(Player p, ItemStack wand) {
        if (!p.isDead()){
            AtomicDouble l = new AtomicDouble(1);
            MagicProfile data = ProfileManager.getProfile(p.getUniqueId(), MagicProfile.class);
            if (data == null) return;
            double range = ranges.getOrDefault(data.getCircleLevel(), ranges.getOrDefault(9, 0.0)) * option(p, "scan_range", 1.0);
            long activeDuration = Math.round(option(p, "glow_duration", 15.0));
            int r = SCAN_MAX_RADIUS;
            final List<LivingEntity> revealed = new ArrayList<>();
            final Set<UUID> seen = new HashSet<>();
            org.bukkit.scheduler.BukkitTask oldScan = scanTasks.remove(p.getUniqueId());
            if (oldScan != null) oldScan.cancel();
            org.bukkit.scheduler.BukkitTask oldGlow = glowTasks.remove(p.getUniqueId());
            if (oldGlow != null) oldGlow.cancel();
            List<LivingEntity> previousRevealed = entitiesByCaster.get(p.getUniqueId());
            if (previousRevealed != null) {
                for (LivingEntity le : previousRevealed) {
                    try { Alkatraz.getNms().unsetGlowing(le, p); } catch (Exception ignored) { }
                }
            }
            entitiesByCaster.put(p.getUniqueId(), revealed);
            org.bukkit.scheduler.BukkitTask scanTask = new BukkitRunnable() {
                @Override
                public void run() {
                    if (!p.isOnline() || p.isDead()) {
                        scanTasks.remove(p.getUniqueId());
                        entitiesByCaster.remove(p.getUniqueId(), revealed);
                        if (p.isOnline()) {
                            for (LivingEntity le : revealed) {
                                try { Alkatraz.getNms().unsetGlowing(le, p); } catch (Exception ignored) { }
                            }
                        }
                        cancel();
                        return;
                    }
                    Location a = p.getLocation();
                    if (l.get() < r){
                        double ringRadius = l.get();
                        // The scan ring runs EVERY tick, not on circle_ticks, and expands to the
                        // max radius before the task stops. That faster cadence is the whole
                        // tell of this spell - it reads as a sweep, not a pulse.
                        SpellVfx.ring(CAST_COLOR, p, a, ringRadius, RING_POINTS,
                                ringRadius * 0.3D, RING_SHADOW_OFFSET);
                        l.addAndGet(SCAN_STEP);
                        if (l.get() == (double) r / 2){
                            for (Entity entity : a.getWorld().getNearbyEntities(a, range, range, range)){
                                if (!entity.isDead() && entity != p && entity instanceof LivingEntity le){
                                    ChatColor color = ChatColor.WHITE;
                                    if (le instanceof Monster){
                                        color = ChatColor.RED;
                                    } else if (le instanceof Player) {
                                        color = ChatColor.YELLOW;
                                    }
                                    if (le instanceof Player target){
                                        MagicProfile tdata = ProfileManager.getProfile(target.getUniqueId(), MagicProfile.class);
                                        if (tdata == null) continue;
                                        if (data.getCircleLevel() >= tdata.getCircleLevel()){
                                            if (tdata.isStealth()){
                                                Alkatraz.getNms().setGlowing(target, p, ChatColor.DARK_GRAY);
                                            }else{
                                                Alkatraz.getNms().setGlowing(target, p, color);
                                            }
                                            if (seen.add(le.getUniqueId())){
                                                revealed.add(le);
                                            }
                                        }
                                    }else{
                                        Alkatraz.getNms().setGlowing(le, p, color);
                                        if (seen.add(le.getUniqueId())){
                                            revealed.add(le);
                                        }
                                    }
                                }
                            }
                        }
                    }else { cancel();}
                }
            }.runTaskTimer(Alkatraz.getInstance(), 0L, 1L);
            scanTasks.put(p.getUniqueId(), scanTask);
            org.bukkit.scheduler.BukkitTask glowTask = new BukkitRunnable() {
                @Override
                public void run() {
                    glowTasks.remove(p.getUniqueId());
                    entitiesByCaster.remove(p.getUniqueId(), revealed);
                    if (!p.isOnline()) return;
                    for (LivingEntity le : revealed){
                        Alkatraz.getNms().unsetGlowing(le, p);
                    }
                }
            }.runTaskLater(Alkatraz.getInstance(), activeDuration * 20);
            glowTasks.put(p.getUniqueId(), glowTask);
        }
    }

    @Override
    public void mobCastAction(Mob caster, ItemStack wand) {
        // Mob Detect is an announce sweep only - the player path's glow reveal is
        // per-viewer NMS state, which a mob caster has no use for.
        Location a = caster.getLocation();
        AtomicDouble l = new AtomicDouble(1);
        new BukkitRunnable() {
            @Override
            public void run() {
                if (!caster.isValid() || caster.isDead()) {
                    cancel();
                    return;
                }
                if (l.get() < SCAN_MAX_RADIUS) {
                    SpellVfx.ring(CAST_COLOR, caster, a, l.get(), RING_POINTS,
                            l.get() * 0.3D, RING_SHADOW_OFFSET);
                    l.addAndGet(SCAN_STEP);
                } else {
                    cancel();
                }
            }
        }.runTaskTimer(Alkatraz.getInstance(), 0L, 1L);
    }

    @Override
    public void cancelTasks() {
        for (org.bukkit.scheduler.BukkitTask t : new ArrayList<>(scanTasks.values())) {
            try { if (t != null) t.cancel(); } catch (Exception ignored) { }
        }
        scanTasks.clear();
        for (org.bukkit.scheduler.BukkitTask t : new ArrayList<>(glowTasks.values())) {
            try { if (t != null) t.cancel(); } catch (Exception ignored) { }
        }
        glowTasks.clear();
        for (Map.Entry<UUID, List<LivingEntity>> e : new ArrayList<>(entitiesByCaster.entrySet())) {
            Player viewer = Bukkit.getPlayer(e.getKey());
            if (viewer == null || !viewer.isOnline()) continue;
            for (LivingEntity le : e.getValue()) {
                try { Alkatraz.getNms().unsetGlowing(le, viewer); } catch (Exception ignored) { }
            }
        }
        entitiesByCaster.clear();
    }

    @Override
    public int circleAction(LivingEntity caster, SpellPrepareEvent e) {
        return CastCircle.start(this, caster, e);
    }

    /** Numeric option value, falling back when the option file is absent. */
    private double option(Player p, String id, double fallback) {
        return SpellOptionValues.number(getOption(id), p, fallback);
    }

    @Override
    public ItemStack getSpellBook() {
        return new Spellbook(getId())
                .setDisplayName(lang().get("spells.detect.book_name"))
                .addCustomLoreLine(lang().get("spells.detect.lore1"))
                .addCustomLoreLine("")
                .addRequirement(new NumberStatRequirement<>("circleLevel", 2))
                .build();
    }
}
