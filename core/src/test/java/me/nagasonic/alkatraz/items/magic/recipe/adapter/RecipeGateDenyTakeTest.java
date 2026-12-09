package me.nagasonic.alkatraz.items.magic.recipe.adapter;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecipeGateDenyTakeTest {

    @Test
    void knownRecipeFailingGateIsDeniedAtTake() {
        assertTrue(RecipeGate.denyTake(true, false));
    }

    @Test
    void knownRecipePassingGateIsAllowed() {
        assertFalse(RecipeGate.denyTake(true, true));
    }

    @Test
    void unknownRecipeIsNeverDeniedByGate() {
        assertFalse(RecipeGate.denyTake(false, false));
        assertFalse(RecipeGate.denyTake(false, true));
    }
}
