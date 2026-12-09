package me.nagasonic.alkatraz.spells;

import de.tr7zw.changeme.nbtapi.NBT;
import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.events.CastEvent;
import me.nagasonic.alkatraz.events.PlayerCastEvent;
import me.nagasonic.alkatraz.events.PlayerSpellFailEvent;
import me.nagasonic.alkatraz.events.PlayerSpellPrepareEvent;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import me.nagasonic.alkatraz.gui.Menu;
import me.nagasonic.alkatraz.items.magic.itemstack.MagicItemStack;
import me.nagasonic.alkatraz.api.magic.registry.MagicItemRegistries;
import me.nagasonic.alkatraz.api.magic.registry.MagicKeys;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.config.FocusConfig;
import me.nagasonic.alkatraz.config.VerbosityLevel;
import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.spells.configuration.SpellOption;
import me.nagasonic.alkatraz.spells.configuration.SpellOptionLoader;
import me.nagasonic.alkatraz.spells.configuration.impact.implementation.StatModifierImpact;
import me.nagasonic.alkatraz.spells.types.SpellRole;
import me.nagasonic.alkatraz.spells.vfx.CastAftermath;
import me.nagasonic.alkatraz.spells.vfx.CastCircle;
import me.nagasonic.alkatraz.spells.vfx.ChannelRegistry;
import me.nagasonic.alkatraz.spells.vfx.ElementPalette;
import me.nagasonic.alkatraz.spells.vfx.WindUp;
import me.nagasonic.alkatraz.api.dom.Permission;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.util.ColorFormat;
import me.nagasonic.alkatraz.util.StatUtils;
import me.nagasonic.alkatraz.util.Utils;
import org.bukkit.*;
import org.bukkit.boss.BarColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@SuppressWarnings("unused")
public abstract class Spell {
    protected final String type;
    protected String id;
    protected String displayName;
    protected List<String> description;
    protected Element element;
    protected String code;
    protected BarColor masteryBarColor;
    protected SpellRole role = SpellRole.BURST;
    protected ItemStack guiItem;
    protected int guiCustomModelData;
    protected long cooldown;
    protected int cost;
    protected double castTime;
    protected int level;
    protected int requiredCircle;
    protected double requiredFocus = 0;
    protected boolean enabled;
    protected int maxMastery;
    protected SpellLimits limits = SpellLimits.DEFAULT;

    // Spell options (defined once per spell, selections stored per-player)
    protected Map<String, SpellOption> options = new HashMap<>();

    // Lazily built per-instance cache of the SLOT options of each option group.
    private final Map<String, List<SpellOption>> groupOptionCache = new ConcurrentHashMap<>();

    // Tracks players whose cast was cancelled by the spell itself (e.g. invalid position)
    // so the framework can refund mana and skip cooldown/mastery.
    private final Set<UUID> castCancelledPlayers = new HashSet<>();

    // Tracks players whose cast was cancelled because focus dropped below this
    // spell's required focus mid-cast. Unlike castCancelledPlayers there is no
    // mana refund, cooldown or mastery.
    private final Set<UUID> focusCancelledPlayers = new HashSet<>();

    // Lazily built api-side view of this spell, used to dispatch api events.
    // ApiSpellAdapter overrides apiSpell() to return the real api spell.
    private transient me.nagasonic.alkatraz.api.spells.Spell apiBridge;

    // Core prepare events for which the api prepare event was already fired by
    // cast(), so ApiSpellAdapter.circleAction does not fire it a second time.
    private final Set<SpellPrepareEvent> apiPrepareSignalled =
            Collections.newSetFromMap(new java.util.WeakHashMap<>());

    /** The api {@code Spell} exposed on api events for this spell. */
    protected me.nagasonic.alkatraz.api.spells.Spell apiSpell() {
        me.nagasonic.alkatraz.api.spells.Spell bridge = apiBridge;
        if (bridge == null) {
            bridge = new BridgeSpell(this);
            apiBridge = bridge;
        }
        return bridge;
    }

    final boolean apiPrepareAlreadyFired(SpellPrepareEvent event) {
        return event != null && apiPrepareSignalled.contains(event);
    }

    final void markApiPrepareFired(SpellPrepareEvent event) {
        if (event != null) apiPrepareSignalled.add(event);
    }

    public Spell(String type) {
        this.type = type;
        setupOptions();
    }

    // Sound configuration
    protected String prepareSound = "BLOCK_ENCHANTMENT_TABLE_USE";
    protected float prepareSoundVolume = 0.5f;
    protected float prepareSoundPitch = 0.8f;
    protected String castSound = "ENTITY_EVOKER_CAST_SPELL";
    protected float castSoundVolume = 1.0f;
    protected float castSoundPitch = 1.0f;

    // Defaults cover adapters that never load a spell yml; YAML loads refresh both.
    private Sound cachedPrepareSound = resolveSound(prepareSound);
    private Sound cachedCastSound = resolveSound(castSound);

    public final void loadOptions() {
        SpellOptionLoader.loadOptions(this, this.id);

        // If no options were loaded from YAML, fall back to the code-based hook.
        if (options.isEmpty()) {
            setupOptions();
        }
        groupOptionCache.clear();
    }

    /**
     * Override this to define spell options in code (called as a fallback when
     * no YAML options file is found).
     */
    protected void setupOptions() {
        // Subclasses can override to add their options programmatically.
    }

