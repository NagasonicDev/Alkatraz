package me.nagasonic.alkatraz.playerdata.profiles.implementation;

import me.nagasonic.alkatraz.playerdata.SpellHotbarManager;
import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.api.playerdata.Profile;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.config.FocusConfig;
import me.nagasonic.alkatraz.progression.AffinityCurveMigrationNotice;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.util.StatUtils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.boss.BossBar;
import org.bukkit.inventory.ItemStack;

import java.util.*;

public class MagicProfile extends Profile {

    private static final String PROGRESSION_CONFIG = "progression.yml";
    private static final String MANA_REGEN_PERCENT_PATH = "mana.regeneration_percent";

    private transient List<SpellModifier> spellModifiers = new ArrayList<>();
    private transient Map<SpellModifier, String> spellModifierTypes = new HashMap<>();
    private transient Spell castingSpell;
    private transient ItemStack castingWand;
    private transient int currentCircleTaskId = -1;
    private transient int completionTaskId = -1;

    {
        // Core stats
        intStat("circleLevel", 0);
        intStat("equipmentMaxCircle", 0);
        intStat("statPoints", 0);
        intStat("resetTokens", 0);

        // Element points
        intStat("firePoints", 0);
        intStat("waterPoints", 0);
        intStat("airPoints", 0);
        intStat("earthPoints", 0);
        intStat("lightPoints", 0);
        intStat("darkPoints", 0);

        // Mana stats
        doubleStat("maxMana", 100);
        doubleStat("mana", 100);
        doubleStat("manaRegeneration", 1);

        // Focus stats
        doubleStat("focus", 100);
        doubleStat("maxFocus", 100);

        doubleStat("experience", 0);
        doubleStat("arcaneKnowledge", 0);
        intStat("researchPoints", 0);

        // Magic affinity/resistance
        doubleStat("magicAffinity", 0);
        doubleStat("magicResistance", 0);

        // Element affinity
        doubleStat("fireAffinity", 0);
        doubleStat("airAffinity", 0);
        doubleStat("waterAffinity", 0);
        doubleStat("earthAffinity", 0);
        doubleStat("lightAffinity", 0);
        doubleStat("darkAffinity", 0);

        // Element resistance
        doubleStat("fireResistance", 0);
        doubleStat("airResistance", 0);
        doubleStat("waterResistance", 0);
        doubleStat("earthResistance", 0);
        doubleStat("lightResistance", 0);
        doubleStat("darkResistance", 0);

        // Last-applied equipment contribution per affinity/resistance stat.
        // EquipmentStatService subtracts these before re-applying, so research
        // rewards written straight onto the stat are preserved instead of being
        // overwritten on every 20-tick reconcile.
        doubleStat("equipSyncMagicAffinity", 0);
        doubleStat("equipSyncMagicResistance", 0);
        doubleStat("equipSyncFireAffinity", 0);
        doubleStat("equipSyncWaterAffinity", 0);
        doubleStat("equipSyncEarthAffinity", 0);
        doubleStat("equipSyncAirAffinity", 0);
        doubleStat("equipSyncLightAffinity", 0);
        doubleStat("equipSyncDarkAffinity", 0);
        doubleStat("equipSyncFireResistance", 0);
        doubleStat("equipSyncWaterResistance", 0);
        doubleStat("equipSyncEarthResistance", 0);
        doubleStat("equipSyncAirResistance", 0);
        doubleStat("equipSyncLightResistance", 0);
        doubleStat("equipSyncDarkResistance", 0);
        // Same reconciliation for the circle-derived max mana / regen. -1 means
        // "not recorded yet": the first sync records the total without touching it,
        // so research already written onto these stats is not wiped.
        doubleStat("equipSyncMaxMana", -1);
        doubleStat("equipSyncManaRegeneration", -1);

        // Cast time multiplier (default 1.0 = no change)
        doubleStat("castTimeMultiplier", 1.0);
        doubleStat("spellPower", 0.0);

        // Booleans
        boolStat("casting", false);
        boolStat("stealth", false);
        boolStat("canCast", true);
        boolStat("starterSpellGranted", false);
        // Tutorial completion flag read by FirstJoinTutorial on every join. Must be
        // declared here: Profile.getBool throws for an unregistered stat, and
        // ProfilePersistence only registers what it reads back, so a profile with no
        // saved copy of this key would throw on every join.
        boolStat("tutorialSeen", false);
        // One-time notice flag for the affinity curve change. Must be declared here:
        // Profile.getBool throws for an unregistered stat, and ProfilePersistence only
        // registers what it reads back, so a profile with no saved copy of this key
        // would throw on every join.
        boolStat(AffinityCurveMigrationNotice.SEEN_FLAG, false);

        // Strings
        stringStat("disguise");
        stringStat("castMode", "code");

        // String sets for spell data
        stringSetStat("discoveredSpells");  // Stores spell types that player has discovered
        stringSetStat("unlockedRecipes");   // Stores recipe keys that player has unlocked
        stringSetStat("spellOptions");      // Stores spell option selections (format: "optionId:valueId")
        stringSetStat("spellTags");         // Stores active spell tags
        stringSetStat("researchProgress");  // Adapter storage for configurable research requirements
        stringSetStat("researchStarted");
        stringSetStat("researchCompleted");
        stringSetStat("researchObjectiveProgress");
        stringSetStat("researchRewardsApplied");
        stringSetStat("researchRewardVersions");
        stringSetStat("hotbarSpells"); // Format: "slotIndex:spellId"
        stringSetStat("warpPoints");   // Stores warp points (format: "slot:world:x:y:z:yaw:pitch")

        // Note: Spell masteries are stored as dynamic int stats (see getSpellMastery/setSpellMastery)
    }

