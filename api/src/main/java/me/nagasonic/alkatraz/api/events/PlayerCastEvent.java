package me.nagasonic.alkatraz.api.events;

import me.nagasonic.alkatraz.api.spells.Spell;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * Called when a {@link Player} casts a spell.
 * <p>
 * This is a type-safe specialization of {@link CastEvent} that guarantees the caster is a player.
 * Cancelling this event will prevent the spell from being cast.
 * </p>
 *
 * @see CastEvent
 * @deprecated This event is never fired by the plugin; the dispatched event
 *             hierarchy lives in {@code me.nagasonic.alkatraz.events}.
 */
@Deprecated
public class PlayerCastEvent extends CastEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player caster;

    /**
     * Constructs a new PlayerCastEvent.
     *
     * @param caster the player casting the spell
     * @param spell  the spell being cast
     * @param wand   the wand item used to cast the spell
     */
    public PlayerCastEvent(Player caster, Spell spell, ItemStack wand) {
        super(caster, spell, wand);
        this.caster = caster;
    }

    /**
     * Gets the player casting the spell.
     *
     * @return the caster as a {@link Player}
     */
    @Override
    public Player getCaster() { return caster; }

    /**
     * Gets the static {@link HandlerList} for this event.
     *
     * @return the handler list
     */
    public static HandlerList getHandlerList() { return HANDLERS; }

    /**
     * Gets the {@link HandlerList} for this event instance.
     *
     * @return the handler list
     */
    @Override public @NotNull HandlerList getHandlers() { return HANDLERS; }
}
