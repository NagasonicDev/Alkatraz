package me.nagasonic.alkatraz.playerdata.profiles;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.playerdata.Profile;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles saving and loading profiles to/from YAML files
 */
public class ProfilePersistence {
    
    private static final String PLAYERDATA_FOLDER = "playerdata";

    private static final Map<UUID, File> playerFolders = new ConcurrentHashMap<>();

    // Profiles whose on-disk file could not be read and could not be moved
    // aside: saving the blank fallback would overwrite the real file, so
    // saves for these (uuid, profile class) keys are refused until restart.
    private static final java.util.Set<String> loadErrorKeys = ConcurrentHashMap.newKeySet();

    private static String loadErrorKey(UUID uuid, Class<?> profileClass) {
        return uuid + ":" + profileClass.getName();
    }

    private static java.util.logging.Logger logger() {
        try {
            Alkatraz instance = Alkatraz.getInstance();
            if (instance != null && instance.getLogger() != null) return instance.getLogger();
        } catch (Exception ignored) {
        }
        return java.util.logging.Logger.getLogger(ProfilePersistence.class.getName());
    }

    private static File dataFolder() {
        return Alkatraz.getInstance().getDataFolder();
    }

    /** Moves an unreadable profile file to a unique {@code .bak-<timestamp>} name. */
    private static boolean backupUnreadable(File file) {
        long stamp = System.currentTimeMillis();
        File backup = new File(file.getParentFile(), file.getName() + ".bak-" + stamp);
        int suffix = 0;
        while (backup.exists()) {
            backup = new File(file.getParentFile(), file.getName() + ".bak-" + stamp + "-" + (++suffix));
        }
        try {
            Files.move(file.toPath(), backup.toPath());
            return true;
        } catch (IOException moveEx) {
            logger().log(java.util.logging.Level.SEVERE,
                    "Failed to back up unreadable profile file " + file, moveEx);
            return false;
        }
    }

    /**
     * Gets the folder path for a player's data
     * @param uuid Player UUID
     * @return File object for player's folder
     */
    private static File getPlayerFolder(UUID uuid) {
        return playerFolders.computeIfAbsent(uuid, ignored ->
                new File(Alkatraz.getInstance().getDataFolder(), PLAYERDATA_FOLDER + "/" + uuid));
    }

    /**
     * Drops the memoised folder entry for a player. Called on quit so the map
     * does not grow by one entry for every player who has ever joined.
     * @param uuid Player UUID
     */
    public static void forgetPlayer(UUID uuid) {
        playerFolders.remove(uuid);
        loadErrorKeys.removeIf(key -> key.startsWith(uuid + ":"));
    }

    /**
     * Gets the file for a specific profile type
     * @param uuid Player UUID
     * @param profileClass Profile class
     * @return File for the profile
     */
    private static File getProfileFile(UUID uuid, Class<? extends Profile> profileClass) {
        String fileName = getProfileFileName(profileClass);
        return new File(getPlayerFolder(uuid), fileName);
    }

    private static File getProfileFile(File dataFolder, UUID uuid, Class<? extends Profile> profileClass) {
        return new File(new File(dataFolder, PLAYERDATA_FOLDER + "/" + uuid),
                getProfileFileName(profileClass));
    }

    /**
     * Gets the file name for a profile type
     * @param profileClass Profile class
     * @return File name (e.g., "magic.yml")
     */
    private static String getProfileFileName(Class<? extends Profile> profileClass) {
        String className = profileClass.getSimpleName().toLowerCase();
        if (className.endsWith("profile")) {
            className = className.substring(0, className.length() - 7);
        }
        return className + ".yml";
    }

    /**
     * Saves a profile to disk
     * @param profile The profile to save
     */
    public static boolean saveProfile(Profile profile) {
        return saveProfile(profile.getOwner(), profile);
    }

    /**
     * Saves a profile to disk
     * @param uuid Player UUID
     * @param profile The profile to save
     */
    public static boolean saveProfile(UUID uuid, Profile profile) {
        return saveProfile(dataFolder(), uuid, profile);
    }

