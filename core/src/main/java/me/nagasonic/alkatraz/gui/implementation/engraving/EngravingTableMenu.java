package me.nagasonic.alkatraz.gui.implementation.engraving;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.magic.definition.ItemDefinition;
import me.nagasonic.alkatraz.api.magic.instance.Engraving;
import me.nagasonic.alkatraz.api.magic.instance.MagicItemInstance;
import me.nagasonic.alkatraz.api.magic.modifier.EngravingDefinition;
import me.nagasonic.alkatraz.api.magic.registry.MagicItemRegistries;
import me.nagasonic.alkatraz.api.magic.registry.MagicKeys;
import me.nagasonic.alkatraz.gui.ItemBuilder;
import me.nagasonic.alkatraz.gui.Menu;
import me.nagasonic.alkatraz.gui.implementation.WandTableSelectionMenu;
import me.nagasonic.alkatraz.items.magic.itemstack.MagicItemStack;
import me.nagasonic.alkatraz.items.magic.lore.LoreFormatter;
import me.nagasonic.alkatraz.items.magic.util.ItemTypeMapper;
import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.util.ColorFormat;
import me.nagasonic.alkatraz.util.StatUtils;
import me.nagasonic.alkatraz.util.StringUtils;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.Set;

public class EngravingTableMenu extends Menu {

    private static final int[] ENGRAVING_SLOTS = {10, 11, 12, 13, 14, 15, 16};
    private static final int TARGET_SLOT = 31;
    private static final int BACK_SLOT = 33;

    /** Sentinel trigger key stored for passive engravings that need no trigger selection. */
    private static final NamespacedKey PASSIVE_TRIGGER = MagicKeys.alkatraz("passive");

    /** Probability that an engraving attempt succeeds. */
    public static final double SUCCESS_CHANCE = 0.8;

    public static int engravingManaCost(EngravingSession session) {
        if (session == null) return 0;
        int currentEngravings = session.targetInstance().engravings().size();
        return 100 + (currentEngravings * 50);
    }

    private ItemStack targetStack;
    private MagicItemInstance targetInstance;
    private ItemDefinition targetDefinition;
    private int maxEngravings;
    private boolean selecting;

    private static me.nagasonic.alkatraz.lang.LangManager lang() {
        return Alkatraz.getLangManager();
    }

    private static int parseMaxEngravings(Object raw) {
        if (raw == null) return 1;
        try { return Math.max(0, Integer.parseInt(raw.toString())); }
        catch (NumberFormatException ex) { return 1; }
    }

    public EngravingTableMenu(Player viewer) {
        super(viewer, ColorFormat.format(lang().get("menu.engraving_table")), 45);
        this.selecting = true;
        this.maxEngravings = 1;
    }

    public EngravingTableMenu(Player viewer, ItemStack stack, MagicItemInstance instance, ItemDefinition definition) {
        super(viewer, ColorFormat.format(lang().get("menu.engraving_table")), 45);
        this.targetStack = stack;
        this.targetInstance = instance;
        this.targetDefinition = definition;
        Object raw = definition.staticConfig().get("max_engravings");
        this.maxEngravings = parseMaxEngravings(raw);
        this.selecting = false;
        EngravingSession.set(viewer.getUniqueId(), new EngravingSession(stack, instance, definition));
    }

    @Override
    protected boolean usesBottomInventory() {
        return true;
    }

    @Override
    protected void build() {
        fillAll();

        if (selecting) {
            buildSelectMode();
            return;
        }

        inventory.setItem(TARGET_SLOT, createItemDisplay());

        List<Engraving> engravings = targetInstance.engravings();
        for (int i = 0; i < ENGRAVING_SLOTS.length; i++) {
            if (i < maxEngravings) {
                if (i < engravings.size()) {
                    inventory.setItem(ENGRAVING_SLOTS[i], createEngravingDisplay(engravings.get(i), i));
                } else {
                    inventory.setItem(ENGRAVING_SLOTS[i], createEmptyEngravingSlot());
                }
            } else {
                inventory.setItem(ENGRAVING_SLOTS[i], createLockedSlotIcon());
            }
        }

        inventory.setItem(BACK_SLOT, createBackButton());
    }

