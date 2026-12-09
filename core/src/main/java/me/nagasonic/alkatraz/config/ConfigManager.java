package me.nagasonic.alkatraz.config;

import me.nagasonic.alkatraz.Alkatraz;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.FileNotFoundException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ConfigManager {

    private static final Map<String, Config> configs = new ConcurrentHashMap<>();
    private static final Map<String, YamlConfiguration> defaultConfigs = new ConcurrentHashMap<>();

    public static Map<String, Config> getConfigs() {
        return configs;
    }

    public static Map<String, YamlConfiguration> getDefaultConfigs() {
        return defaultConfigs;
    }


    public static Config getConfig(String name) {
        if (!Config.isValidName(name)) {
            throw new IllegalArgumentException("Invalid config name: " + name);
        }
        return configs.computeIfAbsent(name, key -> {
            Config c = new Config(key);
            c.reload();
            return c;
        });
    }

    private static final Set<String> fetchedConfigs = ConcurrentHashMap.newKeySet();
    public static YamlConfiguration getDefault(String name) {
        if (!Config.isValidName(name)) {
            throw new IllegalArgumentException("Invalid config name: " + name);
        }
        try {
            if (!fetchedConfigs.contains(name) && !defaultConfigs.containsKey(name)) {
                // if a config has already been fetched and didn't exist, we don't need to try again and spam console with errors
                fetchedConfigs.add(name);
                defaultConfigs.put(name, fetchDefaultConfiguration(name));
            }
        } catch (FileNotFoundException e){
            Alkatraz.logSevere("Default config " + name + " was called, but doesn't exist in plugin!");
            return null;
        }
        return defaultConfigs.get(name);
    }

    public static Config saveConfig(String name) {
        return getConfig(name).save();
    }

    public static Config reloadConfig(String name) {
        return getConfig(name).reload();
    }

    /**
     * Re-reads every config that has already been loaded from disk. Spell, mob,
     * booster and loot files live in the same map as config.yml, so reloading only
     * a hand-picked subset left edited files stale until a restart.
     */
    public static void reloadAll() {
        for (String name : configs.keySet()) {
            reloadConfig(name);
        }
    }

    public static boolean doesPathExist(YamlConfiguration config, String root, String key){
        ConfigurationSection section = config.getConfigurationSection(root);
        return section != null && section.getKeys(false).contains(key);
    }

    public static YamlConfiguration fetchDefaultConfiguration(String name) throws FileNotFoundException {
        InputStream customClassStream = Alkatraz.getInstance().getClass().getResourceAsStream("/" + name);
        if (customClassStream == null) throw new FileNotFoundException("Config " + name + " does not exist");
        InputStreamReader strR = new InputStreamReader(customClassStream);
        return YamlConfiguration.loadConfiguration(strR);
    }
}