    /** Save overload taking the data folder explicitly (unit-test seam). */
    static boolean saveProfile(File dataFolder, UUID uuid, Profile profile) {
        if (loadErrorKeys.contains(loadErrorKey(uuid, profile.getClass()))) {
            logger().log(java.util.logging.Level.SEVERE,
                    "Refusing to save profile " + profile.getClass().getSimpleName() + " for player " + uuid
                            + ": its file failed to load and could not be backed up, so saving would overwrite the original");
            return false;
        }
        File file = getProfileFile(dataFolder, uuid, profile.getClass());
        file.getParentFile().mkdirs();
        FileConfiguration config = new YamlConfiguration();

        // Save all integer stats
        for (String stat : profile.getInts()) {
            config.set("stats.ints." + stat, profile.getInt(stat));
        }

        // Save all double stats
        for (String stat : profile.getDoubles()) {
            config.set("stats.doubles." + stat, profile.getDouble(stat));
        }

        // Save all float stats
        for (String stat : profile.getFloats()) {
            config.set("stats.floats." + stat, profile.getFloat(stat));
        }

        // Save all long stats
        for (String stat : profile.getLongs()) {
            config.set("stats.longs." + stat, profile.getLong(stat));
        }

        // Save all boolean stats
        for (String stat : profile.getBools()) {
            config.set("stats.bools." + stat, profile.getBool(stat));
        }

        for (String stat : profile.getStrings()) {
            config.set("stats.strings." + stat, profile.getString(stat));
        }

        // Save all string set stats
        for (String stat : profile.getStringSets()) {
            config.set("stats.stringSets." + stat, new ArrayList<>(profile.getStringSet(stat)));
        }

        if (!file.getParentFile().exists()) file.getParentFile().mkdirs();
        File temp = new File(file.getParentFile(), file.getName() + ".tmp");
        try {
            config.save(temp);
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception moveEx) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            logger().severe("Failed to save profile " + profile.getClass().getSimpleName() + " for player " + uuid);
            logger().log(java.util.logging.Level.SEVERE, "Failed to save profile", e);
            playerFolders.remove(uuid);
            return false;
        } finally {
            if (temp.exists()) temp.delete();
        }
        return true;
    }

    /**
     * Loads a profile from disk
     * @param uuid Player UUID
     * @param profileClass Profile class type
     * @return Loaded profile, or a blank profile if file doesn't exist
     */
    public static <T extends Profile> T loadProfile(UUID uuid, Class<T> profileClass) {
        return loadProfile(dataFolder(), uuid, profileClass);
    }

    /** Load overload taking the data folder explicitly (unit-test seam). */
    static <T extends Profile> T loadProfile(File dataFolder, UUID uuid, Class<T> profileClass) {
        File file = getProfileFile(dataFolder, uuid, profileClass);
        T profile = ProfileRegistry.createBlankProfile(uuid, profileClass);

        if (!file.exists()) {
            // Return blank profile with defaults if file doesn't exist
            return profile;
        }

        if (file.length() == 0) {
            logger().log(java.util.logging.Level.SEVERE,
                    "Empty profile file " + file + " for player " + uuid + "; backing it up before loading a blank profile");
            if (!backupUnreadable(file)) {
                loadErrorKeys.add(loadErrorKey(uuid, profileClass));
            }
            return profile;
        }

        FileConfiguration config = new YamlConfiguration();
        try {
            config.load(file);
        } catch (InvalidConfigurationException e) {
            logger().log(java.util.logging.Level.SEVERE,
                    "Corrupt profile file " + file + " for player " + uuid + "; backing it up before loading a blank profile", e);
            if (!backupUnreadable(file)) {
                loadErrorKeys.add(loadErrorKey(uuid, profileClass));
            }
            return profile;
        } catch (IOException e) {
            logger().log(java.util.logging.Level.SEVERE,
                    "Failed to load profile file " + file + " for player " + uuid + "; backing it up before loading a blank profile", e);
            if (!backupUnreadable(file)) {
                loadErrorKeys.add(loadErrorKey(uuid, profileClass));
            }
            return profile;
        }
        loadErrorKeys.remove(loadErrorKey(uuid, profileClass));

        // Load all integer stats
        if (config.contains("stats.ints")) {
            ConfigurationSection section = config.getConfigurationSection("stats.ints");
            for (String stat : section.getKeys(false)) {
                if (profile.isInt(stat)){
                    profile.setInt(stat, section.getInt(stat));
                }else{
                    profile.intStat(stat, section.getInt(stat));
                }
            }
        }

        // Load all double stats
        if (config.contains("stats.doubles")) {
            ConfigurationSection section = config.getConfigurationSection("stats.doubles");
            for (String stat : section.getKeys(false)) {
                if (profile.isDouble(stat)){
                    profile.setDouble(stat, section.getDouble(stat));
                }else{
                    profile.doubleStat(stat, section.getDouble(stat));
                }
            }
        }

        // Re-sanitize mana and focus against the loaded max (raw setDouble above bypasses the setters).
        if (profile instanceof MagicProfile mp) {
            mp.setMaxMana(mp.getMaxMana());
            mp.setMana(mp.getMana());
            mp.setMaxFocus(mp.getMaxFocus());
            mp.setFocus(mp.getFocus());
            mp.setArcaneKnowledge(mp.getArcaneKnowledge());
        }

        // Load all float stats
        if (config.contains("stats.floats")) {
            ConfigurationSection section = config.getConfigurationSection("stats.floats");
            for (String stat : section.getKeys(false)) {
                if (profile.isFloat(stat)){
                    profile.setFloat(stat, (float) section.getDouble(stat));
                }else{
                    profile.floatStat(stat, (float) section.getDouble(stat));
                }
            }
        }

        // Load all long stats
        if (config.contains("stats.longs")) {
            ConfigurationSection section = config.getConfigurationSection("stats.longs");
            for (String stat : section.getKeys(false)) {
                if (profile.isLong(stat)){
                    profile.setLong(stat, section.getLong(stat));
                }else{
                    profile.longStat(stat, section.getLong(stat));
                }
            }
        }

        // Load all boolean stats
        if (config.contains("stats.bools")) {
            ConfigurationSection section = config.getConfigurationSection("stats.bools");
            for (String stat : section.getKeys(false)) {
                if (profile.isBool(stat)){
                    profile.setBool(stat, section.getBoolean(stat));
                }else{
                    profile.boolStat(stat, section.getBoolean(stat));
                }
            }
        }

        // Load all string stats
        if (config.contains("stats.strings")) {
            ConfigurationSection section = config.getConfigurationSection("stats.strings");
            for (String stat : section.getKeys(false)) {
                if (profile.isString(stat)){
                    profile.setString(stat, section.getString(stat));
                }else{
                    profile.stringStat(stat, section.getString(stat));
                }
            }
        }

        // Load all string set stats
        if (config.contains("stats.stringSets")) {
            ConfigurationSection section = config.getConfigurationSection("stats.stringSets");
            for (String stat : section.getKeys(false)) {
                if (profile.isStringSet(stat)){
                    profile.setStringSet(stat, section.getStringList(stat));
                }else{
                    // Mutable: callers (spell tags) add to the loaded set in place.
                    profile.stringSetStat(stat, new java.util.HashSet<>(section.getStringList(stat)));
                }
            }
        }

        // Legacy "hotbar" section: migrated into the hotbarSpells string set, the single
        // source of truth now. Only used for files written before the two were merged.
        if (config.contains("hotbar") && profile instanceof MagicProfile mp
                && mp.getHotbarSpellIds().isEmpty()) {
            ConfigurationSection hotbarSection = config.getConfigurationSection("hotbar");
            for (String key : hotbarSection.getKeys(false)) {
                try {
                    mp.setHotbarSpell(Integer.parseInt(key), hotbarSection.getString(key));
                } catch (NumberFormatException e) {
                    logger().warning("Invalid hotbar slot key '" + key + "' for player " + uuid);
                }
            }
        }

        return profile;
    }

    /**
     * Loads a profile from disk
     * @param player The player
     * @param profileClass Profile class type
     * @return Loaded profile
     */
    public static <T extends Profile> T loadProfile(OfflinePlayer player, Class<T> profileClass) {
        return loadProfile(player.getUniqueId(), profileClass);
    }

    /**
     * Saves all profiles for a player
     * @param uuid Player UUID
     * @param profiles Collection of profiles to save
     */
    public static boolean saveAllProfiles(UUID uuid, Collection<Profile> profiles) {
        boolean ok = true;
        for (Profile profile : profiles) {
            ok &= saveProfile(uuid, profile);
        }
        return ok;
    }

    /**
     * Loads all registered profile types for a player
     * @param uuid Player UUID
     * @return Map of loaded profiles
     */
    public static Map<Class<? extends Profile>, Profile> loadAllProfiles(UUID uuid) {
        Map<Class<? extends Profile>, Profile> profiles = new HashMap<>();
        for (Class<? extends Profile> profileClass : ProfileRegistry.getRegisteredProfiles()) {
            Profile profile = loadProfile(uuid, profileClass);
            profiles.put(profileClass, profile);
        }
        return profiles;
    }

    /**
     * Deletes all profile files for a player
     * @param uuid Player UUID
     * @return true if all files were deleted successfully
     */
    public static boolean deleteAllProfiles(UUID uuid) {
        File playerFolder = getPlayerFolder(uuid);
        playerFolders.remove(uuid);
        if (!playerFolder.exists()) return true;

        boolean success = true;
        File[] files = playerFolder.listFiles();
        if (files == null) return true;
        for (File file : files) {
            if (file.isFile() && file.getName().endsWith(".yml")) {
                success &= file.delete();
            }
        }

        // Try to delete the folder if it's empty
        if (playerFolder.listFiles() != null && playerFolder.listFiles().length == 0) {
            playerFolder.delete();
        }
        
        return success;
    }

    /**
     * Deletes a specific profile file for a player
     * @param uuid Player UUID
     * @param profileClass Profile class type
     * @return true if file was deleted successfully
     */
    public static boolean deleteProfile(UUID uuid, Class<? extends Profile> profileClass) {
        File file = getProfileFile(uuid, profileClass);
        playerFolders.remove(uuid);
        return !file.exists() || file.delete();
    }

    /**
     * Checks if a profile file exists for a player
     * @param uuid Player UUID
     * @param profileClass Profile class type
     * @return true if profile file exists
     */
    public static boolean hasProfile(UUID uuid, Class<? extends Profile> profileClass) {
        return getProfileFile(uuid, profileClass).exists();
    }

    /**
     * Checks if a player has any profile files
     * @param uuid Player UUID
     * @return true if player folder exists and contains yml files
     */
    public static boolean hasAnyProfiles(UUID uuid) {
        File folder = getPlayerFolder(uuid);
        if (!folder.exists()) return false;
        
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".yml"));
        return files != null && files.length > 0;
    }
}
