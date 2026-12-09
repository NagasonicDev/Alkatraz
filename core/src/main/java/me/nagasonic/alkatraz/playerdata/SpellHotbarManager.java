package me.nagasonic.alkatraz.playerdata;

import de.tr7zw.changeme.nbtapi.NBT;
import de.tr7zw.changeme.nbtapi.iface.ReadWriteNBT;
import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.gui.SpellGuiItems;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.spells.Spell;
import me.nagasonic.alkatraz.spells.SpellRegistry;
import me.nagasonic.alkatraz.util.ColorFormat;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Manages the spell hotbar mode that activates when a player equips a wand.
 *
 * <p>On entering hotbar mode:
 * <ul>
 *   <li>The entire player inventory (slots 0-35) is saved and cleared.</li>
 *   <li>The wand is placed back into slot 8 (the rightmost hotbar slot).</li>
 *   <li>Slots 0-7 are filled with the player's configured hotbar spells.</li>
 * </ul>
 *
 * <p>On exiting hotbar mode the saved inventory is restored exactly as it was.
 *
 * <p>Inventory interaction is fully blocked while in hotbar mode; enforcement is
 * done in {@link me.nagasonic.alkatraz.items.magic.listener.CastEventListener}.
 */
public class SpellHotbarManager {

    private static LangManager lang() { return Alkatraz.getLangManager(); }

    /** Slot index of the exit-casting item (rightmost hotbar slot, where the wand sits). */
    public static final int EXIT_SLOT = 8;

    /** Number of configurable spell slots (slots 0-7). */
    public static final int SPELL_SLOT_COUNT = 8;

    private static final Map<UUID, Long> persistedSnapshotGeneration = new ConcurrentHashMap<>();
    // Serializes the async writer's generation-check + atomic move against
    // main-thread snapshot deletes, so a late writer cannot move a stale
    // backup over (or mistake) a newer one.
    private static final Object snapshotFileLock = new Object();
    private static final AtomicLong snapshotCounter = new AtomicLong();
    private static final Map<UUID, ItemStack[]> savedInventories = new ConcurrentHashMap<>();
    private static final Map<UUID, ItemStack> savedOffhand = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> savedHeldSlot = new ConcurrentHashMap<>();

    private static final Map<UUID, ItemStack> hotbarActive = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> justEntered = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> justExited = new ConcurrentHashMap<>();
    private static final Map<UUID, BukkitTask> canCastTasks = new ConcurrentHashMap<>();

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Activates hotbar mode for the given player.
     * Safe to call multiple times — will not double-activate.
     *
     * @param player the player equipping the wand
     * @param wand   the wand ItemStack (placed into slot 8)
     */
    public static void enter(Player player, ItemStack wand) {
        if (hotbarActive.containsKey(player.getUniqueId())) return;
        Long exitDeadline = justExited.get(player.getUniqueId());
        if (exitDeadline != null && System.currentTimeMillis() < exitDeadline) return;
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) {
            Alkatraz.getInstance().getLogger().warning(
                    "Cannot enter hotbar mode for " + player.getName() + ": no loaded profile");
            return;
        }
        hotbarActive.put(player.getUniqueId(), wand);
        profile.setCanCast(false);

        UUID uuid = player.getUniqueId();
        long snapshotGenerationValue = snapshotCounter.incrementAndGet();

        ItemStack[] storageContents = player.getInventory().getStorageContents().clone();
        ItemStack offhand = player.getInventory().getItemInOffHand();
        offhand = (offhand == null || offhand.getType().isAir()) ? null : offhand.clone();
        int heldSlot = player.getInventory().getHeldItemSlot();

        savedInventories.put(uuid, storageContents);
        if (offhand != null) {
            savedOffhand.put(uuid, offhand);
        } else {
            savedOffhand.remove(uuid);
        }
        savedHeldSlot.put(uuid, heldSlot);
        persistedSnapshotGeneration.put(uuid, snapshotGenerationValue);

        if (!persistSnapshot(uuid, snapshotGenerationValue, storageContents, offhand, heldSlot)) {
            // No disk backup: clearing the live inventory now could lose the
            // items permanently on a crash, so abort the enter untouched.
            hotbarActive.remove(uuid);
            profile.setCanCast(true);
            savedInventories.remove(uuid);
            savedOffhand.remove(uuid);
            savedHeldSlot.remove(uuid);
            persistedSnapshotGeneration.remove(uuid);
            return;
        }

