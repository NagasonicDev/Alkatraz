package me.nagasonic.alkatraz.spells.configuration;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.gui.Menu;
import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.configuration.impact.ValueImpact;
import me.nagasonic.alkatraz.spells.configuration.requirement.ValueRequirement;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;

public class SpellOption {

    /**
     * How this option participates in the spell-options UI.
     */
    public enum OptionRole {
        /** Standard option shown (or hidden without a group) in SpellOptionsMenu. */
        NORMAL,
        /** Master value list for a pooled slot group (e.g. buff_pool). */
        POOL,
        /** A selectable slot that picks from the pool's values. */
        SLOT
    }

    private final Spell spell;
    private final String id;
    private final int defIndex;
    private String description;
    private String displayName;
    private final Material icon;
    private List<OptionValue<?>> optionValues;
    private final Map<String, OptionValue<?>> valuesById = new HashMap<>();
    private String profileKey;
    private OptionRole role = OptionRole.NORMAL;
    private int slotIndex = 0;
    /**
     * How many slot headers the pooled selection menu displays (pool options only).
     * {@code 0} means use every {@link OptionRole#SLOT} option in the group.
     */
    private int menuSlots = 0;
    private final List<ValueRequirement> requirements = new ArrayList<>();
    private final List<ValueImpact> impacts = new ArrayList<>();

    // -------------------------------------------------------------------------
    // Custom-menu support (driven entirely from config — no spell subclass needed)
    // -------------------------------------------------------------------------

    /**
     * When true this option opens a bespoke Menu class instead of the
     * standard SpellOptionValuesMenu.  Set via {@code use_custom_menu: true}
     * in the options YAML.
     */
    private boolean useCustomMenu = false;

    /**
     * Fully-qualified class name of the Menu to open.
     * The class must expose a constructor: {@code (Player, Spell, SpellOption)}.
     * Set via {@code custom_menu: "com.example.MyMenu"} in the options YAML.
     */
    private String customMenuClass = null;

    // -------------------------------------------------------------------------
    // Grouping / visibility support
    // -------------------------------------------------------------------------

    /**
     * When true this option is hidden from the main SpellOptionsMenu list.
     * Hidden options can still be shown indirectly through a group's synthetic
     * entry.  Set via {@code hidden: true} in the options YAML.
     */
    private boolean hidden = false;

    /**
     * Non-null when this option belongs to a named group.  All options sharing
     * the same group id are collapsed into a single synthetic entry in
     * SpellOptionsMenu.  The first option in the group that declares
     * {@code use_custom_menu: true} drives the click behaviour of that entry.
     * Set via {@code group: "my_group"} in the options YAML.
     */
    private String group = null;

    // =========================================================================
    // Constructor
    // =========================================================================

    public SpellOption(Spell spell, String id, String description, Material icon, int defIndex) {
        this.spell = spell;
        this.id = id;
        this.defIndex = defIndex;
        this.description = description;
        this.displayName = description;
        this.icon = icon;
        this.optionValues = new ArrayList<>();
    }

    // =========================================================================
    // Custom-menu API
    // =========================================================================

    public boolean hasCustomMenu() {
        return useCustomMenu;
    }

    public void setUseCustomMenu(boolean useCustomMenu) {
        this.useCustomMenu = useCustomMenu;
    }

    public String getCustomMenuClass() {
        return customMenuClass;
    }

    public void setCustomMenuClass(String customMenuClass) {
        this.customMenuClass = customMenuClass;
    }

