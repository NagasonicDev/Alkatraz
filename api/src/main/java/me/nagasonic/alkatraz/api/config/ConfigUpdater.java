package me.nagasonic.alkatraz.api.config;

import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.configuration.serialization.ConfigurationSerializable;
import org.bukkit.plugin.Plugin;
import org.yaml.snakeyaml.Yaml;

import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Utility class for updating YAML configuration files while preserving user comments.
 * Supports both excluding sections from update ({@link #update}) and including only
 * specific sections ({@link #updateWithFilter}).
 */
public class ConfigUpdater {

    /** Private utility constructor. */
    private ConfigUpdater() {}
    /**
     * Update a yaml file from a resource inside your plugin jar
     * @param plugin You plugin
     * @param resourceName The yaml file name to update from, typically config.yml
     * @param toUpdate The yaml file to update
     * @param ignoredSections List of sections to ignore and copy from the current config
     * @throws IOException If an IOException occurs
     */
    public static void update(Plugin plugin, String resourceName, File toUpdate, List<String> ignoredSections) throws IOException {
        String resource;
        try (InputStream in = plugin.getResource(resourceName)) {
            if (in == null) {
                throw new IOException("Missing resource: " + resourceName);
            }
            resource = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        List<String> newLines = resource.lines().collect(Collectors.toList());

        FileConfiguration oldConfig = YamlConfiguration.loadConfiguration(toUpdate);
        FileConfiguration newConfig = YamlConfiguration.loadConfiguration(new StringReader(resource));

        List<String> ignoredSectionsArrayList = new ArrayList<>(ignoredSections);

        Yaml yaml = new Yaml();
        Map<String, String> comments = parseComments(newLines, ignoredSectionsArrayList, oldConfig, yaml);

        // Unique temp name per update: a fixed <file>.tmp name lets concurrent
        // writers truncate and move each other's temp file.
        Path parent = toUpdate.getParentFile() != null ? toUpdate.getParentFile().toPath() : Path.of(".");
        File tmp = Files.createTempFile(parent, toUpdate.getName(), ".tmp").toFile();
        try {
            try (BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp), StandardCharsets.UTF_8))) {
                write(newConfig, oldConfig, comments, ignoredSectionsArrayList, writer, yaml);
            }
            try {
                java.nio.file.Files.move(tmp.toPath(), toUpdate.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                java.nio.file.Files.move(tmp.toPath(), toUpdate.toPath(),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            try { java.nio.file.Files.deleteIfExists(tmp.toPath()); } catch (IOException ignored) { }
        }
    }

    /**
     * Update a YAML file from a plugin resource, updating only the specified sections
     * and leaving all other sections untouched.
     *
     * @param plugin                  the plugin instance providing the resource
     * @param resourceName            the YAML file name inside the plugin jar
     * @param toUpdate                the YAML file on disk to update
     * @param onlyUpdateTheseSections list of top-level section keys to update
     * @throws IOException if an I/O error occurs while reading or writing
     */
    public static void updateWithFilter(Plugin plugin, String resourceName, File toUpdate, List<String> onlyUpdateTheseSections) throws IOException {
        FileConfiguration newConfig;
        try (InputStream in = plugin.getResource(resourceName)) {
            if (in == null) {
                throw new IOException("Missing resource: " + resourceName);
            }
            newConfig = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        // update() preserves every ignored section, so ignore everything that must stay untouched.
        List<String> ignoredSections = new ArrayList<>(newConfig.getKeys(false));
        ignoredSections.removeAll(onlyUpdateTheseSections);
        update(plugin, resourceName, toUpdate, ignoredSections);
    }

    //Write method doing the work.
    //It checks if key has a comment associated with it and writes comment then the key and value
    static void write(Configuration newConfig, Configuration oldConfig, Map<String, String> comments, List<String> ignoredSections, BufferedWriter writer, Yaml yaml) throws IOException {
        outer: for (String key : newConfig.getKeys(true)) {
            String[] keys = key.split("\\.");
            String actualKey = keys[keys.length - 1];
            String comment = comments.remove(key);

            StringBuilder prefixBuilder = new StringBuilder();
            int indents = keys.length - 1;
            appendPrefixSpaces(prefixBuilder, indents);
            String prefixSpaces = prefixBuilder.toString();

            if (comment != null) {
                writer.write(comment);//No \n character necessary, new line is automatically at end of comment
            }

            Object oldObj = oldConfig.get(key);

            for (String ignoredSection : ignoredSections) {
                if (key.equals(ignoredSection) || key.startsWith(ignoredSection + ".")) {
                    // Ignored sections are re-written as comments from the old config by parseComments;
                    // an ignored non-section key keeps its old value instead of the jar default.
                    if (key.equals(ignoredSection) && oldObj != null && !(oldObj instanceof ConfigurationSection)) {
                        write(oldObj, actualKey, prefixSpaces, yaml, writer);
                    }
                    continue outer;
                }
            }

            Object newObj = newConfig.get(key);

            if (newObj instanceof ConfigurationSection && oldObj instanceof ConfigurationSection) {
                //write the old section
                writeSection(writer, actualKey, prefixSpaces, (ConfigurationSection) oldObj);
            } else if (newObj instanceof ConfigurationSection) {
                //write the new section, old value is no more
                writeSection(writer, actualKey, prefixSpaces, (ConfigurationSection) newObj);
            } else if (oldObj != null && !(oldObj instanceof ConfigurationSection)) {
                //write the old object
                write(oldObj, actualKey, prefixSpaces, yaml, writer);
            } else {
                //write new object, the old value (if any) was a section that no longer exists
                write(newObj, actualKey, prefixSpaces, yaml, writer);
            }
        }

        String danglingComments = comments.get(null);

        if (danglingComments != null) {
            writer.write(danglingComments);
        }
    }

    //Doesn't work with configuration sections, must be an actual object
    //Auto checks if it is serializable and writes to file
    private static void write(Object obj, String actualKey, String prefixSpaces, Yaml yaml, BufferedWriter writer) throws IOException {
        if (obj instanceof ConfigurationSerializable serializable) {
            writeDumped(serializable.serialize(), actualKey, prefixSpaces, yaml, writer);
        } else if (obj instanceof Character) {
            writer.write(prefixSpaces + actualKey + ": '" + obj + "'\n");
        } else if (obj instanceof List) {
            writeList((List<?>) obj, actualKey, prefixSpaces, yaml, writer);
        } else {
            writeDumped(obj, actualKey, prefixSpaces, yaml, writer);
        }
    }

    //Writes a value through the YAML dumper, indenting every continuation line so
    //multi-line dumps (block scalars, mapping dumps) stay valid YAML.
    private static void writeDumped(Object value, String actualKey, String prefixSpaces, Yaml yaml, BufferedWriter writer) throws IOException {
        writer.write(prefixSpaces + actualKey + ": " + dump(value, prefixSpaces + "  ", yaml) + "\n");
    }

    private static String dump(Object value, String continuationPrefix, Yaml yaml) {
        String dumped = yaml.dump(value);
        if (dumped.endsWith("\n")) {
            dumped = dumped.substring(0, dumped.length() - 1);
        }
        return dumped.replace("\n", "\n" + continuationPrefix);
    }

    //Writes a configuration section
    private static void writeSection(BufferedWriter writer, String actualKey, String prefixSpaces, ConfigurationSection section) throws IOException {
        if (section.getKeys(false).isEmpty()) {
            writer.write(prefixSpaces + actualKey + ": {}");
        } else {
            writer.write(prefixSpaces + actualKey + ":");
        }

        writer.write("\n");
    }

    //Writes a list of any object
    private static void writeList(List<?> list, String actualKey, String prefixSpaces, Yaml yaml, BufferedWriter writer) throws IOException {
        writer.write(getListAsString(list, actualKey, prefixSpaces, yaml));
    }

    private static String getListAsString(List<?> list, String actualKey, String prefixSpaces, Yaml yaml) {
        StringBuilder builder = new StringBuilder(prefixSpaces).append(actualKey).append(":");

        if (list.isEmpty()) {
            builder.append(" []\n");
            return builder.toString();
        }

        builder.append("\n");
        String continuationPrefix = prefixSpaces + "  ";

        for (Object o : list) {
            if (o instanceof Character) {
                builder.append(prefixSpaces).append("- '").append(o).append("'");
            } else {
                builder.append(prefixSpaces).append("- ").append(dump(o, continuationPrefix, yaml));
            }
            builder.append("\n");
        }

        return builder.toString();
    }

    //Key is the config key, value = comment and/or ignored sections
    //Parses comments, blank lines, and ignored sections
    private static Map<String, String> parseComments(List<String> lines, List<String> ignoredSections, FileConfiguration oldConfig, Yaml yaml) {
        Map<String, String> comments = new HashMap<>();
        StringBuilder builder = new StringBuilder();
        StringBuilder keyBuilder = new StringBuilder();
        int lastLineIndentCount = 0;

        outer: for (String line : lines) {
            if (line != null && line.trim().startsWith("-"))
                continue;

            if (line == null || line.trim().isEmpty() || line.trim().startsWith("#")) {
                builder.append(line).append("\n");
            } else {
                lastLineIndentCount = setFullKey(keyBuilder, line, lastLineIndentCount);

                for (String ignoredSection : ignoredSections) {
                    if (keyBuilder.toString().equals(ignoredSection)) {
                        Object value = oldConfig.get(keyBuilder.toString());

                        if (value instanceof ConfigurationSection)
                            appendSection(builder, (ConfigurationSection) value, new StringBuilder(getPrefixSpaces(lastLineIndentCount)), yaml);

                        continue outer;
                    }
                }

                if (keyBuilder.length() != 0) {
                    comments.put(keyBuilder.toString(), builder.toString());
                    builder.setLength(0);
                }
            }
        }

        if (builder.length() != 0) {
            comments.put(null, builder.toString());
        }

        return comments;
    }

    private static void appendSection(StringBuilder builder, ConfigurationSection section, StringBuilder prefixSpaces, Yaml yaml) {
        builder.append(prefixSpaces).append(getKeyFromFullKey(section.getCurrentPath())).append(":");
        Set<String> keys = section.getKeys(false);

        if (keys.isEmpty()) {
            builder.append(" {}\n");
            return;
        }

        builder.append("\n");
        prefixSpaces.append("  ");

        for (String key : keys) {
            Object value = section.get(key);
            String actualKey = getKeyFromFullKey(key);

            if (value instanceof ConfigurationSection) {
                appendSection(builder, (ConfigurationSection) value, prefixSpaces, yaml);
                prefixSpaces.setLength(prefixSpaces.length() - 2);
            } else if (value instanceof List) {
                builder.append(getListAsString((List<?>) value, actualKey, prefixSpaces.toString(), yaml));
            } else {
                builder.append(prefixSpaces).append(actualKey).append(": ")
                        .append(dump(value, prefixSpaces + "  ", yaml)).append("\n");
            }
        }
    }

    //Counts spaces in front of key and divides by 2 since 1 indent = 2 spaces
    private static int countIndents(String s) {
        int spaces = 0;

        for (char c : s.toCharArray()) {
            if (c == ' ') {
                spaces += 1;
            } else {
                break;
            }
        }

        return spaces / 2;
    }

    //Ex. keyBuilder = key1.key2.key3 --> key1.key2
    private static void removeLastKey(StringBuilder keyBuilder) {
        String temp = keyBuilder.toString();
        String[] keys = temp.split("\\.");

        if (keys.length == 1) {
            keyBuilder.setLength(0);
            return;
        }

        temp = temp.substring(0, temp.length() - keys[keys.length - 1].length() - 1);
        keyBuilder.setLength(temp.length());
    }

    private static String getKeyFromFullKey(String fullKey) {
        String[] keys = fullKey.split("\\.");
        return keys[keys.length - 1];
    }

    //Updates the keyBuilder and returns configLines number of indents
    private static int setFullKey(StringBuilder keyBuilder, String configLine, int lastLineIndentCount) {
        int currentIndents = countIndents(configLine);
        String key = configLine.trim().split(":")[0];

        if (keyBuilder.isEmpty()) {
            keyBuilder.append(key);
        } else if (currentIndents == lastLineIndentCount) {
            //Replace the last part of the key with current key
            removeLastKey(keyBuilder);

            if (!keyBuilder.isEmpty()) {
                keyBuilder.append(".");
            }

            keyBuilder.append(key);
        } else if (currentIndents > lastLineIndentCount) {
            //Append current key to the keyBuilder
            keyBuilder.append(".").append(key);
        } else {
            int difference = lastLineIndentCount - currentIndents;

            for (int i = 0; i < difference + 1; i++) {
                removeLastKey(keyBuilder);
            }

            if (!keyBuilder.isEmpty()) {
                keyBuilder.append(".");
            }

            keyBuilder.append(key);
        }

        return currentIndents;
    }

    private static String getPrefixSpaces(int indents) {
        return "  ".repeat(Math.max(0, indents));
    }

    private static void appendPrefixSpaces(StringBuilder builder, int indents) {
        builder.append(getPrefixSpaces(indents));
    }
}
