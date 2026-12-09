package me.nagasonic.alkatraz.api.magic.attribute;

import org.bukkit.NamespacedKey;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AttributeServiceTest {

    private static AttributeContribution contribution(double value, AttributeContribution.AttributeOperation operation) {
        return new AttributeContribution(new NamespacedKey("alkatraz", "cast_time_multiplier"), value, operation,
                AttributeContribution.AttributeSourceType.EQUIPMENT, 0);
    }

    @Test
    void multiplyOnlyStartsFromOne() {
        assertEquals(0.7, AttributeService.resolve(List.of(
                contribution(0.7, AttributeContribution.AttributeOperation.MULTIPLY))));
    }

    @Test
    void multiplyAfterAddStillStartsFromZero() {
        assertEquals(7.0, AttributeService.resolve(List.of(
                contribution(10, AttributeContribution.AttributeOperation.ADD),
                contribution(0.7, AttributeContribution.AttributeOperation.MULTIPLY))));
    }

    @Test
    void setOverridesTheStartingValue() {
        assertEquals(3.5, AttributeService.resolve(List.of(
                contribution(5, AttributeContribution.AttributeOperation.SET),
                contribution(0.7, AttributeContribution.AttributeOperation.MULTIPLY))));
    }

    @Test
    void zeroMultiplierIsApplied() {
        assertEquals(0.0, AttributeService.resolve(List.of(
                contribution(5, AttributeContribution.AttributeOperation.SET),
                contribution(0, AttributeContribution.AttributeOperation.MULTIPLY))));
    }
}
