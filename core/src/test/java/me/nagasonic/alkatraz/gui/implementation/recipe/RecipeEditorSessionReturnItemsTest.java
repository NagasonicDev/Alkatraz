package me.nagasonic.alkatraz.gui.implementation.recipe;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RecipeEditorSessionReturnItemsTest {

    @Test
    void collectReturnItemsCombinesDropsAndPlacedSkippingAir() {
        ItemStack staged = new ItemStack(Material.STONE, 2);
        ItemStack placed = new ItemStack(Material.DIAMOND, 1);
        List<ItemStack> items = RecipeEditorSession.collectReturnItems(
                Map.of(22, staged, 20, new ItemStack(Material.AIR)),
                List.of(placed));

        assertEquals(2, items.size());
        assertEquals(Material.STONE, items.get(0).getType());
        assertEquals(2, items.get(0).getAmount());
        assertEquals(Material.DIAMOND, items.get(1).getType());
    }

    @Test
    void collectReturnItemsClonesSoSourcesStayIntact() {
        ItemStack staged = new ItemStack(Material.STONE, 3);
        List<ItemStack> items = RecipeEditorSession.collectReturnItems(Map.of(22, staged), List.of());

        items.get(0).setAmount(1);
        assertEquals(3, staged.getAmount());
    }

    @Test
    void collectReturnItemsHandlesEmpty() {
        assertEquals(List.of(), RecipeEditorSession.collectReturnItems(Map.of(), List.of()));
    }
}
