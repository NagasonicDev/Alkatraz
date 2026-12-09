package me.nagasonic.alkatraz.spells;

import me.nagasonic.alkatraz.api.Element;
import me.nagasonic.alkatraz.api.magic.registry.MagicKeys;
import me.nagasonic.alkatraz.events.SpellPrepareEvent;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public class ApiSpellAdapter extends Spell {
    private final me.nagasonic.alkatraz.api.spells.Spell apiSpell;

    public ApiSpellAdapter(me.nagasonic.alkatraz.api.spells.Spell apiSpell) {
        super(apiSpell.getType());
        this.apiSpell = apiSpell;
        // Fields stay unset until loadConfiguration(): external spells populate
        // them there, so syncing here dereferenced a possibly-null element.
    }

    private void syncFields() {
        this.id = apiSpell.getId();
        this.displayName = apiSpell.getDisplayName();
        this.description = apiSpell.getDescription();
        this.element = apiSpell.getElement() != null ? apiSpell.getElement() : Element.NONE;
        this.code = apiSpell.getCode();
        this.masteryBarColor = apiSpell.getMasteryBarColor();
        this.guiItem = apiSpell.getGuiItem();
        this.cooldown = apiSpell.getCooldown();
        this.cost = apiSpell.getCost();
        this.castTime = apiSpell.getCastTime();
        this.level = apiSpell.getLevel();
        this.requiredCircle = apiSpell.getRequiredCircle();
        this.enabled = apiSpell.isEnabled();
        this.maxMastery = apiSpell.getMaxMastery();
    }

    public me.nagasonic.alkatraz.api.spells.Spell getApiSpell() {
        return apiSpell;
    }

    @Override
    protected me.nagasonic.alkatraz.api.spells.Spell apiSpell() {
        return apiSpell;
    }

    @Override
    public void loadConfiguration() {
        apiSpell.loadConfiguration();
        syncFields();
    }

    @Override
    public void castAction(Player p, ItemStack wand) {
        apiSpell.castAction(p, wand);
    }

    @Override
    public void mobCastAction(Mob caster, ItemStack wand) {
        apiSpell.mobCastAction(caster, wand);
    }

    @Override
    public int circleAction(LivingEntity caster, SpellPrepareEvent e) {
        me.nagasonic.alkatraz.api.events.SpellPrepareEvent apiEvent =
                new me.nagasonic.alkatraz.api.events.SpellPrepareEvent(caster, apiSpell, e.getWand());
        if (e.isCancelled()) apiEvent.setCancelled(true);
        // cast() already fired the api prepare event for this cast; only fire
        // here when circleAction is reached without cast() (e.g. mob goals).
        if (!apiPrepareAlreadyFired(e)) {
            org.bukkit.Bukkit.getPluginManager().callEvent(apiEvent);
            markApiPrepareFired(e);
        }
        int taskId = apiSpell.circleAction(caster, apiEvent);
        if (apiEvent.isCancelled()) {
            e.setCancelled(true);
            if (taskId != -1) org.bukkit.Bukkit.getScheduler().cancelTask(taskId);
            return -1;
        }
        return taskId;
    }

    @Override
    public ItemStack getSpellBook() {
        return apiSpell.getSpellBook();
    }

    @Override
    public boolean canMobCast(Mob mob) {
        return apiSpell.canMobCast(mob);
    }
}
