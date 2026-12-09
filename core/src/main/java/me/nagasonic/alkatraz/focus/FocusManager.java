package me.nagasonic.alkatraz.focus;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.config.FocusConfig;
import me.nagasonic.alkatraz.events.PlayerFocusChangeEvent;
import me.nagasonic.alkatraz.playerdata.SpellHotbarManager;
import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.vfx.ChannelRegistry;
import me.nagasonic.alkatraz.util.WandUtils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Drives the Focus resource: exponential stationary regeneration, a
 * velocity-scaled movement penalty (non-recursive, instantly restored when the
 * player stops), and damage-based focus loss. The movement penalty is computed
 * against a fixed baseline rather than the player's max focus, so it drains a
 * constant amount at any circle. Every focus change funnels through
 * {@link #setFocus(Player, MagicProfile, double)} so the mid-cast cancel latch
 * and {@link PlayerFocusChangeEvent} always fire.
 */
public final class FocusManager implements Listener {

    private static final long REGEN_INTERVAL_TICKS = 20L;
    private static final long STATIONARY_THRESHOLD_MS = 500L;
    private static final double STATIONARY_SPEED_EPSILON = 1e-6;

    /** Fixed baseline used for the movement penalty calculation instead of maxFocus,
     *  so that moving drains a constant amount of focus regardless of the player's
     *  maximum. At higher maxFocus values the same penalty is proportionally smaller. */
    private static final double MOVEMENT_PENALTY_BASE = 100.0;

    private final Map<UUID, Long> lastMoveTime = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UUID, Double> movementPenalty = new java.util.concurrent.ConcurrentHashMap<>();
    private final FocusBossBar bossBar = new FocusBossBar();
    private BukkitTask regenTask;

    /** Movement-penalty settings cached out of {@link FocusConfig} so the
     *  20x/sec move handler never touches the config tree. Refreshed by the
     *  existing regen task. */
    private volatile boolean focusEnabled = true;
    private volatile double movementPenaltyPerSpeed = 0.02;
    private volatile double movementMaxPenaltyRatio = 0.55;

    /** Regeneration settings, read once per tick so the per-player loop does not
     *  re-check the config staleness stamp for every value. */
    private double regenBase = 2.0;
    private double regenGrowthFactor = 1.5;
    private double regenMax = 25.0;
    private double lowHealthThreshold = 6.0;
    private double lowHealthMultiplier = 0.5;

    /**
     * No listener anywhere registers for {@link PlayerFocusChangeEvent}, so the
     * dispatch was pure overhead up to 20x/sec. Flip this to true to restore it.
     */
    private static volatile boolean fireChangeEvent = false;

    static boolean shouldFireChangeEvent() {
        return fireChangeEvent;
    }

    /** Enable/disable firing {@link me.nagasonic.alkatraz.events.PlayerFocusChangeEvent}. */
    public static void setFireChangeEvent(boolean enabled) {
        fireChangeEvent = enabled;
    }

    public static boolean isFireChangeEvent() {
        return fireChangeEvent;
    }

    public void start() {
        FocusConfig.reload();
        cacheConfig();
        regenTask = new BukkitRunnable() {
            @Override
            public void run() {
                tick();
            }
        }.runTaskTimer(Alkatraz.getInstance(), REGEN_INTERVAL_TICKS, REGEN_INTERVAL_TICKS);
    }

    private void cacheConfig() {
        focusEnabled = FocusConfig.isEnabled();
        movementPenaltyPerSpeed = FocusConfig.getMovementPenaltyPerSpeed();
        movementMaxPenaltyRatio = FocusConfig.getMovementMaxPenaltyRatio();
        regenBase = FocusConfig.getRegenBase();
        regenGrowthFactor = FocusConfig.getRegenGrowthFactor();
        regenMax = FocusConfig.getRegenMax();
        lowHealthThreshold = FocusConfig.getLowHealthThreshold();
        lowHealthMultiplier = FocusConfig.getLowHealthMultiplier();
    }

    public void shutdown() {
        if (regenTask != null) {
            regenTask.cancel();
            regenTask = null;
        }
        bossBar.hideAll();
        lastMoveTime.clear();
        movementPenalty.clear();
    }

    /** Clears cached per-player movement state (used on reload). */
    public void clearCaches() {
        lastMoveTime.clear();
        movementPenalty.clear();
    }

    // ============================
    // Regeneration tick (every second)
    // ============================

    private void tick() {
        cacheConfig();
        if (!focusEnabled) {
            bossBar.hideAll();
            return;
        }
        long now = System.currentTimeMillis();
        for (Player player : Bukkit.getOnlinePlayers()) {
            UUID uuid = player.getUniqueId();
            if (bossBar.isVisible(player)
                    && !isCastingTool(player, player.getInventory().getItem(player.getInventory().getHeldItemSlot()))) {
                bossBar.hide(player);
            }
            MagicProfile profile = ProfileManager.getProfile(uuid, MagicProfile.class);
            if (profile == null) continue;
            boolean casting = profile.isCasting();

            Long lastMove = lastMoveTime.get(uuid);
            if (lastMove != null && now - lastMove > STATIONARY_THRESHOLD_MS) {
                movementPenalty.put(uuid, 0.0);
            }

            double effectiveMax = effectiveMax(profile, uuid);
            if (!casting && profile.getFocus() < effectiveMax) {
                double t = lastMove == null ? 0 : Math.min((now - lastMove) / 1000.0, 60.0);
                double rate = Math.min(
                        regenBase * Math.pow(regenGrowthFactor, t),
                        regenMax);
                if (player.getHealth() < lowHealthThreshold) {
                    rate *= lowHealthMultiplier;
                }
                setFocus(player, profile, Math.min(profile.getFocus() + rate, effectiveMax));
            } else if (bossBar.isVisible(player)) {
                // setFocus already refreshes the bar, so only touch it here when
                // no focus change happened this tick.
                refreshBar(player, profile);
            }
        }
    }

    private double effectiveMax(MagicProfile profile, UUID uuid) {
        return Math.max(0.0, profile.getMaxFocus() - movementPenalty.getOrDefault(uuid, 0.0));
    }

    // ============================
    // Single choke point for focus changes
    // ============================

    /**
     * Sets the player's focus to {@code newValue} (clamped by the profile),
     * fires {@link PlayerFocusChangeEvent}, refreshes the bossbar, and cancels
     * any in-progress cast whose required focus is no longer met.
     */
    public void setFocus(Player player, MagicProfile profile, double newValue) {
        setFocus(player, profile, newValue, true);
    }

    private void setFocus(Player player, MagicProfile profile, double newValue, boolean refreshBar) {
        double oldFocus = profile.getFocus();
        profile.setFocus(newValue);
        double newFocus = profile.getFocus();
        if (Double.compare(oldFocus, newFocus) != 0) {
            Spell castingSpell = profile.getCastingSpell();
            if (newFocus < oldFocus && profile.isCasting() && castingSpell != null
                    && newFocus < castingSpell.getRequiredFocus()) {
                castingSpell.cancelCastByFocus(player);
            }
            if (fireChangeEvent) {
                Bukkit.getPluginManager().callEvent(new PlayerFocusChangeEvent(player, oldFocus, newFocus));
            }
        }
        if (refreshBar) refreshBar(player, profile);
    }

    private void refreshBar(Player player, MagicProfile profile) {
        if (!bossBar.isVisible(player)) return;
        bossBar.update(player, profile.getFocus(), profile.getMaxFocus());
    }

    // ============================
    // Movement penalty (non-recursive, instant restore)
    // ============================

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!focusEnabled) return;
        Player player = event.getPlayer();
        Location from = event.getFrom();
        Location to = event.getTo();
        if (to == null || from.getWorld() != to.getWorld()) return;

        UUID uuid = player.getUniqueId();
        // A circle 6+ wind-up already interrupts the cast on movement. Do not
        // also drain focus for the same step; the channel rule is the stricter one.
        if (ChannelRegistry.isChanneling(uuid)) return;
        MagicProfile profile = ProfileManager.getProfile(uuid, MagicProfile.class);
        if (profile == null) return;

        // React on any real movement change (horizontal or vertical) so running,
        // falling and rising all reduce focus. A near-zero displacement is
        // treated as stationary and does not reset the recovery timer.
        double dx = to.getX() - from.getX();
        double dy = to.getY() - from.getY();
        double dz = to.getZ() - from.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        double effectiveSpeed = (horizontal + Math.abs(dy) * 0.5) / 0.05;
        if (effectiveSpeed <= STATIONARY_SPEED_EPSILON) {
            return;
        }

        lastMoveTime.put(uuid, System.currentTimeMillis());

        double penaltyRatio = Math.min(
                effectiveSpeed * movementPenaltyPerSpeed,
                movementMaxPenaltyRatio);
        double penalty = MOVEMENT_PENALTY_BASE * penaltyRatio * 2;
        movementPenalty.put(uuid, penalty);

        double effectiveMax = effectiveMax(profile, uuid);
        if (profile.getFocus() > effectiveMax) {
            // The once-per-second tick refreshes the boss bar; a per-move update
            // would send a packet up to 20x/sec while the player is moving.
            setFocus(player, profile, effectiveMax, false);
        }
    }

    // ============================
    // Damage-based focus loss
    // ============================

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!focusEnabled) return;
        if (!(event.getEntity() instanceof Player player)) return;
        // Same overlap as onMove: the wind-up cancels the cast on any damage,
        // so the extra focus loss would be a second punishment for one hit.
        if (ChannelRegistry.isChanneling(player.getUniqueId())) return;
        double damage = event.getFinalDamage();
        if (damage <= 0) return;
        MagicProfile profile = ProfileManager.getProfile(player.getUniqueId(), MagicProfile.class);
        if (profile == null) return;
        double loss = profile.getMaxFocus() * FocusConfig.getDamageFactor() * (damage / player.getMaxHealth());
        if (loss <= 0) return;
        setFocus(player, profile, Math.max(0.0, profile.getFocus() - loss));
    }

    // ============================
    // Bossbar show / hide
    // ============================

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onItemHeld(PlayerItemHeldEvent event) {
        Player player = event.getPlayer();
        if (isCastingTool(player, player.getInventory().getItem(event.getNewSlot()))) {
            bossBar.show(player);
            MagicProfile profile = ProfileManager.getProfile(player.getUniqueId(), MagicProfile.class);
            if (profile != null) refreshBar(player, profile);
        } else {
            bossBar.hide(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        if (isCastingTool(player, player.getInventory().getItem(player.getInventory().getHeldItemSlot()))) {
            bossBar.show(player);
            MagicProfile profile = ProfileManager.getProfile(uuid, MagicProfile.class);
            if (profile != null) refreshBar(player, profile);
        }
        lastMoveTime.putIfAbsent(uuid, System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        bossBar.hide(event.getPlayer());
        lastMoveTime.remove(uuid);
        movementPenalty.remove(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangedWorld(PlayerChangedWorldEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        lastMoveTime.remove(uuid);
        movementPenalty.remove(uuid);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDeath(PlayerDeathEvent event) {
        UUID uuid = event.getEntity().getUniqueId();
        bossBar.hide(event.getEntity());
        lastMoveTime.remove(uuid);
        movementPenalty.remove(uuid);
    }

    /**
     * A held item is a "casting tool" if it is a wand, a grimoire, or the player
     * is in spell-hotbar mode (where the wand sits in slot 8 and the held slot
     * shows a spell item instead).
     */
    private static boolean isCastingTool(Player player, ItemStack item) {
        if (SpellHotbarManager.isActive(player)) return true;
        if (item == null || item.getType() == Material.AIR || item.getAmount() == 0) return false;
        return WandUtils.isWand(item) || WandUtils.isGrimoire(item);
    }
}