    public MagicProfile(UUID owner) {
        super(owner);
        // Initialize record-based approach
        this.spellModifiers = new ArrayList<>();
        this.spellModifierTypes = new HashMap<>();
        // Mana regen is started by ProfileManager once the profile is cached for an online player
        // Map-based approach initialized inline above
    }

    // ============================================
    // Warp Points
    // ============================================

    /**
     * A single stored warp destination, persisted as the string
     * "slot:world:x:y:z:yaw:pitch".
     */
    public record WarpPoint(int slot, String world, double x, double y, double z, float yaw, float pitch) {

        public static String serialize(WarpPoint p) {
            return p.slot + "|" + p.world + "|" + p.x + "|" + p.y + "|" + p.z + "|" + p.yaw + "|" + p.pitch;
        }

        public static WarpPoint parse(String s) {
            String[] parts = s.contains("|") ? s.split("\\|", -1) : s.split(":", -1);
            return new WarpPoint(
                    Integer.parseInt(parts[0].trim()),
                    parts[1].trim(),
                    Double.parseDouble(parts[2].trim()),
                    Double.parseDouble(parts[3].trim()),
                    Double.parseDouble(parts[4].trim()),
                    Float.parseFloat(parts[5].trim()),
                    Float.parseFloat(parts[6].trim()));
        }

        public Location toLocation() {
            World worldObj = Bukkit.getWorld(world);
            if (worldObj == null) return null;
            return new Location(worldObj, x, y, z, yaw, pitch);
        }
    }

    public Map<Integer, WarpPoint> getWarpPoints() {
        Map<Integer, WarpPoint> result = new LinkedHashMap<>();
        for (String s : getStringSet("warpPoints")) {
            try {
                WarpPoint p = WarpPoint.parse(s);
                result.put(p.slot(), p);
            } catch (RuntimeException ignored) {
            }
        }
        return result;
    }

    public void setWarpPoint(WarpPoint point) {
        Set<String> entries = new HashSet<>();
        for (String s : getStringSet("warpPoints")) {
            if (!sameSlot(s, point.slot())) entries.add(s);
        }
        entries.add(WarpPoint.serialize(point));
        setStringSet("warpPoints", entries);
    }

    public void removeWarpPoint(int slot) {
        Set<String> entries = new HashSet<>();
        for (String s : getStringSet("warpPoints")) {
            if (!sameSlot(s, slot)) entries.add(s);
        }
        setStringSet("warpPoints", entries);
    }

    private static boolean sameSlot(String s, int slot) {
        try {
            return WarpPoint.parse(s).slot() == slot;
        } catch (RuntimeException e) {
            // Leave unparseable entries untouched rather than deleting them.
            return false;
        }
    }

    // ============================================
    // Core Stats Getters/Setters
    // ============================================

    public int getCircleLevel() { return getInt("circleLevel"); }
    public void setCircleLevel(int value) { setInt("circleLevel", value); }

    public int getEquipmentMaxCircle() { return getInt("equipmentMaxCircle"); }
    public void setEquipmentMaxCircle(int value) { setInt("equipmentMaxCircle", value); }

    public int getStatPoints() { return getInt("statPoints"); }
    public void setStatPoints(int value) { setInt("statPoints", value); }

    public int getResetTokens() { return getInt("resetTokens"); }
    public void setResetTokens(int value) { setInt("resetTokens", value); }

    // ============================================
    // Element Points Getters/Setters
    // ============================================

    public int getFirePoints() { return getInt("firePoints"); }
    public void setFirePoints(int value) { setInt("firePoints", value); }

    public int getWaterPoints() { return getInt("waterPoints"); }
    public void setWaterPoints(int value) { setInt("waterPoints", value); }

    public int getAirPoints() { return getInt("airPoints"); }
    public void setAirPoints(int value) { setInt("airPoints", value); }

    public int getEarthPoints() { return getInt("earthPoints"); }
    public void setEarthPoints(int value) { setInt("earthPoints", value); }

    public int getLightPoints() { return getInt("lightPoints"); }
    public void setLightPoints(int value) { setInt("lightPoints", value); }

    public int getDarkPoints() { return getInt("darkPoints"); }
    public void setDarkPoints(int value) { setInt("darkPoints", value); }

    /**
     * Gets points invested in a specific element (matches old PlayerData.getPoints())
     */
    public int getPoints(Element element) {
        if (element == null || element == Element.NONE) return 0;

        return switch (element) {
            case FIRE -> getFirePoints();
            case WATER -> getWaterPoints();
            case AIR -> getAirPoints();
            case EARTH -> getEarthPoints();
            case LIGHT -> getLightPoints();
            case DARK -> getDarkPoints();
            default -> 0;
        };
    }

