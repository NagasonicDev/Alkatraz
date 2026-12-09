package me.nagasonic.alkatraz.texturepack;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ResourcePackListenerHashTest {

    @Test
    void acceptsOnlyFortyHexChars() {
        assertTrue(ResourcePackListener.isValidSha1Hash("0123456789abcdef0123456789ABCDEF01234567"));
        assertTrue(ResourcePackListener.isValidSha1Hash(" 0123456789abcdef0123456789abcdef01234567 "));
        assertFalse(ResourcePackListener.isValidSha1Hash(null));
        assertFalse(ResourcePackListener.isValidSha1Hash(""));
        assertFalse(ResourcePackListener.isValidSha1Hash("0123456789abcdef"));
        assertFalse(ResourcePackListener.isValidSha1Hash("0123456789abcdef0123456789abcdef0123456g"));
        assertFalse(ResourcePackListener.isValidSha1Hash("0123456789abcdef0123456789abcdef012345678"));
    }
}
