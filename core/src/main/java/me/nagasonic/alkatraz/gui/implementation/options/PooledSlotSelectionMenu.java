package me.nagasonic.alkatraz.gui.implementation.options;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.gui.implementation.options.PooledSlotMenuLayout;
import me.nagasonic.alkatraz.gui.ItemBuilder;
import me.nagasonic.alkatraz.gui.PagedMenu;
import me.nagasonic.alkatraz.gui.implementation.SpellOptionsMenu;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.configuration.OptionValue;
import me.nagasonic.alkatraz.spells.configuration.SpellOption;
import me.nagasonic.alkatraz.util.ColorFormat;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Generic menu for spell option groups that use a shared value pool and
 * multiple slot options ({@link SpellOption.OptionRole#POOL} /
 * {@link SpellOption.OptionRole#SLOT}).
 *
 * <p>Slot header count and layout come from {@code menu_slots} on the pool
 * option (see {@link PooledSlotMenuLayout}).
 */
public class PooledSlotSelectionMenu extends PagedMenu<OptionValue<?>> {

    private static LangManager lang() {
        return Alkatraz.getLangManager();
    }

    private static final int[] POOL_CONTENT_SLOTS = {
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final Spell spell;
    private final List<SpellOption> slotOptions;
    private final int[] slotHeaderPositions;

    private int focusedSlotIndex = 0;

    public PooledSlotSelectionMenu(Player viewer, Spell spell, SpellOption groupEntry) {
        super(viewer,
                pooledPackTitle(spell, groupEntry),
                54,
                resolvePoolValues(spell, groupEntry),
                14);
        this.spell = spell;

        String groupId = resolveGroupId(groupEntry);
        SpellOption pool = findPoolOption(spell, groupId);
        List<SpellOption> allSlots = findSlotOptions(spell, groupId);

        int displayCount = resolveDisplaySlotCount(pool, allSlots);
        this.slotOptions = allSlots.stream().limit(displayCount).toList();
        this.slotHeaderPositions = PooledSlotMenuLayout.computeHeaderSlots(displayCount);

        this.contentSlots = POOL_CONTENT_SLOTS;
        this.nextPageSlot = 52;
        this.previousPageSlot = 46;
        this.backButtonSlot = 49;
    }

    // =========================================================================
    // Group resolution
    // =========================================================================

    private static String resolveGroupId(SpellOption groupEntry) {
        if (groupEntry.hasGroup()) return groupEntry.getGroup();
        return groupEntry.getId();
    }

    private static String resolveTitle(SpellOption groupEntry, Spell spell) {
        SpellOption pool = findPoolOption(spell, resolveGroupId(groupEntry));
        if (pool != null) return pool.getDisplayName();
        return groupEntry.getDisplayName();
    }

    private static String pooledPackTitle(Spell spell, SpellOption groupEntry) {
        String fallback = ColorFormat.format("&5" + resolveTitle(groupEntry, spell));
        String groupId = resolveGroupId(groupEntry);
        int displayCount = resolveDisplaySlotCount(findPoolOption(spell, groupId), findSlotOptions(spell, groupId));
        return packTitle(displayCount <= 2 ? "pooled_2" : "pooled_3", fallback);
    }

    private static List<OptionValue<?>> resolvePoolValues(Spell spell, SpellOption groupEntry) {
        SpellOption pool = findPoolOption(spell, resolveGroupId(groupEntry));
        return pool != null ? pool.getOptionValues() : List.of();
    }

    private static SpellOption findPoolOption(Spell spell, String groupId) {
        return spell.getAllOptions().values().stream()
                .filter(o -> groupId.equals(o.getGroup()))
                .filter(o -> o.getRole() == SpellOption.OptionRole.POOL)
                .findFirst()
                .orElse(null);
    }

    private static List<SpellOption> findSlotOptions(Spell spell, String groupId) {
        return spell.getAllOptions().values().stream()
                .filter(o -> groupId.equals(o.getGroup()))
                .filter(o -> o.getRole() == SpellOption.OptionRole.SLOT)
                .sorted(Comparator.comparingInt(SpellOption::getSlotIndex))
                .toList();
    }

    private static int resolveDisplaySlotCount(SpellOption pool, List<SpellOption> slotOptions) {
        int configured = pool != null ? pool.getMenuSlots() : 0;
        int count = configured > 0 ? configured : slotOptions.size();
        count = Math.min(count, slotOptions.size());
        return PooledSlotMenuLayout.clampSlotCount(count);
    }

    // =========================================================================
    // Menu layout
    // =========================================================================

    @Override
    protected void addDecorations() {
        Set<Integer> reserved = new HashSet<>();
        for (int slot : slotHeaderPositions) {
            reserved.add(slot);
        }
        for (int slot : POOL_CONTENT_SLOTS) {
            reserved.add(slot);
        }
        reserved.add(backButtonSlot);
        reserved.add(previousPageSlot);
        reserved.add(nextPageSlot);

        ItemStack blank = Alkatraz.getGuiItemRegistry().getItem("blank");
        for (int borderSlot : PooledSlotMenuLayout.borderSlotsExcluding(reserved)) {
            inventory.setItem(borderSlot, blank.clone());
        }

        addSlotHeaders();
    }

    @Override
    protected void addBackButton() {
        ItemStack back = ItemBuilder.of(Material.BARRIER)
                .name(lang().get("pooled.back_to_options"))
                .guiModel("back_button")
                .build();
        setMenuData(back, "action", "back");
        inventory.setItem(backButtonSlot, back);
    }

    private void addSlotHeaders() {
        for (int i = 0; i < slotOptions.size() && i < slotHeaderPositions.length; i++) {
            SpellOption slotOption = slotOptions.get(i);
            int invSlot = slotHeaderPositions[i];

            if (!slotOption.meetsRequirements(viewer)) {
                inventory.setItem(invSlot, buildLockedSlotItem(slotOption));
                continue;
            }

            String selectedId = slotOption.getSelectedValueId(viewer);
            OptionValue<?> selected = slotOption.getValueById(selectedId).orElse(null);
            inventory.setItem(invSlot, buildSlotItem(i + 1, selected, focusedSlotIndex == i, slotOption));
        }
    }

    @Override
    protected ItemStack createDisplayItem(OptionValue<?> value, int index) {
        return buildPoolValueItem(value);
    }

    @Override
    protected void handleContentClick(OptionValue<?> value, InventoryClickEvent event) {
        if ("none".equals(value.getId())) return;

        ItemStack clicked = event.getCurrentItem();
        if (!getBoolData(clicked, "can_select")) {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            viewer.sendMessage(ColorFormat.format(lang().get("pooled.requirements_failed")));
            return;
        }

        String valueId = value.getId();
        if (isAssignedToAnySlot(valueId)) {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            viewer.sendMessage(ColorFormat.format(lang().get("pooled.already_assigned")));
            return;
        }

        assignToFocusedSlot(valueId);
    }

    @Override
    protected boolean handleClick(InventoryClickEvent event, ItemStack clicked) {
        if (clicked == null || clicked.getType() == Material.AIR) return true;

        String action = getStringData(clicked, "action");
        if (action == null) return super.handleClick(event, clicked);

        if ("focus_slot".equals(action)) {
            int slotNum = getIntData(clicked, "slot_num");
            if (event.isRightClick()) {
                clearSlot(slotNum - 1);
            } else {
                focusedSlotIndex = slotNum - 1;
                refresh();
            }
            return true;
        }

        if ("locked_slot".equals(action)) {
            viewer.sendMessage(ColorFormat.format(lang().get("pooled.slot_locked_chat")));
            return true;
        }

        return super.handleClick(event, clicked);
    }

    @Override
    protected void handleBackClick() {
        new SpellOptionsMenu(viewer, spell).open();
    }

    // =========================================================================
    // Item builders
    // =========================================================================

    private ItemStack buildLockedSlotItem(SpellOption slotOption) {
        ItemBuilder builder = ItemBuilder.of(Material.GRAY_STAINED_GLASS_PANE)
                .name(lang().get("pooled.slot_locked_name", "name", slotOption.getDisplayName()))
                .guiModel("locked_slot");

        if (!slotOption.getUnmetRequirements(viewer).isEmpty()) {
            builder.lore(lang().get("option_values.requirements_header"));
            slotOption.getUnmetRequirements(viewer).forEach(req ->
                    builder.lore("&c  • " + req.getDescription()));
        } else {
            builder.lore(lang().get("pooled.unlock_hint_1"), lang().get("pooled.unlock_hint_2"));
        }

        ItemStack item = builder.build();
        setMenuData(item, "action", "locked_slot");
        return item;
    }

    private ItemStack buildSlotItem(int slotNum, OptionValue<?> assigned,
                                    boolean focused, SpellOption slotOption) {
        Material mat = assigned != null && !assigned.getId().equals("none")
                ? assigned.getIcon()
                : Material.LIME_STAINED_GLASS_PANE;

        String prefix = focused ? "&b▶ " : "&e";
        String label = assigned != null && !assigned.getId().equals("none")
                ? assigned.getDisplayName()
                : lang().get("pooled.slot_empty");

        ItemBuilder builder = ItemBuilder.of(mat)
                .name(prefix + slotOption.getDisplayName() + ": &f" + label)
                .glint(focused);

        if (focused) {
            builder.lore(lang().get("pooled.selected_assignment"), lang().get("pooled.click_assign_lore"));
        } else {
            builder.lore(lang().get("pooled.left_click_select"));
        }
        if (assigned != null && !assigned.getId().equals("none")) {
            builder.lore(lang().get("pooled.right_click_clear"));
        }

        ItemStack item = builder.build();
        setMenuData(item, "action", "focus_slot");
        setMenuData(item, "slot_num", slotNum);
        return item;
    }

    private ItemStack buildPoolValueItem(OptionValue<?> value) {
        boolean focusedSlotUsable = focusedSlotIndex >= 0
                && focusedSlotIndex < slotOptions.size()
                && slotOptions.get(focusedSlotIndex).meetsRequirements(viewer);
        boolean canSelect = focusedSlotUsable && value.meetsRequirements(viewer);
        boolean alreadyAssigned = isAssignedToAnySlot(value.getId());

        ItemBuilder builder = ItemBuilder.of(value.getIcon())
                .name(canSelect ? "&f" + value.getDisplayName() : "&7" + value.getDisplayName())
                .lore("&8" + value.getDescription(), "");

        if (!value.getImpacts().isEmpty()) {
            builder.lore(lang().get("pooled.effects_header"));
            value.getImpacts().forEach(impact ->
                    builder.lore("&a  + " + impact.getDescription()));
            builder.lore("");
        }

        if (!focusedSlotUsable && focusedSlotIndex < slotOptions.size()) {
            builder.lore(lang().get("pooled.slot_locked"));
            slotOptions.get(focusedSlotIndex).getUnmetRequirements(viewer).forEach(req ->
                    builder.lore("&c  • " + req.getDescription()));
            builder.lore("");
        }

        if (!canSelect && !"none".equals(value.getId())) {
            builder.lore(lang().get("pooled.locked"));
            value.getUnmetRequirements(viewer).forEach(req ->
                    builder.lore("&c  • " + req.getDescription()));
        } else if (alreadyAssigned) {
            builder.lore(lang().get("pooled.already_in_slot"));
        } else if (!"none".equals(value.getId())) {
            if (focusedSlotIndex < slotOptions.size()) {
                builder.lore(lang().get("pooled.click_assign_slot", "name",
                        slotOptions.get(focusedSlotIndex).getDisplayName()));
            } else {
                builder.lore(lang().get("pooled.click_assign_slot_number",
                        "slot", String.valueOf(focusedSlotIndex + 1)));
            }
        }

        ItemStack item = builder.glint(!canSelect || alreadyAssigned).build();
        setMenuData(item, "can_select", canSelect && !alreadyAssigned && !"none".equals(value.getId()));
        return item;
    }

    // =========================================================================
    // Slot assignment
    // =========================================================================

    private void assignToFocusedSlot(String valueId) {
        if (focusedSlotIndex < 0 || focusedSlotIndex >= slotOptions.size()) return;

        SpellOption target = slotOptions.get(focusedSlotIndex);
        if (target.selectValue(viewer, valueId)) {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
            viewer.sendMessage(ColorFormat.format(lang().get("pooled.assigned_to", "name", target.getDisplayName())));
            advanceFocus();
            refresh();
        } else {
            viewer.playSound(viewer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1f, 1f);
            viewer.sendMessage(ColorFormat.format(lang().get("pooled.assign_failed")));
        }
    }

    private void clearSlot(int slotIndex) {
        if (slotIndex < 0 || slotIndex >= slotOptions.size()) return;
        slotOptions.get(slotIndex).selectValue(viewer, "none");
        viewer.playSound(viewer.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1f);
        refresh();
    }

    private void advanceFocus() {
        for (int i = 0; i < slotOptions.size(); i++) {
            String sel = slotOptions.get(i).getSelectedValueId(viewer);
            if ("none".equals(sel) || sel == null) {
                focusedSlotIndex = i;
                return;
            }
        }
    }

    private boolean isAssignedToAnySlot(String valueId) {
        for (SpellOption opt : slotOptions) {
            if (valueId.equals(opt.getSelectedValueId(viewer))) return true;
        }
        return false;
    }
}
