package me.nagasonic.alkatraz.spells;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.spells.implementation.*;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

public class SpellRegistry {
    /** Immutable snapshot of all three spell maps, published with a single volatile write. */
    private static final class SpellMaps {
        final Map<Class<?>, Spell> allSpells;
        final Map<String, Spell> allSpellsByID;
        final Map<String, Spell> allSpellsByCode;

        SpellMaps(Map<Class<?>, Spell> allSpells, Map<String, Spell> allSpellsByID,
                  Map<String, Spell> allSpellsByCode) {
            this.allSpells = allSpells;
            this.allSpellsByID = allSpellsByID;
            this.allSpellsByCode = allSpellsByCode;
        }
    }

    private static volatile SpellMaps maps = new SpellMaps(
            Collections.unmodifiableMap(new HashMap<>()),
            Collections.unmodifiableMap(new HashMap<>()),
            Collections.unmodifiableMap(new HashMap<>()));

    private static final java.util.concurrent.atomic.AtomicInteger registeredCount = new java.util.concurrent.atomic.AtomicInteger(0);
private static final List<me.nagasonic.alkatraz.api.spells.Spell> REGISTERED_API_SPELLS = new CopyOnWriteArrayList<>();


    /**
     * id -> constructor. This is the SINGLE authored mapping from a spell id to the
     * class that serves it. registerSpells() iterates {@link #SPELL_IDS}, which is
     * derived from this map's key order, so an id can never be registered without a
     * class behind it and a class can never be reachable without an id.
     *
     * <p>One spell id deliberately does not follow the PascalCase-of-the-id rule:
     * {@code magic_missile} is served by {@link MagicMissile} whose getSpellBook()
     * returns null (documented at english.lang). Everything else is PascalCase of
     * the id with underscores removed, and the type token is the id uppercased.
     */
    private static final Map<String, Supplier<Spell>> SPELL_FACTORY = new LinkedHashMap<>();

    /**
     * Authors one entry into {@link #SPELL_FACTORY}.
     *
     * <p><b>The name and argument order are load-bearing and must not be
     * "cleaned up".</b> Wave 4's {@code SpellRegistryParityTest} does not call
     * {@link #registerSpells()} - constructing 67 spells needs a live PluginManager -
     * so it discovers the registry roster by scanning this file as text for the
     * pattern {@code registerIfEnabled("(<id>)"}. Renaming this method, or moving
     * these calls out of this file, silently empties that roster and fails
     * {@code theThreeListsHaveTheSameSize}. Java resolves the
     * overload against the second parameter type ({@code Supplier<Spell>} here).
     */
    private static void registerIfEnabled(String id, Supplier<Spell> factory) {
        SPELL_FACTORY.put(id, factory);
    }

