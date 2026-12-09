package me.nagasonic.alkatraz.api.events;

import me.nagasonic.alkatraz.api.spells.Spell;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

/**
 * Called when a {@link Player} prepares to cast a spell.
 * <p>
 * This is a type-safe specialization of {@link SpellPrepareEvent} that guarantees the caster is a player.
 * Cancelling this event will prevent the spell from being prepared for casting.
 * </p>
 *
 * @see SpellPrepareEvent
 * @deprecated This event is never fired by the plugin; the dispatched event
 *             hierarchy lives in {@code me.nagasonic.alkatraz.events} (core).
 */
@Deprecated
public class PlayerSpellPrepareEvent extends SpellPrepareEvent {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player caster;

    /**
     * Constructs a new PlayerSpellPrepareEvent.
     *
     * @param caster the player preparing the spell
     * @param spell  the spell being prepared
     * @param wand   the wand item being used
     */
    public PlayerSpellPrepareEvent(Player caster, Spell spell, ItemStack wand) {
        super(caster, spell, wand);
        this.caster = caster;
    }

    /**
     * Gets the player preparing the spell.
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
