package me.nagasonic.alkatraz.config;

import me.nagasonic.alkatraz.Alkatraz;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Configuration and validation helpers for {@code boosters.yml}.
 *
 * <p>Kept core-only: no NMS, no Bukkit world/entity access.</p>
 */
public class BoosterConfig {

    public static final double MIN_MULTIPLIER = 0.1;
    public static final double MAX_MULTIPLIER = 100.0;
    public static final long MIN_DURATION_SECONDS = 1L;
    public static final long MAX_DURATION_SECONDS = 2_592_000L; // 30 days

    private static final AtomicReference<YamlConfiguration> cached =
            new AtomicReference<>();

    protected BoosterConfig() {}

    public static void reload() {
        try {
            if (Alkatraz.getInstance() != null
                    && new java.io.File(Alkatraz.getInstance().getDataFolder(), "boosters.yml").exists()) {
                ConfigManager.reloadConfig("boosters.yml");
                cached.set(ConfigManager.getConfig("boosters.yml").get());
            } else {
                cached.set(ConfigManager.getDefault("boosters.yml"));
            }
        } catch (Exception ignored) {
            cached.set(null);
        }
    }

    public static YamlConfiguration getConfig() {
        if (cached.get() == null) reload();
        YamlConfiguration cfg = cached.get();
        if (cfg == null && Alkatraz.getInstance() != null) {
            try {
                cfg = ConfigManager.getConfig("boosters.yml").get();
                cached.set(cfg);
            } catch (Exception ignored) {
            }
        }
        return cfg;
    }

    public static YamlConfiguration getDefault() {
        return ConfigManager.getDefault("boosters.yml");
    }

    public static ConfigurationSection getBoosters() {
        YamlConfiguration cfg = getConfig();
        return cfg == null ? null : cfg.getConfigurationSection("boosters");
    }

    public static ConfigurationSection getBooster(String id) {
        ConfigurationSection section = getBoosters();
        return section == null ? null : section.getConfigurationSection(id);
    }

    public static ConfigurationSection getDefaults() {
        YamlConfiguration cfg = getConfig();
        return cfg == null ? null : cfg.getConfigurationSection("defaults");
    }

}