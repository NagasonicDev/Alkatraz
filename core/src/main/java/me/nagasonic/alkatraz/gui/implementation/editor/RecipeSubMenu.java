package me.nagasonic.alkatraz.gui.implementation.editor;

import me.nagasonic.alkatraz.api.magic.registry.MagicKeys;
import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.gui.Menu;
import me.nagasonic.alkatraz.texturepack.TexturePackManager;
import me.nagasonic.alkatraz.gui.implementation.recipe.RecipeChatHandler;
import me.nagasonic.alkatraz.gui.implementation.recipe.RecipeEditorSession;
import me.nagasonic.alkatraz.items.magic.itemstack.MagicItemStack;
import me.nagasonic.alkatraz.items.magic.recipe.AlkatrazRecipe;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeRegistry;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeType;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.util.ColorFormat;
import me.nagasonic.alkatraz.util.MaterialCompat;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;
import java.util.Arrays;

public class RecipeSubMenu extends Menu {

    private static LangManager lang() { return Alkatraz.getLangManager(); }

    private static final int[] GRID_SLOTS = {10, 11, 12, 19, 20, 21, 28, 29, 30};
    private static final int DEF_SLOT = 32;
    private static final int SAVE_SLOT = 38;
    private static final int BACK_SLOT = 42;

    private final ItemDetailMenu parent;
    private final EditorSession session;
    /** Recipe producing this item, found by result definition; null shows the empty state and never writes. */
    private final AlkatrazRecipe recipeData;
    /** The recipe's own edit session/file; null when no recipe produces this item. */
    private final RecipeEditorSession recipeSession;
    private Map<Character, String> ingredients;
    private String[] recipeShape;

    public RecipeSubMenu(Player viewer, ItemDetailMenu parent) {
        super(viewer, packTitle("recipe_sub", ColorFormat.format(lang().get("editor.edit_recipe_title"))), 45);
        this.parent = parent;
        this.session = EditorSession.get(viewer.getUniqueId());
        this.ingredients = new LinkedHashMap<>();
        this.recipeData = findRecipeForItem(session != null ? session.defKey() : null);
        RecipeEditorSession existing = RecipeEditorSession.get(viewer.getUniqueId());
        this.recipeSession = recipeData == null ? null
                : (existing != null && existing.key().equals(recipeData.getKey())
                        ? existing
                        : RecipeEditorSession.start(viewer, recipeData.getKey()));
        loadRecipeFromManager();
    }

    private static AlkatrazRecipe findRecipeForItem(String defKey) {
        if (defKey == null) return null;
        NamespacedKey itemKey = MagicKeys.parse(defKey).orElseGet(() -> MagicKeys.alkatraz(defKey));
        for (AlkatrazRecipe candidate : RecipeRegistry.getAll()) {
            if (itemKey.equals(MagicItemStack.readDefinitionKey(candidate.getResult()).orElse(null))) {
                return candidate;
            }
        }
        return null;
    }

    private void loadRecipeFromManager() {
        if (recipeData == null) {
            this.recipeShape = new String[0];
            return;
        }
        this.recipeShape = recipeData.getShape();
        if (recipeData.getIngredientMap() != null) {
            for (Map.Entry<Character, me.nagasonic.alkatraz.items.magic.recipe.Ingredient> entry
                    : recipeData.getIngredientMap().entrySet()) {
                ingredients.put(entry.getKey(), RecipeEditorSession.serializeIngredient(entry.getValue()));
            }
        }
    }

    @Override
    protected void build() {
        fillAll();

        // Use the recipeShape field instead of loading from config
        List<String> shape = recipeShape != null ? Arrays.asList(recipeShape) : new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            int row = i / 3;
            int col = i % 3;
            char c = ' ';
            if (row < shape.size() && col < shape.get(row).length()) {
                c = shape.get(row).charAt(col);
            }
            inventory.setItem(GRID_SLOTS[i], createGridSlot(c));
        }

