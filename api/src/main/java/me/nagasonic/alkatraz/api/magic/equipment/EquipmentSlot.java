package me.nagasonic.alkatraz.api.magic.equipment;

import me.nagasonic.alkatraz.api.magic.registry.Keyed;
import me.nagasonic.alkatraz.api.magic.registry.MagicKeys;
import org.bukkit.NamespacedKey;

/**
 * Represents a slot in which a magic item can be equipped.
 * Each slot is identified by a {@link NamespacedKey} and may optionally map to a vanilla
 * {@link org.bukkit.inventory.EquipmentSlot}. Custom (non-vanilla) slots such as
 * {@link #RING} or {@link #NECKLACE} are considered virtual slots.
 */
public final class EquipmentSlot implements Keyed {

    /** The player's main hand. */
    public static final EquipmentSlot MAIN_HAND =
            new EquipmentSlot(MagicKeys.alkatraz("main_hand"), org.bukkit.inventory.EquipmentSlot.HAND);
    /** The player's off hand. */
    public static final EquipmentSlot OFF_HAND =
            new EquipmentSlot(MagicKeys.alkatraz("off_hand"), org.bukkit.inventory.EquipmentSlot.OFF_HAND);
    /** The helmet/head slot. */
    public static final EquipmentSlot HEAD =
            new EquipmentSlot(MagicKeys.alkatraz("head"), org.bukkit.inventory.EquipmentSlot.HEAD);
    /** The chestplate slot. */
    public static final EquipmentSlot CHEST =
            new EquipmentSlot(MagicKeys.alkatraz("chest"), org.bukkit.inventory.EquipmentSlot.CHEST);
    /** The leggings slot. */
    public static final EquipmentSlot LEGS =
            new EquipmentSlot(MagicKeys.alkatraz("legs"), org.bukkit.inventory.EquipmentSlot.LEGS);
    /** The boots slot. */
    public static final EquipmentSlot FEET =
            new EquipmentSlot(MagicKeys.alkatraz("feet"), org.bukkit.inventory.EquipmentSlot.FEET);
    /** The body (tunic) slot. */
    public static final EquipmentSlot BODY = of("body");
    /** A custom virtual ring slot. */
    public static final EquipmentSlot RING = of("ring");
    /** A custom virtual necklace slot. */
    public static final EquipmentSlot NECKLACE = of("necklace");
    /** A custom virtual bracelet slot. */
    public static final EquipmentSlot BRACELET = of("bracelet");
    /** A custom virtual pendant slot. */
    public static final EquipmentSlot PENDANT = of("pendant");

    private static final java.util.Set<String> RESERVED_SLOT_PATHS = java.util.Set.of(
            "main_hand", "off_hand", "head", "chest", "legs", "feet", "body",
            "ring", "necklace", "bracelet", "pendant");
    private static volatile boolean EQUIPMENT_SLOT_INITIALIZED = false;
    private final NamespacedKey key;
    private final org.bukkit.inventory.EquipmentSlot vanillaSlot;

    private EquipmentSlot(NamespacedKey key, org.bukkit.inventory.EquipmentSlot vanillaSlot) {
        this.key = key;
        this.vanillaSlot = vanillaSlot;
    }

    /**
     * Creates a custom (virtual) equipment slot with the given path under the Alkatraz namespace.
     *
     * @param path the unique path identifier for this slot
     * @return a new virtual {@link EquipmentSlot}
     */
    public static EquipmentSlot of(String path) {
        if (EQUIPMENT_SLOT_INITIALIZED && path != null
                && RESERVED_SLOT_PATHS.contains(path.trim().toLowerCase(java.util.Locale.ROOT))) {
            throw new IllegalArgumentException("Reserved equipment slot path: " + path);
        }
        return new EquipmentSlot(MagicKeys.alkatraz(path), null);
    }

    /**
     * Creates an equipment slot that wraps a vanilla {@link org.bukkit.inventory.EquipmentSlot}.
     *
     * @param slot the vanilla Bukkit equipment slot to wrap
     * @return a new {@link EquipmentSlot} backed by the given vanilla slot
     */
    public static EquipmentSlot vanilla(org.bukkit.inventory.EquipmentSlot slot) {
        // Compiled against a Bukkit without BODY (1.19): the switch default
        // would build an equal-but-different twin instead of the BODY constant.
        if (slot.name().equals("BODY")) return BODY;
        return switch (slot) {
            case HAND -> MAIN_HAND;
            case OFF_HAND -> OFF_HAND;
            case HEAD -> HEAD;
            case CHEST -> CHEST;
            case LEGS -> LEGS;
            case FEET -> FEET;
            default -> new EquipmentSlot(MagicKeys.alkatraz(slot.name().toLowerCase()), slot);
        };
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public NamespacedKey getKey() {
        return key;
    }

    /**
     * Returns the vanilla Bukkit equipment slot this slot wraps, or {@code null} for virtual slots.
     *
     * @return the vanilla slot, or {@code null}
     */
    public org.bukkit.inventory.EquipmentSlot vanillaSlot() {
        return vanillaSlot;
    }

    /**
     * Returns whether this slot is virtual (i.e., has no vanilla counterpart).
     *
     * @return {@code true} if this is a virtual slot
     */
    public boolean isVirtual() {
        return vanillaSlot == null;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof EquipmentSlot slot && key.equals(slot.key);
    }

    @Override
    public int hashCode() {
        return key.hashCode();
    }

    static {
        EQUIPMENT_SLOT_INITIALIZED = true;
    }
}