    private void buildSelectMode() {
        inventory.setItem(TARGET_SLOT, createSelectPrompt());
    }

    private ItemStack createSelectPrompt() {
        List<String> lore = new ArrayList<>();
        for (String line : lang().get("engraving.select_item_lore").split("\\\\n")) {
            lore.add(ColorFormat.format(line));
        }
        return ItemBuilder.of(Material.ENCHANTING_TABLE)
                .name(lang().get("engraving.select_item"))
                .rawLore(lore)
                .build();
    }

    private ItemStack createItemDisplay() {
        ItemStack display = targetStack.clone();
        ItemMeta displayMeta = display.hasItemMeta() ? display.getItemMeta() : null;
        List<String> lore = displayMeta != null && displayMeta.hasLore()
                ? displayMeta.getLore()
                : new ArrayList<>();
        lore.add("");
        lore.add(ColorFormat.format(lang().get("engraving.engravings_header",
                "current", targetInstance.engravings().size(), "max", maxEngravings)));
        return ItemBuilder.of(display).rawLore(lore).build();
    }

    private ItemStack createEngravingDisplay(Engraving engraving, int index) {
        String engName = MagicItemRegistries.ENGRAVING_DEFINITIONS.get(engraving.engravingKey())
                .map(def -> StringUtils.prettifyKey(def.getKey().getKey())).orElse("Unknown");

        List<String> lore = new ArrayList<>();
        MagicItemRegistries.ENGRAVING_DEFINITIONS.get(engraving.engravingKey()).ifPresent(def ->
                LoreFormatter.engravingBlock(def, engraving.triggerKey())
                        .forEach(line -> lore.add(ColorFormat.format(line))));
        lore.add("");
        lore.add(ColorFormat.format(lang().get("engraving.unequip_click")));

        ItemStack item = ItemBuilder.of(Material.ENCHANTED_BOOK)
                .name("&6" + engName)
                .rawLore(lore)
                .build();
        setMenuData(item, "engraving_index", index);
        setMenuData(item, "action", "remove");
        return item;
    }

    private ItemStack createEmptyEngravingSlot() {
        return ItemBuilder.of(Material.GRAY_STAINED_GLASS_PANE)
                .name(lang().get("engraving.empty_slot"))
                .lore(lang().get("engraving.empty_slot_lore"))
                .build();
    }

    private ItemStack createLockedSlotIcon() {
        return ItemBuilder.of(Material.RED_STAINED_GLASS_PANE)
                .name(lang().get("engraving.locked_slot"))
                .lore(lang().get("engraving.locked_slot_lore"))
                .build();
    }

    private ItemStack createBackButton() {
        ItemStack item = ItemBuilder.of(Material.BARRIER)
                .name(lang().get("common.back"))
                .lore("&7Return to Arcane Table")
                .build();
        setMenuData(item, "action", "back");
        return item;
    }

    @Override
    protected boolean handleClick(InventoryClickEvent event, ItemStack clicked) {
        if (selecting) {
            return handleSelectModeClick(event, clicked);
        }

        int rawSlot = event.getRawSlot();

        if (rawSlot >= 0 && rawSlot < size) {
            if (rawSlot == TARGET_SLOT) {
                return true;
            }

            for (int i = 0; i < Math.min(ENGRAVING_SLOTS.length, maxEngravings); i++) {
                if (rawSlot == ENGRAVING_SLOTS[i]) {
                    handleEngravingSlotClick(i);
                    return true;
                }
            }

            if (rawSlot == BACK_SLOT) {
                handleBack();
                return true;
            }

            return true;
        }

        if (clicked == null || clicked.getType() == Material.AIR) return true;

        if (MagicItemStack.isEngravingItem(clicked)) {
            handleRuneClick(event, clicked);
            return true;
        }

        return true;
    }

