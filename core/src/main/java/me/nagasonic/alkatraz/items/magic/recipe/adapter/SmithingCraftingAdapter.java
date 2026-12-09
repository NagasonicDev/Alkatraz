package me.nagasonic.alkatraz.items.magic.recipe.adapter;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.items.magic.recipe.AlkatrazRecipe;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeRegistry;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeType;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.SmithingRecipe;

import java.util.Set;

public class SmithingCraftingAdapter implements CraftingTypeAdapter {

    @Override
    public RecipeType type() {
        return RecipeType.SMITHING;
    }

    @Override
    public void registerNative(AlkatrazRecipe recipe) {
        if (recipe.getBase() == null || recipe.getAddition() == null) {
            Alkatraz.logWarning("Cannot register smithing recipe " + recipe.getKey() + ": missing base/addition");
            return;
        }
        ItemStack result = recipe.getResult().clone();
        result.setAmount(recipe.getResultAmount());
        RecipeChoice base = new RecipeChoice.ExactChoice(recipe.getBase());
        RecipeChoice addition = new RecipeChoice.ExactChoice(recipe.getAddition());
        Bukkit.addRecipe(new SmithingRecipe(recipe.getKey(), result, base, addition));
    }

    @Override
    public void onPrepare(PrepareItemCraftEvent event) {
    }

    @Override
    public void onSmith(PrepareSmithingEvent event) {
        Player player = event.getView().getPlayer() instanceof Player p ? p : null;
        if (event.getResult() == null) return;
        org.bukkit.inventory.SmithingInventory inventory = event.getInventory();
        // Pre-1.20 smithing: slot0=base, slot1=addition. 1.20+: slot0=template, slot1=base, slot2=addition.
        int baseSlot = inventory.getSize() >= 4 ? 1 : 0;
        ItemStack base = inventory.getItem(baseSlot);
        ItemStack addition = inventory.getItem(baseSlot + 1);
        if (base == null || addition == null) return;
        AlkatrazRecipe recipe = findRecipe(base, addition);
        if (recipe == null) return;
        if (!RecipeGate.canCraft(player, recipe)) {
            event.setResult(null);
            return;
        }
        ItemStack stamped = RecipeGate.stampFreshResult(event.getResult());
        if (stamped != null) {
            event.setResult(stamped);
        }
    }

    @Override
    public void onResultClick(org.bukkit.event.inventory.InventoryClickEvent event) {
        if (!(event.getInventory() instanceof org.bukkit.inventory.SmithingInventory inventory)) return;
        Player player = event.getView().getPlayer() instanceof Player p ? p : null;
        int baseSlot = inventory.getSize() >= 4 ? 1 : 0;
        ItemStack base = inventory.getItem(baseSlot);
        ItemStack addition = inventory.getItem(baseSlot + 1);
        if (base == null || addition == null) return;
        AlkatrazRecipe recipe = findRecipe(base, addition);
        if (RecipeGate.denyTake(recipe != null, recipe == null || RecipeGate.canCraft(player, recipe))) {
            event.setCancelled(true);
            return;
        }
        ItemStack stamped = RecipeGate.stampFreshResult(event.getCurrentItem());
        if (stamped != null) {
            event.setCurrentItem(stamped);
        }
    }

    private AlkatrazRecipe findRecipe(ItemStack base, ItemStack addition) {
        Set<NamespacedKey> keys = RecipeRegistry.getByStation(RecipeType.SMITHING);
        if (keys.isEmpty()) return null;
        for (NamespacedKey key : keys) {
            AlkatrazRecipe recipe = RecipeRegistry.get(key);
            if (recipe == null) continue;
            if (recipe.getBase() != null && recipe.getAddition() != null
                    && base.isSimilar(recipe.getBase())
                    && addition.isSimilar(recipe.getAddition())) {
                return recipe;
            }
        }
        return null;
    }
}
