package me.nagasonic.alkatraz.hooks;

import me.nagasonic.alkatraz.Alkatraz;

public abstract class PluginHook {
    protected final String pluginName;
    protected final boolean present;

    public PluginHook(String pluginName) {
        this.present = isPluginPresent(pluginName);
        this.pluginName = pluginName;
    }

    private static boolean isPluginPresent(String pluginName) {
        try {
            Alkatraz instance = Alkatraz.getInstance();
            return instance != null && instance.getServer() != null
                    && instance.getServer().getPluginManager() != null
                    && instance.getServer().getPluginManager().getPlugin(pluginName) != null;
        } catch (Exception e) {
            return false;
        }
    }

    public String getPluginName() {
        return pluginName;
    }

    public boolean isPresent() {
        return present;
    }

    public abstract void ifPresent();
}
