package me.nagasonic.alkatraz.gui.implementation.editor;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.gui.Menu;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.util.ColorFormat;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.List;

public class LoreSubMenu extends Menu {

    private static LangManager lang() { return Alkatraz.getLangManager(); }

    private static final int[] LORE_SLOTS = {10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34};
    private static final int ADD_SLOT = 38;
    private static final int BACK_SLOT = 42;

    private final ItemDetailMenu parent;
    private final EditorSession session;
    private List<String> lore;

    public LoreSubMenu(Player viewer, ItemDetailMenu parent) {
        super(viewer, packTitle("lore", ColorFormat.format(lang().get("editor.edit_lore_title"))), 45);
        this.parent = parent;
        this.session = EditorSession.get(viewer.getUniqueId());
        this.lore = new ArrayList<>(session.config().getStringList("lore"));
    }

    @Override
    protected void build() {
        fillAll();

        for (int i = 0; i < LORE_SLOTS.length && i < lore.size(); i++) {
            inventory.setItem(LORE_SLOTS[i], createLoreLineItem(i));
        }

        inventory.setItem(ADD_SLOT, createAddButton());
        inventory.setItem(BACK_SLOT, createBackButton());
    }

    private ItemStack createLoreLineItem(int index) {
        ItemStack item = new ItemStack(Material.PAPER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(lang().get("editor.line", "line", (index + 1)));
            List<String> lineLore = new ArrayList<>();
            lineLore.add(ColorFormat.format("&7" + lore.get(index)));
            lineLore.add("");
            lineLore.add(lang().get("editor.left_click_edit"));
            lineLore.add(lang().get("editor.right_click_delete"));
            meta.setLore(lineLore);
            item.setItemMeta(meta);
        }
        me.nagasonic.alkatraz.texturepack.TexturePackManager.applyGuiModel(item, "editor_entry_lore");
        setMenuData(item, "lore_index", index);
        return item;
    }

    private ItemStack createAddButton() {
        ItemStack item = new ItemStack(Material.LIME_CONCRETE);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(lang().get("editor.add_line"));
            List<String> lore = new ArrayList<>();
            lore.add(lang().get("editor.add_lore_line_hint"));
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        me.nagasonic.alkatraz.texturepack.TexturePackManager.applyGuiModel(item, "editor_add");
        setMenuData(item, "action", "add");
        return item;
    }

    private ItemStack createBackButton() {
        ItemStack item = new ItemStack(Material.BARRIER);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(lang().get("common.back"));
            item.setItemMeta(meta);
        }
        me.nagasonic.alkatraz.texturepack.TexturePackManager.applyGuiModel(item, "back_button");
        setMenuData(item, "action", "back");
        return item;
    }

    @Override
    protected boolean handleClick(InventoryClickEvent event, ItemStack clicked) {
        if (clicked == null || clicked.getType() == Material.AIR) return true;
        int slot = event.getRawSlot();

        if (slot == BACK_SLOT) {
            saveAndReturn();
            return true;
        }

        if (slot == ADD_SLOT) {
            handleAdd();
            return true;
        }

        for (int i = 0; i < LORE_SLOTS.length && i < lore.size(); i++) {
            if (slot == LORE_SLOTS[i]) {
                if (event.isRightClick()) {
                    handleDelete(i);
                } else {
                    handleEdit(i);
                }
                return true;
            }
        }

        return true;
    }

    private void handleAdd() {
        viewer.closeInventory();
        parent.markNeedsSave();
        session.setPendingChatAction("add_lore_line");
        EditorChatHandler.prompt(viewer, lang().get("editor.prompt_add_lore"), parent, () -> new LoreSubMenu(viewer, parent).open());
    }

    private void handleEdit(int index) {
        viewer.closeInventory();
        parent.markNeedsSave();
        session.setPendingChatAction("edit_lore_line_" + index);
        EditorChatHandler.prompt(viewer, lang().get("editor.prompt_edit_lore", "line", index + 1), parent, () -> new LoreSubMenu(viewer, parent).open());
    }

    private void handleDelete(int index) {
        lore.remove(index);
        session.config().set("lore", lore);
        parent.markNeedsSave();
        viewer.playSound(viewer.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
        refresh();
    }

    private void saveAndReturn() {
        session.config().set("lore", lore);
        parent.markNeedsSave();
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_ON, 1.0f, 1.0f);
        new ItemDetailMenu(viewer, parent.definition, parent.defKey, parent.sourceRecipe()).open();
    }

    public List<String> lore() { return lore; }
}
