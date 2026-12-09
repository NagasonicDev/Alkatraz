package me.nagasonic.alkatraz.config;

import me.nagasonic.alkatraz.Alkatraz;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

public class Config {
    private final String name;
    private File file;
    private YamlConfiguration config;
    private final Alkatraz plugin = Alkatraz.getInstance();

    public Config(String name) {
        if (!isValidName(name)) {
            throw new IllegalArgumentException("Invalid config name: " + name);
        }
        this.name = name;
    }

    public static boolean isValidName(String name) {
        return name != null && !name.isBlank()
                && !name.contains("..")
                && !name.contains("\\")
                && !name.startsWith("/")
                && !name.contains(":");
    }

    public YamlConfiguration get() {
        if (this.config == null)
            reload();

        return this.config;
    }

    public Config saveDefaultConfig() {
        file = new File(plugin.getDataFolder(), this.name);

        plugin.saveResource(this.name, false);

        return this;
    }

    public Config reload() {
        if (file == null)
            this.file = new File(plugin.getDataFolder(), this.name);

        // loadConfiguration swallows YAML errors and returns an empty config,
        // which would silently replace a good config with an empty one. Load
        // into a temp and swap only on success; on failure keep the previous
        // config object.
        if (!file.exists()) {
            this.config = new YamlConfiguration();
            return this;
        }
        YamlConfiguration fresh = new YamlConfiguration();
        try {
            fresh.load(file);
        } catch (Exception e) {
            Alkatraz.getInstance().getLogger().log(java.util.logging.Level.SEVERE,
                    "Failed to load config " + this.name + "; keeping previous config", e);
            // No previous config to keep (first load): fall back to empty so
            // get() never returns null to callers.
            if (this.config == null) this.config = new YamlConfiguration();
            return this;
        }
        this.config = fresh;

        return this;
    }

    public Config copyDefaults(boolean force) {
        get().options().copyDefaults(force);
        return this;
    }

    public Config set(String key, Object value) {
        get().set(key, value);
        return this;
    }

    public Object get(String key) {
        return get().get(key);
    }
}