    static {
        registerIfEnabled("air_blades", () -> new AirBlades("AIR_BLADES"));
        registerIfEnabled("air_burst", () -> new AirBurst("AIR_BURST"));
        registerIfEnabled("barrier", () -> new Barrier("BARRIER"));
        registerIfEnabled("blink", () -> new Blink("BLINK"));
        registerIfEnabled("buff", () -> new Buff("BUFF"));
        registerIfEnabled("debuff", () -> new Debuff("DEBUFF"));
        registerIfEnabled("dark_tendrils", () -> new DarkTendrils("DARK_TENDRILS"));
        registerIfEnabled("earthen_wall", () -> new EarthenWall("EARTHEN_WALL"));
        registerIfEnabled("detect", () -> new Detect("DETECT"));
        registerIfEnabled("disguise", () -> new Disguise("DISGUISE"));
        registerIfEnabled("dispel", () -> new Dispel("DISPEL"));
        registerIfEnabled("earth_spike", () -> new EarthSpike("EARTH_SPIKE"));
        registerIfEnabled("earth_throw", () -> new EarthThrow("EARTH_THROW"));
        registerIfEnabled("fireball", () -> new Fireball("FIREBALL"));
        registerIfEnabled("fire_blast", () -> new FireBlast("FIRE_BLAST"));
        registerIfEnabled("fire_wall", () -> new FireWall("FIRE_WALL"));
        registerIfEnabled("flaming_volley", () -> new FlamingVolley("FLAMING_VOLLEY"));
        registerIfEnabled("geyser", () -> new Geyser("GEYSER"));
        registerIfEnabled("heal", () -> new Heal("HEAL"));
        registerIfEnabled("lesser_heal", () -> new LesserHeal("LESSER_HEAL"));
        registerIfEnabled("light_buff", () -> new LightBuff("LIGHT_BUFF"));
        registerIfEnabled("magic_missile", () -> new MagicMissile("MAGIC_MISSILE"));
        registerIfEnabled("stealth", () -> new Stealth("STEALTH"));
        registerIfEnabled("summon_zombies", () -> new SummonZombies("SUMMON_ZOMBIES"));
        registerIfEnabled("swift", () -> new Swift("SWIFT"));
        registerIfEnabled("tremor", () -> new Tremor("TREMOR"));
        registerIfEnabled("whirlpool", () -> new Whirlpool("WHIRLPOOL"));
        registerIfEnabled("water_pulse", () -> new WaterPulse("WATER_PULSE"));
        registerIfEnabled("water_sphere", () -> new WaterSphere("WATER_SPHERE"));
        registerIfEnabled("wind_barrier", () -> new WindBarrier("WIND_BARRIER"));
        registerIfEnabled("wind_vortex", () -> new WindVortex("WIND_VORTEX"));
        registerIfEnabled("updraft", () -> new Updraft("UPDRAFT"));
        registerIfEnabled("light_bolt", () -> new LightBolt("LIGHT_BOLT"));
        registerIfEnabled("runic_survey", () -> new RunicSurvey("RUNIC_SURVEY"));
        registerIfEnabled("stonebridge", () -> new Stonebridge("STONEBRIDGE"));
        registerIfEnabled("emberforge", () -> new Emberforge("EMBERFORGE"));
        registerIfEnabled("sanctuary_bloom", () -> new SanctuaryBloom("SANCTUARY_BLOOM"));
        registerIfEnabled("soul_lantern", () -> new SoulLantern("SOUL_LANTERN"));
        registerIfEnabled("skyglass_glide", () -> new SkyglassGlide("SKYGLASS_GLIDE"));
        registerIfEnabled("undertow_veil", () -> new UndertowVeil("UNDERTOW_VEIL"));
        registerIfEnabled("foldstep", () -> new Foldstep("FOLDSTEP"));
        registerIfEnabled("quarryheart", () -> new Quarryheart("QUARRYHEART"));
        registerIfEnabled("phoenix_reprieve", () -> new PhoenixReprieve("PHOENIX_REPRIEVE"));
        registerIfEnabled("beacon_of_accord", () -> new BeaconOfAccord("BEACON_OF_ACCORD"));
        registerIfEnabled("wraithbound_retinue", () -> new WraithboundRetinue("WRAITHBOUND_RETINUE"));
        registerIfEnabled("skyhook", () -> new Skyhook("SKYHOOK"));
        registerIfEnabled("riptide_convoy", () -> new RiptideConvoy("RIPTIDE_CONVOY"));
        registerIfEnabled("wayfarers_call", () -> new WayfarersCall("WAYFARERS_CALL"));
        registerIfEnabled("stone_bastion", () -> new StoneBastion("STONE_BASTION"));
        registerIfEnabled("dragons_wake", () -> new DragonsWake("DRAGONS_WAKE"));
        registerIfEnabled("dawn_chorus", () -> new DawnChorus("DAWN_CHORUS"));
        registerIfEnabled("veil_of_the_unseen_court", () -> new VeilOfTheUnseenCourt("VEIL_OF_THE_UNSEEN_COURT"));
        registerIfEnabled("tempest_road", () -> new TempestRoad("TEMPEST_ROAD"));
        registerIfEnabled("leviathans_passage", () -> new LeviathansPassage("LEVIATHANS_PASSAGE"));
        registerIfEnabled("chronicle_anchor", () -> new ChronicleAnchor("CHRONICLE_ANCHOR"));
        registerIfEnabled("titans_causeway", () -> new TitansCauseway("TITANS_CAUSEWAY"));
        registerIfEnabled("starfall_crucible", () -> new StarfallCrucible("STARFALL_CRUCIBLE"));
        registerIfEnabled("worldtree_beacon", () -> new WorldtreeBeacon("WORLDTREE_BEACON"));
        registerIfEnabled("soul_reclamation", () -> new SoulReclamation("SOUL_RECLAMATION"));
        registerIfEnabled("eye_of_the_firmament", () -> new EyeOfTheFirmament("EYE_OF_THE_FIRMAMENT"));
        registerIfEnabled("tidal_reservoir", () -> new TidalReservoir("TIDAL_RESERVOIR"));
        registerIfEnabled("world_gate", () -> new WorldGate("WORLD_GATE"));
        registerIfEnabled("primordial_bastion", () -> new AtlasUnbound("PRIMORDIAL_BASTION"));
        registerIfEnabled("infernal_sovereignty", () -> new StarfallCataclysm("INFERNAL_SOVEREIGNTY"));
        registerIfEnabled("empyrean_ascendance", () -> new CovenantOfTheFirstDawn("EMPYREAN_ASCENDANCE"));
        registerIfEnabled("umbral_oblivion", () -> new HollowKingsCourt("UMBRAL_OBLIVION"));
        registerIfEnabled("celestial_expanse", () -> new EmpyreanPassage("CELESTIAL_EXPANSE"));
        registerIfEnabled("abyssal_dominion", () -> new LeviathansTestament("ABYSSAL_DOMINION"));
    }

