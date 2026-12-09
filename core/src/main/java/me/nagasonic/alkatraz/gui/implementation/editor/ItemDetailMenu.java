package me.nagasonic.alkatraz.gui.implementation.editor;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.dom.Permission;
import me.nagasonic.alkatraz.api.magic.definition.ItemDefinition;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.api.magic.instance.MagicItemInstance;
import me.nagasonic.alkatraz.api.magic.registry.MagicItemRegistries;
import me.nagasonic.alkatraz.api.magic.registry.MagicKeys;
import me.nagasonic.alkatraz.commands.AlkatrazCommand;
import me.nagasonic.alkatraz.gui.Menu;
import me.nagasonic.alkatraz.gui.implementation.RecipeDetailMenu;
import me.nagasonic.alkatraz.gui.implementation.recipe.RecipesPermissions;
import me.nagasonic.alkatraz.gui.implementation.recipe.RecipeListMenu;
import me.nagasonic.alkatraz.items.magic.MagicItemBootstrap;
import me.nagasonic.alkatraz.items.magic.itemstack.MagicItemStack;
import me.nagasonic.alkatraz.items.magic.recipe.AlkatrazRecipe;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeCategory;
import me.nagasonic.alkatraz.items.magic.recipe.RecipeRegistry;
import me.nagasonic.alkatraz.texturepack.TexturePackManager;
import me.nagasonic.alkatraz.util.ColorFormat;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class ItemDetailMenu extends Menu {

    private static LangManager lang() { return Alkatraz.getLangManager(); }

    private static final int PREVIEW_SLOT = 22;
    private static final int SAVE_SLOT = 39;
    private static final int FIELD_SLOT_UNBREAKABLE = 15;
    private static final int FIELD_SLOT_HIDE_ATTRIBUTES = 16;

    final ItemDefinition definition;
    final String defKey;
    private final EditorSession session;
    private final AlkatrazRecipe sourceRecipe;
    private boolean needsSave;

    public ItemDetailMenu(Player viewer, ItemDefinition definition, String defKey) {
        this(viewer, definition, defKey, null);
    }

    public ItemDetailMenu(Player viewer, ItemDefinition definition, String defKey, AlkatrazRecipe sourceRecipe) {
        super(viewer, packTitle("item_detail", lang().get("editor.edit_title", "key", defKey)), 45);
        this.definition = definition;
        this.defKey = defKey;
        this.session = EditorSession.get(viewer.getUniqueId());
        this.needsSave = false;
        this.sourceRecipe = sourceRecipe;
    }

    @Override
    protected void build() {
        fillAll();

        inventory.setItem(PREVIEW_SLOT, createPreviewItem());

        inventory.setItem(10, createFieldItem(Material.NAME_TAG, "editor_display_name", lang().get("editor.display_name"),
                lang().get("editor.current_value", "value", getConfigString("display_name", definition.getKey().getKey())),
                lang().get("editor.click_edit"), "edit_display_name"));
        inventory.setItem(11, createFieldItem(Material.WRITABLE_BOOK, "editor_lore", lang().get("editor.lore"),
                lang().get("editor.lines_count", "count", getConfigListSize("lore")), lang().get("editor.click_edit"), "edit_lore"));
        inventory.setItem(12, createFieldItem(Material.BRICK, "editor_material", lang().get("editor.material"),
                lang().get("editor.current_value", "value", getConfigString("material", definition.visual().material().name())),
                lang().get("editor.click_edit"), "edit_material"));
        inventory.setItem(13, createFieldItem(Material.LEATHER, "editor_dye_color", lang().get("editor.dye_color"),
                lang().get("editor.current_value", "value", getConfigString("dye_color", "none")),
                lang().get("editor.click_edit"), "edit_dye_color"));
        inventory.setItem(14, createFieldItem(Material.REPEATER, "editor_custom_model_data", lang().get("editor.custom_model_data"),
                lang().get("editor.current_value", "value", getConfigInt("custom_model_data", 0)),
                lang().get("editor.click_edit"), "edit_cmd"));
        inventory.setItem(FIELD_SLOT_UNBREAKABLE, createUnbreakableField());
        inventory.setItem(FIELD_SLOT_HIDE_ATTRIBUTES, createHideAttributesField());

        inventory.setItem(19, createFieldItem(Material.CRAFTING_TABLE, "editor_components", lang().get("editor.components"),
                lang().get("editor.components_count", "count", getConfigListSize("components")), lang().get("editor.click_edit"), "edit_components"));
        inventory.setItem(20, createFieldItem(Material.GOLD_NUGGET, "editor_attributes", lang().get("editor.attributes"),
                lang().get("editor.attributes_count", "count", getConfigSectionSize("attributes")), lang().get("editor.click_edit"), "edit_attributes"));
        inventory.setItem(21, createFieldItem(Material.IRON_NUGGET, "editor_vanilla_attributes", lang().get("editor.vanilla_attributes"),
                lang().get("editor.attributes_count", "count", getConfigSectionSize("vanilla_attributes")), lang().get("editor.click_edit"), "edit_vanilla_attributes"));
        inventory.setItem(23, createFieldItem(Material.ENCHANTED_BOOK, "editor_max_engravings", lang().get("editor.max_engravings"),
                lang().get("editor.current_value", "value", getConfigInt("max_engravings", 1)),
                lang().get("editor.click_edit"), "edit_max_engravings"));
        inventory.setItem(24, createFieldItem(Material.PAPER, "editor_spell_id", lang().get("editor.spell_id"),
                lang().get("editor.current_value", "value", getConfigString("spell_id", "none")),
                lang().get("editor.click_edit"), "edit_spell_id"));
        inventory.setItem(25, createFieldItem(Material.REDSTONE, "editor_triggers", lang().get("editor.triggers"),
                lang().get("editor.triggers_count", "count", getConfigListSize("triggers")), lang().get("editor.click_edit"), "edit_triggers"));

        inventory.setItem(28, createFieldItem(Material.CRAFTING_TABLE, "editor_recipe_shape", lang().get("editor.recipe_shape"),
                lang().get("editor.configure_shape_grid"), lang().get("editor.click_edit"), "edit_recipe_shape"));
        inventory.setItem(29, createFieldItem(Material.HOPPER, "editor_recipe_ingredients", lang().get("editor.recipe_ingredients"),
                lang().get("editor.configure_ingredients"), lang().get("editor.click_edit"), "edit_recipe_ingredients"));
        inventory.setItem(30, createFieldItem(Material.BOOK, "editor_recipe_requirements", lang().get("editor.recipe_requirements"),
                lang().get("editor.requirements_count", "count", getRecipeRequirementsCount()), lang().get("editor.click_edit"), "edit_requirements"));

        inventory.setItem(SAVE_SLOT, createSaveItem());
        inventory.setItem(40, createActionItem(Material.YELLOW_DYE, "editor_reload", lang().get("editor.reload"),
                lang().get("editor.reload_lore"), "", "reload"));
        inventory.setItem(41, createActionItem(Material.BARRIER, "back_button", lang().get("common.back"),
                lang().get("editor.back_to_items_lore"), "", "back"));
        inventory.setItem(43, createActionItem(Material.EMERALD, "editor_get_item", lang().get("editor.get_item"),
                lang().get("editor.get_item_lore"), "", "get_item"));
    }

    private ItemStack createUnbreakableField() {
        return createFieldItem(Material.SHIELD, "editor_unbreakable", lang().get("editor.unbreakable"),
                lang().get("editor.current_value", "value", getConfigBool("unbreakable", false)),
                lang().get("editor.click_toggle"), "toggle_unbreakable");
    }

    private ItemStack createHideAttributesField() {
        return createFieldItem(Material.ENDER_EYE, "editor_hide_attributes", lang().get("editor.hide_attributes"),
                lang().get("editor.current_value", "value", getConfigBool("hide_attributes", true)),
                lang().get("editor.click_toggle"), "toggle_hide_attributes");
    }

    private ItemStack createSaveItem() {
        return createActionItem(Material.LIME_DYE, "editor_save", lang().get("editor.save"),
                lang().get("editor.save_lore"),
                needsSave ? lang().get("recipes.edit.save_unsaved") : "", "save");
    }

    private ItemStack createPreviewItem() {
        MagicItemInstance instance = MagicItemInstance.createDefault(definition.getKey());
        ItemStack display = MagicItemStack.create(definition, instance);
        ItemMeta meta = display.getItemMeta();
        if (meta != null) {
            List<String> lore = meta.getLore();
            if (lore == null) lore = new ArrayList<>();
            lore.add("");
            lore.add(ColorFormat.format("&8" + MagicKeys.format(definition.getKey())));
            meta.setLore(lore);
            display.setItemMeta(meta);
        }
        setMenuData(display, "action", "preview");
        return display;
    }

    private ItemStack createFieldItem(Material material, String guiModel, String displayName, String... loreLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(displayName);
            List<String> lore = new ArrayList<>();
            for (String line : loreLines) {
                if (line != null && !line.isEmpty()) {
                    lore.add(ColorFormat.format(line));
                }
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        TexturePackManager.applyGuiModel(item, guiModel);
        return item;
    }

    private ItemStack createActionItem(Material material, String guiModel, String displayName, String... loreLines) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(displayName);
            List<String> lore = new ArrayList<>();
            for (String line : loreLines) {
                if (line != null && !line.isEmpty()) {
                    lore.add(ColorFormat.format(line));
                }
            }
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        TexturePackManager.applyGuiModel(item, guiModel);
        return item;
    }

    @Override
    protected boolean handleClick(InventoryClickEvent event, ItemStack clicked) {
        if (clicked == null || clicked.getType() == Material.AIR) return true;

        int slot = event.getRawSlot();
        if (slot == PREVIEW_SLOT) return true;

        if (slot == 15) { toggleUnbreakable(); return true; }
        if (slot == 16) { toggleHideAttributes(); return true; }
        if (slot == 39) { handleSave(); return true; }
        if (slot == 40) { handleReload(); return true; }
        if (slot == 41) { handleBack(); return true; }
        if (slot == 43) { handleGetItem(); return true; }

        if (slot == 10) { promptChat("edit_display_name", lang().get("editor.prompt_display_name")); return true; }
        if (slot == 11) { new LoreSubMenu(viewer, this).open(); return true; }
        if (slot == 12) { promptChat("edit_material", lang().get("editor.prompt_material")); return true; }
        if (slot == 13) { promptChat("edit_dye_color", lang().get("editor.prompt_dye_color")); return true; }
        if (slot == 14) { promptChat("edit_cmd", lang().get("editor.prompt_custom_model_data")); return true; }
        if (slot == 19) { new ComponentsSubMenu(viewer, this).open(); return true; }
        if (slot == 20) { new AttributesSubMenu(viewer, this, "attributes").open(); return true; }
        if (slot == 21) { new AttributesSubMenu(viewer, this, "vanilla_attributes").open(); return true; }
        if (slot == 23) { promptChat("edit_max_engravings", lang().get("editor.prompt_max_engravings")); return true; }
        if (slot == 24) { promptChat("edit_spell_id", lang().get("editor.prompt_spell_id")); return true; }
        if (slot == 25) { viewer.sendMessage(lang().get("editor.triggers_not_implemented")); return true; }
        if (slot == 28) { new RecipeSubMenu(viewer, this).open(); return true; }
        if (slot == 29) { new RecipeSubMenu(viewer, this).open(); return true; }
        if (slot == 30) { new RequirementsSubMenu(viewer, this).open(); return true; }

        return true;
    }

    private void promptChat(String action, String message) {
        if (!mayEdit()) {
            viewer.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (session == null) {
            viewer.sendMessage(lang().get("editor.no_session"));
            return;
        }
        viewer.closeInventory();
        session.setPendingChatAction(action);
        EditorChatHandler.prompt(viewer, message, this);
    }

    private void toggleUnbreakable() {
        boolean current = session.config().getBoolean("unbreakable", false);
        session.config().set("unbreakable", !current);
        needsSave = true;
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_ON, 1.0f, 1.0f);
        refreshSlot(FIELD_SLOT_UNBREAKABLE, createUnbreakableField());
        refreshSlot(SAVE_SLOT, createSaveItem());
    }

    private void toggleHideAttributes() {
        boolean current = session.config().getBoolean("hide_attributes", true);
        session.config().set("hide_attributes", !current);
        needsSave = true;
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_ON, 1.0f, 1.0f);
        refreshSlot(FIELD_SLOT_HIDE_ATTRIBUTES, createHideAttributesField());
        refreshSlot(SAVE_SLOT, createSaveItem());
    }

    public void markNeedsSave() {
        this.needsSave = true;
    }

    AlkatrazRecipe sourceRecipe() { return sourceRecipe; }

    /** Entry gates are the editor command, or recipe-edit when opened from a recipe. */
    boolean mayEdit() {
        if (Permission.hasPermission(viewer, Permission.COMMAND_EDITOR)) return true;
        return sourceRecipe != null
                && RecipesPermissions.canEdit(viewer, RecipeCategory.of(sourceRecipe.getType()));
    }

    private void handleSave() {
        if (!mayEdit()) {
            viewer.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        if (!session.save()) return;
        needsSave = false;
        viewer.sendMessage(lang().get("editor.saved", "key", defKey));
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_ANVIL_USE, 1.0f, 1.0f);
        MagicItemBootstrap.reload();
        AlkatrazCommand.refreshStaticCompletions();
        // Reopen with the fresh definition for this viewer only; a full
        // "alkatraz reload" would close every menu (including this one).
        var fresh = MagicItemRegistries.ITEM_DEFINITIONS.get(definition.getKey());
        if (fresh.isPresent()) {
            new ItemDetailMenu(viewer, fresh.get(), defKey, sourceRecipe).open();
        } else {
            refresh();
        }
    }

    private void handleReload() {
        session.reload();
        needsSave = false;
        viewer.sendMessage(lang().get("editor.reloaded", "key", defKey));
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_ON, 1.0f, 1.0f);
        refresh();
    }

    private void handleBack() {
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_ON, 1.0f, 1.0f);
        if (sourceRecipe != null) {
            EditorSession.remove(viewer.getUniqueId());
            AlkatrazRecipe fresh = RecipeRegistry.get(sourceRecipe.getKey());
            if (fresh != null) {
                new RecipeDetailMenu(viewer, fresh).open();
            } else {
                new RecipeListMenu(viewer, RecipeCategory.of(sourceRecipe.getType())).open();
            }
            return;
        }
        new ItemEditorMenu(viewer).open();
    }

    private void handleGetItem() {
        if (!mayEdit()) {
            viewer.sendMessage(lang().get("commands.no_permission"));
            return;
        }
        MagicItemInstance instance = MagicItemInstance.createDefault(definition.getKey());
        ItemStack stack = MagicItemStack.create(definition, instance);
        viewer.getInventory().addItem(stack)
                .values().forEach(leftover ->
                        viewer.getWorld().dropItemNaturally(viewer.getLocation(), leftover));
        viewer.sendMessage(lang().get("editor.given_item", "key", defKey));
        viewer.playSound(viewer.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 1.0f);
    }

    private String getConfigString(String path, String fallback) {
        String val = session.config().getString(path);
        return val != null ? val : fallback;
    }

    private int getConfigInt(String path, int fallback) {
        return session.config().getInt(path, fallback);
    }

    private boolean getConfigBool(String path, boolean fallback) {
        return session.config().getBoolean(path, fallback);
    }

    private int getConfigListSize(String path) {
        List<?> list = session.config().getList(path);
        return list != null ? list.size() : 0;
    }

    private int getConfigSectionSize(String path) {
        var section = session.config().getConfigurationSection(path);
        if (section == null) return 0;
        return section.getKeys(false).size();
    }

    private int getRecipeRequirementsCount() {
        List<?> reqs = session.config().getList("requirements");
        if (reqs != null) return reqs.size();
        var sec = session.config().getConfigurationSection("requirements");
        if (sec != null) return sec.getKeys(false).size();
        return 0;
    }
}
