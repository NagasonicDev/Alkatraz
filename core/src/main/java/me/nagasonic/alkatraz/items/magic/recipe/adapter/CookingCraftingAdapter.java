package me.nagasonic.alkatraz.items.magic.recipe.adapter;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.items.magic.recipe.AlkatrazRecipe;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeRegistry;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeType;
import me.nagasonic.alkatraz.items.magic.itemstack.MagicItemStack;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.BlastingRecipe;
import org.bukkit.inventory.CampfireRecipe;
import org.bukkit.inventory.FurnaceRecipe;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.SmokingRecipe;

public class CookingCraftingAdapter implements CraftingTypeAdapter {

    @Override
    public RecipeType type() {
        return RecipeType.FURNACE;
    }

    @Override
    public void onPrepare(PrepareItemCraftEvent event) {
    }

    /** Furnace/blast/smoker result take: recheck any cooking gate and stamp a fresh UUID. */
    @Override
    public void onResultClick(InventoryClickEvent event) {
        ItemStack current = event.getCurrentItem();
        if (current == null || current.getType().isAir()) return;
        Player player = event.getView().getPlayer() instanceof Player p ? p : null;
        AlkatrazRecipe recipe = findByResult(current);
        if (RecipeGate.denyTake(recipe != null, recipe == null || RecipeGate.canCraft(player, recipe))) {
            event.setCancelled(true);
            return;
        }
        ItemStack stamped = RecipeGate.stampFreshResult(current);
        if (stamped != null) {
            event.setCurrentItem(stamped);
        }
    }

    private AlkatrazRecipe findByResult(ItemStack current) {
        var currentDef = MagicItemStack.readDefinitionKey(current);
        for (RecipeType station : new RecipeType[]{RecipeType.FURNACE, RecipeType.BLAST_FURNACE,
                RecipeType.SMOKER, RecipeType.CAMPFIRE}) {
            for (org.bukkit.NamespacedKey key : RecipeRegistry.getByStation(station)) {
                AlkatrazRecipe recipe = RecipeRegistry.get(key);
                if (recipe == null) continue;
                var resultDef = MagicItemStack.readDefinitionKey(recipe.getResult());
                if (currentDef.isPresent() || resultDef.isPresent()) {
                    if (currentDef.equals(resultDef)) return recipe;
                } else if (current.isSimilar(recipe.getResult())) {
                    return recipe;
                }
            }
        }
        return null;
    }

    @Override
    public void registerNative(AlkatrazRecipe recipe) {
        if (recipe.getInput() == null) {
            Alkatraz.logWarning("Cannot register cooking recipe " + recipe.getKey() + ": no input");
            return;
        }
        if (!RecipeGate.canCraft(null, recipe)) {
            Alkatraz.logWarning("Cannot register cooking recipe " + recipe.getKey()
                    + ": gated recipes (requirements/permissions) do not smelt on this API "
                    + "(FurnaceStartSmeltEvent is not cancellable in spigot-api 1.19)");
            return;
        }
        ItemStack result = recipe.getResult().clone();
        result.setAmount(recipe.getResultAmount());
        RecipeChoice input = new RecipeChoice.ExactChoice(recipe.getInput());
        float experience = (float) recipe.getExperience();
        int cookingTime = recipe.getCookingTime() > 0 ? recipe.getCookingTime() : 200;
        switch (recipe.getType()) {
            case BLAST_FURNACE ->
                    Bukkit.addRecipe(new BlastingRecipe(recipe.getKey(), result, input, experience, cookingTime));
            case SMOKER ->
                    Bukkit.addRecipe(new SmokingRecipe(recipe.getKey(), result, input, experience, cookingTime));
            case CAMPFIRE ->
                    Bukkit.addRecipe(new CampfireRecipe(recipe.getKey(), result, input, experience, cookingTime));
            default ->
                    Bukkit.addRecipe(new FurnaceRecipe(recipe.getKey(), result, input, experience, cookingTime));
        }
    }

}