    /**
     * Reflectively constructs and opens the custom menu for this option.
     *
     * The target class must have a constructor with the signature:
     * {@code MyMenu(Player viewer, Spell spell, SpellOption option)}
     *
     * @param viewer The player opening the menu.
     * @return true if the menu was opened successfully, false otherwise.
     */
    public boolean openCustomMenu(Player viewer) {
        if (!useCustomMenu || customMenuClass == null) return false;

        String allowed;
        if ("me.nagasonic.alkatraz.gui.implementation.options.PooledSlotSelectionMenu".equals(customMenuClass)) {
            allowed = customMenuClass;
        } else {
            Alkatraz.getInstance().getLogger().log(Level.WARNING,
                    "[SpellOption] Custom menu class is not on the allow-list: " + customMenuClass);
            return false;
        }
        try {
            @SuppressWarnings("unchecked")
            Class<? extends Menu> clazz =
                    (Class<? extends Menu>) Class.forName(allowed);

            Constructor<? extends Menu> ctor =
                    clazz.getConstructor(Player.class, Spell.class, SpellOption.class);

            ctor.newInstance(viewer, spell, this).open();
            return true;

        } catch (ClassNotFoundException e) {
            Alkatraz.getInstance().getLogger().log(Level.WARNING,
                    "[SpellOption] Custom menu class not found: " + customMenuClass, e);
        } catch (NoSuchMethodException e) {
            Alkatraz.getInstance().getLogger().log(Level.WARNING,
                    "[SpellOption] Custom menu class '" + customMenuClass
                            + "' must have a constructor (Player, Spell, SpellOption).", e);
        } catch (Exception e) {
            Alkatraz.getInstance().getLogger().log(Level.WARNING,
                    "[SpellOption] Failed to open custom menu '" + customMenuClass + "'.", e);
        }
        return false;
    }

    // =========================================================================
    // Grouping / visibility API
    // =========================================================================

    public boolean isHidden() {
        return hidden;
    }

    public void setHidden(boolean hidden) {
        this.hidden = hidden;
    }

    public String getGroup() {
        return group;
    }

    public void setGroup(String group) {
        this.group = group;
    }

    public boolean hasGroup() {
        return group != null && !group.isEmpty();
    }

    // =========================================================================
    // Core accessors
    // =========================================================================

    public Spell getSpell() {
        return spell;
    }

    public String getId() {
        return id;
    }

