package me.nagasonic.alkatraz.spells.util;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PvpDamageBudgetTest {

    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();

    @Test
    void firstHitGetsTheWholeCap() {
        PvpDamageBudget budget = new PvpDamageBudget(9.0);
        assertEquals(9.0, budget.grant(A, 20.0), 1e-9);
        assertEquals(0.0, budget.remaining(A), 1e-9);
    }

    @Test
    void laterHitsAreReducedByWhatWasAlreadyDealt() {
        PvpDamageBudget budget = new PvpDamageBudget(9.0);
        assertEquals(4.0, budget.grant(A, 4.0), 1e-9);
        assertEquals(4.0, budget.grant(A, 4.0), 1e-9);
        assertEquals(1.0, budget.grant(A, 4.0), 1e-9);
        assertEquals(9.0, budget.spent(A), 1e-9);
    }

    @Test
    void targetsAreIndependent() {
        PvpDamageBudget budget = new PvpDamageBudget(6.0);
        assertEquals(6.0, budget.grant(A, 6.0), 1e-9);
        assertEquals(6.0, budget.grant(B, 6.0), 1e-9);
    }

    @Test
    void negativeRequestsGrantNothing() {
        PvpDamageBudget budget = new PvpDamageBudget(6.0);
        assertEquals(0.0, budget.grant(A, -3.0), 1e-9);
        assertEquals(6.0, budget.remaining(A), 1e-9);
    }

    @Test
    void resetClearsEveryTarget() {
        PvpDamageBudget budget = new PvpDamageBudget(6.0);
        budget.grant(A, 6.0);
        budget.reset();
        assertEquals(6.0, budget.grant(A, 6.0), 1e-9);
    }
}
