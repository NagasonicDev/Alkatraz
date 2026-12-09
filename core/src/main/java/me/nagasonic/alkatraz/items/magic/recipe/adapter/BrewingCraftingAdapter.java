package me.nagasonic.alkatraz.items.magic.recipe.adapter;

import me.nagasonic.alkatraz.items.magic.recipe.AlkatrazRecipe;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeRegistry;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeType;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import me.nagasonic.alkatraz.items.magic.itemstack.MagicItemStack;
import org.bukkit.event.inventory.BrewEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.BrewerInventory;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Set;

public class BrewingCraftingAdapter implements CraftingTypeAdapter {

    @Override
    public RecipeType type() {
        return RecipeType.BREWING;
    }

    @Override
    public void registerNative(AlkatrazRecipe recipe) {
        // No native Bukkit brewing recipe registry exists; brewing recipes are applied
        // via BrewEvent interception.
    }

    @Override
    public void onPrepare(PrepareItemCraftEvent event) {
    }

    @Override
    public void onBrew(BrewEvent event) {
        BrewerInventory contents = event.getContents();
        ItemStack ingredient = contents.getIngredient();
        if (ingredient == null) return;
        List<ItemStack> results = event.getResults();
        for (int i = 0; i < results.size(); i++) {
            ItemStack input = contents.getItem(i);
            if (input == null || input.getType().isAir()) continue;
            AlkatrazRecipe recipe = findRecipe(input, ingredient);
            if (recipe == null) continue;
            Player player = null;
            for (var viewer : contents.getViewers()) {
                if (viewer instanceof Player p) { player = p; break; }
            }
            if (!RecipeGate.canCraft(player, recipe)) {
                event.setCancelled(true);
                return;
            }
            ItemStack stamped = RecipeGate.stampFreshResult(recipe.getResult());
            results.set(i, stamped != null ? stamped : recipe.getResult().clone());
        }
    }

    /** Rechecks the gate for the player actually taking a bottle (BrewEvent only saw the first viewer). */
    @Override
    public void onResultClick(InventoryClickEvent event) {
        Player player = event.getView().getPlayer() instanceof Player p ? p : null;
        ItemStack current = event.getCurrentItem();
        if (current == null || current.getType().isAir()) return;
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
        for (NamespacedKey key : RecipeRegistry.getByStation(RecipeType.BREWING)) {
            AlkatrazRecipe recipe = RecipeRegistry.get(key);
            if (recipe == null) continue;
            var resultDef = MagicItemStack.readDefinitionKey(recipe.getResult());
            if (currentDef.isPresent() || resultDef.isPresent()) {
                if (currentDef.equals(resultDef)) return recipe;
            } else if (current.isSimilar(recipe.getResult())) {
                return recipe;
            }
        }
        return null;
    }

    private AlkatrazRecipe findRecipe(ItemStack input, ItemStack ingredient) {
        Set<NamespacedKey> keys = RecipeRegistry.getByStation(RecipeType.BREWING);
        if (keys.isEmpty()) return null;
        for (NamespacedKey key : keys) {
            AlkatrazRecipe recipe = RecipeRegistry.get(key);
            if (recipe == null) continue;
            if (recipe.getInput() != null && recipe.getAddition() != null
                    && input.isSimilar(recipe.getInput())
                    && ingredient.isSimilar(recipe.getAddition())) {
                return recipe;
            }
        }
        return null;
    }
}
