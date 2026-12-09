package me.nagasonic.alkatraz.playerdata.profiles;

import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.api.PlayerStats;
import me.nagasonic.alkatraz.api.StatsProvider;
import me.nagasonic.alkatraz.api.playerdata.MagicProfileView;
import me.nagasonic.alkatraz.api.playerdata.ProfileProvider;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.spells.Spell;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Threading contract: profiles are confined to the Bukkit main thread.
 * {@code getProfile}/{@code getStats} may be called from any thread (disk
 * loads happen on the calling thread), but every mutating method on the
 * returned view must be called on the main thread; async callers must hop
 * via the scheduler first. Saving snapshots on the main thread internally.
 */
public class CoreProfileProvider implements ProfileProvider, StatsProvider {

    @Override
    public MagicProfileView getProfile(OfflinePlayer player) {
        // getProfile() deliberately skips disk for offline players, but this API
        // contract says "loads", so an offline player must still resolve.
        MagicProfile profile = ProfileManager.getOrLoadProfile(player.getUniqueId(), MagicProfile.class);
        return profile == null ? null : new MagicProfileAdapter(profile);
    }

    @Override
    public MagicProfileView getProfile(UUID uuid) {
        MagicProfile profile = ProfileManager.getProfile(uuid, MagicProfile.class);
        return profile == null ? null : new MagicProfileAdapter(profile);
    }

    @Override
    public PlayerStats getStats(Player player) {
        MagicProfile profile = ProfileManager.getProfile(player.getUniqueId(), MagicProfile.class);
        return profile == null ? null : new MagicProfileAdapter(profile);
    }

    @Override
    public void saveProfile(MagicProfileView profile) {
        if (profile instanceof MagicProfileAdapter adapter) {
            ProfileManager.saveProfile(adapter.delegate);
        }
    }

    private static class MagicProfileAdapter implements MagicProfileView, PlayerStats {
        final MagicProfile delegate;

        MagicProfileAdapter(MagicProfile delegate) {
            this.delegate = delegate;
        }

        @Override public int getCircleLevel() { return delegate.getCircleLevel(); }
        @Override public void setCircleLevel(int value) { delegate.setCircleLevel(value); }
        @Override public int getStatPoints() { return delegate.getStatPoints(); }
        @Override public void setStatPoints(int value) { delegate.setStatPoints(value); }
        @Override public int getResetTokens() { return delegate.getResetTokens(); }
        @Override public void setResetTokens(int value) { delegate.setResetTokens(value); }

        @Override public int getPoints(Element element) { return delegate.getPoints(element); }
        @Override public double getMaxMana() { return delegate.getMaxMana(); }
        @Override public void setMaxMana(double value) { delegate.setMaxMana(value); }
        @Override public double getMana() { return delegate.getMana(); }
        @Override public void setMana(double value) { delegate.setMana(value); }
        @Override public double getManaRegeneration() { return delegate.getManaRegeneration(); }
        @Override public void setManaRegeneration(double value) { delegate.setManaRegeneration(value); }
        @Override public double getFocus() { return delegate.getFocus(); }
        @Override public void setFocus(double value) { delegate.setFocus(value); }
        @Override public double getMaxFocus() { return delegate.getMaxFocus(); }
        @Override public void setMaxFocus(double value) { delegate.setMaxFocus(value); }
        @Override public double getExperience() { return delegate.getExperience(); }
        @Override public void setExperience(double value) { delegate.setExperience(value); }
        @Override public double getArcaneKnowledge() { return delegate.getArcaneKnowledge(); }
        @Override public void setArcaneKnowledge(double value) { delegate.setArcaneKnowledge(value); }
        @Override public int getResearchPoints() { return delegate.getResearchPoints(); }
        @Override public void setResearchPoints(int value) { delegate.setResearchPoints(value); }

        @Override public double getMagicAffinity() { return delegate.getMagicAffinity(); }
        @Override public void setMagicAffinity(double value) { delegate.setMagicAffinity(value); }
        @Override public double getMagicResistance() { return delegate.getMagicResistance(); }
        @Override public void setMagicResistance(double value) { delegate.setMagicResistance(value); }

        @Override public double getAffinity(Element element) { return delegate.getAffinity(element); }
        @Override public double getResistance(Element element) { return delegate.getResistance(element); }

        @Override public boolean canCast() { return delegate.canCast(); }
        @Override public void setCanCast(boolean value) { delegate.setCanCast(value); }
        @Override public boolean isCasting() { return delegate.isCasting(); }
        @Override public void setCasting(boolean value) { delegate.setCasting(value); }
        @Override public boolean isStealth() { return delegate.isStealth(); }
        @Override public void setStealth(boolean value) { delegate.setStealth(value); }

        @Override public String getDisguise() { return delegate.getDisguise(); }
        @Override public void setDisguise(String value) { delegate.setDisguise(value); }
        @Override public String getCastMode() { return delegate.getCastMode(); }
        @Override public void setCastMode(String value) { delegate.setCastMode(value); }

        @Override public boolean hasDiscoveredSpell(String spellType) {
            return delegate.getStringSet("discoveredSpells").contains(spellType != null ? spellType.toLowerCase() : "");
        }
        @Override public Set<String> getDiscoveredSpells() { return new HashSet<>(delegate.getAllDiscoveredSpellTypes()); }
        @Override public Collection<String> getAllDiscoveredSpellTypes() { return delegate.getAllDiscoveredSpellTypes(); }

        @Override public boolean hasCompletedResearch(String researchId) { return delegate.hasCompletedResearch(researchId); }
        @Override public Collection<String> getCompletedResearchIds() { return delegate.getCompletedResearchIds(); }
        @Override public boolean hasStartedResearch(String researchId) { return delegate.hasStartedResearch(researchId); }

        @Override public int getSpellMastery(String spellId) {
            if (spellId == null) return 0;
            String key = "mastery_" + spellId;
            return delegate.isInt(key) ? delegate.getInt(key) : 0;
        }
        @Override public void setSpellMastery(String spellId, int mastery) {
            if (spellId == null) return;
            delegate.setSpellMastery(spellId, mastery);
        }

        @Override public Long getCooldown(String spellId) {
            if (spellId == null) return null;
            String id = spellId + "_cooldown";
            return delegate.isLong(id) ? delegate.getLong(id) : null;
        }
        @Override public void setCooldown(String spellId, Long cooldown) {
            if (spellId == null) return;
            delegate.setCooldown(spellId, cooldown);
        }
    }
}
