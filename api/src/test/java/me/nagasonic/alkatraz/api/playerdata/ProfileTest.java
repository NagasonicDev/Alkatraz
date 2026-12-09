package me.nagasonic.alkatraz.api.playerdata;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileTest {

    private static final class TestProfile extends Profile {
        TestProfile(UUID owner) {
            super(owner);
        }

        @Override
        public Profile getBlankProfile(UUID owner) {
            return new TestProfile(owner);
        }
    }

    private static Profile profile() {
        return new TestProfile(UUID.randomUUID());
    }

    @Test
    void stringSetDefaultIsCopiedAndMutableViaMutator() {
        Set<String> def = Set.of("a");
        Profile profile = profile();
        profile.stringSetStat("set", def);

        profile.addToStringSet("set", "b");

        assertEquals(Set.of("a", "b"), new HashSet<>(profile.getStringSet("set")));
        assertEquals(Set.of("a"), def);
        assertThrows(UnsupportedOperationException.class, () -> profile.getStringSet("set").add("c"));
        assertThrows(UnsupportedOperationException.class, () -> profile.getInts().remove("set"));
    }

    @Test
    void nullStringSetDefaultBecomesEmptySet() {
        Profile profile = profile();
        profile.stringSetStat("set", null);

        assertTrue(profile.getStringSet("set").isEmpty());
    }

    @Test
    void ownerIsRequired() {
        assertThrows(NullPointerException.class, () -> new TestProfile(null));
    }
}
