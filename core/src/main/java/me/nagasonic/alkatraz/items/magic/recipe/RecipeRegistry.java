package me.nagasonic.alkatraz.items.magic.recipe;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.api.configuration.requirement.Requirement;
import me.nagasonic.alkatraz.items.magic.MagicItemBootstrap;
import me.nagasonic.alkatraz.items.magic.itemstack.MagicItemStack;
import me.nagasonic.alkatraz.items.magic.recipe.adapter.CraftingEventRouter;
import me.nagasonic.alkatraz.items.magic.recipe.unlock.UnlockManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;

import java.io.File;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class RecipeRegistry {

    private static final Map<NamespacedKey, AlkatrazRecipe> BY_KEY = new HashMap<>();
    private static final Map<Material, Set<NamespacedKey>> BY_OUTPUT_MATERIAL = new HashMap<>();
    private static final Map<RecipeType, Set<NamespacedKey>> BY_STATION = new HashMap<>();
    private static final Map<Material, Set<NamespacedKey>> BY_INGREDIENT = new HashMap<>();
    /** Recipes with an exact magic-item ingredient, by that item's definition key. */
    private static final Map<NamespacedKey, Set<NamespacedKey>> BY_MAGIC_DEFINITION = new HashMap<>();

    /**
     * Recipes holding at least one ingredient that cannot be expressed as a
     * {@code MaterialChoice} (exact-item matches). They are absent from
     * {@link #BY_INGREDIENT} and must always be considered when narrowing candidates.
     */
    private static final Set<NamespacedKey> UNINDEXED = new HashSet<>();
    private static volatile long registryGeneration = 0;

    private static final Map<NamespacedKey, File> BY_FILE = new HashMap<>();

    /** Native keys actually registered with Bukkit; only these may be removed on unregister. */
    private static final Set<NamespacedKey> NATIVE_REGISTERED = new HashSet<>();

    private RecipeRegistry() {}

    public static void register(AlkatrazRecipe recipe) {
        NamespacedKey key = recipe.getKey();
        if (BY_KEY.containsKey(key)) {
            Alkatraz.logWarning("Duplicate recipe key overwritten: " + key);
        }
        BY_KEY.put(key, recipe);
        BY_OUTPUT_MATERIAL.computeIfAbsent(recipe.getResult().getType(), k -> new HashSet<>()).add(key);
        BY_STATION.computeIfAbsent(recipe.getType(), k -> new HashSet<>()).add(key);
        indexIngredients(key, recipe);
    }

    public static void unregisterAll() {
        for (NamespacedKey key : NATIVE_REGISTERED) {
            Bukkit.removeRecipe(key);
        }
        NATIVE_REGISTERED.clear();
        BY_KEY.clear();
        BY_OUTPUT_MATERIAL.clear();
        BY_STATION.clear();
        BY_INGREDIENT.clear();
        BY_MAGIC_DEFINITION.clear();
        UNINDEXED.clear();
        BY_FILE.clear();
        UnlockManager.invalidateLockableKeys();
        registryGeneration++;
    }

    /** Removes one recipe from every index (and Bukkit, if natively registered); keeps its file mapping. */
    public static void unregister(NamespacedKey key) {
        BY_KEY.remove(key);
        if (NATIVE_REGISTERED.remove(key)) {
            Bukkit.removeRecipe(key);
        }
        BY_OUTPUT_MATERIAL.values().forEach(keys -> keys.remove(key));
        BY_STATION.values().forEach(keys -> keys.remove(key));
        BY_INGREDIENT.values().forEach(keys -> keys.remove(key));
        BY_MAGIC_DEFINITION.values().forEach(keys -> keys.remove(key));
        UNINDEXED.remove(key);
        UnlockManager.invalidateLockableKeys();
        registryGeneration++;
    }

    /** Reloads one recipe file and re-registers it natively. False when no file is known or it no longer loads. */
    public static boolean reloadRecipe(NamespacedKey key) {
        File file = fileOf(key);
        if (file == null || !file.exists()) {
            return false;
        }
        AlkatrazRecipe loaded;
        try {
            loaded = RecipeLoader.load(YamlConfiguration.loadConfiguration(file));
        } catch (RuntimeException e) {
            loaded = null;
        }
        unregister(key);
        if (loaded == null) {
            return false;
        }
        register(loaded);
        registerNativeOne(key);
        return true;
    }

    public static void registerNativeOne(NamespacedKey key) {
        AlkatrazRecipe recipe = get(key);
        if (recipe == null || CraftingEventRouter.getAdapter(recipe.getType()) == null) {
            return;
        }
        if (recipe.isOverrideVanilla()) {
            Bukkit.removeRecipe(key);
        } else if (Bukkit.getRecipe(key) != null) {
            Alkatraz.logWarning("Recipe key " + key + " conflicts with an existing Bukkit recipe; set override_vanilla: true to replace it");
            return;
        }
        try {
            CraftingEventRouter.registerNative(recipe);
        } catch (IllegalStateException | IllegalArgumentException e) {
            Alkatraz.logWarning("Failed to register native recipe " + key + ": " + e.getMessage());
            return;
        }
        NATIVE_REGISTERED.add(key);
    }

    public static AlkatrazRecipe get(NamespacedKey key) {
        return BY_KEY.get(key);
    }

    public static Collection<AlkatrazRecipe> getAll() {
        return BY_KEY.values();
    }

    /**
     * Live view of the registered recipe keys. The backing map is only mutated during
     * load/reload, so the view does not need to be copied per call.
     */
    public static Set<NamespacedKey> getAllKeys() {
        return Collections.unmodifiableSet(BY_KEY.keySet());
    }

    /** Monotonic counter incremented whenever the registry is fully cleared/rebuilt. */
    public static long getRegistryGeneration() {
        return registryGeneration;
    }

    public static List<Requirement> getRequirements(NamespacedKey key) {
        AlkatrazRecipe recipe = BY_KEY.get(key);
        if (recipe == null) return List.of();
        return recipe.getRequirements();
    }

    public static Set<NamespacedKey> getByOutputMaterial(Material material) {
        return BY_OUTPUT_MATERIAL.getOrDefault(material, Set.of());
    }

    public static Set<NamespacedKey> getByStation(RecipeType type) {
        return BY_STATION.getOrDefault(type, Set.of());
    }

    public static Set<NamespacedKey> getByIngredient(Material material) {
        return BY_INGREDIENT.getOrDefault(material, Set.of());
    }

    public static Set<NamespacedKey> getByMagicDefinition(NamespacedKey definitionKey) {
        return BY_MAGIC_DEFINITION.getOrDefault(definitionKey, Set.of());
    }

    /** Recipes that the ingredient index cannot narrow, because they use exact-item matches. */
    public static Set<NamespacedKey> getUnindexed() {
        return Collections.unmodifiableSet(UNINDEXED);
    }

    public static void registerFile(NamespacedKey key, String path) {
        BY_FILE.put(key, new File(Alkatraz.getInstance().getDataFolder(), path));
    }

    public static File fileOf(NamespacedKey key) {
        return BY_FILE.get(key);
    }

    public static long lastModified(NamespacedKey key) {
        File file = BY_FILE.get(key);
        return file != null ? file.lastModified() : 0;
    }

    public static int registerNativeRecipes() {
        int count = 0;
        for (AlkatrazRecipe recipe : BY_KEY.values()) {
            if (CraftingEventRouter.getAdapter(recipe.getType()) == null) continue;
            if (recipe.isOverrideVanilla()) {
                Bukkit.removeRecipe(recipe.getKey());
                Alkatraz.logInfo("Overrode vanilla recipe " + recipe.getKey());
            } else if (Bukkit.getRecipe(recipe.getKey()) != null) {
                Alkatraz.logWarning("Recipe key " + recipe.getKey() + " conflicts with an existing Bukkit recipe; set override_vanilla: true to replace it");
                continue;
            }
            try {
                CraftingEventRouter.registerNative(recipe);
            } catch (IllegalStateException | IllegalArgumentException e) {
                Alkatraz.logWarning("Failed to register native recipe " + recipe.getKey() + ": " + e.getMessage());
                continue;
            }
            NATIVE_REGISTERED.add(recipe.getKey());
            count++;
        }
        return count;
    }

    public static void reload() {
        MagicItemBootstrap.reload();
    }

    private static void indexIngredients(NamespacedKey key, AlkatrazRecipe recipe) {
        if (recipe.getIngredientMap() != null) {
            for (Ingredient ingredient : recipe.getIngredientMap().values()) {
                indexIngredient(key, ingredient);
            }
        }
        if (recipe.getIngredients() != null) {
            for (Ingredient ingredient : recipe.getIngredients()) {
                indexIngredient(key, ingredient);
            }
        }
        if (recipe.getInput() != null) {
            BY_INGREDIENT.computeIfAbsent(recipe.getInput().getType(), k -> new HashSet<>()).add(key);
        }
        if (recipe.getBase() != null) {
            BY_INGREDIENT.computeIfAbsent(recipe.getBase().getType(), k -> new HashSet<>()).add(key);
        }
        if (recipe.getAddition() != null) {
            BY_INGREDIENT.computeIfAbsent(recipe.getAddition().getType(), k -> new HashSet<>()).add(key);
        }
    }

    private static void indexIngredient(NamespacedKey key, Ingredient ingredient) {
        RecipeChoice choice = ingredient.toChoice();
        if (choice instanceof RecipeChoice.MaterialChoice materialChoice) {
            List<Material> materials = materialChoice.getChoices();
            if (materials.isEmpty()) {
                // A type/tag choice that resolved to nothing cannot narrow anything.
                UNINDEXED.add(key);
                return;
            }
            for (Material material : materials) {
                BY_INGREDIENT.computeIfAbsent(material, k -> new HashSet<>()).add(key);
            }
        } else {
            if (choice instanceof RecipeChoice.ExactChoice exactChoice && !exactChoice.getChoices().isEmpty()) {
                MagicItemStack.readDefinitionKey(exactChoice.getChoices().get(0)).ifPresent(definition ->
                        BY_MAGIC_DEFINITION.computeIfAbsent(definition, k -> new HashSet<>()).add(key));
            }
            UNINDEXED.add(key);
        }
    }
}