    // ============================================
    // Mana Stats Getters/Setters
    // ============================================

    public double getMaxMana() { return getDouble("maxMana"); }
    public void setMaxMana(double value) { setDouble("maxMana", Double.isFinite(value) && value > 0 ? value : 1.0); }

    public double getMana() { return getDouble("mana"); }
    public void setMana(double value) {
        double sanitized = Double.isFinite(value) ? Math.max(0, value) : 0;
        double max = getMaxMana();
        setDouble("mana", max > 0 ? Math.min(sanitized, max) : sanitized);
    }

    public double getManaRegeneration() { return getDouble("manaRegeneration"); }
    public void setManaRegeneration(double value) { setDouble("manaRegeneration", value); }

    // ============================================
    // Focus Stats Getters/Setters
    // ============================================

    public double getFocus() {
        return getDouble("focus");
    }

    public void setFocus(double value) {
        double sanitized = Double.isFinite(value) ? Math.max(0, value) : 0;
        double max = getMaxFocus();
        double cappedMax = Double.isFinite(max) ? Math.max(0, max) : 0;
        setDouble("focus", Math.min(sanitized, cappedMax));
    }

    public double getMaxFocus() {
        return getDouble("maxFocus");
    }

    public void setMaxFocus(double value) {
        double currentMax = getMaxFocus();
        double fallback = Double.isFinite(currentMax) ? currentMax : 100;
        double sanitized = !Double.isFinite(value) && Double.isNaN(value) ? fallback : value;
        double limit = FocusConfig.getMaxFocus();
        if (!Double.isFinite(limit) || limit < 0) limit = fallback;
        double capped = Math.max(0, Math.min(sanitized, limit));
        setDouble("maxFocus", capped);
        if (getFocus() > capped) {
            setDouble("focus", capped);
        }
    }

    // Transient mid-cast tracking (never persisted)

    public Spell getCastingSpell() {
        return castingSpell;
    }

    public void setCastingSpell(Spell spell) {
        this.castingSpell = spell;
    }

    public ItemStack getCastingWand() {
        return castingWand;
    }

    public void setCastingWand(ItemStack wand) {
        this.castingWand = wand;
    }

    public int getCurrentCircleTaskId() {
        return currentCircleTaskId;
    }

    public void setCurrentCircleTaskId(int taskId) {
        this.currentCircleTaskId = taskId;
    }

    public int getCompletionTaskId() {
        return completionTaskId;
    }

    public void setCompletionTaskId(int taskId) {
        this.completionTaskId = taskId;
    }

    public double getExperience() { return getDouble("experience"); }
    public void setExperience(double value) {
        setDouble("experience", value);
        setArcaneKnowledge(value);
    }

    public double getArcaneKnowledge() {
        double arcaneKnowledge = getDouble("arcaneKnowledge");
        double legacyExperience = isDouble("experience") ? getDouble("experience") : 0;
        double saneArcane = Double.isFinite(arcaneKnowledge) ? Math.max(0, arcaneKnowledge) : 0;
        double saneLegacy = Double.isFinite(legacyExperience) ? Math.max(0, legacyExperience) : 0;
        return Math.max(saneArcane, saneLegacy);
    }
    public void setArcaneKnowledge(double value) {
        double sanitized = Double.isFinite(value) ? Math.max(0, value) : 0;
        setDouble("arcaneKnowledge", sanitized);
        if (isDouble("experience")) {
            setDouble("experience", sanitized);
        }
    }

    public int getResearchPoints() { return getInt("researchPoints"); }
    public void setResearchPoints(int value) { setInt("researchPoints", value); }
    public void addResearchPoints(int amount) { setResearchPoints(Math.max(0, getResearchPoints() + amount)); }

    // ============================================
    // Magic Affinity/Resistance Getters/Setters
    // ============================================

    public double getMagicAffinity() { return getDouble("magicAffinity"); }
    public void setMagicAffinity(double value) { setDouble("magicAffinity", value); }

    public double getMagicResistance() { return getDouble("magicResistance"); }
    public void setMagicResistance(double value) { setDouble("magicResistance", value); }

    // ============================================
    // Element Affinity Getters/Setters
    // ============================================

    public double getFireAffinity() { return getDouble("fireAffinity"); }
    public void setFireAffinity(double value) { setDouble("fireAffinity", value); }

    public double getAirAffinity() { return getDouble("airAffinity"); }
    public void setAirAffinity(double value) { setDouble("airAffinity", value); }

    public double getWaterAffinity() { return getDouble("waterAffinity"); }
    public void setWaterAffinity(double value) { setDouble("waterAffinity", value); }

    public double getEarthAffinity() { return getDouble("earthAffinity"); }
    public void setEarthAffinity(double value) { setDouble("earthAffinity", value); }

    public double getLightAffinity() { return getDouble("lightAffinity"); }
    public void setLightAffinity(double value) { setDouble("lightAffinity", value); }

    public double getDarkAffinity() { return getDouble("darkAffinity"); }
    public void setDarkAffinity(double value) { setDouble("darkAffinity", value); }