    public int getDefIndex() {
        return defIndex;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    /**
     * Human-readable label for menus. Falls back to {@link #getDescription()}.
     */
    public String getDisplayName() {
        return displayName != null && !displayName.isBlank() ? displayName : description;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public OptionRole getRole() {
        return role;
    }

    public void setRole(OptionRole role) {
        this.role = role != null ? role : OptionRole.NORMAL;
    }

    public int getSlotIndex() {
        return slotIndex;
    }

    public void setSlotIndex(int slotIndex) {
        this.slotIndex = slotIndex;
    }

    public int getMenuSlots() {
        return menuSlots;
    }

    public void setMenuSlots(int menuSlots) {
        this.menuSlots = Math.max(0, menuSlots);
    }

    public Material getIcon() {
        return icon;
    }

    public void addRequirement(ValueRequirement requirement) {
        requirements.add(requirement);
    }

    public void addImpact(ValueImpact impact) {
        impacts.add(impact);
    }

    public List<ValueRequirement> getRequirements() {
        return Collections.unmodifiableList(requirements);
    }

    public List<ValueImpact> getImpacts() {
        return Collections.unmodifiableList(impacts);
    }

    /**
     * Whether the player may use this option at all (e.g. unlocked buff slot).
     */
    public boolean meetsRequirements(Player player) {
        for (ValueRequirement req : requirements) {
            if (!req.isMet(player)) {
                return false;
            }
        }
        return true;
    }

    public List<ValueRequirement> getUnmetRequirements(Player player) {
        List<ValueRequirement> unmet = new ArrayList<>();
        for (ValueRequirement req : requirements) {
            if (!req.isMet(player)) {
                unmet.add(req);
            }
        }
        return unmet;
    }

    /**
     * Pool and slot options only persist selections — gameplay effects apply at cast time.
     */
    private boolean appliesSelectionImpacts() {
        return role != OptionRole.POOL && role != OptionRole.SLOT;
    }

    public void addValue(OptionValue<?> optionValue) {
        optionValue.setParentOption(this);
        optionValues.add(optionValue);
        valuesById.putIfAbsent(optionValue.getId(), optionValue);
    }

    /**
     * The profile key this option persists its selection under. Built once and
     * reused, since it is read on every option lookup during a cast.
     */
    private String profileKey() {
        String key = profileKey;
        if (key != null) return key;
        String spellId = spell == null ? null : spell.getId();
        if (spellId == null) {
            return String.valueOf(spellId) + "." + getId();
        }
        key = spellId + "." + getId();
        profileKey = key;
        return key;
    }

    public List<OptionValue<?>> getOptionValues() {
        return Collections.unmodifiableList(optionValues);
    }

    /**
     * Gets only the values that currently meet their requirements for a
     * specific player.
     */
    public List<OptionValue<?>> getAvailableValues(Player player) {
        if (!meetsRequirements(player)) {
            return optionValues.stream()
                    .filter(v -> "none".equals(v.getId()))
                    .toList();
        }

        List<OptionValue<?>> available = new ArrayList<>();
        for (OptionValue<?> value : optionValues) {
            if (value.meetsRequirements(player)) {
                available.add(value);
            }
        }
        return available;
    }

    /**
     * Sets the selected value for this option for a specific player.
     * Stores the selection in the player's profile.
     *
     * @return true if successful, false if requirements not met.
     */
    public boolean selectValue(Player player, String valueId) {
        OptionValue<?> value = valuesById.get(valueId);

        if (!meetsRequirements(player)) {
            return false;
        }

        if (value != null && value.meetsRequirements(player)) {
            MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);

            // Unapply the old selection's impacts
            String oldSelection = getSelectedValueId(player);
            if (oldSelection != null && appliesSelectionImpacts()) {
                getValueById(oldSelection).ifPresent(oldValue ->
                        oldValue.unapplyImpacts(player));
            }

            // Persist the new selection
            profile.setSpellOption(profileKey(), valueId);

            // Apply the new selection's impacts (skipped for pool/slot bookkeeping options)
            if (appliesSelectionImpacts()) {
                value.applyImpacts(player);
            }

            return true;
        }
        return false;
    }

    /**
     * Gets the currently selected value ID for a player from their profile.
     */
    public String getSelectedValueId(Player player) {
        String key = profileKey();
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        String selected = profile.getSpellOption(key);
        if (selected == null) {
            OptionValue<?> fallback = defaultValue();
            if (fallback == null) return null;
            selected = fallback.getId();
            profile.setSpellOption(key, selected);
        }
        return selected;
    }

    /**
     * Gets the currently selected value for a player.
     */
    public OptionValue<?> getSelectedValue(Player player) {
        String valueId = getSelectedValueId(player);
        if (valueId != null) {
            OptionValue<?> selected = valuesById.get(valueId);
            // A saved pick that no longer meets its requirements (level/stat lost
            // since it was saved) must not bypass them forever; fall back to default
            // and un-apply the saved pick's impacts so they do not linger.
            if (selected != null) {
                if (selected.meetsRequirements(player)) return selected;
                if (appliesSelectionImpacts()) selected.unapplyImpacts(player);
            }
        }
        return defaultValue();
    }

    /** Raw selected value, or null when no value is selected. */
    private Object selectedRawValue(Player player) {
        OptionValue<?> value = getSelectedValue(player);
        return value == null ? null : value.getValue();
    }

    /**
     * Selected value as a double, accepting any {@link Number} (or Boolean as 1/0)
     * so a YAML {@code value_type} edit between int/double/boolean cannot break a
     * cast with a {@link ClassCastException}. Returns {@code fallback} when the
     * selected value is absent or not numeric.
     */
    public double getSelectedNumber(Player player, double fallback) {
        Object raw = selectedRawValue(player);
        if (raw instanceof Number number) return number.doubleValue();
        if (raw instanceof Boolean bool) return bool ? 1.0 : 0.0;
        if (raw instanceof String text) {
            try {
                return Double.parseDouble(text.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    /** Selected value as an int, rounded; see {@link #getSelectedNumber}. */
    public int getSelectedInt(Player player, int fallback) {
        Object raw = selectedRawValue(player);
        if (raw instanceof Number || raw instanceof Boolean || raw instanceof String) {
            return (int) Math.round(getSelectedNumber(player, fallback));
        }
        return fallback;
    }

    /** Selected value as a boolean, accepting Boolean or any Number (non-zero = true). */
    public boolean getSelectedBoolean(Player player, boolean fallback) {
        Object raw = selectedRawValue(player);
        if (raw instanceof Boolean bool) return bool;
        if (raw instanceof Number number) return number.doubleValue() != 0.0;
        if (raw instanceof String text) return Boolean.parseBoolean(text.trim());
        return fallback;
    }

    /** The configured default value, clamped to the loaded list (may be null). */
    private OptionValue<?> defaultValue() {
        if (optionValues.isEmpty()) return null;
        int index = Math.max(0, Math.min(defIndex, optionValues.size() - 1));
        return optionValues.get(index);
    }

    /**
     * Gets a specific value by ID.
     */
    public Optional<OptionValue<?>> getValueById(String valueId) {
        return Optional.ofNullable(valuesById.get(valueId));
    }
}