        justEntered.put(uuid, System.currentTimeMillis() + 500);

        player.getInventory().setStorageContents(new ItemStack[36]);

        // Place configured spells into slots 0-7
        Map<Integer, String> hotbarSpells = profile.getHotbarSpellIds();
        for (int slot = 0; slot < SPELL_SLOT_COUNT; slot++) {
            String spellId = hotbarSpells.get(slot);
            Spell spell = SpellRegistry.getSpell(spellId);
            if (spell != null) {
                player.getInventory().setItem(slot, buildSpellItem(spell));
                continue;
            }
            // Empty configured slot
            player.getInventory().setItem(slot, buildEmptySlotItem(slot + 1));
        }

        // Place the wand in slot 8
        player.getInventory().setItem(EXIT_SLOT, wand != null ? wand.clone() : null);
        player.getInventory().setHeldItemSlot(0);
        player.updateInventory();
        cancelCanCastTask(uuid);
        BukkitTask canCastTask = Bukkit.getScheduler().runTaskLater(Alkatraz.getInstance(), () -> {
            canCastTasks.remove(uuid);
            if (Bukkit.getPlayer(uuid) != null && profile != null) {
                profile.setCanCast(true);
            }
        }, 4L);
        canCastTasks.put(uuid, canCastTask);
    }

    /**
     * Deactivates hotbar mode and restores the player's saved inventory.
     * Safe to call when not in hotbar mode.
     *
     * <p>This is the in-game exit path (e.g. right-clicking the wand). The
     * persisted backup snapshot is removed because the player stays online and
     * their inventory is authoritative again from this point on.
     *
     * @param player the player un-equipping the wand
     */
    public static void exit(Player player) {
        exit(player, true);
    }

    /**
     * Deactivates hotbar mode and restores the player's saved inventory without
     * removing the persisted backup snapshot.
     *
     * <p>Used on quit: the restored inventory is written to the player's data
     * file, but if that save does not take effect on some server versions the
     * persisted snapshot survives so the next join can still recover the
     * original inventory.
     *
     * @param player the player disconnecting
     */
    public static void exitForQuit(Player player) {
        exit(player, false);
        // The persisted backup snapshot is intentionally kept so the next join
        // can still recover, but the in-memory debounce markers have no purpose
        // once the player has left and would otherwise leak a UUID forever.
        justEntered.remove(player.getUniqueId());
        justExited.remove(player.getUniqueId());
    }

    /**
     * Unconditionally clears the in-memory debounce markers for a player who left
     * the server. The quit path only clears them for players who were actively in
     * hotbar mode, so a player who used hotbar mode and quit while inactive would
     * keep both entries forever.
     *
     * <p>The saved inventory maps are deliberately left untouched: the next join
     * still needs them for the recovery path in {@link #restoreIfNeeded(Player)}.
     *
     * @param player the player disconnecting
     */
    public static void onQuit(Player player) {
        UUID uuid = player.getUniqueId();
        cancelCanCastTask(uuid);
        justEntered.remove(uuid);
        justExited.remove(uuid);
        // Release the in-memory inventory snapshot: the persisted backup (if any)
        // is still on disk for recovery on next join, so there is no need to keep
        // full inventories for players who have left.
        savedInventories.remove(uuid);
        savedOffhand.remove(uuid);
        savedHeldSlot.remove(uuid);
        persistedSnapshotGeneration.remove(uuid);
    }

    private static void cancelCanCastTask(UUID uuid) {
        BukkitTask task = canCastTasks.remove(uuid);
        if (task != null) {
            try { task.cancel(); } catch (Exception ignored) { }
        }
    }

    private static void exit(Player player, boolean clearPersisted) {
        if (!hotbarActive.containsKey(player.getUniqueId())) return;
        UUID uuid = player.getUniqueId();
        cancelCanCastTask(uuid);

        hotbarActive.remove(uuid);
        justEntered.remove(uuid);
        justExited.put(uuid, System.currentTimeMillis() + 500);

        persistedSnapshotGeneration.remove(uuid);

        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile != null) {
            profile.setCanCast(true);
        }

        boolean restored = restoreFromMemory(player, uuid);

        if (clearPersisted && restored) {
            deletePersistedSnapshot(uuid);
        }
    }

    /**
     * Restores a leftover saved inventory snapshot for the given player if one exists.
     *
     * <p>Used on join as a safety net: if a player disconnected while in hotbar mode
     * and the restored inventory did not reach the player's data file, this recovers
     * their original inventory from the in-memory snapshot or from the persisted
     * backup snapshot written when they entered hotbar mode.
     *
     * @param player the player to restore
     * @return {@code true} if a snapshot was found and restored
     */
    public static boolean restoreIfNeeded(Player player) {
        UUID uuid = player.getUniqueId();
        boolean fromMemory = savedInventories.containsKey(uuid);
        boolean fromDisk = snapshotFile(uuid).exists();
        if (!fromMemory && !fromDisk) return false;
        cancelCanCastTask(uuid);

        hotbarActive.remove(uuid);
        justEntered.remove(uuid);
        justExited.remove(uuid);

        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);

        boolean restored = false;
        if (fromMemory) {
            if (restoreFromMemory(player, uuid)) {
                deletePersistedSnapshot(uuid);
                persistedSnapshotGeneration.remove(uuid);
                restored = true;
            }
        } else {
            if (restoreFromPersisted(player, uuid)) {
                persistedSnapshotGeneration.remove(uuid);
                restored = true;
            }
        }
        if (restored && profile != null) {
            profile.setCanCast(true);
        }
        return true;
    }

    private static boolean restoreFromMemory(Player player, UUID uuid) {
        ItemStack[] storage = savedInventories.get(uuid);
        ItemStack offhand = savedOffhand.get(uuid);
        Integer heldSlot = savedHeldSlot.get(uuid);
        try {
            applySnapshot(player, storage, offhand, heldSlot);
        } catch (Exception e) {
            Alkatraz.getInstance().getLogger().severe("Failed to restore hotbar inventory for " + uuid
                    + " (" + e.getClass().getSimpleName() + ": " + e.getMessage() + "), keeping snapshot");
            return false;
        }
        savedInventories.remove(uuid);
        savedOffhand.remove(uuid);
        savedHeldSlot.remove(uuid);
        return true;
    }

    private static boolean restoreFromPersisted(Player player, UUID uuid) {
        File file = snapshotFile(uuid);
        if (!file.exists()) return false;
        try {
            ReadWriteNBT compound = NBT.readFile(file);
            ItemStack[] storage = compound.getItemStackArray("storage");
            ItemStack offhand = compound.hasTag("offhand") ? compound.getItemStack("offhand") : null;
            Integer heldSlot = compound.hasTag("heldSlot") ? compound.getInteger("heldSlot") : null;
            applySnapshot(player, storage, offhand, heldSlot);
            // Move the backup out of the way before deleting it so a failed delete
            // cannot make an already-restored snapshot load again on the next join.
            File consumed = new File(file.getParentFile(), file.getName() + ".consumed");
            boolean moved = file.renameTo(consumed);
            File target = moved ? consumed : file;
            if (!target.delete()) {
                Alkatraz.getInstance().getLogger().severe("Restored hotbar inventory for " + uuid
                        + " but could not delete backup at " + file);
            }
            return true;
        } catch (Exception e) {
            Alkatraz.getInstance().getLogger().severe("Failed to read hotbar inventory snapshot for " + uuid
                    + " (" + e.getClass().getSimpleName() + ": " + e.getMessage() + "), keeping backup at " + file);
            return false;
        }
    }

    private static void applySnapshot(Player player, ItemStack[] storage, ItemStack offhand, Integer heldSlot) {
        if (storage != null) {
            player.getInventory().setStorageContents(storage);
        }

        player.getInventory().setItemInOffHand(offhand);

        if (heldSlot != null) {
            player.getInventory().setHeldItemSlot(heldSlot);
        }

        player.updateInventory();
    }

    private static boolean persistSnapshot(UUID uuid, long generation, ItemStack[] storage, ItemStack offhand, int heldSlot) {
        ItemStack[] storageCopy = storage == null ? null : new ItemStack[storage.length];
        if (storage != null) {
            for (int i = 0; i < storage.length; i++) {
                storageCopy[i] = storage[i] == null ? null : storage[i].clone();
            }
        }
        ItemStack offhandCopy = offhand == null ? null : offhand.clone();
        ReadWriteNBT compound = NBT.createNBTObject();
        if (storageCopy != null) compound.setItemStackArray("storage", storageCopy);
        if (offhandCopy != null && !offhandCopy.getType().isAir()) {
            compound.setItemStack("offhand", offhandCopy);
        }
        compound.setInteger("heldSlot", heldSlot);
        File file = snapshotFile(uuid);
        // Written synchronously on the main thread: enter() clears the live
        // inventory right after this returns, so the on-disk backup must
        // already exist before the clear (an async write racing a crash
        // would leave the player with neither copy). The snapshot is small
        // (one inventory), so the brief main-thread write is acceptable.
        // Write to a per-generation temp file and atomically move it over the
        // backup only if this generation is still current.
        File temp = new File(file.getParentFile(), file.getName() + ".tmp-" + generation);
        boolean persisted = false;
        try {
            if (file.getParentFile() != null) {
                file.getParentFile().mkdirs();
            }
            NBT.writeFile(temp, compound);
            synchronized (snapshotFileLock) {
                Long latestGeneration = persistedSnapshotGeneration.get(uuid);
                if (latestGeneration == null || latestGeneration.longValue() != generation
                        || !hotbarActive.containsKey(uuid)) {
                    return false;
                }
                try {
                    java.nio.file.Files.move(temp.toPath(), file.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                            java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                } catch (Exception moveEx) {
                    java.nio.file.Files.move(temp.toPath(), file.toPath(),
                            java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
                persisted = true;
            }
        } catch (Exception e) {
            Alkatraz.getInstance().getLogger().severe("Failed to persist hotbar inventory snapshot for " + uuid
                    + " (" + e.getClass().getSimpleName() + ": " + e.getMessage() + ")");
        } finally {
            if (temp.exists()) temp.delete();
        }
        return persisted;
    }

    private static void deletePersistedSnapshot(UUID uuid) {
        synchronized (snapshotFileLock) {
            File file = snapshotFile(uuid);
            if (file.exists()) {
                file.delete();
            }
        }
    }

    private static File snapshotFile(UUID uuid) {
        return new File(
                new File(Alkatraz.getInstance().getDataFolder(), "playerdata/" + uuid),
                "hotbar_snapshot.nbt");
    }

    /**
     * Returns {@code true} if the player is currently in hotbar mode.
     */
    public static boolean isActive(Player player) {
        return hotbarActive.containsKey(player.getUniqueId());
    }

    /**
     * Returns the wand of the active player.
     */
    public static ItemStack getWand(Player player) {
        return hotbarActive.get(player.getUniqueId());
    }

    /**
     * Returns the saved storage contents for the given player without removing them,
     * or {@code null} if no inventory is saved.
     */
    public static ItemStack[] peekSavedContents(UUID uuid) {
        ItemStack[] saved = savedInventories.get(uuid);
        if (saved == null) return null;
        ItemStack[] copy = new ItemStack[saved.length];
        for (int i = 0; i < saved.length; i++) {
            copy[i] = saved[i] == null ? null : saved[i].clone();
        }
        return copy;
    }

    /**
     * Returns the saved offhand item for the given player without removing it,
     * or {@code null} if nothing is saved.
     */
    public static ItemStack peekSavedOffhand(UUID uuid) {
        ItemStack saved = savedOffhand.get(uuid);
        return saved == null ? null : saved.clone();
    }

    /**
     * Returns the saved held slot for the given player without removing it,
     * or {@code null} if nothing is saved.
     */
    public static Integer peekSavedHeldSlot(UUID uuid) {
        return savedHeldSlot.get(uuid);
    }

    /**
     * Restores a previously saved inventory snapshot into the player's live
     * inventory. Used by the death handler to keep the original items on
     * keep-inventory servers.
     */
    public static void restoreSnapshotToInventory(Player player, ItemStack[] storage, ItemStack offhand, Integer heldSlot) {
        applySnapshot(player, storage, offhand, heldSlot);
    }

    /**
     * Returns true if the player entered hotbar mode within the last 500ms.
     * Used to prevent the entry click from immediately triggering exit.
     */
    public static boolean isJustEntered(Player player) {
        Long deadline = justEntered.get(player.getUniqueId());
        return deadline != null && System.currentTimeMillis() < deadline;
    }

    /**
     * Refreshes the hotbar spell items without touching the saved snapshot.
     * Call this after the player reconfigures their hotbar spells.
     */
    public static void refresh(Player player) {
        if (!isActive(player)) return;

        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return;
        Map<Integer, String> hotbarSpells = profile.getHotbarSpellIds();
        for (int slot = 0; slot < SPELL_SLOT_COUNT; slot++) {
            String spellId = hotbarSpells.get(slot);
            Spell spell = SpellRegistry.getSpell(spellId);
            if (spell != null) {
                player.getInventory().setItem(slot, buildSpellItem(spell));
                continue;
            }
            player.getInventory().setItem(slot, buildEmptySlotItem(slot + 1));
        }
        player.updateInventory();
    }

    /**
     * Cleans up hotbar state for a dying player without restoring inventory.
     * Used by the death handler so the saved inventory can be dropped via
     * the event's drops list instead of being restored to the (about-to-be-
     * cleared) player inventory.
     */
    public static void cleanupForDeath(Player player) {
        UUID uuid = player.getUniqueId();
        if (!hotbarActive.containsKey(uuid)) return;
        cancelCanCastTask(uuid);

        hotbarActive.remove(uuid);
        justEntered.remove(uuid);
        justExited.put(uuid, System.currentTimeMillis() + 500);

        savedInventories.remove(uuid);
        savedOffhand.remove(uuid);
        savedHeldSlot.remove(uuid);
        persistedSnapshotGeneration.remove(uuid);

        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile != null) {
            profile.setCanCast(true);
        }

        deletePersistedSnapshot(uuid);
    }

    /**
     * Exits hotbar mode for all currently active players.
     * Called on plugin disable to ensure no inventories are left in a broken state.
     */
    public static void exitAll() {
        // Cancel any in-flight canCast grace tasks directly (do not rely on a global
        // scheduler cancel) and make sure holders are not left with canCast(false).
        for (UUID uuid : List.copyOf(canCastTasks.keySet())) {
            cancelCanCastTask(uuid);
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile profile =
                        me.nagasonic.alkatraz.playerdata.profiles.ProfileManager.getProfile(player, me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile.class);
                if (profile != null) profile.setCanCast(true);
            }
        }
        for (UUID uuid : List.copyOf(hotbarActive.keySet())) {
            Player player = Bukkit.getPlayer(uuid);
            if (player != null) {
                exit(player);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Item builders
    // -------------------------------------------------------------------------

    /**
     * Builds the hotbar display item for a spell.
     * Shows name, element, cast time, mana cost and cooldown — kept minimal
     * so players can read it at a glance while in combat.
     */
    public static ItemStack buildSpellItem(Spell spell) {
        ItemStack item = SpellGuiItems.create(spell);
        ItemMeta meta = item.getItemMeta();

        meta.setDisplayName(ColorFormat.format(spell.getDisplayName()));

        List<String> lore = new ArrayList<>();
        lore.add(lang().get("hotbar.item_element", "element", spell.getElement().getName()));
        lore.add(lang().get("hotbar.item_mana_cost", "cost", String.valueOf(spell.getCost())));
        lore.add(lang().get("hotbar.item_cast_time", "cast_time", String.valueOf(spell.getCastTime())));
        lore.add(lang().get("hotbar.item_cooldown", "cooldown", String.valueOf(spell.getCooldown())));
        meta.setLore(lore);

        item.setItemMeta(meta);
        NBT.modify(item, nbt -> {
            nbt.setString("spell_id", spell.getId());
        });
        return item;
    }

    /** Placeholder item shown in unconfigured hotbar slots. */
    private static ItemStack buildEmptySlotItem(int slotNumber) {
        ItemStack item = new ItemStack(Material.GRAY_STAINED_GLASS_PANE);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(lang().get("hotbar.slot_empty", "slot", String.valueOf(slotNumber)));
        List<String> lore = new ArrayList<>();
        lore.add(lang().get("hotbar.slot_empty_lore"));
        meta.setLore(lore);
        item.setItemMeta(meta);
        return item;
    }

    // -------------------------------------------------------------------------
    // Listeners
    // -------------------------------------------------------------------------

    /**
     * Clears the debounce markers on quit, independently of the active state.
     * Registered from the plugin's onEnable.
     */
    public static class QuitListener implements Listener {

        @EventHandler(priority = EventPriority.MONITOR)
        public void onQuit(PlayerQuitEvent event) {
            SpellHotbarManager.onQuit(event.getPlayer());
        }
    }
}