    /**
     * Every bundled spell id, in registration order.
     *
     * <p><b>This declaration MUST stay below the static block above.</b> Java runs
     * field initialisers and static blocks in source order, so a SPELL_IDS declared
     * above it would take {@code SPELL_FACTORY.keySet()} while the map is still
     * empty and freeze an empty list. {@link #registerSpells()} would then loop zero
     * times and log "Registered 0 spells." with every spell in the plugin silently
     * dead. Nothing in the test suite catches that: {@code SpellRegistryParityTest}
     * reads this file as text and never executes it.
     *
     * <p>Derived from SPELL_FACTORY rather than authored twice. The id strings are
     * ALSO duplicated, as literals, in {@code Alkatraz.spellConfigPaths()} - that
     * duplication is deliberate and is what wave 4's SpellRegistryParityTest keeps
     * honest. Do not "de-duplicate" it by deriving this list from Alkatraz: that
     * empties the test's saved-config roster and fails the wave-7 gate.
     */
    public static final List<String> SPELL_IDS = List.copyOf(SPELL_FACTORY.keySet());

    public static synchronized void registerSpells() {
        maps = new SpellMaps(Collections.unmodifiableMap(new HashMap<>()),
                Collections.unmodifiableMap(new HashMap<>()),
                Collections.unmodifiableMap(new HashMap<>()));
        registeredCount.set(0);
        for (String id : SPELL_IDS) {
            Supplier<Spell> factory = SPELL_FACTORY.get(id);
            if (factory == null) {
                Alkatraz.logWarning("SpellRegistry: '" + id
                        + "' is in SPELL_IDS with no factory entry and was not registered.");
                continue;
            }
            YamlConfiguration spellConfig = ConfigManager.getConfig("spells/" + id + ".yml").get();
            if (!spellConfig.getBoolean("enabled")) continue;
            if (registerSpell(factory.get(), id)) registeredCount.incrementAndGet();
        }
        Alkatraz.logInfo("Registered " + registeredCount.get() + " spells.");
    }

    public static Map<Class<?>, Spell> getAllSpells() {
        return maps.allSpells;
    }

    public static Map<String, Spell> getAllSpellsByID() {
        return maps.allSpellsByID;
    }

    public static <T extends Spell> Spell getSpell(Class<T> spell){
        Map<Class<?>, Spell> all = maps.allSpells;
        if (!all.containsKey(spell)) throw new IllegalArgumentException("Spell " + spell.getSimpleName() + " was not registered for usage");
        return all.get(spell);
    }

    public static Spell getSpellByCode(String code){
        if (code == null || code.trim().isEmpty()) return null;
        return maps.allSpellsByCode.get(code.trim().toUpperCase(java.util.Locale.ROOT));
    }

    public static Spell getSpell(String id){
        if (id == null || id.isEmpty()) return null;
        return maps.allSpellsByID.get(id.toLowerCase(java.util.Locale.ROOT));
    }

    public static Spell getSpellFromName(String name) {
        for (Spell spell : maps.allSpells.values()){
            if (Objects.equals(spell.getId(), name)){
                return spell;
            }
        }
        return null;
    }

    /** Unregisters a spell instance that is being rejected, so its listener cannot leak. */
    private static void unregisterIfListener(Spell spell) {
        if (spell instanceof Listener listener) {
            HandlerList.unregisterAll(listener);
        }
    }

    /** True (after logging severe and unregistering) when the loaded id differs from the expected factory/file id. */
    private static boolean idMismatch(Spell spell, String expectedId) {
        if (expectedId == null || expectedId.equalsIgnoreCase(spell.getId())) return false;
        Alkatraz.logSevere("Spell id mismatch: expected '" + expectedId + "' (spells/" + expectedId
                + ".yml) but the file declares id '" + spell.getId() + "'; skipping spell.");
        unregisterIfListener(spell);
        return true;
    }

