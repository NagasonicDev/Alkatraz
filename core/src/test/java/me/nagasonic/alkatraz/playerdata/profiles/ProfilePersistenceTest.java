package me.nagasonic.alkatraz.playerdata.profiles;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Round-trip and corruption handling for the data-folder overloads of {@link ProfilePersistence}. */
class ProfilePersistenceTest {

    @TempDir
    File dataFolder;

    private MockedStatic<Alkatraz> alkatraz;

    @BeforeAll
    static void registerMagicProfile() {
        ProfileRegistry.registerProfile(MagicProfile.class);
    }

    @BeforeEach
    void setUp() {
        Alkatraz plugin = mock(Alkatraz.class);
        when(plugin.getDataFolder()).thenReturn(dataFolder);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("ProfilePersistenceTest"));
        alkatraz = mockStatic(Alkatraz.class);
        alkatraz.when(Alkatraz::getInstance).thenReturn(plugin);
        // FocusConfig (reached via MagicProfile.setMaxFocus on load) reads this.
        alkatraz.when(Alkatraz::getPluginConfig).thenReturn(new YamlConfiguration());
    }

    @AfterEach
    void tearDown() {
        alkatraz.close();
    }

    private File profileFile(UUID uuid) {
        return new File(new File(dataFolder, "playerdata/" + uuid), "magic.yml");
    }

    @Test
    void corruptFileIsBackedUpAndNotOverwrittenBlank() throws Exception {
        UUID uuid = UUID.randomUUID();
        File file = profileFile(uuid);
        assertTrue(file.getParentFile().mkdirs());
        String corrupt = "stats:\n\tints: 1\n";
        Files.writeString(file.toPath(), corrupt, StandardCharsets.UTF_8);

        MagicProfile loaded = ProfilePersistence.loadProfile(dataFolder, uuid, MagicProfile.class);

        assertEquals(0.0, loaded.getArcaneKnowledge(), 1e-9);
        assertFalse(file.exists(), "corrupt file should be moved aside, not left in place");
        String[] backups = file.getParentFile().list((dir, name) -> name.startsWith("magic.yml.bak-"));
        assertNotNull(backups);
        assertEquals(1, backups.length);
        assertEquals(corrupt, Files.readString(new File(file.getParentFile(), backups[0]).toPath(),
                StandardCharsets.UTF_8), "backup must keep the original bytes, not a blank overwrite");

        loaded.setArcaneKnowledge(7.0);
        assertTrue(ProfilePersistence.saveProfile(dataFolder, uuid, loaded));
        assertTrue(file.exists());
    }

    @Test
    void saveLoadRoundTripPreservesStats() {
        UUID uuid = UUID.randomUUID();
        MagicProfile profile = new MagicProfile(uuid);
        profile.setArcaneKnowledge(42.5);
        profile.setMana(50);
        profile.setStatPoints(3);
        profile.setCircleLevel(2);

        assertTrue(ProfilePersistence.saveProfile(dataFolder, uuid, profile));

        MagicProfile loaded = ProfilePersistence.loadProfile(dataFolder, uuid, MagicProfile.class);
        assertEquals(42.5, loaded.getArcaneKnowledge(), 1e-9);
        assertEquals(50.0, loaded.getMana(), 1e-9);
        assertEquals(3, loaded.getStatPoints());
        assertEquals(2, loaded.getCircleLevel());
    }
}