    // ============================================
    // Element Resistance Getters/Setters
    // ============================================

    public double getFireResistance() { return getDouble("fireResistance"); }
    public void setFireResistance(double value) { setDouble("fireResistance", value); }

    public double getAirResistance() { return getDouble("airResistance"); }
    public void setAirResistance(double value) { setDouble("airResistance", value); }

    public double getWaterResistance() { return getDouble("waterResistance"); }
    public void setWaterResistance(double value) { setDouble("waterResistance", value); }

    public double getEarthResistance() { return getDouble("earthResistance"); }
    public void setEarthResistance(double value) { setDouble("earthResistance", value); }

    public double getLightResistance() { return getDouble("lightResistance"); }
    public void setLightResistance(double value) { setDouble("lightResistance", value); }

    public double getDarkResistance() { return getDouble("darkResistance"); }
    public void setDarkResistance(double value) { setDouble("darkResistance", value); }

    // ============================================
    // Equipment Sync Affinity/Resistance Getters/Setters
    // ============================================

    public double getEquipSyncMagicAffinity() { return getDouble("equipSyncMagicAffinity"); }
    public void setEquipSyncMagicAffinity(double v) { setDouble("equipSyncMagicAffinity", v); }
    public double getEquipSyncMagicResistance() { return getDouble("equipSyncMagicResistance"); }
    public void setEquipSyncMagicResistance(double v) { setDouble("equipSyncMagicResistance", v); }
    public double getEquipSyncFireAffinity() { return getDouble("equipSyncFireAffinity"); }
    public void setEquipSyncFireAffinity(double v) { setDouble("equipSyncFireAffinity", v); }
    public double getEquipSyncWaterAffinity() { return getDouble("equipSyncWaterAffinity"); }
    public void setEquipSyncWaterAffinity(double v) { setDouble("equipSyncWaterAffinity", v); }
    public double getEquipSyncEarthAffinity() { return getDouble("equipSyncEarthAffinity"); }
    public void setEquipSyncEarthAffinity(double v) { setDouble("equipSyncEarthAffinity", v); }
    public double getEquipSyncAirAffinity() { return getDouble("equipSyncAirAffinity"); }
    public void setEquipSyncAirAffinity(double v) { setDouble("equipSyncAirAffinity", v); }
    public double getEquipSyncLightAffinity() { return getDouble("equipSyncLightAffinity"); }
    public void setEquipSyncLightAffinity(double v) { setDouble("equipSyncLightAffinity", v); }
    public double getEquipSyncDarkAffinity() { return getDouble("equipSyncDarkAffinity"); }
    public void setEquipSyncDarkAffinity(double v) { setDouble("equipSyncDarkAffinity", v); }
    public double getEquipSyncFireResistance() { return getDouble("equipSyncFireResistance"); }
    public void setEquipSyncFireResistance(double v) { setDouble("equipSyncFireResistance", v); }
    public double getEquipSyncWaterResistance() { return getDouble("equipSyncWaterResistance"); }
    public void setEquipSyncWaterResistance(double v) { setDouble("equipSyncWaterResistance", v); }
    public double getEquipSyncEarthResistance() { return getDouble("equipSyncEarthResistance"); }
    public void setEquipSyncEarthResistance(double v) { setDouble("equipSyncEarthResistance", v); }
    public double getEquipSyncAirResistance() { return getDouble("equipSyncAirResistance"); }
    public void setEquipSyncAirResistance(double v) { setDouble("equipSyncAirResistance", v); }
    public double getEquipSyncLightResistance() { return getDouble("equipSyncLightResistance"); }
    public void setEquipSyncLightResistance(double v) { setDouble("equipSyncLightResistance", v); }
    public double getEquipSyncDarkResistance() { return getDouble("equipSyncDarkResistance"); }
    public void setEquipSyncDarkResistance(double v) { setDouble("equipSyncDarkResistance", v); }
    public double getEquipSyncMaxMana() { return getDouble("equipSyncMaxMana"); }
    public void setEquipSyncMaxMana(double v) { setDouble("equipSyncMaxMana", v); }
    public double getEquipSyncManaRegeneration() { return getDouble("equipSyncManaRegeneration"); }
    public void setEquipSyncManaRegeneration(double v) { setDouble("equipSyncManaRegeneration", v); }

    public double getCastTimeMultiplier() { return getDouble("castTimeMultiplier"); }
    public void setCastTimeMultiplier(double value) { setDouble("castTimeMultiplier", value); }

    public double getSpellPower() { return getDouble("spellPower"); }
    public void setSpellPower(double value) { setDouble("spellPower", value); }

    // ============================================
    // String Stat Getters/Setters
    // ============================================

    public String getDisguise() { return getString("disguise"); }
    public void setDisguise(String value) { setString("disguise", value); }

    public String getCastMode() { return getString("castMode"); }
    public void setCastMode(String value) {
        if (value.equals("code") || value.equals("hotbar")) {
            setString("castMode", value);
        }
    }

