package me.nagasonic.alkatraz.api.magic.registry;

import org.bukkit.NamespacedKey;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegistryAndMagicKeysTest {

    private record Entry(NamespacedKey key) implements Keyed {
        @Override
        public NamespacedKey getKey() {
            return key;
        }
    }

    @Test
    void registerAllWithDuplicateLastEntryLeavesRegistryUnchanged() {
        Registry<Entry> registry = new Registry<>();
        Entry existing = new Entry(MagicKeys.alkatraz("existing"));
        registry.register(existing);
        Entry added = new Entry(MagicKeys.alkatraz("added"));
        Entry duplicate = new Entry(MagicKeys.alkatraz("existing"));

        assertThrows(IllegalStateException.class,
                () -> registry.registerAll(List.of(added, duplicate)));

        assertTrue(registry.get(added.key()).isEmpty());
        assertSame(existing, registry.get(existing.key()).orElseThrow());
    }

    @Test
    void removeDropsEntry() {
        Registry<Entry> registry = new Registry<>();
        Entry entry = new Entry(MagicKeys.alkatraz("entry"));
        registry.register(entry);

        assertTrue(registry.remove(entry.key()));
        assertTrue(registry.get(entry.key()).isEmpty());
        assertFalse(registry.remove(entry.key()));
    }

    @Test
    void parseLowercasesNamespaceAndKey() {
        assertEquals(new NamespacedKey("ns", "key"),
                MagicKeys.parse("NS:Key").orElseThrow());
    }

    @Test
    void parseWithExtraColonIsEmpty() {
        assertTrue(MagicKeys.parse("a:b:c").isEmpty());
    }
}