    public abstract void loadConfiguration();

    public abstract void castAction(Player p, ItemStack wand);

    public abstract void mobCastAction(Mob caster, ItemStack wand);

    /**
     * Starts the cast animation. The default is the shared {@link CastCircle}, which draws the
     * common glyph plus the circle's tier layers; a spell with a bespoke wind-up may still
     * override this and return its own task id.
     */
    public int circleAction(LivingEntity caster, SpellPrepareEvent e) {
        return CastCircle.start(this, caster, e);
    }

    /**
     * Draws this spell's cast-phase motif on top of the shared circle and its tier layers.
     * Default is a no-op; a spell with a distinctive shape overrides it. Called once per circle
     * repaint, only for circles that draw a motif.
     */
    public void drawCastMotif(LivingEntity caster, Location origin, int frame, double scale,
                              ElementPalette.Palette palette) {
        // no-op by default
    }

    /**
     * Draws this spell's post-payload spectacle on top of the shared aftermath archetype.
     * Default is a no-op; a spell with a distinctive tail overrides it.
     */
    public void drawAftermath(LivingEntity caster, Location origin, int tick, int totalTicks,
                              ElementPalette.Palette palette) {
        // no-op by default
    }

    public abstract ItemStack getSpellBook();

    /**
     * Main spell casting method â€” handles validation, mana consumption, and
     * timing.
     */
    public void cast(Player p, ItemStack wand) {
        long startTime = System.nanoTime();
        if (Alkatraz.isLoggable(VerbosityLevel.HIGH)) {
            Alkatraz.logHigh("Spell cast started: " + getId() + " by " + p.getName());
        }
        MagicProfile profile = ProfileManager.getProfile(p, MagicProfile.class);
        if (profile == null) return;
        if (profile.isCasting()) {
            fireSpellFail(p, wand, "ALREADY_CASTING");
            return;
        }
        // World allowlist is checked before anything is spent, so a rejection costs nothing.
        if (!limits.allowsWorld(p.getWorld().getName())) {
            Utils.sendActionBar(p, lang().get("spells.limits.world_not_allowed"));
            fireSpellFail(p, wand, "WORLD_NOT_ALLOWED");
            return;
        }
        int requiredCircle = getRequiredCircleLevel();
        if (profile.getCircleLevel() < requiredCircle) {
            Utils.sendActionBar(p, lang().get("spells.cast.too_low_circle"));
            fireSpellFail(p, wand, "LOW_CIRCLE");
            return;
        }
        if (wand != null && getToolCircleLimit(profile, wand) < requiredCircle) {
            Utils.sendActionBar(p, lang().get("spells.cast.need_tool"));
            fireSpellFail(p, wand, "TOOL_CIRCLE_TOO_LOW");
            return;
        }

        // Get modified mana cost (can be affected by spell options)
        int manaCost = modifiedManaCost(profile, p);

        if (!profile.canCast()) {
            Utils.sendActionBar(p, lang().get("spells.cast.cannot_cast_now"));
            fireSpellFail(p, wand, "CANNOT_CAST");
            return;
        }
        // Check mana
        if (profile.getMana() < manaCost) {
            Utils.sendActionBar(p, lang().get("spells.cast.not_enough_mana"));
            fireSpellFail(p, wand, "NOT_ENOUGH_MANA");
            return;
        }

        // Check focus requirement
        if (FocusConfig.isEnabled() && profile.getFocus() < getRequiredFocus()) {
            Utils.sendActionBar(p, lang().get("spells.cast.not_enough_focus"));
            fireSpellFail(p, wand, "NOT_ENOUGH_FOCUS");
            return;
        }

        if (getId() != null && !profile.hasDiscoveredSpell(this)
                && !Permission.hasPermission(p, Permission.ALL_SPELLS)) {
            Utils.sendActionBar(p, lang().get("spells.cast.not_discovered"));
            fireSpellFail(p, wand, "NOT_DISCOVERED");
            return;
        }

        // Check Cooldown
        Long lastCast = profile.getCooldown(this);
        if (!Permission.hasPermission(p, Permission.NO_COOLDOWN) && lastCast != null) {
            long cooldown = modifiedCooldown(profile);
            long timePassed = System.currentTimeMillis() - lastCast;
            if (TimeUnit.MILLISECONDS.toSeconds(timePassed) < cooldown) {
                Utils.sendActionBar(p, lang().get("spells.cast.please_wait",
                        "time", (cooldown * 1000 - timePassed + 999) / 1000));
                fireSpellFail(p, wand, "COOLDOWN");
                return;
            }
        }

        // Check if player is alive
        if (p.isDead()) {
            fireSpellFail(p, wand, "DEAD");
            return;
        }
        // Claim the casting state before firing the prepare event so a listener
        // (or a re-entrant cast call) sees the player as busy; cleared on cancel.
        profile.setCasting(true);
        profile.setCastingSpell(this);
        profile.setCastingWand(wand);
        profile.setCurrentCircleTaskId(-1);
        profile.setCompletionTaskId(-1);
        // Create and fire spell prepare event (core, then the api counterpart;
        // cancellation propagates both ways)
        PlayerSpellPrepareEvent castEvent = new PlayerSpellPrepareEvent(p, this, wand);
        Bukkit.getPluginManager().callEvent(castEvent);
        me.nagasonic.alkatraz.api.events.PlayerSpellPrepareEvent apiPrepare =
                new me.nagasonic.alkatraz.api.events.PlayerSpellPrepareEvent(p, apiSpell(), wand);
        apiPrepare.setCancelled(castEvent.isCancelled());
        Bukkit.getPluginManager().callEvent(apiPrepare);
        markApiPrepareFired(castEvent);
        if (apiPrepare.isCancelled()) castEvent.setCancelled(true);
        if (castEvent.isCancelled()) {
            profile.setCasting(false);
            profile.setCastingSpell(null);
            profile.setCastingWand(null);
            fireSpellFail(p, wand, "CANCELLED");
            return;
        }
        // Setup runs inside try/catch: an exception here
        // (circle start, scheduling) must not strand the persisted casting
        // flag or burn the mana already charged.
        boolean manaCharged = false;
        try {
        // Consume mana
        StatUtils.subMana(p, manaCost);
        manaCharged = true;

        // Commitment message only: "casted" is sent when the payload actually resolves.
        Utils.sendActionBar(p, ColorFormat.format(lang().get("spells.cast.casting") + " " + getDisplayName()));

        // Start circle animation
        int circleTaskId = circleAction(p, castEvent);
        profile.setCurrentCircleTaskId(circleTaskId);

        // Play the preparation sound
        playSound(p, cachedPrepareSound, prepareSoundVolume, prepareSoundPitch);

        // Calculate cast time (affected by wand and mastery). No floor: the wand
        // discount is the advertised discount, input-to-effect.
        float baseCastTime  = getFullCastTime(wand, p, getCastTime());
        long  finalCastTime = calculateFinalCastTime(profile, baseCastTime);

        // Drop any focus-cancel mark left over from a previous (successfully
        // cancelled) cast so it cannot abort this fresh cast; cancelCastByFocus
        // adds a new mark only during this cast's window.
        focusCancelledPlayers.remove(p.getUniqueId());

        UUID uuid = p.getUniqueId();
        Runnable resolve = () -> {
            Bukkit.getServer().getScheduler().cancelTask(circleTaskId);
            boolean settled = false;
            try {
                if (castEvent.isCancelled()) {
                    settled = true;
                    StatUtils.addMana(p, manaCost);
                    fireSpellFail(p, wand, "CANCELLED");
                } else {
                    PlayerCastEvent playerCastEvent = new PlayerCastEvent(p, Spell.this, wand);
                    Bukkit.getPluginManager().callEvent(playerCastEvent);
                    me.nagasonic.alkatraz.api.events.PlayerCastEvent apiCast =
                            new me.nagasonic.alkatraz.api.events.PlayerCastEvent(p, apiSpell(), wand);
                    apiCast.setCancelled(playerCastEvent.isCancelled());
                    Bukkit.getPluginManager().callEvent(apiCast);
                    if (apiCast.isCancelled()) playerCastEvent.setCancelled(true);
                    if (!playerCastEvent.isCancelled()) {
                        playSound(p, cachedCastSound, castSoundVolume, castSoundPitch);
                        long castEnd = System.nanoTime();
                        if (Alkatraz.isLoggable(VerbosityLevel.VERY_HIGH)) {
                            Alkatraz.logVeryHigh("Spell cast completed: " + getId() + " by " + p.getName() + " in " + ((castEnd - startTime) / 1_000_000) + "ms");
                        }
                        castAction(p, wand);
                        // Circle 6+ get a post-payload spectacle. It is pure particle work,
                        // never blocks or damage, so it can run beside the payload.
                        if (requiredCircle >= 6) {
                            CastAftermath.begin(Spell.this, p, p.getLocation(), (int) finalCastTime);
                        }
                        // Only grant cooldown/mastery if the spell didn't self-cancel
                        if (castCancelledPlayers.remove(uuid)) {
                            // Refund mana
                            settled = true;
                            StatUtils.addMana(p, manaCost);
                        } else {
                            Utils.sendActionBar(p, ColorFormat.format(lang().get("spells.cast.casted") + " " + getDisplayName()));
                            profile.setCooldown(this, System.currentTimeMillis());
                            StatUtils.addArcaneKnowledge(p, "spell_cast", requiredCircle);
                            if (profile.getSpellMastery(this) < getMaxMastery()) {
                                StatUtils.addSpellMastery(p, this, masteryGainPerCast(requiredCircle));
                            }
                            settled = true;
                        }
                    } else {
                        // A listener cancelled the cast event: refund like a
                        // self-cancel and notify, instead of burning mana silently.
                        settled = true;
                        StatUtils.addMana(p, manaCost);
                        fireSpellFail(p, wand, "CANCELLED");
                    }
                }
            } catch (Exception e) {
                // A throwing payload/listener must not burn the charged mana: refund
                // once (settled guards the refunds above) and report instead of
                // propagating to the scheduler.
                if (!settled) {
                    settled = true;
                    StatUtils.addMana(p, manaCost);
                }
                Alkatraz.logSevere("Spell cast failed for " + getId() + " by " + p.getName() + ": " + e);
                fireSpellFail(p, wand, "ERROR");
            } finally {
                // A throwing payload or listener must never leave the player locked out:
                // casting is persisted, so a stuck flag survives a restart.
                castCancelledPlayers.remove(uuid);
                focusCancelledPlayers.remove(uuid);
                profile.setCasting(false);
                profile.setCastingSpell(null);
                profile.setCastingWand(null);
                profile.setCurrentCircleTaskId(-1);
                profile.setCompletionTaskId(-1);
            }
        };

        int completionTaskId;
        if (WindUp.requiresWindUp(this)) {
            // One framework-owned wind-up for every circle 6+ cast. Its duration is
            // the real cast delay, and ChannelRegistry applies the same move/damage/
            // quit interrupt rule to all of them. Implementations must not start a
            // second wind-up inside castAction().
            int[] taskId = {-1};
            Runnable stop = () -> {
                Bukkit.getServer().getScheduler().cancelTask(taskId[0]);
                Bukkit.getServer().getScheduler().cancelTask(circleTaskId);
                stopCastTasks(p, profile);
            };
            WindUp windUp = WindUp.forFrameworkCast(this, p, finalCastTime);
            completionTaskId = Bukkit.getServer().getScheduler().scheduleSyncRepeatingTask(
                    Alkatraz.getInstance(), () -> {
                        try {
                            boolean focusLost = FocusConfig.isEnabled() && profile.getFocus() < getRequiredFocus();
                            if (focusCancelledPlayers.remove(uuid) || focusLost || !p.isOnline() || p.isDead()) {
                                ChannelRegistry.unregister(uuid);
                                stop.run();
                                return;
                            }
                            windUp.tick();
                            if (windUp.isCancelled()) {
                                stop.run();
                                return;
                            }
                            if (!windUp.isComplete()) return;
                            ChannelRegistry.unregister(uuid);
                            Bukkit.getServer().getScheduler().cancelTask(taskId[0]);
                            resolve.run();
                        } catch (Exception e) {
                            // stop() is the same finally this task needs: it cancels both
                            // tasks and clears the persisted casting flag. Refund and
                            // fail event exactly like the resolve path.
                            ChannelRegistry.unregister(uuid);
                            stop.run();
                            StatUtils.addMana(p, manaCost);
                            fireSpellFail(p, wand, "ERROR");
                            Alkatraz.logSevere("Spell cast failed for " + getId() + " by " + p.getName() + ": " + e);
                        }
                    }, 1L, 1L);
            taskId[0] = completionTaskId;
            profile.setCompletionTaskId(completionTaskId);
            ChannelRegistry.register(uuid, windUp, stop);
        } else {
            // Circles 0-5 keep the plain delayed payload with no wind-up contract.
            completionTaskId = Bukkit.getServer().getScheduler().scheduleSyncDelayedTask(
                    Alkatraz.getInstance(), () -> {
                        boolean focusLost = FocusConfig.isEnabled() && profile.getFocus() < getRequiredFocus();
                        if (focusCancelledPlayers.remove(uuid) || focusLost || !p.isOnline() || p.isDead()) {
                            // Quit/death mid-cast: same stop as the wind-up branch - cancel the
                            // circle, clear casting state, and never run resolve (no payload,
                            // cooldown or mastery). Mana is not refunded, like an interrupt.
                            stopCastTasks(p, profile);
                            return;
                        }
                        resolve.run();
                    }, finalCastTime);
        }
        profile.setCompletionTaskId(completionTaskId);
        } catch (Exception e) {
            // Setup failed after the casting flag/mana: unwind so the player
            // is not locked out all session. Scheduled resolve paths are not
            // here (they run later under their own try/finally), so no double refund.
            stopCastTasks(p, profile);
            if (manaCharged) StatUtils.addMana(p, manaCost);
            Alkatraz.logSevere("Spell cast setup failed for " + getId() + " by " + p.getName() + ": " + e);
        }
    }

