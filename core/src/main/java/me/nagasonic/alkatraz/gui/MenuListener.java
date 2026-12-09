package me.nagasonic.alkatraz.gui;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.gui.implementation.EquipmentMenu;
import me.nagasonic.alkatraz.gui.implementation.editor.EditorChatHandler;
import me.nagasonic.alkatraz.gui.implementation.editor.EditorSession;
import me.nagasonic.alkatraz.gui.implementation.engraving.EngravingSession;
import me.nagasonic.alkatraz.gui.implementation.recipe.RecipeChatHandler;
import me.nagasonic.alkatraz.gui.implementation.recipe.RecipeCreateMenu;
import me.nagasonic.alkatraz.gui.implementation.recipe.RecipeEditorSession;
import me.nagasonic.alkatraz.items.magic.recipe.unlock.UnlockManager;
import me.nagasonic.alkatraz.gui.implementation.recipe.RecipeListMenu;
import me.nagasonic.alkatraz.gui.implementation.research.ResearchGraphMenu;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.Set;
import java.util.UUID;

/**
 * Global listener for all menu interactions
 */
public class MenuListener implements Listener {

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        Menu menu = Menu.getActiveMenu(player);
        if (menu == null) return;

        if (!menu.matches(event.getView().getTopInventory())) return;

        Inventory top = event.getView().getTopInventory();
        int raw = event.getRawSlot();
        boolean inTop = raw >= 0 && raw < top.getSize();

        if (!menu.dropZoneSlots().isEmpty()) {
            // Edit menus: the player's own inventory is the material source, so plain
            // pickup/place/swap clicks are allowed (they let players pick items up for
            // drag-drop and return them). Shift-move, number-key swaps, drops, and
            // collect are blocked since they could move items into the menu or lose them.
            if (!inTop) {
                InventoryAction action = event.getAction();
                boolean inventoryFriendly = action == InventoryAction.PICKUP_ALL
                        || action == InventoryAction.PICKUP_HALF
                        || action == InventoryAction.PLACE_ONE
                        || action == InventoryAction.PLACE_ALL
                        || action == InventoryAction.SWAP_WITH_CURSOR;
                if (!inventoryFriendly) {
                    event.setCancelled(true);
                }
                return;
            }
            // Non-drop-zone top slots run the menu handler (buttons) but never move items
            if (!menu.dropZoneSlots().contains(raw)) {
                ItemStack clicked = event.getCurrentItem();
                menu.handleClick(event, clicked);
                event.setCancelled(true);
                return;
            }
            // Drop-zone slots: place / clear / collect actions reach the menu
            InventoryAction action = event.getAction();
            boolean allowed = action == InventoryAction.PLACE_ONE
                    || action == InventoryAction.PLACE_ALL
                    || action == InventoryAction.COLLECT_TO_CURSOR
                    || action == InventoryAction.PICKUP_HALF;
            if (!allowed) {
                event.setCancelled(true);
                return;
            }
        }

        // Menus that never read the player's own inventory get their bottom-inventory
        // clicks cancelled outright, so handleClick (and its NBT parse) is skipped.
        if (!inTop && !menu.usesBottomInventory()) {
            event.setCancelled(true);
            return;
        }

        ItemStack clicked = event.getCurrentItem();
        boolean shouldCancel = menu.handleClick(event, clicked);

        if (shouldCancel) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        Menu menu = Menu.getActiveMenu(player);
        if (menu == null) return;

        if (!menu.matches(event.getView().getTopInventory())) return;

        // Edit menus: a drag that stays inside the player's own inventory is a plain
        // rearrangement and is allowed to proceed. A drag that touches any top (menu)
        // slot is cancelled: for edit menus it is resolved manually by the menu, for
        // all other menus it is simply blocked so items can never be dragged into a
        // menu inventory and discarded on close.
        Inventory top = event.getView().getTopInventory();
        boolean touchesTop = false;
        for (int slot : event.getRawSlots()) {
            if (slot < top.getSize()) {
                touchesTop = true;
                break;
            }
        }
        if (!touchesTop) {
            return;
        }
        event.setCancelled(true);
        if (!menu.dropZoneSlots().isEmpty()) {
            menu.onDrag(event);
        }
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;

        Menu menu = Menu.getActiveMenu(player);
        if (menu != null && menu.matches(event.getView().getTopInventory())) {
            Menu.removeActiveMenu(player);
            menu.onClose();
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        Menu activeMenu = Menu.getActiveMenu(event.getPlayer());
        Menu.removeActiveMenu(event.getPlayer());
        if (activeMenu != null) activeMenu.onClose();
        // Submenu onClose may reopen its parent; a quitting player must not stay registered.
        Menu.removeActiveMenu(event.getPlayer());
        EquipmentMenu.clearPending(event.getPlayer());
        EditorSession.remove(uuid);
        EngravingSession.remove(uuid);
        RecipeEditorSession recipeSession = RecipeEditorSession.get(uuid);
        if (recipeSession != null) recipeSession.returnDropItems(event.getPlayer());
        RecipeEditorSession.remove(uuid);
        RecipeCreateMenu.returnStagedResult(event.getPlayer());
        UnlockManager.invalidate(uuid);
        EditorChatHandler.clear(uuid);
        RecipeChatHandler.clear(uuid);
        RecipeListMenu.clearUnlockCache(uuid);
    }

    @EventHandler
    public void onPluginDisable(PluginDisableEvent event) {
        if (!event.getPlugin().equals(Alkatraz.getInstance())) return;
        // Persist editor work first: closing the menus below runs their close
        // handlers, which drop the sessions (and return staged items).
        RecipeEditorSession.saveAll();
        Menu.clearActiveMenus();
        EquipmentMenu.clearAllPending();
        EditorSession.clearAll();
        EngravingSession.clearAll();
        // Return staged recipe-editor items to online players before dropping the
        // sessions, mirroring onPlayerQuit (submenu onClose may be suppressed).
        for (Player online : Bukkit.getOnlinePlayers()) {
            RecipeEditorSession session = RecipeEditorSession.get(online.getUniqueId());
            if (session != null) session.returnDropItems(online);
            RecipeCreateMenu.returnStagedResult(online);
        }
        RecipeEditorSession.clearAll();
        RecipeCreateMenu.clearAllStagedResults();
        UnlockManager.invalidateAll();
        EditorChatHandler.clearAll();
        RecipeChatHandler.clearAll();
        RecipeListMenu.clearAllUnlockCaches();
        ResearchGraphMenu.clearCaches();
    }
}
