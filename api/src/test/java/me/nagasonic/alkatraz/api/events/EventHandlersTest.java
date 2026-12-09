package me.nagasonic.alkatraz.api.events;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotSame;

/**
 * A Bukkit listener is registered against the event class's own handler list.
 * If a player event inherited its parent's list, a listener for the player event
 * would also receive mob events of the parent type and fail to cast them.
 */
class EventHandlersTest {

    @Test
    void playerEventsDoNotShareTheirParentHandlerList() {
        assertNotSame(CastEvent.getHandlerList(), PlayerCastEvent.getHandlerList());
        assertNotSame(SpellPrepareEvent.getHandlerList(), PlayerSpellPrepareEvent.getHandlerList());
    }
}
