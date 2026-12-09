package me.nagasonic.alkatraz.items.magic.listener;

import me.nagasonic.alkatraz.items.magic.itemstack.MagicItemStack;
import me.nagasonic.alkatraz.items.magic.recipe.AlkatrazRecipe;
import me.nagasonic.alkatraz.items.magic.recipe.Ingredient;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeRegistry;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeType;
import me.nagasonic.alkatraz.items.magic.recipe.adapter.RecipeGate;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Matches shaped recipes whose magic-item ingredients are checked by item
 * definition instead of exact item equality. Native {@code ExactChoice} matching
 * compares the full item NBT, so non-stackable magic items (which carry a unique
 * per-item UUID) never match the native recipe. This listener drives the crafting
 * table for those recipes: it shows the result on {@link PrepareItemCraftEvent}
 * and performs the craft (consuming the matrix) when the result is taken.
 */
public final class MagicItemCraftListener implements Listener {

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepare(PrepareItemCraftEvent event) {
        if (event.getRecipe() instanceof Keyed keyed && RecipeRegistry.get(keyed.getKey()) != null) {
            return;
        }
        AlkatrazRecipe recipe = findMatchingRecipe(event.getInventory().getMatrix());
        if (recipe == null) {
            return;
        }
        Player player = event.getView().getPlayer() instanceof Player p ? p : null;
        if (!RecipeGate.canCraft(player, recipe)) {
            event.getInventory().setResult(null);
            return;
        }
        ItemStack result = recipe.getResult().clone();
        result.setAmount(recipe.getResultAmount());
        event.getInventory().setResult(result);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onResultClick(InventoryClickEvent event) {
        if (!(event.getInventory() instanceof CraftingInventory crafting)) {
            return;
        }
        if (event.getRawSlot() != 0 || event.getSlotType() != InventoryType.SlotType.RESULT) {
            return;
        }
        if (event instanceof CraftItemEvent craft && craft.getRecipe() != null) {
            return;
        }
        Player player = event.getView().getPlayer() instanceof Player p ? p : null;
        if (player == null) {
            return;
        }
        ItemStack[] matrix = crafting.getMatrix();
        AlkatrazRecipe recipe = findMatchingRecipe(matrix);
        if (recipe == null) {
            return;
        }
        if (!RecipeGate.canCraft(player, recipe)) {
            event.setCancelled(true);
            return;
        }
        ClickType click = event.getClick();
        boolean plainClick = click == ClickType.LEFT || click == ClickType.RIGHT
                || click == ClickType.SHIFT_LEFT || click == ClickType.SHIFT_RIGHT;
        if (!plainClick) {
            event.setCancelled(true);
            return;
        }
        ItemStack result = recipe.getResult().clone();
        int take = event.isRightClick() && !event.isShiftClick()
                ? (recipe.getResultAmount() + 1) / 2
                : recipe.getResultAmount();
        result.setAmount(take);
        ItemStack cursor = event.getCursor();
        if (!event.isShiftClick()) {
            boolean mergeable = cursor == null || cursor.getType().isAir()
                    || (cursor.isSimilar(result)
                            && cursor.getAmount() + take <= result.getMaxStackSize());
            if (!mergeable) {
                event.setCancelled(true);
                return;
            }
        }
        event.setCancelled(true);
        for (int i = 0; i < matrix.length; i++) {
            ItemStack cell = matrix[i];
            if (cell == null || cell.getType().isAir()) {
                continue;
            }
            if (cell.getAmount() > 1) {
                ItemStack remaining = cell.clone();
                remaining.setAmount(cell.getAmount() - 1);
                matrix[i] = remaining;
            } else {
                matrix[i] = null;
            }
        }
        crafting.setMatrix(matrix);
        MagicItemStack.refreshUniqueUuid(result);
        if (event.isShiftClick()) {
            player.getInventory().addItem(result).values()
                    .forEach(left -> player.getWorld().dropItemNaturally(player.getLocation(), left));
        } else if (cursor == null || cursor.getType().isAir()) {
            event.setCursor(result);
        } else {
            ItemStack merged = cursor.clone();
            merged.setAmount(cursor.getAmount() + take);
            event.setCursor(merged);
        }
        player.updateInventory();
    }

    private static AlkatrazRecipe findMatchingRecipe(ItemStack[] matrix) {
        Collection<AlkatrazRecipe> candidates = candidateRecipes(matrix);
        for (AlkatrazRecipe recipe : candidates) {
            if (recipe.getType() != RecipeType.SHAPED) {
                continue;
            }
            if (matchesShape(matrix, recipe)) {
                return recipe;
            }
        }
        return null;
    }

    /**
     * Narrows the scan to recipes indexed under every material present in the matrix,
     * plus recipes indexed by a magic ingredient's definition key, plus any recipe the
     * ingredient index could not describe (exact-item matches, which are also unindexed).
     * Magic cells intersect by material like plain cells (type/tag ingredients match by
     * material) and additionally contribute their definition key, so a matrix containing
     * magic items no longer rescans every registered recipe.
     */
    private static Collection<AlkatrazRecipe> candidateRecipes(ItemStack[] matrix) {
        Set<NamespacedKey> candidates = null;
        Set<NamespacedKey> magicDefinitions = new HashSet<>();
        for (ItemStack cell : matrix) {
            if (cell == null || cell.getType().isAir()) continue;
            if (cell.hasItemMeta() && MagicItemStack.isMagicItem(cell)) {
                MagicItemStack.readDefinitionKey(cell).ifPresent(magicDefinitions::add);
            }
            Set<NamespacedKey> byMaterial = RecipeRegistry.getByIngredient(cell.getType());
            if (byMaterial.isEmpty()) {
                candidates = null;
                break;
            }
            if (candidates == null) {
                candidates = new HashSet<>(byMaterial);
            } else {
                candidates.retainAll(byMaterial);
                if (candidates.isEmpty()) {
                    break;
                }
            }
        }
        List<AlkatrazRecipe> recipes = new ArrayList<>();
        if (candidates != null) {
            for (NamespacedKey key : candidates) {
                AlkatrazRecipe recipe = RecipeRegistry.get(key);
                if (recipe != null) {
                    recipes.add(recipe);
                }
            }
        }
        for (NamespacedKey definition : magicDefinitions) {
            for (NamespacedKey key : RecipeRegistry.getByMagicDefinition(definition)) {
                AlkatrazRecipe recipe = RecipeRegistry.get(key);
                if (recipe != null && !recipes.contains(recipe)) {
                    recipes.add(recipe);
                }
            }
        }
        for (NamespacedKey key : RecipeRegistry.getUnindexed()) {
            AlkatrazRecipe recipe = RecipeRegistry.get(key);
            if (recipe != null && !recipes.contains(recipe)) {
                recipes.add(recipe);
            }
        }
        return recipes;
    }

    private static boolean matchesShape(ItemStack[] matrix, AlkatrazRecipe recipe) {
        String[] shape = recipe.getShape();
        Map<Character, Ingredient> ingredients = recipe.getIngredientMap();
        if (shape == null || shape.length == 0 || ingredients == null) {
            return false;
        }
        int rows = shape.length;
        int cols = 0;
        for (String row : shape) {
            cols = Math.max(cols, row.length());
        }
        // Player 2x2 grid has 4 cells; crafting table has 9. Missing cells read as empty.
        int grid = matrix.length == 4 ? 2 : 3;
        if (rows > grid || cols > grid) {
            return false;
        }
        for (int dy = 0; dy <= grid - rows; dy++) {
            for (int dx = 0; dx <= grid - cols; dx++) {
                if (matchesAt(matrix, shape, ingredients, dx, dy, grid)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean matchesAt(ItemStack[] matrix, String[] shape,
                                     Map<Character, Ingredient> ingredients, int dx, int dy, int grid) {
        for (int row = 0; row < grid; row++) {
            for (int col = 0; col < grid; col++) {
                int index = row * grid + col;
                ItemStack cell = index < matrix.length ? matrix[index] : null;
                char ch = ' ';
                int sr = row - dy;
                int sc = col - dx;
                if (sr >= 0 && sr < shape.length && sc >= 0 && sc < shape[sr].length()) {
                    ch = shape[sr].charAt(sc);
                }
                if (ch == ' ') {
                    if (cell != null && !cell.getType().isAir()) {
                        return false;
                    }
                } else {
                    Ingredient ingredient = ingredients.get(ch);
                    if (ingredient == null || !ingredient.matches(cell)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }
}
