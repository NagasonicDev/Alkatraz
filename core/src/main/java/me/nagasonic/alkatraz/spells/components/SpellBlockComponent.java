package me.nagasonic.alkatraz.spells.components;

import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.types.properties.SpellProperties;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

public class SpellBlockComponent implements SpellComponent{


    // Static definition
    private final Spell spell;

    // Per-cast state
    private final SpellProperties properties;

    // Context
    private final LivingEntity caster;
    private final ItemStack wand;
    private final SpellComponentType type;
    private final UUID componentID = UUID.randomUUID();

    // Spatial + lifetime
    private final Block location;
    /** What was in the block before the spell touched it; removal must not delete real terrain. */
    private final Material originalType;
    private final double collisionRadius;
    private int lifeTicks;

    public SpellBlockComponent(
            Spell spell,
            SpellProperties properties,
            LivingEntity caster,
            ItemStack wand,
            SpellComponentType type,
            Block location,
            double collisionRadius,
            int lifeTicks
    ) {
        this.spell = spell;
        this.properties = properties;
        this.caster = caster;
        this.wand = wand;
        this.type = type;
        this.location = location;
        this.originalType = location == null ? Material.AIR : location.getType();
        this.collisionRadius = collisionRadius;
        this.lifeTicks = lifeTicks;
    }

    // ========================
    // Interface implementation
    // ========================

    @Override
    public Spell getSpell() {
        return spell;
    }

    @Override
    public SpellProperties getProperties() {
        return properties;
    }

    @Override
    public LivingEntity getCaster() {
        return caster;
    }

    @Override
    public ItemStack getWand() {
        return wand;
    }

    @Override
    public SpellComponentType getType() {
        return type;
    }

    @Override
    public UUID getComponentID() {
        return componentID;
    }

    @Override
    public double getCollisionRadius() {
        return collisionRadius;
    }

    public Block getBlock() {
        return location;
    }

    public Material getOriginalType() {
        return originalType;
    }

    public void tick() {
        if (--lifeTicks <= 0) {
            SpellComponentHandler.remove(componentID);
        }
    }
}
