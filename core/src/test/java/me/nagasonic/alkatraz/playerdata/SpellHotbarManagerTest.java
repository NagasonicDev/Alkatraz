package me.nagasonic.alkatraz.playerdata;

import de.tr7zw.changeme.nbtapi.NBT;
import de.tr7zw.changeme.nbtapi.iface.ReadWriteNBT;
import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.io.File;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpellHotbarManagerTest {

    @TempDir
    File dataFolder;

    private MockedStatic<Alkatraz> alkatraz;
    private MockedStatic<ProfileManager> profiles;
    private MockedStatic<NBT> nbt;
    private UUID uuid;
    private Player player;
    private PlayerInventory inventory;
    private MagicProfile profile;

    @BeforeEach
    void setUp() {
        uuid = UUID.randomUUID();
        player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(uuid);
        when(player.getName()).thenReturn("Tester");
        inventory = mock(PlayerInventory.class);
        when(player.getInventory()).thenReturn(inventory);
        when(inventory.getStorageContents()).thenReturn(new ItemStack[36]);

        profile = mock(MagicProfile.class);
        profiles = mockStatic(ProfileManager.class);
        profiles.when(() -> ProfileManager.<MagicProfile>getProfile(player, MagicProfile.class)).thenReturn(profile);

        Alkatraz plugin = mock(Alkatraz.class);
        when(plugin.getDataFolder()).thenReturn(dataFolder);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("SpellHotbarManagerTest"));
        alkatraz = mockStatic(Alkatraz.class);
        alkatraz.when(Alkatraz::getInstance).thenReturn(plugin);

        nbt = mockStatic(NBT.class);
        nbt.when(NBT::createNBTObject).thenReturn(mock(ReadWriteNBT.class));
        nbt.when(() -> NBT.writeFile(any(File.class), any(ReadWriteNBT.class)))
                .thenThrow(new RuntimeException("disk full"));
    }

    @AfterEach
    void tearDown() {
        nbt.close();
        alkatraz.close();
        profiles.close();
    }

    @Test
    void snapshotWriteFailureAbortsEnterWithoutClearingInventory() {
        SpellHotbarManager.enter(player, mock(ItemStack.class));

        assertFalse(SpellHotbarManager.isActive(player));
        assertNull(SpellHotbarManager.peekSavedContents(uuid));
        verify(inventory, never()).setStorageContents(any());
        verify(profile).setCanCast(false);
        verify(profile).setCanCast(true);
    }
}
