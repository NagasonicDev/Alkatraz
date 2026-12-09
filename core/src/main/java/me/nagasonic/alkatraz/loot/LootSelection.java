package me.nagasonic.alkatraz.loot;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** Shared weighted-selection logic for {@link LootInjector} and {@link MobLootInjector}. */
final class LootSelection {

    private LootSelection() {}

    static double totalWeight(List<? extends LootInjector.WeightedItem> items) {
        double total = 0;
        for (LootInjector.WeightedItem wi : items) {
            total += wi.getWeight();
        }
        return total;
    }

    static List<ItemStack> select(List<? extends LootInjector.WeightedItem> items, int maxItems, double totalWeight) {
        List<ItemStack> selected = new ArrayList<>();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        // A zero total (e.g. loot_multiplier: 0) would otherwise always pick the
        // first entry, because randomValue stays 0.
        if (totalWeight <= 0) return selected;

        for (int i = 0; i < maxItems; i++) {
            // Select random item based on weight
            double randomValue = random.nextDouble() * totalWeight;
            double currentWeight = 0;

            for (LootInjector.WeightedItem wi : items) {
                currentWeight += wi.getWeight();
                if (randomValue <= currentWeight) {
                    ItemStack item = wi.getItem();
                    // Air entries are pure weight ballast; emitting an AIR stack would
                    // only allocate a throwaway clone.
                    if (item != null && item.getType() != Material.AIR) {
                        selected.add(item);
                    }
                    break;
                }
            }
        }

        return selected;
    }
}