    private boolean handleSelectModeClick(InventoryClickEvent event, ItemStack clicked) {
        int rawSlot = event.getRawSlot();
        if (rawSlot >= 0 && rawSlot < size) {
            return true;
        }

        if (clicked == null || clicked.getType() == Material.AIR || !MagicItemStack.isMagicItem(clicked)) {
            return true;
        }

        Optional<ItemDefinition> def = MagicItemStack.readDefinition(clicked);
        Optional<MagicItemInstance> inst = MagicItemStack.readInstance(clicked);
        if (def.isEmpty() || inst.isEmpty()) {
            viewer.sendMessage(ColorFormat.format(lang().get("engraving.invalid_item")));
            return true;
        }

        this.targetStack = clicked;
        this.targetInstance = inst.get();
        this.targetDefinition = def.get();
        Object raw = def.get().staticConfig().get("max_engravings");
        this.maxEngravings = parseMaxEngravings(raw);
        this.selecting = false;
        EngravingSession.set(viewer.getUniqueId(), new EngravingSession(clicked, inst.get(), def.get()));

        viewer.playSound(viewer.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 1.0f);
        refresh();
        return true;
    }

    private void handleRuneClick(InventoryClickEvent event, ItemStack runeStack) {
        if (targetInstance.engravings().size() >= maxEngravings) {
            viewer.sendMessage(ColorFormat.format("&cEngraving slots are full! Unequip one first."));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        Optional<NamespacedKey> engravingKey = MagicItemStack.readEngravingKey(runeStack);
        if (engravingKey.isEmpty()) {
            viewer.sendMessage(ColorFormat.format("&cInvalid engraving item."));
            return;
        }

        if (MagicItemRegistries.ENGRAVING_DEFINITIONS.get(engravingKey.get()).isEmpty()) {
            viewer.sendMessage(ColorFormat.format("&cUnknown engraving type."));
            return;
        }

        EngravingSession session = EngravingSession.get(viewer.getUniqueId());
        if (session == null) return;

        session.setSelectedEngravingKey(engravingKey.get());
        session.setEngravingItemStack(runeStack);

        EngravingDefinition def = MagicItemRegistries.ENGRAVING_DEFINITIONS.get(engravingKey.get()).orElse(null);
        if (def == null) return;

        List<String> allowedTypes = def.allowedItemTypes();
        if (!allowedTypes.isEmpty()) {
            Set<String> targetTypes = ItemTypeMapper.getTypes(targetStack.getType());
            if (Collections.disjoint(allowedTypes, targetTypes)) {
                viewer.sendMessage(ColorFormat.format("&cThis rune cannot be applied to that item type."));
                viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
                return;
            }
        }

        Object rawTriggers = def.staticConfig().get("triggers");
        if (rawTriggers instanceof List<?> triggers && triggers.isEmpty()) {
            // Passive engraving: no trigger selection, confirm then apply.
            session.setSelectedTriggerKey(PASSIVE_TRIGGER);
            viewer.playSound(viewer.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_ON, 1.0f, 1.0f);
            new ConfirmEngravingMenu(viewer).open();
            return;
        }

        viewer.playSound(viewer.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_ON, 1.0f, 1.0f);
        new TriggerSelectionMenu(viewer).open();
    }

    private void handleEngravingSlotClick(int index) {
        List<Engraving> engravings = targetInstance.engravings();
        if (index < 0 || index >= engravings.size()) return;

        Engraving removed = engravings.get(index);

        List<Engraving> updated = new ArrayList<>(engravings);
        updated.remove(index);
        targetInstance.setEngravings(updated);
        MagicItemStack.writeInstance(targetStack, targetInstance);

        viewer.sendMessage(ColorFormat.format("&cUnequipped: &f" + removed.engravingKey().getKey()));
        viewer.playSound(viewer.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
        refresh();
    }

    /**
     * Applies the engraving currently selected in {@code session} to its target item:
     * validates the slot limit and mana, consumes one rune, writes the engraving to
     * the item, clears the session, and reopens the engraving table.
     *
     * @return {@code true} if the engraving was applied, {@code false} otherwise
     */
    public static boolean applyEngraving(Player viewer, EngravingSession session) {
        if (session == null) return false;

        int currentEngravings = session.targetInstance().engravings().size();
        Object rawMax = session.targetDefinition().staticConfig().get("max_engravings");
        int maxEngravings = parseMaxEngravings(rawMax);
        if (currentEngravings >= maxEngravings) {
            viewer.sendMessage(ColorFormat.format("&cEngraving slots are full!"));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return false;
        }

        int manaCost = engravingManaCost(session);

        MagicProfile profile = ProfileManager.getProfile(viewer.getUniqueId(), MagicProfile.class);
        if (profile == null) return false;
        if (profile.getMana() < manaCost) {
            viewer.sendMessage(ColorFormat.format("&cNot enough mana! Need &b" + manaCost + " &cmana, you have &b" + (int) profile.getMana()));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return false;
        }

        // Verify the target item is still in the player's inventory before spending anything.
        boolean targetPresent = false;
        for (ItemStack invItem : viewer.getInventory().getContents()) {
            // getContents() returns fresh wrappers, so identity never matches.
            if (invItem != null && invItem.isSimilar(session.targetStack())) { targetPresent = true; break; }
        }
        if (!targetPresent) {
            viewer.sendMessage(ColorFormat.format("&cThat item is no longer in your inventory."));
            return false;
        }

        // Find the rune before deducting mana, so a missing rune costs nothing.
        NamespacedKey targetKey = session.selectedEngravingKey();
        int runeSlot = -1;
        if (targetKey != null) {
            for (int i = 0; i <= 35; i++) {
                ItemStack invItem = viewer.getInventory().getItem(i);
                if (invItem == null || invItem.getType() == Material.AIR) continue;
                Optional<NamespacedKey> key = MagicItemStack.readEngravingKey(invItem);
                if (key.isPresent() && key.get().equals(targetKey)) { runeSlot = i; break; }
            }
        }
        if (runeSlot < 0) {
            viewer.sendMessage(ColorFormat.format("&cThat rune is no longer in your inventory."));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return false;
        }

        StatUtils.subMana(viewer, manaCost);

        {
            ItemStack invItem = viewer.getInventory().getItem(runeSlot);
            int amount = invItem.getAmount() - 1;
            if (amount <= 0) {
                viewer.getInventory().setItem(runeSlot, null);
            } else {
                invItem.setAmount(amount);
            }
        }

        Engraving engraving = new Engraving(session.selectedEngravingKey(), session.selectedTriggerKey());

        if (ThreadLocalRandom.current().nextDouble() >= SUCCESS_CHANCE) {
            viewer.sendMessage(ColorFormat.format("&cThe engraving failed! The rune was consumed."));
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            ItemStack stack = session.targetStack();
            MagicItemInstance instance = session.targetInstance();
            ItemDefinition definition = session.targetDefinition();
            EngravingSession.remove(viewer.getUniqueId());
            new EngravingTableMenu(viewer, stack, instance, definition).open();
            return false;
        }

        session.targetInstance().addEngraving(engraving);
        MagicItemStack.writeInstance(session.targetStack(), session.targetInstance());

        viewer.sendMessage(ColorFormat.format("&aInstalled engraving: &f"
                + session.selectedEngravingKey().getKey() + " &8(" + session.selectedTriggerKey().getKey() + ")"));
        viewer.sendMessage(ColorFormat.format("&aUsed &b" + manaCost + " &amana."));
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_ANVIL_USE, 1.0f, 1.0f);

        ItemStack stack = session.targetStack();
        MagicItemInstance instance = session.targetInstance();
        ItemDefinition definition = session.targetDefinition();
        EngravingSession.remove(viewer.getUniqueId());
        new EngravingTableMenu(viewer, stack, instance, definition).open();
        return true;
    }

    private void handleBack() {
        viewer.playSound(viewer.getLocation(), Sound.BLOCK_STONE_BUTTON_CLICK_ON, 1.0f, 1.0f);
        close();
        new WandTableSelectionMenu(viewer).open();
    }
}
