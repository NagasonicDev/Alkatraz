package me.nagasonic.alkatraz.spells.configuration.impact;

import me.nagasonic.alkatraz.api.configuration.impact.Impact;

public interface ValueImpact extends Impact {

    /** Default-description text via LangManager; falls back to English when the key or manager is absent. */
    static String lang(String key, String fallback, Object... placeholders) {
        me.nagasonic.alkatraz.lang.LangManager lang = me.nagasonic.alkatraz.Alkatraz.getLangManager();
        if (lang == null) return fallback;
        String value = lang.get(key, placeholders);
        return key.equals(value) ? fallback : value;
    }
}
