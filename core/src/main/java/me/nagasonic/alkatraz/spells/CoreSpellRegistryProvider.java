package me.nagasonic.alkatraz.spells;

import me.nagasonic.alkatraz.api.SpellRegistryProvider;
import me.nagasonic.alkatraz.api.spells.Spell;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public class CoreSpellRegistryProvider implements SpellRegistryProvider {

    @Override
    public void registerSpell(Spell spell) {
        SpellRegistry.registerApiSpell(spell);
    }

    @Nullable
    @Override
    public Spell getSpell(String id) {
        if (id == null) return null;
        String wanted = id.trim().toLowerCase(Locale.ROOT);
        for (Spell spell : SpellRegistry.getApiSpells()) {
            if (spell.getId() != null && spell.getId().trim().toLowerCase(Locale.ROOT).equals(wanted)) return spell;
        }
        return null;
    }

    @Nullable
    @Override
    public Spell getSpellByCode(String code) {
        if (code == null) return null;
        String wanted = code.trim().toUpperCase(Locale.ROOT);
        for (Spell spell : SpellRegistry.getApiSpells()) {
            if (spell.getCode() != null && spell.getCode().trim().toUpperCase(Locale.ROOT).equals(wanted)) {
                return spell;
            }
        }
        return null;
    }

    @Override
    public Map<String, Spell> getAllSpells() {
        Map<String, Spell> spells = new HashMap<>();
        for (Spell spell : SpellRegistry.getApiSpells()) {
            spells.put(spell.getId(), spell);
        }
        return Collections.unmodifiableMap(spells);
    }
}
