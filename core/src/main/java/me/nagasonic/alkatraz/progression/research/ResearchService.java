package me.nagasonic.alkatraz.progression.research;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.events.ResearchCompletedEvent;
import me.nagasonic.alkatraz.items.magic.recipe.unlock.UnlockManager;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.util.ColorFormat;
import me.nagasonic.alkatraz.util.MaterialCompat;
import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.api.progression.research.ResearchProgressRegistry;
import me.nagasonic.alkatraz.api.progression.research.ResearchState;
import me.nagasonic.alkatraz.api.progression.research.definition.ResearchCategory;
import me.nagasonic.alkatraz.api.progression.research.definition.ResearchNode;
import me.nagasonic.alkatraz.api.progression.research.definition.ResearchObjective;
import me.nagasonic.alkatraz.api.progression.research.definition.ResearchReward;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class ResearchService {

    private static final String CONFIG_NAME = "research.yml";
    private static Map<String, ResearchCategory> categories = Map.of();
    private static Map<String, ResearchNode> nodes = Map.of();
    private static Map<String, List<ResearchNode>> nodesByCategory = Map.of();
    private static Map<String, List<ResearchNode>> nodesByEvent = Map.of();
    private static Map<String, List<ResearchNode>> childrenByNode = Map.of();

    private ResearchService() {}

    public static void initialize() {
        reload();
        ResearchProgressRegistry.register("alkatraz", (player, researchId) -> {
            MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
            return profile != null && profile.hasCompletedResearch(researchId);
        });
    }

    public static void reload() {
        YamlConfiguration config = ConfigManager.reloadConfig(CONFIG_NAME).get();
        Map<String, ResearchCategory> loadedCategories = loadCategories(config);
        Map<String, ResearchNode> loadedNodes = loadNodes(config);
        validateParents(loadedNodes);

        try {
            validateAcyclic(loadedNodes);
        } catch (IllegalStateException e) {
            if (Alkatraz.getInstance() != null) {
                Alkatraz.getInstance().getLogger().severe("Research graph contains a cycle; keeping previous graph: " + e.getMessage());
            }
            return;
        }

        if (loadedNodes.isEmpty() && config.getConfigurationSection("nodes") == null && !nodes.isEmpty()) {
            if (Alkatraz.getInstance() != null) {
                Alkatraz.getInstance().getLogger().warning(
                        "Research config loaded no nodes; keeping previous graph");
            }
            return;
        }

        categories = Collections.unmodifiableMap(loadedCategories);
        nodes = Collections.unmodifiableMap(loadedNodes);
        nodesByCategory = Collections.unmodifiableMap(indexByCategory(loadedNodes));
        nodesByEvent = Collections.unmodifiableMap(indexByEvent(loadedNodes));
        childrenByNode = Collections.unmodifiableMap(indexChildren(loadedNodes));
    }

    public static List<ResearchCategory> getCategories() {
        return categories.values().stream()
                .sorted(Comparator.comparing(ResearchCategory::getDisplayName))
                .toList();
    }

    public static List<ResearchNode> getNodes(String category) {
        return nodesByCategory.getOrDefault(category, List.of());
    }

    public static Optional<ResearchNode> getNode(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(nodes.get(id.toLowerCase()));
    }

    public static List<ResearchNode> getChildren(String researchId) {
        return childrenByNode.getOrDefault(researchId.toLowerCase(), List.of());
    }

    public static ResearchState getState(Player player, ResearchNode node) {
        if (player == null || node == null) return ResearchState.LOCKED;
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return ResearchState.LOCKED;
        if (profile.hasCompletedResearch(node.getId())) return ResearchState.COMPLETED;
        if (profile.hasStartedResearch(node.getId())) return ResearchState.IN_PROGRESS;
        if (meetsParents(profile, node)) return ResearchState.AVAILABLE;
        return node.isHiddenUntilAvailable() ? ResearchState.HIDDEN : ResearchState.LOCKED;
    }

    public static boolean start(Player player, ResearchNode node) {
        ResearchState state = getState(player, node);
        if (state != ResearchState.AVAILABLE) return false;
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return false;
        int cost = node.getResearchPointsCost();
        if (cost > 0 && profile.getResearchPoints() < cost) return false;
        if (cost > 0) profile.addResearchPoints(-cost);
        profile.setResearchStarted(node.getId(), true);
        return true;
    }

    public static boolean complete(Player player, ResearchNode node) {
        ResearchState state = getState(player, node);
        if (state != ResearchState.AVAILABLE && state != ResearchState.IN_PROGRESS) return false;
        if (!objectivesComplete(player, node)) return false;
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return false;
        profile.setResearchStarted(node.getId(), false);
        profile.setResearchCompleted(node.getId(), true);
        applyRewards(player, node);
        UnlockManager.refresh(player);
        Bukkit.getPluginManager().callEvent(new ResearchCompletedEvent(player, node));
        return true;
    }

    public static boolean objectivesComplete(Player player, ResearchNode node) {
        if (player == null || node == null) return false;
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return false;
        for (ResearchObjective objective : node.getObjectives()) {
            if (profile.getResearchObjectiveProgress(node.getId(), objective.getId()) < objective.getAmount()) {
                return false;
            }
        }
        return true;
    }

    public static int getObjectiveProgress(Player player, ResearchNode node, ResearchObjective objective) {
        if (player == null || node == null || objective == null) return 0;
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return 0;
        return profile.getResearchObjectiveProgress(node.getId(), objective.getId());
    }

    public static void recordObjectiveEvent(Player player, String event, Map<String, Object> context) {
        if (player == null || event == null) return;
        String key = event.toLowerCase(Locale.ROOT);
        List<ResearchNode> candidates = nodesByEvent.getOrDefault(key, List.of());
        if (candidates.isEmpty()) return;
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return;
        for (ResearchNode node : candidates) {
            ResearchState state = getState(player, node);
            if (state != ResearchState.IN_PROGRESS) continue;
            for (ResearchObjective objective : node.getObjectives()) {
                if (!objective.getEvent().equals(key) || !matches(objective, context)) continue;
                profile.addResearchObjectiveProgress(node.getId(), objective.getId(), 1, objective.getAmount());
            }
        }
    }

    public static void applyRewards(Player player, ResearchNode node) {
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return;
        boolean profileRewardsApplied = profile.hasAppliedResearchRewards(node.getId());
        if (!profileRewardsApplied) {
            for (ResearchReward reward : node.getRewards()) {
                applyReward(player, profile, node.getId(), reward, false);
            }
            profile.setResearchRewardsApplied(node.getId(), true);
            profile.setResearchRewardVersion(node.getId(), rewardSignature(node));
            return;
        }
        // Already applied: only re-apply the delta when the config rewards changed,
        // so a balance patch reaches existing completers without double-adding.
        String stored = profile.getResearchRewardVersion(node.getId());
        String current = rewardSignature(node);
        if (stored == null) {
            // Legacy save predating version tracking: backfill without re-applying,
            // so the old (unknown) amounts are never added a second time.
            profile.setResearchRewardVersion(node.getId(), current);
            for (ResearchReward reward : node.getRewards()) {
                if ("vanilla_attribute".equals(reward.getType())) {
                    applyVanillaAttribute(player, node.getId(), reward);
                }
            }
            return;
        }
        if (stored.equals(current)) {
            for (ResearchReward reward : node.getRewards()) {
                if ("vanilla_attribute".equals(reward.getType())) {
                    applyVanillaAttribute(player, node.getId(), reward);
                }
            }
            return;
        }
        if (Alkatraz.getInstance() != null) {
            Alkatraz.getInstance().getLogger().warning(
                    "Research rewards changed for node '" + node.getId() + "' for player "
                            + player.getName() + "; applying reward delta.");
        }
        applyRewardDelta(player, profile, node, parseSignature(stored));
        profile.setResearchRewardVersion(node.getId(), current);
    }

    private static String rewardSignature(ResearchNode node) {
        List<String> entries = new ArrayList<>();
        for (ResearchReward reward : node.getRewards()) {
            entries.add(reward.getType() + "|" + reward.getTarget() + "|"
                    + reward.getOperation() + "|" + reward.getAmount());
        }
        Collections.sort(entries);
        return String.join(";", entries);
    }

    private static Map<String, ResearchReward> parseSignature(String signature) {
        Map<String, ResearchReward> parsed = new LinkedHashMap<>();
        if (signature == null || signature.isBlank()) return parsed;
        for (String entry : signature.split(";", -1)) {
            String[] parts = entry.split("\\|", 4);
            if (parts.length != 4) continue;
            double amount;
            try {
                amount = Double.parseDouble(parts[3]);
            } catch (NumberFormatException ignored) {
                continue;
            }
            parsed.put(parts[0] + "|" + parts[1] + "|" + parts[2],
                    new ResearchReward(parts[0], parts[1], amount, parts[2], ""));
        }
        return parsed;
    }

    private static void applyRewardDelta(Player player, MagicProfile profile, ResearchNode node,
                                         Map<String, ResearchReward> oldRewards) {
        Map<String, ResearchReward> currentRewards = new LinkedHashMap<>();
        for (ResearchReward reward : node.getRewards()) {
            currentRewards.put(reward.getType() + "|" + reward.getTarget() + "|" + reward.getOperation(), reward);
        }
        for (ResearchReward reward : node.getRewards()) {
            ResearchReward old = oldRewards.get(
                    reward.getType() + "|" + reward.getTarget() + "|" + reward.getOperation());
            double oldAmount = old == null ? 0D : old.getAmount();
            if (Double.compare(oldAmount, reward.getAmount()) == 0) {
                if ("vanilla_attribute".equals(reward.getType())) {
                    applyVanillaAttribute(player, node.getId(), reward);
                }
                continue;
            }
            if ("vanilla_attribute".equals(reward.getType())) {
                replaceVanillaAttribute(player, node.getId(), reward.getTarget(), reward.getAmount());
            } else if ("command".equals(reward.getType())) {
                if (Alkatraz.getInstance() != null) {
                    Alkatraz.getInstance().getLogger().warning(
                            "Research command reward for node '" + node.getId()
                                    + "' changed; commands cannot be re-applied and were skipped.");
                }
            } else if ("set".equals(reward.getOperation())) {
                profile.addMagicStat(reward.getTarget(), reward.getAmount(), "set");
            } else if ("multiply".equals(reward.getOperation())) {
                if (Alkatraz.getInstance() != null) {
                    Alkatraz.getInstance().getLogger().warning(
                            "Research multiply reward for node '" + node.getId()
                                    + "' changed; multiply deltas cannot be computed and were skipped.");
                }
            } else {
                profile.addMagicStat(reward.getTarget(), reward.getAmount() - oldAmount, "add");
            }
        }
        for (ResearchReward old : oldRewards.values()) {
            if (currentRewards.containsKey(old.getType() + "|" + old.getTarget() + "|" + old.getOperation())) {
                continue;
            }
            if ("vanilla_attribute".equals(old.getType())) {
                removeVanillaAttribute(player, node.getId(), old.getTarget());
            } else if (!"command".equals(old.getType()) && !"set".equals(old.getOperation())
                    && !"multiply".equals(old.getOperation())) {
                profile.addMagicStat(old.getTarget(), -old.getAmount(), "add");
            }
        }
    }

    public static void applyCompletedRewards(Player player) {
        if (player == null) return;
        MagicProfile profile = ProfileManager.getProfile(player, MagicProfile.class);
        if (profile == null) return;
        for (String researchId : profile.getCompletedResearchIds()) {
            getNode(researchId).ifPresent(node -> applyRewards(player, node));
        }
    }

    private static void validateParents(Map<String, ResearchNode> loadedNodes) {
        for (ResearchNode node : loadedNodes.values()) {
            for (String parent : node.getParents()) {
                if (!loadedNodes.containsKey(parent) && Alkatraz.getInstance() != null) {
                    Alkatraz.getInstance().getLogger().warning(
                            "Research node '" + node.getId() + "' lists missing parent '" + parent
                                    + "'; it will stay locked until the parent node exists");
                }
            }
        }
    }

    private static boolean meetsParents(MagicProfile profile, ResearchNode node) {
        for (String parent : node.getParents()) {
            if (!profile.hasCompletedResearch(parent)) return false;
        }
        return true;
    }

    private static Map<String, ResearchCategory> loadCategories(YamlConfiguration config) {
        Map<String, ResearchCategory> loaded = new LinkedHashMap<>();
        ConfigurationSection section = config.getConfigurationSection("categories");
        if (section == null) return loaded;

        LangManager lang = Alkatraz.getLangManager();
        for (String id : section.getKeys(false)) {
            String root = "categories." + id + ".";
            Material icon = material(config.getString(root + "icon"), Material.BOOK);
            String displayName = config.getString(root + "display_name", id);
            String nameKey = "override.research.categories." + id.toLowerCase() + ".name";
            String langName = lang.get(nameKey);
            if (!langName.equals(nameKey)) {
                displayName = langName;
            }
            loaded.put(id.toLowerCase(), new ResearchCategory(
                    id.toLowerCase(),
                    displayName,
                    icon
            ));
        }
        return loaded;
    }

    private static Map<String, ResearchNode> loadNodes(YamlConfiguration config) {
        Map<String, ResearchNode> loaded = new LinkedHashMap<>();
        ConfigurationSection section = config.getConfigurationSection("nodes");
        if (section == null) return loaded;

        LangManager lang = Alkatraz.getLangManager();
        for (String id : section.getKeys(false)) {
            String key = id.toLowerCase();
            String root = "nodes." + id + ".";
            List<String> parents = config.getStringList(root + "parents").stream()
                    .map(String::toLowerCase)
                    .toList();

            String displayName = config.getString(root + "display_name", id);
            String nameKey = "override.research.nodes." + key + ".name";
            String langName = lang.get(nameKey);
            if (!langName.equals(nameKey)) {
                displayName = langName;
            }

            List<String> description = config.getStringList(root + "description");
            String descKey = "override.research.nodes." + key + ".description";
            String langDesc = lang.get(descKey);
            if (!langDesc.equals(descKey)) {
                description = Arrays.asList(ColorFormat.format(langDesc).split("\\\\n"));
            }

            ResearchNode node = new ResearchNode(
                    key,
                    displayName,
                    description,
                    config.getString(root + "category", "general").toLowerCase(),
                    material(config.getString(root + "icon"), Material.PAPER),
                    config.getInt(root + "position.x"),
                    config.getInt(root + "position.y"),
                    parents,
                    config.getStringList(root + "unlocks"),
                    loadObjectives(config.getConfigurationSection(root + "objectives")),
                    loadRewards(config.getConfigurationSection(root + "rewards")),
                    config.getBoolean(root + "visibility.hidden_until_available", false),
                    config.getInt(root + "research_points_cost", 0),
                    loadEdgePaths(config.getConfigurationSection(root + "edge_paths"))
            );
            loaded.put(key, node);
        }
        return loaded;
    }

    private static List<ResearchObjective> loadObjectives(ConfigurationSection section) {
        List<ResearchObjective> objectives = new ArrayList<>();
        if (section == null) return objectives;
        for (String id : section.getKeys(false)) {
            String root = id + ".";
            ConfigurationSection filters = section.getConfigurationSection(root + "filters");
            objectives.add(new ResearchObjective(
                    id,
                    section.getString(root + "display_name", id),
                    section.getString(root + "event", "manual"),
                    section.getInt(root + "amount", 1),
                    filters == null ? Map.of() : new HashMap<>(filters.getValues(false))
            ));
        }
        return objectives;
    }

    private static List<ResearchReward> loadRewards(ConfigurationSection section) {
        List<ResearchReward> rewards = new ArrayList<>();
        if (section == null) return rewards;
        for (String id : section.getKeys(false)) {
            String root = id + ".";
            rewards.add(new ResearchReward(
                    section.getString(root + "type", "magic_stat"),
                    section.getString(root + "target", ""),
                    section.getDouble(root + "amount", 0),
                    section.getString(root + "operation", "add"),
                    section.getString(root + "display", "")
            ));
        }
        return rewards;
    }

    private static Map<String, List<int[]>> loadEdgePaths(ConfigurationSection section) {
        Map<String, List<int[]>> paths = new HashMap<>();
        if (section == null) return paths;
        for (String parentId : section.getKeys(false)) {
            List<Map<?, ?>> waypointMaps = section.getMapList(parentId);
            List<int[]> waypoints = new ArrayList<>();
            for (Map<?, ?> wp : waypointMaps) {
                int wx = (int) number(wp.get("x"));
                int wy = (int) number(wp.get("y"));
                waypoints.add(new int[]{wx, wy});
            }
            paths.put(parentId.toLowerCase(), List.copyOf(waypoints));
        }
        return paths;
    }

    private static boolean matches(ResearchObjective objective, Map<String, Object> context) {
        Map<String, Object> filters = objective.getFilters();
        if (filters.isEmpty()) return true;
        for (Map.Entry<String, Object> filter : filters.entrySet()) {
            String key = filter.getKey().toLowerCase();
            Object expected = filter.getValue();
            Object actual = context.get(key);
            if (!matchesFilter(key, expected, actual, context)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesFilter(String key, Object expected, Object actual, Map<String, Object> context) {
        if (key.startsWith("min_")) return number(context.get(key.substring(4))) >= number(expected);
        if (key.startsWith("max_")) return number(context.get(key.substring(4))) <= number(expected);
        if (expected instanceof List<?> list) {
            for (Object value : list) {
                if (matchesValue(value, actual)) return true;
            }
            return false;
        }
        return matchesValue(expected, actual);
    }

    private static boolean matchesValue(Object expected, Object actual) {
        if (expected == null || String.valueOf(expected).equalsIgnoreCase("any")) return true;
        if (actual == null) return false;
        return String.valueOf(expected).equalsIgnoreCase(String.valueOf(actual));
    }

    private static double number(Object value) {
        if (value instanceof Number number) return number.doubleValue();
        if (value == null) return 0D;
        try {
            return Double.parseDouble(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return 0D;
        }
    }

    private static void applyReward(
            Player player,
            MagicProfile profile,
            String researchId,
            ResearchReward reward,
            boolean profileRewardsApplied
    ) {
        if ("vanilla_attribute".equals(reward.getType())) {
            applyVanillaAttribute(player, researchId, reward);
            return;
        }
        if (profileRewardsApplied) return;
        if ("command".equals(reward.getType())) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                    reward.getTarget().replace("%player%", player.getName()));
            return;
        }
        profile.addMagicStat(reward.getTarget(), reward.getAmount(), reward.getOperation());
    }

    private static void applyVanillaAttribute(Player player, String researchId, ResearchReward reward) {
        replaceVanillaAttribute(player, researchId, reward.getTarget(), reward.getAmount());
    }

    private static void replaceVanillaAttribute(Player player, String researchId, String target, double amount) {
        removeVanillaAttribute(player, researchId, target);
        try {
            Attribute attribute = me.nagasonic.alkatraz.util.AttributeCompat.resolve(target);
            if (attribute == null) return;
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance == null) return;
            UUID id = researchAttributeId(researchId, target);
            instance.addModifier(new AttributeModifier(
                    id,
                    "Alkatraz Research " + researchId,
                    amount,
                    AttributeModifier.Operation.ADD_NUMBER
            ));
        } catch (IllegalArgumentException ignored) {
            // Invalid attributes are ignored so one bad config entry does not break research completion.
        }
    }

    private static void removeVanillaAttribute(Player player, String researchId, String target) {
        try {
            Attribute attribute = me.nagasonic.alkatraz.util.AttributeCompat.resolve(target);
            if (attribute == null) return;
            AttributeInstance instance = player.getAttribute(attribute);
            if (instance == null) return;
            UUID id = researchAttributeId(researchId, target);
            for (AttributeModifier modifier : new ArrayList<>(instance.getModifiers())) {
                if (modifier.getUniqueId().equals(id)) {
                    instance.removeModifier(modifier);
                }
            }
        } catch (IllegalArgumentException ignored) {
        }
    }

    private static UUID researchAttributeId(String researchId, String target) {
        return UUID.nameUUIDFromBytes(("alkatraz:research:" + researchId + ":" + target)
                .getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, List<ResearchNode>> indexByCategory(Map<String, ResearchNode> loadedNodes) {
        Map<String, List<ResearchNode>> index = new HashMap<>();
        for (ResearchNode node : loadedNodes.values()) {
            index.computeIfAbsent(node.getCategory(), ignored -> new ArrayList<>()).add(node);
        }
        for (List<ResearchNode> value : index.values()) {
            value.sort(Comparator.comparingInt(ResearchNode::getY).thenComparingInt(ResearchNode::getX));
        }
        return index;
    }

    /**
     * Reverse index from an objective event name to the nodes that declare it, so
     * {@link #recordObjectiveEvent} only visits nodes that can actually match instead
     * of the whole research graph.
     */
    private static Map<String, List<ResearchNode>> indexByEvent(Map<String, ResearchNode> loadedNodes) {
        Map<String, List<ResearchNode>> index = new HashMap<>();
        for (ResearchNode node : loadedNodes.values()) {
            Set<String> events = new HashSet<>();
            for (ResearchObjective objective : node.getObjectives()) {
                if (objective != null && objective.getEvent() != null) {
                    events.add(objective.getEvent().toLowerCase(Locale.ROOT));
                }
            }
            for (String event : events) {
                index.computeIfAbsent(event, ignored -> new ArrayList<>()).add(node);
            }
        }
        return index;
    }

    private static Map<String, List<ResearchNode>> indexChildren(Map<String, ResearchNode> loadedNodes) {
        Map<String, List<ResearchNode>> index = new HashMap<>();
        for (ResearchNode node : loadedNodes.values()) {
            for (String parent : node.getParents()) {
                index.computeIfAbsent(parent, ignored -> new ArrayList<>()).add(node);
            }
        }
        return index;
    }

    private static void validateAcyclic(Map<String, ResearchNode> loadedNodes) {
        Map<String, List<ResearchNode>> childrenByNode = indexChildren(loadedNodes);
        Set<String> visiting = new HashSet<>();
        Set<String> visited = new HashSet<>();
        for (ResearchNode node : loadedNodes.values()) {
            visit(node.getId(), childrenByNode, visiting, visited);
        }
    }

    private static void visit(String id, Map<String, List<ResearchNode>> childrenByNode,
                              Set<String> visiting, Set<String> visited) {
        if (visited.contains(id)) return;
        if (!visiting.add(id)) {
            throw new IllegalStateException("Research graph contains a cycle at '" + id + "'");
        }

        for (ResearchNode child : childrenByNode.getOrDefault(id, List.of())) {
            visit(child.getId(), childrenByNode, visiting, visited);
        }

        visiting.remove(id);
        visited.add(id);
    }

    private static Material material(String name, Material fallback) {
        return MaterialCompat.resolve(name, fallback);
    }
}