    public static synchronized void registerSpell(Spell spell){
        registerSpell(spell, null);
    }

    private static boolean registerSpell(Spell spell, String expectedId){
        long start = System.nanoTime();
        try {
            spell.loadConfiguration();
        } catch (RuntimeException e) {
            Alkatraz.logSevere("Failed to load spell '" + (spell.getId() != null ? spell.getId() : spell.getType())
                    + "': " + e.getMessage());
            unregisterIfListener(spell);
            return false;
        }
        if (idMismatch(spell, expectedId)) return false;
        if (!validateSpellCode(spell, maps.allSpellsByID.values())) {
            unregisterIfListener(spell);
            return false;
        }
        if (rejectDuplicateId(spell.getId(), maps.allSpellsByID)) {
            unregisterIfListener(spell);
            return false;
        }
        // Build the replacement set first, then swap all three maps in one pass so
        // concurrent readers cannot observe a spell present in some maps but not others.
        Map<Class<?>, Spell> spells = new HashMap<>(maps.allSpells);
        spells.put(spell.getClass(), spell);
        Map<String, Spell> byId = new HashMap<>(maps.allSpellsByID);
        byId.put(spell.getId().toLowerCase(java.util.Locale.ROOT), spell);
        Map<String, Spell> byCode = new HashMap<>(maps.allSpellsByCode);
        if (spell.getCode() != null && !spell.getCode().trim().isEmpty()) {
            byCode.put(spell.getCode().trim().toUpperCase(java.util.Locale.ROOT), spell);
        }
        maps = new SpellMaps(Collections.unmodifiableMap(spells), Collections.unmodifiableMap(byId),
                Collections.unmodifiableMap(byCode));
        Alkatraz.logHigh("Registered spell: " + spell.getId() + " (" + spell.getElement() + ") in "
                + (System.nanoTime() - start) / 1_000_000 + "ms");
        return true;
    }

    public static boolean isRegistered(Class<? extends Spell> spell){
        return maps.allSpells.containsKey(spell);
    }

    /** Unmodifiable snapshot of API spells registered with this registry. */
    public static java.util.Collection<me.nagasonic.alkatraz.api.spells.Spell> getApiSpells() {
        return List.copyOf(REGISTERED_API_SPELLS);
    }

    public static synchronized void registerApiSpell(me.nagasonic.alkatraz.api.spells.Spell apiSpell) {
        if (REGISTERED_API_SPELLS.contains(apiSpell)) {
            Alkatraz.logWarning("API spell already registered: " + apiSpell.getId());
            return;
        }
        ApiSpellAdapter adapter = new ApiSpellAdapter(apiSpell);
        try {
            adapter.loadConfiguration();
        } catch (RuntimeException e) {
            Alkatraz.logSevere("Failed to load API spell '" + adapter.getId()
                    + "': " + e.getMessage());
            unregisterIfListener(adapter);
            return;
        }
        if (!validateSpellCode(adapter, maps.allSpellsByID.values())) {
            unregisterIfListener(adapter);
            return;
        }
        if (rejectDuplicateId(adapter.getId(), maps.allSpellsByID)) {
            unregisterIfListener(adapter);
            return;
        }
        String id = adapter.getId().toLowerCase(java.util.Locale.ROOT);
        // Build all affected maps first, then swap them together so concurrent readers
        // cannot observe the spell in one lookup map but not another.
        Map<String, Spell> byId = new HashMap<>(maps.allSpellsByID);
        byId.put(id, adapter);
        Map<String, Spell> byCode = new HashMap<>(maps.allSpellsByCode);
        if (adapter.getCode() != null && !adapter.getCode().trim().isEmpty()) {
            byCode.put(adapter.getCode().trim().toUpperCase(java.util.Locale.ROOT), adapter);
        }
        maps = new SpellMaps(maps.allSpells, Collections.unmodifiableMap(byId),
                Collections.unmodifiableMap(byCode));
        REGISTERED_API_SPELLS.add(apiSpell);
        Alkatraz.logHigh("Registered API spell: " + adapter.getId());
    }