        inventory.setItem(DEF_SLOT, createDefinitionDisplay());
        inventory.setItem(SAVE_SLOT, createSaveButton());
        inventory.setItem(BACK_SLOT, createBackButton());
    }

    private ItemStack createGridSlot(char c) {
        ItemStack item;
        if (c == ' ') {
            item = new ItemStack(Material.BARRIER);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(lang().get("editor.recipe_empty"));
                List<String> lore = new ArrayList<>();
                lore.add(lang().get("editor.recipe_click_set_ingredient"));
                meta.setLore(lore);
                item.setItemMeta(meta);
            }
        } else {
            String matName = ingredients.getOrDefault(c, "?");
            Material mat = MaterialCompat.resolve(matName);
            if (mat == null || mat == Material.AIR) mat = Material.STONE;
            item = new ItemStack(mat);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(lang().get("editor.recipe_char", "char", String.valueOf(c)));
                List<String> lore = new ArrayList<>();
                lore.add(lang().get("editor.recipe_material", "material", matName));
                lore.add("");
                lore.add(lang().get("editor.recipe_left_click_change"));
                lore.add(lang().get("editor.recipe_right_click_clear"));
                meta.setLore(lore);
                item.setItemMeta(meta);
            }
        }
        setMenuData(item, "grid_char", String.valueOf(c));
        return item;
    }

    private ItemStack createDefinitionDisplay() {
        String defKey = session.defKey();
        ItemStack item = new ItemStack(Material.NAME_TAG);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(lang().get("editor.recipe_item", "key", defKey));
            List<String> lore = new ArrayList<>();
            lore.add(lang().get("editor.recipe_result_hint"));
            if (recipeData == null) {
                lore.add(lang().get("editor.recipe_no_recipe"));
            }
            lore.add("");
            lore.add(lang().get("editor.recipe_current_ingredients"));
            for (Map.Entry<Character, String> e : ingredients.entrySet()) {
                lore.add(lang().get("editor.recipe_ingredient_entry", "char", e.getKey(), "value", e.getValue()));
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        TexturePackManager.applyGuiModel(item, "editor_entry_recipe_key");
        return item;
    }

    private ItemStack createSaveButton() {
        ItemStack item = new ItemStack(Material.LIME_CONCRETE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(lang().get("editor.save_recipe"));
            List<String> lore = new ArrayList<>();
            lore.add(lang().get("editor.recipe_save_hint"));
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        TexturePackManager.applyGuiModel(item, "confirm_button");
        setMenuData(item, "action", "save_recipe");
        return item;
    }

    private ItemStack createBackButton() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(lang().get("common.back"));
            item.setItemMeta(meta);
        }
        TexturePackManager.applyGuiModel(item, "back_button");
        setMenuData(item, "action", "back");
        return item;
    }

    @Override
    protected boolean handleClick(InventoryClickEvent event, ItemStack clicked) {
        if (clicked == null || clicked.getType() == Material.AIR) return true;
        int slot = event.getRawSlot();

        if (slot == BACK_SLOT) {
            handleBack();
            return true;
        }

        if (slot == SAVE_SLOT) {
            handleSave();
            return true;
        }

        for (int i = 0; i < GRID_SLOTS.length; i++) {
            if (slot == GRID_SLOTS[i]) {
                handleGridClick(i, event.isRightClick());
                return true;
            }
        }

        return true;
    }

    private void handleGridClick(int gridIndex, boolean rightClick) {
        if (recipeSession == null || recipeData == null) {
            viewer.sendMessage(lang().get("editor.recipe_no_recipe"));
            return;
        }
        if (recipeData.getType() != RecipeType.SHAPED) {
            viewer.sendMessage(lang().get("editor.recipe_not_shaped"));
            return;
        }
        // Use the recipeShape array instead of loading from config
        List<String> shape = new ArrayList<>(recipeShape != null ? Arrays.asList(recipeShape) : new ArrayList<>());
        int row = gridIndex / 3;
        int col = gridIndex % 3;

        if (rightClick) {
            if (row < shape.size()) {
                String line = shape.get(row);
                if (col < line.length() && line.charAt(col) != ' ') {
                    char c = line.charAt(col);
                    StringBuilder sb = new StringBuilder(line);
                    sb.setCharAt(col, ' ');
                    shape.set(row, sb.toString());
                    recipeShape = shape.toArray(new String[0]);
                    recipeSession.config().set("shape", shape);
                    refresh();
                }
            }
            return;
        }

        char currentChar = ' ';
        if (row < shape.size() && col < shape.get(row).length()) {
            currentChar = shape.get(row).charAt(col);
        }

        if (currentChar == ' ') {
            char newChar = findNextChar();
            if (newChar == 0) {
                viewer.sendMessage(lang().get("editor.recipe_too_many_types"));
                return;
            }
            while (row >= shape.size()) {
                shape.add("   ");
            }
            StringBuilder sb = new StringBuilder(shape.get(row));
            sb.setCharAt(col, newChar);
            shape.set(row, sb.toString());
            recipeShape = shape.toArray(new String[0]);
            recipeSession.config().set("shape", shape);
            int maxLen = shape.stream().mapToInt(String::length).max().orElse(3);
            for (int r = 0; r < shape.size(); r++) {
                while (shape.get(r).length() < maxLen) {
                    shape.set(r, shape.get(r) + " ");
                }
            }
            recipeShape = shape.toArray(new String[0]);
            recipeSession.config().set("shape", shape);
            promptIngredient(newChar);
        } else {
            promptIngredient(currentChar);
        }
    }

    private void promptIngredient(char assignedChar) {
        viewer.closeInventory();
        RecipeChatHandler.prompt(viewer,
                lang().get("editor.prompt_recipe_ingredient", "char", assignedChar),
                (p, value) -> {
                    if (value.equalsIgnoreCase("cancel")) {
                        // fall through to reopen without changes
                    } else {
                        Material mat = MaterialCompat.resolve(value.trim());
                        if (mat == null || mat == Material.AIR) {
                            p.sendMessage(lang().get("editor.chat.invalid_material", "value", value.trim()));
                        } else if (recipeSession != null) {
                            recipeSession.config().set("ingredients." + assignedChar, mat.name());
                            p.sendMessage(lang().get("editor.chat.set_ingredient",
                                    "char", assignedChar, "value", mat.name()));
                        }
                    }
                    new RecipeSubMenu(viewer, parent).open();
                });
    }

    private char findNextChar() {
        // Use the recipeShape field instead of loading from config
        List<String> shape = recipeShape != null ? Arrays.asList(recipeShape) : new ArrayList<>();
        Set<Character> used = new HashSet<>();
        if (ingredients != null) {
            used.addAll(ingredients.keySet());
        }
        for (String line : shape) {
            for (char c : line.toCharArray()) {
                if (c != ' ') used.add(c);
            }
        }
        for (char c = 'A'; c <= 'Z'; c++) {
            if (!used.contains(c)) return c;
        }
        return 0;
    }

    private void handleSave() {
        if (!parent.mayEdit()) {
            viewer.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (recipeSession == null || recipeData == null) {
            viewer.sendMessage(lang().get("editor.recipe_no_recipe"));
            return;
        }
        String error = recipeSession.validate();
        if (error != null) {
            viewer.sendMessage(lang().get(error));
            return;
        }
        if (!recipeSession.save()) return;
        recipeSession.returnDropItems(viewer);
        NamespacedKey key = recipeData.getKey();
        RecipeEditorSession.remove(viewer.getUniqueId());
        if (!RecipeRegistry.reloadRecipe(key)) {
            RecipeRegistry.reload();
        }
        viewer.sendMessage(lang().get("editor.recipe_saved"));
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_ANVIL_USE, 1.0f, 1.0f);
        refresh();
    }

    private void handleBack() {
        if (recipeSession != null && RecipeEditorSession.get(viewer.getUniqueId()) == recipeSession) {
            RecipeEditorSession.remove(viewer.getUniqueId());
        }
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_ON, 1.0f, 1.0f);
        new ItemDetailMenu(viewer, parent.definition, parent.defKey, parent.sourceRecipe()).open();
    }
}