    /**
     * Loads common spell configuration from YAML.
     */
    public void loadCommonConfig(YamlConfiguration spellConfig) {
        this.id            = spellConfig.getString("id");
        this.element       = Element.valueOf(spellConfig.getString("element"));

        // Name and description live in english.lang, not in this file: a spell's name and
        // the name of the book it is learned from are different strings, and keeping them
        // in two files is how light_bolt ended up showing "Scroll of the First Ray".
        String prefix = this.id.replace("_", "");
        String nameKey = "spells." + prefix + ".name";
        String langName = lang().get(nameKey);
        // LangManager returns the key itself on a miss, so this is a miss, not a name.
        // Falling back to the id keeps getDisplayName() non-null for the sort comparator
        // in SpellsMenu and the boss bar in StatUtils.
        this.displayName = langName.equals(nameKey)
                ? this.id.replace("_", " ")
                : langName;

        this.description = splitLangDescription(lang().get("spells." + prefix + ".description"));

        this.code          = spellConfig.getString("code");
        this.castTime      = Math.max(0, spellConfig.getDouble("cast_time"));
        this.cost          = Math.max(0, spellConfig.getInt("mana_cost"));
        this.level         = Math.max(0, spellConfig.getInt("level"));
        this.requiredCircle = Math.max(0, spellConfig.getInt("required_circle", this.level));
        if (spellConfig.contains("required_focus")) {
            this.requiredFocus = Math.max(0, spellConfig.getDouble("required_focus"));
        } else {
            YamlConfiguration bundled = ConfigManager.getDefault("spells/" + this.id + ".yml");
            this.requiredFocus = bundled != null ? Math.max(0, bundled.getDouble("required_focus", 0)) : 0;
        }
        this.enabled       = spellConfig.getBoolean("enabled");
        this.maxMastery    = Math.max(0, spellConfig.getInt("maximum_mastery"));
        this.cooldown      = Math.max(0L, spellConfig.getLong("cooldown"));
        this.masteryBarColor = BarColor.valueOf(spellConfig.getString("mastery_bar_color"));
        SpellRole parsedRole = SpellRole.parse(spellConfig.getString("role"));
        if (parsedRole == null) {
            if (spellConfig.isSet("role")) {
                Alkatraz.logWarning("Spell '" + this.id + "' has an unrecognised role: '"
                        + spellConfig.getString("role") + "'. Falling back to BURST.");
            }
            parsedRole = SpellRole.BURST;
        }
        this.role = parsedRole;
        this.guiItem       = Utils.materialFromString(spellConfig.getString("gui_item"));
        this.guiCustomModelData = spellConfig.getInt("gui_custom_model_data", 0);
        this.limits        = SpellLimits.from(spellConfig.getConfigurationSection("limits"));

        loadSoundConfig(spellConfig);
    }