    /**
     * Gets affinity for a specific element (matches old PlayerData.getAffinity())
     */
    public double getAffinity(Element element) {
        if (element == null || element == Element.NONE) return getMagicAffinity();

        return switch (element) {
            case FIRE -> getFireAffinity();
            case WATER -> getWaterAffinity();
            case AIR -> getAirAffinity();
            case EARTH -> getEarthAffinity();
            case LIGHT -> getLightAffinity();
            case DARK -> getDarkAffinity();
            default -> getMagicAffinity();
        };
    }

    /**
     * Gets resistance for a specific element (matches old PlayerData.getResistance())
     */
    public double getResistance(Element element) {
        if (element == null || element == Element.NONE) return getMagicResistance();

        return switch (element) {
            case FIRE -> getFireResistance();
            case WATER -> getWaterResistance();
            case AIR -> getAirResistance();
            case EARTH -> getEarthResistance();
            case LIGHT -> getLightResistance();
            case DARK -> getDarkResistance();
            default -> getMagicResistance();
        };
    }

    // ============================================
    // Boolean Stats Getters/Setters
    // ============================================

    public boolean isStarterSpellGranted() { return getBool("starterSpellGranted"); }
    public void setStarterSpellGranted(boolean value) { setBool("starterSpellGranted", value); }
    public boolean canCast() { return getBool("canCast"); }
    public void setCanCast(boolean value) { setBool("canCast", value); }

    public boolean isCasting() { return getBool("casting"); }
    public void setCasting(boolean value) { setBool("casting", value); }

    public boolean isStealth() { return getBool("stealth"); }
    public void setStealth(boolean value) { setBool("stealth", value); }

    // ============================================
    // Spell Discovery Management (replaces PlayerData.discoveredSpells)
    // ============================================