    /** Returns true (after logging severe) when id is already taken in byId. */
    private static boolean rejectDuplicateId(String id, Map<String, Spell> byId) {
        if (id == null) return false;
        Spell existing = byId.get(id.toLowerCase(java.util.Locale.ROOT));
        if (existing == null) return false;
        Alkatraz.logSevere("Duplicate spell id '" + id + "': already registered as '"
                + existing.getId() + "'; rejecting duplicate.");
        return true;
    }

    static boolean validateSpellCode(Spell spell, java.util.Collection<Spell> existingSpells) {
        String code = spell.getCode();
        if (code == null || code.trim().isEmpty()) {
            Alkatraz.logWarning("Spell '" + spell.getId() + "' has no click code and cannot be cast by click sequence.");
            return true;
        }
        String normalized = code.trim().toUpperCase(java.util.Locale.ROOT);
        if (normalized.length() != 5 || !normalized.matches("[RLS]+")) {
            Alkatraz.logSevere("Spell '" + spell.getId() + "' has invalid click code '" + code + "' (expected 5 R/L/S chars).");
            return false;
        }
        boolean collision = false;
        for (Spell existing : existingSpells) {
            if (existing == spell) continue;
            String other = existing.getCode();
            if (other == null || other.trim().isEmpty()) continue;
            String otherNormalized = other.trim().toUpperCase(java.util.Locale.ROOT);
            if (otherNormalized.equals(normalized)) {
                Alkatraz.logSevere("Spell code collision: '" + spell.getId() + "' shares click code " + code
                        + " with '" + existing.getId() + "'.");
                collision = true;
            } else if (otherNormalized.startsWith(normalized) || normalized.startsWith(otherNormalized)) {
                Alkatraz.logSevere("Spell code prefix conflict: '" + spell.getId() + "' code " + code
                        + " is a prefix of '" + existing.getId() + "' code " + other + ".");
                collision = true;
            }
        }
        return !collision;
    }
    /**
     * Adds a single spell to the supplied accumulator maps (used by reload() to
     * build a complete replacement set before swapping the volatile fields).
     */
    private static boolean registerSpell(Spell spell,
            Map<Class<?>, Spell> spells,
            Map<String, Spell> byId,
            Map<String, Spell> byCode,
            String expectedId) {
        try {
            spell.loadConfiguration();
        } catch (RuntimeException e) {
            // One bad spell (e.g. a bad element in YAML) must not abort the whole
            // reload half-way through; skip it and keep the rest of the new set.
            Alkatraz.logSevere("Failed to load spell '" + (spell.getId() != null ? spell.getId() : spell.getType())
                    + "' during reload, skipping it: " + e.getMessage());
            unregisterIfListener(spell);
            return false;
        }
        if (idMismatch(spell, expectedId)) return false;
        if (!validateSpellCode(spell, byId.values())) {
            unregisterIfListener(spell);
            return false;
        }
        if (rejectDuplicateId(spell.getId(), byId)) {
            unregisterIfListener(spell);
            return false;
        }
        spells.put(spell.getClass(), spell);
        byId.put(spell.getId().toLowerCase(java.util.Locale.ROOT), spell);
        if (spell.getCode() != null && !spell.getCode().trim().isEmpty()) {
            byCode.put(spell.getCode().trim().toUpperCase(java.util.Locale.ROOT), spell);
        }
        return true;
    }

    /**
     * Registers an API spell into the supplied accumulator maps (reload variant).
     */
    private static void registerApiSpell(me.nagasonic.alkatraz.api.spells.Spell apiSpell,
            Map<Class<?>, Spell> spells,
            Map<String, Spell> byId,
            Map<String, Spell> byCode) {
        ApiSpellAdapter adapter = new ApiSpellAdapter(apiSpell);
        try {
            adapter.loadConfiguration();
        } catch (RuntimeException e) {
            Alkatraz.logSevere("Failed to load API spell '" + adapter.getId()
                    + "' during reload, skipping it: " + e.getMessage());
            unregisterIfListener(adapter);
            return;
        }
        if (!validateSpellCode(adapter, byId.values())) {
            unregisterIfListener(adapter);
            return;
        }
        if (rejectDuplicateId(adapter.getId(), byId)) {
            unregisterIfListener(adapter);
            return;
        }
        String id = adapter.getId().toLowerCase(java.util.Locale.ROOT);
        byId.put(id, adapter);
        if (adapter.getCode() != null && !adapter.getCode().trim().isEmpty()) {
            byCode.put(adapter.getCode().trim().toUpperCase(java.util.Locale.ROOT), adapter);
        }
        Alkatraz.logHigh("Registered API spell: " + adapter.getId());
    }