    /**
     * Splits a lang description value into lore lines. english.lang has no line
     * continuations, so lines are separated by a literal backslash-n in the value; the
     * regex below is \\n, a literal backslash followed by n. Returns an empty list rather
     * than null so the lore loops in SpellsMenu and Spellbook cannot NPE on a missing key.
     */
    static List<String> splitLangDescription(String value) {
        if (value == null || value.isEmpty()) {
            return Collections.emptyList();
        }
        return Arrays.asList(value.split("\\\\n"));
    }

    private void loadSoundConfig(YamlConfiguration spellConfig) {
        prepareSound       = spellConfig.getString("prepare_sound", "BLOCK_ENCHANTMENT_TABLE_USE");
        prepareSoundVolume = (float) spellConfig.getDouble("prepare_sound_volume", 0.5);
        prepareSoundPitch  = (float) spellConfig.getDouble("prepare_sound_pitch", 0.8);
        castSound          = spellConfig.getString("cast_sound", "ENTITY_EVOKER_CAST_SPELL");
        castSoundVolume    = (float) spellConfig.getDouble("cast_sound_volume", 1.0);
        castSoundPitch     = (float) spellConfig.getDouble("cast_sound_pitch", 1.0);
        cachedPrepareSound = resolveSound(prepareSound);
        cachedCastSound    = resolveSound(castSound);
    }

    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    private static Sound resolveSound(String name) {
        if (name == null) return null;
        try {
            return Sound.valueOf(name);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private void playSound(Player p, Sound sound, float volume, float pitch) {
        if (sound == null) return;
        p.getWorld().playSound(p.getLocation(), sound, volume, pitch);
    }

    /**
     * Called by spell implementations when castAction() determines the spell
     * cannot proceed (e.g. no valid teleport destination). This signals the
     * framework to refund mana and skip cooldown/mastery for this cast.
     */
    protected final void cancelCast(Player p) {
        castCancelledPlayers.add(p.getUniqueId());
    }

    /**
     * Cancels an ongoing cast because the player's focus dropped below this
     * spell's required focus. The circle animation and the completion task are
     * cancelled immediately; mana is NOT refunded and no cooldown or mastery
     * is granted.
     */
    public final void cancelCastByFocus(Player p) {
        UUID uuid = p.getUniqueId();
        if (!focusCancelledPlayers.add(uuid)) return;
        MagicProfile profile = ProfileManager.getProfile(p, MagicProfile.class);
        if (profile == null) return;
        ItemStack wand = profile.getCastingWand();
        stopCastTasks(p, profile);
        Utils.sendActionBar(p, lang().get("spells.cast.focus_lost"));
        fireSpellFail(p, wand, "FOCUS_LOST");
        focusCancelledPlayers.remove(uuid);
    }

    /**
     * Voluntary abort (sneak + right-click on a wand). Reuses the immediate
     * cancel path above: no payload, no cooldown, no mastery. Circle 0-5 casts
     * previously had no way to stop short of taking damage.
     */
    public final void cancelCastByPlayer(Player p) {
        MagicProfile profile = ProfileManager.getProfile(p, MagicProfile.class);
        if (profile == null || !profile.isCasting()) return;
        ItemStack wand = profile.getCastingWand();
        stopCastTasks(p, profile);
        String fallback = "Cast aborted.";
        String notice = lang().get("cast.aborted", "default", fallback);
        Utils.sendActionBar(p, "cast.aborted".equals(notice) ? fallback : notice);
        fireSpellFail(p, wand, "ABORTED");
    }

    /** Stops the circle, payload timer and wind-up channel for an in-flight cast, clearing both cancel marks so a late mark cannot poison the next cast. */
    private void stopCastTasks(Player p, MagicProfile profile) {
        castCancelledPlayers.remove(p.getUniqueId());
        focusCancelledPlayers.remove(p.getUniqueId());
        Bukkit.getServer().getScheduler().cancelTask(profile.getCurrentCircleTaskId());
        Bukkit.getServer().getScheduler().cancelTask(profile.getCompletionTaskId());
        ChannelRegistry.unregister(p.getUniqueId());
        profile.setCasting(false);
        profile.setCastingSpell(null);
        profile.setCastingWand(null);
        profile.setCurrentCircleTaskId(-1);
        profile.setCompletionTaskId(-1);
    }

    /** Tool (wand/grimoire) circle limit plus equipment bonus; moved from SpellCastValidator so cast() is authoritative. */
    private int getToolCircleLimit(MagicProfile profile, ItemStack wand) {
        int wandLimit;
        if (MagicItemStack.isMagicItem(wand)) {
            wandLimit = MagicItemStack.readInstance(wand)
                    .flatMap(instance -> MagicItemRegistries.ITEM_DEFINITIONS.get(instance.definitionKey()))
                    .map(def -> (int) def.attributeOrDefault(MagicKeys.alkatraz("max_circle"), 1))
                    .orElse(1);
        } else {
            wandLimit = NBT.get(wand, nbt -> {
                if (nbt.hasTag("circle_limit")) {
                    int legacy = nbt.getInteger("circle_limit");
                    return Math.max(1, Math.min(legacy, 5));
                }
                return 1;
            });
        }
        int equipmentBonus = profile != null ? profile.getEquipmentMaxCircle() : 0;
        return wandLimit + equipmentBonus;
    }

    /**
     * Fires a {@link PlayerSpellFailEvent} for a cast that could not proceed.
     */
    private void fireSpellFail(Player p, ItemStack wand, String reason) {
        Bukkit.getPluginManager().callEvent(new PlayerSpellFailEvent(p, this, wand, reason));
    }

    /**
     * Mob cast entry point â€” fires CastEvent, then delegates to mobCastAction if not cancelled.
     */
    public void mobCast(Mob caster, ItemStack wand) {
        if (caster == null || !caster.isValid() || caster.isDead()) return;
        if (!limits.allowsWorld(caster.getWorld().getName())) return;
        CastEvent castEvent = new CastEvent(caster, this, wand);
        Bukkit.getPluginManager().callEvent(castEvent);
        me.nagasonic.alkatraz.api.events.CastEvent apiCast =
                new me.nagasonic.alkatraz.api.events.CastEvent(caster, apiSpell(), wand);
        apiCast.setCancelled(castEvent.isCancelled());
        Bukkit.getPluginManager().callEvent(apiCast);
        if (apiCast.isCancelled()) castEvent.setCancelled(true);
        if (castEvent.isCancelled()) return;
        mobCastAction(caster, wand);
    }

    public boolean canMobCast(Mob mob) {
        return true;
    }

    /**
     * Releases any long-lived tasks/resources owned by this spell instance.
     * Default no-op; overridden by spells that schedule repeating tasks (e.g.
     * Stealth). Invoked from {@link me.nagasonic.alkatraz.spells.SpellRegistry#reload()}
     * before the registry swap so old instances stop touching worlds/players.
     */
    public void cancelTasks() {
        // no-op by default
    }

    /**
     * Alias for {@link #cancelTasks()} for callers using the reload hook name.
     */
    public void stopAll() {
        cancelTasks();
    }

    // ============================================
    // Spell Options Management
    // ============================================

    public void addOption(SpellOption option) {
        options.put(option.getId(), option);
        groupOptionCache.clear();
    }

    public SpellOption getOption(String optionId) {
        return options.get(optionId);
    }

    public Map<String, SpellOption> getAllOptions() {
        return Collections.unmodifiableMap(options);
    }

    /**
     * Returns the SLOT options of a group ordered by slot index. The list is
     * cached per spell instance because the option graph never changes at
     * runtime; a {@code /alkatraz reload} builds brand new {@code Spell}
     * instances, so the cache is discarded with them.
     */
    public List<SpellOption> getGroupOptions(String groupId) {
        return groupOptionCache.computeIfAbsent(groupId, key ->
                options.values().stream()
                        .filter(o -> key.equals(o.getGroup()))
                        .filter(o -> o.getRole() == SpellOption.OptionRole.SLOT)
                        .sorted(Comparator.comparingInt(SpellOption::getSlotIndex))
                        .toList());
    }

    // ============================================
    // Player Profile Helpers
    // ============================================

    protected boolean hasSpellTag(Player caster, Spell spell, String tag) {
        MagicProfile profile = ProfileManager.getProfile(caster, MagicProfile.class);
        return profile.hasSpellTag(spell, tag);
    }

    protected double getModifiedStat(Player caster, String statName, double baseValue) {
        MagicProfile profile = ProfileManager.getProfile(caster, MagicProfile.class);

        List<MagicProfile.SpellModifier> modifiers = profile.getSpellModifiers(this, statName);
        if (!modifiers.isEmpty()) {
            double setSum = 0;
            int setCount = 0;
            for (MagicProfile.SpellModifier modifier : modifiers) {
                StatModifierImpact.ModifierType type = modifierType(profile, modifier);
                if (type == StatModifierImpact.ModifierType.SET) {
                    setSum += modifier.value();
                    setCount++;
                }
            }

            double val = setCount > 0 ? setSum / setCount : baseValue;

            for (MagicProfile.SpellModifier modifier : modifiers) {
                StatModifierImpact.ModifierType type = modifierType(profile, modifier);
                if (type == StatModifierImpact.ModifierType.MULTIPLY) val *= modifier.value();
            }
            for (MagicProfile.SpellModifier modifier : modifiers) {
                StatModifierImpact.ModifierType type = modifierType(profile, modifier);
                if (type == StatModifierImpact.ModifierType.ADD) val += modifier.value();
            }
            return Double.isFinite(val) ? val : baseValue;
        }

        return baseValue;
    }

    private static final Map<String, StatModifierImpact.ModifierType> MODIFIER_TYPES =
            new ConcurrentHashMap<>();

    private static StatModifierImpact.ModifierType modifierType(
            MagicProfile profile, MagicProfile.SpellModifier modifier) {
        String typeStr = profile.getSpellModifierType(modifier);
        if (typeStr == null) return null;
        StatModifierImpact.ModifierType cached = MODIFIER_TYPES.get(typeStr);
        if (cached != null) return cached;
        StatModifierImpact.ModifierType parsed = StatModifierImpact.ModifierType.valueOf(typeStr);
        MODIFIER_TYPES.put(typeStr, parsed);
        return parsed;
    }

    protected int getModifiedManaCost(Player caster) {
        MagicProfile profile = ProfileManager.getProfile(caster, MagicProfile.class);
        return modifiedManaCost(profile, caster);
    }

    private int modifiedManaCost(MagicProfile profile, Player caster) {
        List<MagicProfile.SpellModifier> mods = profile.getSpellModifiers(this, "mana_cost");
        if (!mods.isEmpty()) {
            double value = 0;
            for (MagicProfile.SpellModifier mod : mods) value += mod.value();
            return (int) Math.max(0, cost + value);
        }

        return cost;
    }

    private long modifiedCooldown(MagicProfile profile) {
        List<MagicProfile.SpellModifier> mods = profile.getSpellModifiers(this, "cooldown");
        if (!mods.isEmpty()) {
            double value = 0;
            for (MagicProfile.SpellModifier mod : mods) value += mod.value();
            return (long) Math.max(0, cooldown + value);
        }

        return cooldown;
    }

    public long calculateFinalCastTime(MagicProfile profile, float baseCastTime) {
        float castTimeInTicks = baseCastTime * 20;
        // A spell with no mastery track must not get the 25% discount for free.
        if (getMaxMastery() > 0 && profile.getSpellMastery(this) >= getMaxMastery()) {
            castTimeInTicks *= 0.75f;
        }
        // No floor: a fast wand or max mastery shortens the delay by exactly what
        // was advertised. CastCircle is cancelled at payload time, so it cannot
        // outlive the shortened cast.
        return (long) castTimeInTicks;
    }

    /** Mastery earned by one successful cast: at least a point, scaled by circle. */
    static int masteryGainPerCast(int circle) {
        return Math.max(1, circle);
    }

    public float getFullCastTime(ItemStack wand, double spellCastTime) {
        double wandCastTime;
        if (wand != null){
            if (MagicItemStack.isMagicItem(wand)) {
                wandCastTime = MagicItemStack.readDefinition(wand)
                        .map(def -> def.attributes().getOrDefault(MagicKeys.alkatraz("cast_time_multiplier"), 1.0))
                        .orElse(1.0);
            } else {
                wandCastTime = NBT.get(wand, nbt -> (Double) nbt.getDouble("cast_time_multiplier"));
                if (wandCastTime == 0.0) wandCastTime = 1.0;
                // Legacy NBT is attacker-controlled; keep it in a sane range.
                wandCastTime = Math.max(0.1, Math.min(wandCastTime, 10.0));
            }
        }else{
            wandCastTime = 1.0;
        }
        return (float) wandCastTime * (float) spellCastTime;
    }

    public float getFullCastTime(ItemStack wand, Player player, double spellCastTime) {
        if (player != null && wand != null && MagicItemStack.isMagicItem(wand)) {
            MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
            if (profile != null) {
                double resolved = profile.getCastTimeMultiplier();
                if (resolved <= 0.0) resolved = 1.0;
                return (float) resolved * (float) spellCastTime;
            }
        }
        return getFullCastTime(wand, spellCastTime);
    }

    // ============================================
    // Getters
    // ============================================

    public String getType()          { return type; }
    public String getId()            { return id; }
    public Element getElement()      { return element; }
    public String getDisplayName()   { return displayName; }
    public List<String> getDescription() { return description; }
    public String getCode()          { return code; }
    public int getCost()             { return cost; }
    public long getCooldown()        { return cooldown; }
    public double getCastTime()      { return castTime; }
    public int getMaxMastery()       { return maxMastery; }
    public int getLevel()            { return level; }
    public int getRequiredCircleLevel() { return requiredCircle; }
    public double getRequiredFocus() { return requiredFocus; }
    public BarColor getMasteryBarColor() { return masteryBarColor; }
    public SpellRole getRole() { return role; }
    public SpellLimits getLimits() { return limits; }
    public ItemStack getGuiItem()    { return guiItem; }
    public int getGuiCustomModelData() { return guiCustomModelData; }
    public boolean isEnabled()       { return enabled; }

    /**
     * Reads magic power from a wand, supporting both new PDC magic items and legacy NBT wands.
     * For new PDC items, reads from the item definition's spell_power attribute.
     * For legacy wands, reads from NBT magic_power key.
     * Returns 1.0 (a neutral multiplier) if wand is null or has no power data.
     * <p>
     * The raw {@code alkatraz:spell_power} value is interpreted as a PERCENT and the
     * returned value is {@code 1 + raw/100}: a stored spell_power of 10 yields a 10%
     * bonus (1.10x total multiplier).
     * <p>
     * Callers that have a player should use {@link #getWandPower(ItemStack, Player)},
     * which sources the same attribute from the equipment profile. That profile snapshot
     * already includes the MAIN_HAND slot, so routing through it counts the wand exactly
     * once; this overload stays the only option for mob casting and for callers with no
     * profile.
     */
    public static double getWandPower(ItemStack wand) {
        if (wand == null) return 1.0;
        double raw;
        if (MagicItemStack.isMagicItem(wand)) {
            raw = MagicItemStack.readInstance(wand)
                    .flatMap(instance -> MagicItemRegistries.ITEM_DEFINITIONS.get(instance.definitionKey()))
                    .map(def -> def.attributes().getOrDefault(MagicKeys.alkatraz("spell_power"), 0.0))
                    .orElse(0.0);
        } else {
            raw = NBT.get(wand, nbt -> {
                if (nbt.hasTag("magic_power")) return nbt.getDouble("magic_power");
                return 0.0;
            });
            // Legacy NBT is attacker-controlled; keep it in a sane range.
            raw = Math.max(-100.0, Math.min(raw, 1000.0));
        }
        return 1.0 + raw / 100.0;
    }

    /**
     * Reads spell power from a wand, accounting for player-attributed bonuses.
     * Returns 1.0 for null wand (neutral multiplier).
     */
    public static double getWandPowerOrDefault(ItemStack wand) {
        double power = getWandPower(wand);
        return power == 0.0 && wand != null ? 1.0 : power;
    }

    /**
     * Reads spell power from a wand, accounting for player-attributed bonuses.
     * Returns 1.0 for null wand (neutral multiplier).
     * <p>
     * The profile's {@code spell_power} stat is a PERCENT, so this returns
     * {@code 1 + spellPower/100}. It deliberately does NOT multiply by
     * {@link #getWandPower(ItemStack)} on top: {@code EquipmentService.buildProfile}
     * scans MAIN_HAND, so the wand's own attribute is already inside the profile total
     * and re-reading the item counted it a second time. It also treated the two sources
     * as different units, which turned a fully kitted profile into a
     * {@code (1 + 20/100) * (1 + 43) = 52.8x} multiplier instead of
     * {@code 1 + 43/100 = 1.43x}.
     * <p>
     * Falls back to the one-arg item-definition overload when there is no player or no
     * loaded profile (mob casting, offline lookups).
     *
     * @param wand   the wand item stack, may be null
     * @param player the casting player, may be null
     * @return the spell power multiplier; 1.0 when the profile carries no spell power
     */
    public static double getWandPower(ItemStack wand, Player player) {
        if (player == null) return getWandPower(wand);
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return getWandPower(wand);
        return 1.0 + profile.getSpellPower() / 100.0;
    }

    public static double getWandPowerOrDefault(ItemStack wand, Player player) {
        double power = getWandPower(wand, player);
        return power == 0.0 && wand != null ? 1.0 : power;
    }

    /** Api-side view of a built-in spell, so api events can carry a non-null api Spell. */
    private static final class BridgeSpell extends me.nagasonic.alkatraz.api.spells.Spell {
        private final Spell core;

        BridgeSpell(Spell core) {
            super(core.type);
            this.core = core;
        }

        @Override public void loadConfiguration() { core.loadConfiguration(); }
        @Override public void castAction(Player caster, ItemStack wand) { core.castAction(caster, wand); }
        @Override public void mobCastAction(Mob caster, ItemStack wand) { core.mobCastAction(caster, wand); }

        @Override
        public int circleAction(LivingEntity caster, me.nagasonic.alkatraz.api.events.SpellPrepareEvent event) {
            SpellPrepareEvent coreEvent = new SpellPrepareEvent(caster, core, event.getWand());
            int taskId = core.circleAction(caster, coreEvent);
            if (coreEvent.isCancelled()) event.setCancelled(true);
            return taskId;
        }

        @Override public ItemStack getSpellBook() { return core.getSpellBook(); }
        @Override public boolean canMobCast(Mob mob) { return core.canMobCast(mob); }
        @Override public String getId() { return core.getId(); }
        @Override public String getDisplayName() { return core.getDisplayName(); }
        @Override public Element getElement() { return core.getElement(); }
        @Override public int getCost() { return core.getCost(); }
        @Override public int getRequiredCircle() { return core.getRequiredCircleLevel(); }
        @Override public boolean isEnabled() { return core.isEnabled(); }
        @Override public String getCode() { return core.getCode(); }

        @Override
        public List<String> getDescription() {
            List<String> description = core.getDescription();
            return description == null ? List.of() : Collections.unmodifiableList(description);
        }

        @Override public long getCooldown() { return core.getCooldown(); }
        @Override public double getCastTime() { return core.getCastTime(); }
        @Override public int getMaxMastery() { return core.getMaxMastery(); }
        @Override public int getLevel() { return core.getLevel(); }
        @Override public int getRequiredCircleLevel() { return core.getRequiredCircleLevel(); }
        @Override public BarColor getMasteryBarColor() { return core.getMasteryBarColor(); }
        @Override public ItemStack getGuiItem() { return core.getGuiItem(); }
    }
}
