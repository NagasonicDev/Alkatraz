package me.nagasonic.alkatraz.commands;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LegacyConvertPredicateTest {

    @Test
    void legacyWandTagWithoutMagicDataIsCandidate() {
        assertTrue(AlkatrazCommand.isLegacyConversionCandidate(true, false, false));
    }

    @Test
    void modernMagicItemIsNeverReconverted() {
        assertFalse(AlkatrazCommand.isLegacyConversionCandidate(true, true, false));
        assertFalse(AlkatrazCommand.isLegacyConversionCandidate(false, true, false));
    }

    @Test
    void nonLegacyAndAirAreNotCandidates() {
        assertFalse(AlkatrazCommand.isLegacyConversionCandidate(false, false, false));
        assertFalse(AlkatrazCommand.isLegacyConversionCandidate(true, false, true));
    }
}