    public static synchronized void reload() {
        // Cancel every in-flight cast on its current (old) spell object first, so a
        // pending completion task cannot fire a payload from a spell instance that
        // is about to be replaced.
        for (org.bukkit.entity.Player p : org.bukkit.Bukkit.getOnlinePlayers()) {
            me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile mp =
                    me.nagasonic.alkatraz.playerdata.profiles.ProfileManager.getProfile(p, me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile.class);
            if (mp == null || !mp.isCasting()) continue;
            Spell casting = mp.getCastingSpell();
            if (casting != null) {
                try { casting.cancelCastByPlayer(p); } catch (Exception ignored) { }
            }
        }

        java.util.List<me.nagasonic.alkatraz.api.spells.Spell> apiSpells =
                new java.util.ArrayList<>(REGISTERED_API_SPELLS);
        SpellMaps oldMaps = maps;

        // Build the complete replacement maps first, so readers never observe a
        // half-populated registry during reload. Per-spell load failures are
        // logged and skipped inside registerSpell, so the old set stays live
        // until the new set is ready to swap in.
        Map<Class<?>, Spell> newAllSpells = new HashMap<>();
        Map<String, Spell> newById = new HashMap<>();
        Map<String, Spell> newByCode = new HashMap<>();

        int newCount = 0;
        for (String id : SPELL_IDS) {
            java.util.function.Supplier<Spell> factory = SPELL_FACTORY.get(id);
            if (factory == null) {
                Alkatraz.logWarning("SpellRegistry: '" + id
                        + "' is in SPELL_IDS with no factory entry and was not registered.");
                continue;
            }
            org.bukkit.configuration.file.YamlConfiguration spellConfig =
                    me.nagasonic.alkatraz.config.ConfigManager.getConfig("spells/" + id + ".yml").get();
            if (!spellConfig.getBoolean("enabled")) continue;
            Spell spell;
            try {
                spell = factory.get();
            } catch (RuntimeException e) {
                Alkatraz.logSevere("Failed to construct spell '" + id + "' during reload, skipping it: " + e.getMessage());
                continue;
            }
            if (registerSpell(spell, newAllSpells, newById, newByCode, id)) {
                newCount++;
            }
        }
        for (me.nagasonic.alkatraz.api.spells.Spell apiSpell : apiSpells) {
            registerApiSpell(apiSpell, newAllSpells, newById, newByCode);
        }

        // The new set built: only now tear down the outgoing spell instances, so
        // detached upkeep loops (Stealth, ...) stop and their listeners go away.
        for (Spell old : new java.util.ArrayList<>(oldMaps.allSpellsByID.values())) {
            try { old.cancelTasks(); } catch (Exception ignored) { }
            unregisterIfListener(old);
        }

        // Drop stale mastery boss bars before replacing spell instances so the
        // old bars (and their cancel tasks) cannot outlive the spells that
        // created them.
        for (org.bukkit.entity.Player p : org.bukkit.Bukkit.getOnlinePlayers()) {
            me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile mp =
                    me.nagasonic.alkatraz.playerdata.profiles.ProfileManager.getProfile(p, me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile.class);
            if (mp == null) continue;
            for (org.bukkit.boss.BossBar bar : new java.util.ArrayList<>(mp.getMasteryBars().values())) {
                try { bar.removeAll(); } catch (Exception ignored) { }
            }
            for (int taskId : mp.getMasteryBarTaskIds().values()) {
                try { org.bukkit.Bukkit.getScheduler().cancelTask(taskId); } catch (Exception ignored) { }
            }
            mp.getMasteryBars().clear();
            mp.getMasteryBarTaskIds().clear();
            mp.clearAllSpellModifiers();
        }

        REGISTERED_API_SPELLS.clear();
        registeredCount.set(newCount);
        maps = new SpellMaps(Collections.unmodifiableMap(newAllSpells),
                Collections.unmodifiableMap(newById),
                Collections.unmodifiableMap(newByCode));
        REGISTERED_API_SPELLS.addAll(apiSpells);
        // Modifiers were cleared above: re-apply each player's effective option
        // selection against the new registry, once for all spells.
        me.nagasonic.alkatraz.spells.configuration.SpellOptionLoader
                .applyDefaultImpacts(org.bukkit.Bukkit.getOnlinePlayers());
        Alkatraz.logInfo("Registered " + registeredCount.get() + " spells.");
    }
}