    /**
     * Checks if player has discovered a spell (matches old PlayerData.hasDiscovered())
     */
    public boolean hasDiscoveredSpell(Spell spell) {
        Collection<String> discovered = getStringSet("discoveredSpells");
        String idKey = spell.getId().toLowerCase(java.util.Locale.ROOT);
        return discovered.contains(idKey) || discovered.contains(spell.getType().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * Marks a spell as discovered (matches old PlayerData.setDiscovered())
     */
    public void setDiscoveredSpell(Spell spell, boolean discovered) {
        String idKey = spell.getId().toLowerCase(java.util.Locale.ROOT);
        String typeKey = spell.getType().toLowerCase(java.util.Locale.ROOT);
        if (discovered) {
            addToStringSet("discoveredSpells", idKey);
            addToStringSet("discoveredSpells", typeKey);
        } else {
            removeFromStringSet("discoveredSpells", idKey);
            removeFromStringSet("discoveredSpells", typeKey);
        }
    }

    /**
     * Gets all discovered spell types
     */
    public Collection<String> getAllDiscoveredSpellTypes() {
        return new HashSet<>(getStringSet("discoveredSpells"));
    }

    // ============================================
    // Recipe Unlock Management
    // ============================================

    public boolean hasUnlockedRecipe(String recipeKey) {
        return recipeKey != null && getStringSet("unlockedRecipes").contains(recipeKey.toLowerCase());
    }

    public void setRecipeUnlocked(String recipeKey, boolean unlocked) {
        if (recipeKey == null || recipeKey.isBlank()) return;
        String key = recipeKey.toLowerCase();
        if (unlocked) {
            addToStringSet("unlockedRecipes", key);
        } else {
            removeFromStringSet("unlockedRecipes", key);
        }
    }

    public Collection<String> getAllUnlockedRecipes() {
        return new HashSet<>(getStringSet("unlockedRecipes"));
    }

    public boolean hasResearch(String researchId) {
        return hasCompletedResearch(researchId);
    }

    public void setResearch(String researchId, boolean completed) {
        setResearchCompleted(researchId, completed);
    }

    public boolean hasStartedResearch(String researchId) {
        return researchId != null && getStringSet("researchStarted").contains(researchId.toLowerCase());
    }

    public boolean hasCompletedResearch(String researchId) {
        if (researchId == null) return false;
        String key = researchId.toLowerCase();
        return getStringSet("researchCompleted").contains(key) || getStringSet("researchProgress").contains(key);
    }

    public Collection<String> getCompletedResearchIds() {
        Set<String> completed = new HashSet<>();
        completed.addAll(getStringSet("researchCompleted"));
        completed.addAll(getStringSet("researchProgress"));
        return completed;
    }

    public void setResearchStarted(String researchId, boolean started) {
        if (researchId == null || researchId.isBlank()) return;
        String key = researchId.toLowerCase();
        if (started && !hasCompletedResearch(key)) {
            addToStringSet("researchStarted", key);
        } else {
            removeFromStringSet("researchStarted", key);
        }
    }

    public void setResearchCompleted(String researchId, boolean completed) {
        if (researchId == null || researchId.isBlank()) return;
        String key = researchId.toLowerCase();
        if (completed) {
            addToStringSet("researchCompleted", key);
            addToStringSet("researchProgress", key);
            removeFromStringSet("researchStarted", key);
        } else {
            removeFromStringSet("researchCompleted", key);
            removeFromStringSet("researchProgress", key);
        }
    }

    public int getResearchObjectiveProgress(String researchId, String objectiveId) {
        String prefix = researchProgressPrefix(researchId, objectiveId);
        for (String entry : getStringSet("researchObjectiveProgress")) {
            if (entry.startsWith(prefix)) {
                try {
                    return Integer.parseInt(entry.substring(prefix.length()));
                } catch (NumberFormatException ignored) {
                    return 0;
                }
            }
        }
        return 0;
    }

    public void setResearchObjectiveProgress(String researchId, String objectiveId, int progress) {
        if (researchId == null || objectiveId == null) return;
        String prefix = researchProgressPrefix(researchId, objectiveId);
        removeIfFromStringSet("researchObjectiveProgress", entry -> entry.startsWith(prefix));
        addToStringSet("researchObjectiveProgress", prefix + Math.max(0, progress));
    }

    public int addResearchObjectiveProgress(String researchId, String objectiveId, int amount, int max) {
        int next = Math.min(max, getResearchObjectiveProgress(researchId, objectiveId) + Math.max(0, amount));
        setResearchObjectiveProgress(researchId, objectiveId, next);
        return next;
    }

    public boolean hasAppliedResearchRewards(String researchId) {
        return researchId != null && getStringSet("researchRewardsApplied").contains(researchId.toLowerCase());
    }

    public void setResearchRewardsApplied(String researchId, boolean applied) {
        if (researchId == null || researchId.isBlank()) return;
        String key = researchId.toLowerCase();
        if (applied) {
            addToStringSet("researchRewardsApplied", key);
        } else {
            removeFromStringSet("researchRewardsApplied", key);
        }
    }

    public String getResearchRewardVersion(String researchId) {
        if (researchId == null) return null;
        String prefix = researchId.toLowerCase() + "=";
        for (String entry : getStringSet("researchRewardVersions")) {
            if (entry.startsWith(prefix)) {
                return entry.substring(prefix.length());
            }
        }
        return null;
    }

    public void setResearchRewardVersion(String researchId, String version) {
        if (researchId == null || researchId.isBlank() || version == null) return;
        String prefix = researchId.toLowerCase() + "=";
        String entry = prefix + version;
        removeIfFromStringSet("researchRewardVersions", e -> e.startsWith(prefix));
        addToStringSet("researchRewardVersions", entry);
    }

    public boolean addMagicStat(String stat, double amount, String operation) {
        if (stat == null || stat.isBlank()) return false;
        String mode = operation == null ? "add" : operation.toLowerCase();
        if ("focus".equals(stat)) {
            setFocus(applyRewardOperation(getFocus(), amount, mode));
            return true;
        }
        if ("maxFocus".equals(stat)) {
            setMaxFocus(applyRewardOperation(getMaxFocus(), amount, mode));
            return true;
        }
        if ("arcaneKnowledge".equals(stat) || "experience".equals(stat)) {
            setArcaneKnowledge(applyRewardOperation(getArcaneKnowledge(), amount, mode));
            return true;
        }
        if ("maxMana".equals(stat)) {
            setMaxMana(applyRewardOperation(getMaxMana(), amount, mode));
            return true;
        }
        if (isInt(stat)) {
            int value = getInt(stat);
            setInt(stat, (int) Math.round(applyRewardOperation(value, amount, mode)));
            return true;
        }
        if (isDouble(stat)) {
            setDouble(stat, applyRewardOperation(getDouble(stat), amount, mode));
            return true;
        }
        if (isFloat(stat)) {
            setFloat(stat, (float) applyRewardOperation(getFloat(stat), amount, mode));
            return true;
        }
        if (isLong(stat)) {
            setLong(stat, Math.round(applyRewardOperation(getLong(stat), amount, mode)));
            return true;
        }
        return false;
    }

    private String researchProgressPrefix(String researchId, String objectiveId) {
        return researchId.toLowerCase() + ":" + objectiveId.toLowerCase() + "=";
    }

    private double applyRewardOperation(double current, double amount, String operation) {
        return switch (operation) {
            case "set" -> amount;
            case "multiply" -> current * amount;
            default -> current + amount;
        };
    }

    // ============================================
    // Spell Cooldown Management
    // ============================================

    public Long getCooldown(Spell spell) {
        String id = spell.getId() + "_cooldown";
        if (longs.containsKey(id)) { return getLong(id); }
        return null;
    }

    public void setCooldown(Spell spell, Long cooldown) {
        if (spell == null) return;
        setCooldown(spell.getId(), cooldown);
    }

    /** String-id form of {@link #setCooldown(Spell, Long)}; {@code null} clears the cooldown. */
    public void setCooldown(String spellId, Long cooldown) {
        if (spellId == null) return;
        String id = spellId + "_cooldown";
        if (cooldown == null) {
            longs.remove(id);
            allStatNames.remove(id);
            return;
        }
        if (!longs.containsKey(id)) {
            longStat(id, cooldown.longValue());
        } else {
            setLong(id, cooldown.longValue());
        }
    }


    // ============================================
    // Spell Mastery Management
    // ============================================

    /**
     * Gets the mastery level for a spell (matches old PlayerData.getSpellMastery())
     * Returns 0 if spell mastery not set.
     */
    public int getSpellMastery(Spell spell) {
        String key = "mastery_" + spell.getId();
        try {
            if (isInt(key)) {
                return getInt(key);
            }
        } catch (IllegalArgumentException e) {
            // Stat doesn't exist yet
        }
        return 0;
    }

    /**
     * Sets the mastery level for a spell (matches old PlayerData.setSpellMastery())
     */
    public void setSpellMastery(Spell spell, int mastery) {
        if (spell == null) return;
        setSpellMastery(spell.getId(), mastery);
    }

    /** String-id form of {@link #setSpellMastery(Spell, int)}; creates the stat lazily. */
    public void setSpellMastery(String spellId, int mastery) {
        if (spellId == null) return;
        String key = "mastery_" + spellId;
        // Dynamically create the stat if it doesn't exist
        if (!isInt(key)) {
            intStat(key, mastery);
        } else {
            setInt(key, mastery);
        }
    }

    // ============================================
    // Spell Option Management (persisted)
    // ============================================

    /**
     * Sets the selected value for a spell option
     */
    public void setSpellOption(String optionId, String valueId) {
        removeIfFromStringSet("spellOptions", s -> s.startsWith(optionId + ":"));
        addToStringSet("spellOptions", optionId + ":" + valueId);
    }

    /**
     * Gets the selected value ID for a spell option
     */
    public String getSpellOption(String optionId) {
        String prefix = optionId + ":";
        for (String entry : getStringSet("spellOptions")) {
            if (entry.startsWith(prefix)) {
                return entry.substring(prefix.length());
            }
        }
        return null;
    }

    /**
     * Sets a spell modifier using the SpellModifier record
     */
    public void setSpellModifier(SpellModifier mod) {
        setSpellModifier(mod.spell(), mod.id(), mod);
    }

    /**
     * Sets a spell modifier for a specific spell and id
     */
    public void setSpellModifier(Spell spell, String id, SpellModifier modifier) {
        spellModifiers.removeIf(s -> s.id().equals(id) && s.spell().equals(spell));
        spellModifiers.add(modifier);
    }

    /**
     * Sets the type of a spell modifier
     */
    public void setSpellModifierType(SpellModifier mod, String type) {
        spellModifierTypes.put(mod, type);
    }

    /**
     * Gets a spell modifier by spell and id
     */
    public List<SpellModifier> getSpellModifiers(Spell spell, String id) {
        String combinedId = spell.getId() + "_" + id;
        List<SpellModifier> mods = new ArrayList<>();
        for (SpellModifier mod : spellModifiers) {
            if (Objects.equals(mod.getCombinedId(), combinedId)) {
                mods.add(mod);
            }
        }
        return mods;
    }

    /**
     * Gets the type string for a spell modifier
     */
    public String getSpellModifierType(SpellModifier mod) {
        return spellModifierTypes.get(mod);
    }

    /**
     * Removes a spell modifier
     */
    public void removeSpellModifier(SpellModifier modifier) {
        spellModifiers.remove(modifier);
        spellModifierTypes.remove(modifier);
    }

    /**
     * Checks if a spell modifier exists
     */
    public boolean hasSpellModifier(Spell spell, String id) {
        String combinedId = spell.getId() + "_" + id;
        for (SpellModifier mod : spellModifiers) {
            if (Objects.equals(mod.getCombinedId(), combinedId)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Gets all spell modifiers
     */
    public List<SpellModifier> getAllSpellModifiers() {
        return new ArrayList<>(spellModifiers);
    }

    /**
     * Returns a sum of all values of spell modifiers
     */
    public double sumSpellModifiers(Spell spell, String id) {
        double sum = 0;
        for (SpellModifier mod : getSpellModifiers(spell, id)) {
            sum += mod.value();
        }
        return sum;
    }

    /**
     * Clears all spell modifiers (useful for recalculation on login)
     */
    public void clearAllSpellModifiers() {
        // Clear both approaches
        spellModifiers.clear();
        spellModifierTypes.clear();
    }

    // ============================================
    // Spell Tag Management (persisted)
    // ============================================

    private String spellTagsKey(Spell spell) {
        // No dot: a dotted key is written as a nested YAML section and loads back empty.
        return "spellTags_" + spell.getId();
    }

    private void ensureSpellTagsSet(Spell spell) {
        String key = spellTagsKey(spell);
        if (!isStringSet(key)) {
            stringSetStat(key);
        }
    }

    /**
     * Adds a spell tag
     */
    public void addSpellTag(Spell spell, String tag) {
        ensureSpellTagsSet(spell);
        addToStringSet(spellTagsKey(spell), tag);
    }

    /**
     * Removes a spell tag
     */
    public void removeSpellTag(Spell spell, String tag) {
        if (!isStringSet(spellTagsKey(spell))) return;
        removeFromStringSet(spellTagsKey(spell), tag);
    }

    /**
     * Checks if player has a spell tag
     */
    public boolean hasSpellTag(Spell spell, String tag) {
        if (!isStringSet(spellTagsKey(spell))) return false;
        return getStringSet(spellTagsKey(spell)).contains(tag);
    }

    /**
     * Gets all active spell tags
     */
    public Collection<String> getAllSpellTags(Spell spell) {
        if (!isStringSet(spellTagsKey(spell))) return Set.of();
        return new HashSet<>(getStringSet(spellTagsKey(spell)));
    }

    @Override
    public Profile getBlankProfile(UUID owner) {
        return new MagicProfile(owner);
    }

    // ============================================
    // SpellModifier Record
    // ============================================

    /**
     * Record for storing spell modifier data
     */
    public record SpellModifier(Spell spell, String id, double value) {

        /**
         * Gets a combined ID for this modifier (spell_id + modifier_id)
         */
        public String getCombinedId() {
            return spell.getId() + "_" + id;
        }
    }

    /**
     * Retained for callers that re-apply mana stats. Regeneration is driven by a
     * single shared task in
     * {@link me.nagasonic.alkatraz.playerdata.profiles.ProfileManager}, so there
     * is no per-profile task left to start.
     */
    public void addManaPerSecond(){
    }

    /**
     * Mana restored in one second for a pool of {@code maxMana} at
     * {@code percentPerSecond} percent. The rate lives in progression.yml, so a
     * pool of 10000 recovers 100/s at the default 1% instead of a flat few mana.
     */
    public static double manaRegenFor(double maxMana, double percentPerSecond) {
        if (!Double.isFinite(maxMana) || maxMana <= 0
                || !Double.isFinite(percentPerSecond) || percentPerSecond <= 0) return 0;
        return maxMana * percentPerSecond / 100.0;
    }

    /**
     * Applies one second of mana regeneration for this profile. Invoked once per
     * second by the shared regeneration task in
     * {@link me.nagasonic.alkatraz.playerdata.profiles.ProfileManager} for every
     * online player. The percentage of max mana is configurable; the persisted
     * stat remains a flat additive bonus from equipment.
     */
    public void regenMana(){
        Player player = Bukkit.getPlayer(getOwner());
        if (player == null || !player.isOnline()) {
            return;
        }
        if (getMana() >= getMaxMana()) return;
        double percent = ConfigManager.getConfig(PROGRESSION_CONFIG).get()
                .getDouble(MANA_REGEN_PERCENT_PATH, 1.0);
        double amount = manaRegenFor(getMaxMana(), percent) + Math.max(0, getManaRegeneration());
        if (amount <= 0) return;
        StatUtils.addMana(player, amount);
    }

    // ============================================
    // Spell Hotbar stuff (persisted via hotbarSpells stringSetStat)
    // ============================================

    public Map<Integer, String> getHotbarSpellIds() {
        Map<Integer, String> result = new HashMap<>();
        for (String entry : getStringSet("hotbarSpells")) {
            int colon = entry.indexOf(':');
            if (colon > 0) {
                try {
                    int slot = Integer.parseInt(entry.substring(0, colon));
                    String spellId = entry.substring(colon + 1);
                    result.put(slot, spellId);
                } catch (NumberFormatException ignored) {}
            }
        }
        return result;
    }

    public void setHotbarSpell(int slotIndex, String spellId) {
        if (slotIndex < 0 || slotIndex >= SpellHotbarManager.SPELL_SLOT_COUNT) return;
        removeIfFromStringSet("hotbarSpells", entry -> entry.startsWith(slotIndex + ":"));
        if (spellId != null) {
            addToStringSet("hotbarSpells", slotIndex + ":" + spellId);
        }
    }

    public void removeHotbarSpell(String spellId) {
        if (spellId == null) return;
        removeIfFromStringSet("hotbarSpells", entry -> {
            int colon = entry.indexOf(':');
            return colon > 0 && spellId.equals(entry.substring(colon + 1));
        });
    }


    // ============================================
    // Non-Persistent Values
    // ============================================

    protected Map<Spell, BossBar> masteryBars = new HashMap<>();
    protected BossBar expBar = null;
    protected BossBar arcaneKnowledgeBar = null;
    protected int arcaneKnowledgeBarTaskId = -1;
    protected Map<Spell, Integer> masteryBarTaskIds = new HashMap<>();

    public Map<Spell, BossBar> getMasteryBars() {
        return masteryBars;
    }

    public void setMasteryBars(Map<Spell, BossBar> masteryBars) {
        this.masteryBars = masteryBars;
    }

    public BossBar getExpBar() {
        return expBar;
    }

    public void setExpBar(BossBar expBar) {
        this.expBar = expBar;
    }

    public BossBar getArcaneKnowledgeBar() {
        return arcaneKnowledgeBar != null ? arcaneKnowledgeBar : expBar;
    }

    public void setArcaneKnowledgeBar(BossBar arcaneKnowledgeBar) {
        this.arcaneKnowledgeBar = arcaneKnowledgeBar;
        this.expBar = arcaneKnowledgeBar;
    }

    public int getArcaneKnowledgeBarTaskId() {
        return arcaneKnowledgeBarTaskId;
    }

    public void setArcaneKnowledgeBarTaskId(int taskId) {
        this.arcaneKnowledgeBarTaskId = taskId;
    }

    public Map<Spell, Integer> getMasteryBarTaskIds() {
        return masteryBarTaskIds;
    }

    public void setMasteryBarTaskIds(Map<Spell, Integer> masteryBarTaskIds) {
        this.masteryBarTaskIds = masteryBarTaskIds;
    }
}
