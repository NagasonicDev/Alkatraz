package me.nagasonic.alkatraz.items.magic.imbue;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public final class ImbueAnvilListener implements Listener {

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        AnvilInventory inventory = event.getInventory();
        ItemStack base = inventory.getItem(0);
        if (base == null || !ImbueManager.isImbued(base)) return;
        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) return;
        if (!ImbueManager.isImbued(result)) return;
        event.setResult(ImbueManager.toWrapped(result));
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvilClick(InventoryClickEvent event) {
        if (!(event.getInventory() instanceof AnvilInventory inventory)) return;
        int rawSlot = event.getRawSlot();
        if (rawSlot == 2) return;
        if (rawSlot == 0) {
            handleBaseSlotClick(event);
        } else if (rawSlot == 1) {
            // Unhandled click types (double-click, drop, middle, ...) on the addition
            // slot are cancelled when an imbued stack is involved, mirroring slot 0.
            switch (event.getClick()) {
                case LEFT, RIGHT, SHIFT_LEFT, SHIFT_RIGHT, NUMBER_KEY -> { }
                default -> {
                    if (ImbueManager.isImbued(inventory.getItem(1)) || ImbueManager.isImbued(event.getCursor())) {
                        event.setCancelled(true);
                    }
                }
            }
        } else if (rawSlot >= 3) {
            handlePlayerAreaClick(event);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvilDrag(InventoryDragEvent event) {
        if (!(event.getInventory() instanceof AnvilInventory inventory)) return;
        boolean touchesImbuedSlots = false;
        for (int slot : event.getRawSlots()) {
            if (slot == 0 || slot == 1) { touchesImbuedSlots = true; break; }
        }
        if (!touchesImbuedSlots) return;
        boolean imbuedInvolved = ImbueManager.isImbued(event.getCursor())
                || ImbueManager.isImbued(inventory.getItem(0))
                || ImbueManager.isImbued(inventory.getItem(1));
        if (!imbuedInvolved) {
            for (ItemStack placed : event.getNewItems().values()) {
                if (ImbueManager.isImbued(placed)) { imbuedInvolved = true; break; }
            }
        }
        if (imbuedInvolved) event.setCancelled(true);
    }

    @EventHandler
    public void onAnvilClose(InventoryCloseEvent event) {
        if (!(event.getInventory() instanceof AnvilInventory inventory)) return;
        for (int i = 0; i <= 2; i++) {
            ItemStack item = inventory.getItem(i);
            if (item != null && ImbueManager.isImbued(item)) {
                inventory.setItem(i, ImbueManager.toWrapped(item));
            }
        }
    }

    private void handleBaseSlotClick(InventoryClickEvent event) {
        AnvilInventory inventory = (AnvilInventory) event.getInventory();
        ItemStack base = inventory.getItem(0);
        switch (event.getClick()) {
            case LEFT, RIGHT -> {
                ItemStack cursor = event.getCursor();
                boolean baseImbued = ImbueManager.isImbued(base);
                boolean cursorImbued = ImbueManager.isImbued(cursor);
                if (!baseImbued && !cursorImbued) return;
                if (event.getClick() == ClickType.RIGHT) {
                    if (baseImbued && cursor != null && !cursor.getType().isAir()
                            && !cursorImbued) return;
                    if ((base == null || base.getType().isAir()) && cursor != null && cursor.getAmount() > 1) {
                        event.setCancelled(true);
                        ItemStack single = ImbueManager.toClean(cursor);
                        single.setAmount(1);
                        inventory.setItem(0, single);
                        cursor.setAmount(cursor.getAmount() - 1);
                        event.getView().setCursor(cursor);
                        return;
                    }
                }
                event.setCancelled(true);
                inventory.setItem(0, cursorImbued ? ImbueManager.toClean(cursor) : cursor);
                event.getView().setCursor(baseImbued ? ImbueManager.toWrapped(base) : base);
            }
            case SHIFT_LEFT, SHIFT_RIGHT -> {
                if (!ImbueManager.isImbued(base)) return;
                event.setCancelled(true);
                ItemStack wrapped = ImbueManager.toWrapped(base);
                inventory.setItem(0, null);
                addToPlayerInventory(event, wrapped);
            }
            case NUMBER_KEY -> {
                int hotbarSlot = event.getHotbarButton();
                Inventory bottom = event.getView().getBottomInventory();
                ItemStack hotbarItem = bottom.getItem(hotbarSlot);
                boolean baseImbued = ImbueManager.isImbued(base);
                boolean hotbarImbued = ImbueManager.isImbued(hotbarItem);
                if (!baseImbued && !hotbarImbued) return;
                event.setCancelled(true);
                inventory.setItem(0, hotbarImbued ? ImbueManager.toClean(hotbarItem) : hotbarItem);
                bottom.setItem(hotbarSlot, baseImbued ? ImbueManager.toWrapped(base) : base);
            }
            default -> {
                if (ImbueManager.isImbued(base) || ImbueManager.isImbued(event.getCursor())) {
                    event.setCancelled(true);
                }
            }
        }
    }

    private void handlePlayerAreaClick(InventoryClickEvent event) {
        if (event.getClick() != ClickType.SHIFT_LEFT && event.getClick() != ClickType.SHIFT_RIGHT) return;
        ItemStack current = event.getCurrentItem();
        if (current == null || !ImbueManager.isImbued(current)) return;
        AnvilInventory inventory = (AnvilInventory) event.getInventory();
        ItemStack base = inventory.getItem(0);
        if (base != null && !base.getType().isAir()) return;

        event.setCancelled(true);
        inventory.setItem(0, ImbueManager.toClean(current));
        event.getView().getBottomInventory().setItem(bottomIndexForRawSlot(event.getRawSlot()), null);
    }

    private static int bottomIndexForRawSlot(int rawSlot) {
        return rawSlot >= 30 ? rawSlot - 30 : rawSlot - 3 + 9;
    }

    private static void addToPlayerInventory(InventoryClickEvent event, ItemStack item) {
        Inventory bottom = event.getView().getBottomInventory();
        for (int i = 0; i < bottom.getSize(); i++) {
            ItemStack existing = bottom.getItem(i);
            if (existing == null || existing.getType().isAir()) {
                bottom.setItem(i, item);
                return;
            }
        }
        if (event.getWhoClicked() instanceof Player player) {
            player.getWorld().dropItemNaturally(player.getLocation(), item);
        }
    }
}
