package me.nagasonic.alkatraz.api.config;

import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.serialization.ConfigurationSerializable;
import org.bukkit.configuration.serialization.ConfigurationSerialization;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.BufferedWriter;
import java.io.StringWriter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Exercises {@link ConfigUpdater#write} directly. The spigot-api snapshot used for
 * compilation cannot even construct a YamlConfiguration here, so the inputs are
 * MemoryConfigurations and the written output is parsed with SnakeYAML.
 */
class ConfigUpdaterTest {

    static {
        ConfigurationSerialization.registerClass(SerializedValue.class);
    }

    @Test
    void writesScalarOverFormerSectionAndKeepsExistingValues() throws Exception {
        Configuration oldConfig = config("settings.nested", "old", "keep", "old_value");
        Configuration newConfig = config("settings", "new_value", "keep", "new_value",
                "entries", List.of(Map.of("name", "first", "value", 1)),
                "message", "line one\nline two");

        Map<String, Object> result = writeAndParse(newConfig, oldConfig, List.of());

        // A key that was a section is now a scalar: the new value must be written, not the old section.
        assertEquals("new_value", result.get("settings"));
        assertEquals("old_value", result.get("keep"));
        assertEquals(List.of(Map.of("name", "first", "value", 1)), result.get("entries"));
        assertEquals("line one\nline two", result.get("message"));
    }

    @Test
    void ignoredSectionDoesNotDropKeysSharingItsPrefix() throws Exception {
        Configuration oldConfig = config("loot.item", "diamond", "loot_table", "old");
        Configuration newConfig = config("loot.item", "emerald", "loot_table", "new");

        Map<String, Object> result = writeAndParse(newConfig, oldConfig, List.of("loot"));

        assertNull(result.get("loot"));
        assertEquals("old", result.get("loot_table"));
    }

    @Test
    void serializableValueIsWrittenAsIndentedYaml() throws Exception {
        Configuration oldConfig = config("thing", new SerializedValue("hello"));
        Configuration newConfig = config("thing", new SerializedValue("hello"));

        Map<String, Object> result = writeAndParse(newConfig, oldConfig, List.of());

        assertEquals(Map.of("value", "hello"), result.get("thing"));
    }

    @Test
    void ignoredNonSectionKeyKeepsItsOldValue() throws Exception {
        Configuration oldConfig = config("drops", List.of("old"), "updated", "old");
        Configuration newConfig = config("drops", List.of("new"), "updated", "new");

        Map<String, Object> result = writeAndParse(newConfig, oldConfig, List.of("drops"));

        assertEquals(List.of("old"), result.get("drops"));
    }

    private static MemoryConfiguration config(Object... pairs) {
        MemoryConfiguration config = new MemoryConfiguration();
        for (int i = 0; i < pairs.length; i += 2) {
            config.set((String) pairs[i], pairs[i + 1]);
        }
        return config;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> writeAndParse(Configuration newConfig, Configuration oldConfig, List<String> ignoredSections) throws Exception {
        StringWriter output = new StringWriter();
        BufferedWriter writer = new BufferedWriter(output);
        ConfigUpdater.write(newConfig, oldConfig, new HashMap<>(), ignoredSections, writer, new Yaml());
        writer.flush();
        return (Map<String, Object>) new Yaml().load(output.toString());
    }

    public static final class SerializedValue implements ConfigurationSerializable {

        private final String value;

        public SerializedValue(String value) {
            this.value = value;
        }

        @Override
        public Map<String, Object> serialize() {
            return Map.of("value", value);
        }

        public static SerializedValue deserialize(Map<String, Object> args) {
            return new SerializedValue(String.valueOf(args.get("value")));
        }
    }
}
