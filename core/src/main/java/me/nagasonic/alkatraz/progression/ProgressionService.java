package me.nagasonic.alkatraz.progression;

import me.nagasonic.alkatraz.Alkatraz;
import me.nagasonic.alkatraz.config.ConfigManager;
import me.nagasonic.alkatraz.items.magic.recipe.unlock.UnlockManager;
import me.nagasonic.alkatraz.lang.LangManager;
import me.nagasonic.alkatraz.playerdata.profiles.ProfileManager;
import me.nagasonic.alkatraz.playerdata.profiles.implementation.MagicProfile;
import me.nagasonic.alkatraz.api.progression.arcane.ArcaneKnowledgeRegistry;
import me.nagasonic.alkatraz.api.progression.arcane.ArcaneKnowledgeSource;
import me.nagasonic.alkatraz.api.progression.circle.CircleLevel;
import me.nagasonic.alkatraz.api.progression.research.ResearchProgressRegistry;
import me.nagasonic.alkatraz.progression.circle.CircleDefinition;
import me.nagasonic.alkatraz.progression.requirement.ProgressionRequirement;
import me.nagasonic.alkatraz.progression.requirement.ProgressionRequirementRegistry;
import me.nagasonic.alkatraz.progression.requirement.RequirementContext;
import me.nagasonic.alkatraz.progression.requirement.implementation.ArcaneKnowledgeRequirement;
import me.nagasonic.alkatraz.progression.requirement.implementation.ResearchRequirement;
import me.nagasonic.alkatraz.progression.requirement.implementation.SpellMasteryRequirement;
import me.nagasonic.alkatraz.progression.research.ResearchPointService;
import me.nagasonic.alkatraz.util.StringUtils;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Central progression entry point. Content is loaded from configuration;
 * advancement logic only evaluates registered requirements.
 */
public final class ProgressionService {

    private static final Map<Integer, CircleDefinition> circles = new LinkedHashMap<>();
    private static boolean autoAdvance;

    private static LangManager lang() { return Alkatraz.getLangManager(); }

    private ProgressionService() {}

    public static void initialize() {
        registerBuiltIns();
        reload();
    }

    public static void reload() {
        YamlConfiguration config = ConfigManager.getConfig("progression.yml").get();
        ConfigurationSection akSection = config.getConfigurationSection("arcane_knowledge.sources");
        ConfigurationSection circleSection = config.getConfigurationSection("circle.levels");
        List<ArcaneKnowledgeSource> loadedSources = loadArcaneKnowledge(akSection);
        Map<Integer, CircleDefinition> loadedCircles = loadCircles(circleSection);
        boolean hasPrevious = !circles.isEmpty() || !ArcaneKnowledgeRegistry.all().isEmpty();

        // Before booster multipliers are re-applied on top of the config values.
        if (!config.getKeys(false).isEmpty() || !hasPrevious) {
            ProgressionMultiplierService.reload(config);
        } else {
            Alkatraz.logWarning("Progression config loaded empty; keeping previous multipliers");
        }
        if (config.contains("circle.auto_advance")) {
            autoAdvance = config.getBoolean("circle.auto_advance", true);
        } else if (!hasPrevious) {
            autoAdvance = config.getBoolean("circle.auto_advance", true);
        }
        if (!loadedSources.isEmpty() || akSection != null) {
            ArcaneKnowledgeRegistry.clear();
            for (ArcaneKnowledgeSource source : loadedSources) {
                ArcaneKnowledgeRegistry.register(source);
            }
        } else if (!ArcaneKnowledgeRegistry.all().isEmpty()) {
            Alkatraz.logWarning("Progression config loaded no arcane knowledge sources; keeping previous sources");
        }
        if (!loadedCircles.isEmpty() || circleSection != null) {
            circles.clear();
            circles.putAll(loadedCircles);
        } else if (!circles.isEmpty()) {
            Alkatraz.logWarning("Progression config loaded no circles; keeping previous circles");
        }
        ResearchPointService.reload();
    }

    public static void addArcaneKnowledge(OfflinePlayer player, String sourceId) {
        addArcaneKnowledge(player, sourceId, 0);
    }

    public static void addArcaneKnowledge(OfflinePlayer player, String sourceId, int circle) {
        ArcaneKnowledgeRegistry.get(sourceId)
                .filter(ArcaneKnowledgeSource::isEnabled)
                .ifPresent(source -> addArcaneKnowledge(player, source.getAmount(circle)));
    }

    public static void addArcaneKnowledge(OfflinePlayer player, String sourceId, String world) {
        addArcaneKnowledge(player, sourceId, 0, world, null);
    }

    public static void addArcaneKnowledge(OfflinePlayer player, String sourceId, int circle, String world, String group) {
        ArcaneKnowledgeRegistry.get(sourceId)
                .filter(ArcaneKnowledgeSource::isEnabled)
                .ifPresent(source -> addArcaneKnowledge(player, source.getAmount(circle), world, group));
    }

    public static void addArcaneKnowledge(OfflinePlayer player, double amount) {
        String world = player instanceof Player online ? online.getWorld().getName() : null;
        addArcaneKnowledge(player, amount, world, null);
    }

    public static void addArcaneKnowledge(OfflinePlayer player, double amount, String world) {
        addArcaneKnowledge(player, amount, world, null);
    }

    public static void addArcaneKnowledge(OfflinePlayer player, double amount, String world, String group) {
        if (player == null || amount == 0) return;
        String resolvedWorld = (world == null && player instanceof Player online) ? online.getWorld().getName() : world;
        MagicProfile profile = ProfileManager.getOrLoadProfile(player.getUniqueId(), MagicProfile.class);
        double multiplier = ProgressionMultiplierService.resolve(resolvedWorld, group);
        double adjusted = amount * multiplier;
        profile.setArcaneKnowledge(Math.max(0, profile.getArcaneKnowledge() + adjusted));
        showArcaneKnowledgeBar(player, profile);
        if (player instanceof Player online) {
            UnlockManager.evaluate(online);
            if (autoAdvance) advanceWhileEligible(online);
        }
    }

    public static boolean canAdvance(Player player) {
        if (player == null) return false;
        MagicProfile profile = ProfileManager.getProfile(player.getUniqueId(), MagicProfile.class);
        if (profile == null) return false;
        int target = profile.getCircleLevel() + 1;
        return canAdvance(player, target);
    }

    public static boolean canAdvance(Player player, int targetCircle) {
        if (player == null || !CircleLevel.isValid(targetCircle)) return false;
        CircleDefinition definition = circles.get(targetCircle);
        if (definition == null) return false;

        MagicProfile profile = ProfileManager.getProfile(player.getUniqueId(), MagicProfile.class);
        if (profile == null || profile.getCircleLevel() >= targetCircle) return false;

        RequirementContext context = new RequirementContext(player, profile, targetCircle);
        for (ProgressionRequirement requirement : definition.getRequirements()) {
            if (!requirement.isMet(context)) {
                return false;
            }
        }
        return true;
    }

    public static boolean advance(Player player) {
        if (player == null) return false;
        MagicProfile profile = ProfileManager.getProfile(player.getUniqueId(), MagicProfile.class);
        if (profile == null) return false;
        int target = profile.getCircleLevel() + 1;
        if (!canAdvance(player, target)) {
            Alkatraz.logHigh("Circle advance failed for " + player.getName() + " to circle " + target);
            return false;
        }
        Alkatraz.logHigh("Circle advance: " + player.getName() + " -> circle " + target);

        applyCircleDefinition(profile, target);
        ResearchPointService.addPoints(player, "circle_up_bonus");
        player.sendMessage(
                lang().get("progression.circle_up_title"),
                lang().get("progression.circle_up_subtitle", "ordinal", StringUtils.toOrdinal(target)),
                lang().get("progression.circle_up_spell_rank", "rank", StringUtils.toOrdinal(target)),
                lang().get("progression.circle_identity." + target, "default",
                        lang().get("progression.circle_identity.default"))
        );
        return true;
    }

    public static void advanceWhileEligible(Player player) {
        if (player == null) return;
        while (advance(player)) {
            MagicProfile profile = ProfileManager.getProfile(player.getUniqueId(), MagicProfile.class);
            if (profile == null || profile.getCircleLevel() >= 9) {
                return;
            }
        }
    }

    public static CircleDefinition getCircleDefinition(int circle) {
        return circles.get(circle);
    }

    private static void registerBuiltIns() {
        ProgressionRequirementRegistry.clear();
        ResearchProgressRegistry.clear();
        ProgressionRequirementRegistry.register("arcane_knowledge", ArcaneKnowledgeRequirement::fromConfig);
        ProgressionRequirementRegistry.register("research", ResearchRequirement::fromConfig);
        ProgressionRequirementRegistry.register("spell_mastery", SpellMasteryRequirement::fromConfig);
        ResearchProgressRegistry.register("alkatraz", (player, researchId) -> {
            MagicProfile profile = ProfileManager.getProfile(player.getUniqueId(), MagicProfile.class);
            return profile != null && profile.hasResearch(researchId);
        });
    }

    private static List<ArcaneKnowledgeSource> loadArcaneKnowledge(ConfigurationSection section) {
        List<ArcaneKnowledgeSource> loaded = new ArrayList<>();
        if (section == null) return loaded;
        for (String key : section.getKeys(false)) {
            ConfigurationSection source = section.getConfigurationSection(key);
            if (source == null) continue;
            loaded.add(new ArcaneKnowledgeSource(
                    key,
                    source.getDouble("amount", 0),
                    source.getBoolean("enabled", true),
                    parseCircleAmounts(source.getConfigurationSection("circle_amounts"))
            ));
        }
        return loaded;
    }

    private static Map<Integer, Double> parseCircleAmounts(ConfigurationSection section) {
        Map<Integer, Double> amounts = new LinkedHashMap<>();
        if (section == null) return amounts;
        for (String key : section.getKeys(false)) {
            try {
                amounts.put(Integer.parseInt(key), section.getDouble(key));
            } catch (NumberFormatException e) {
                Alkatraz.logWarning("Skipping non-integer key '" + key + "' in circle_amounts");
            }
        }
        return amounts;
    }

    private static Map<Integer, CircleDefinition> loadCircles(ConfigurationSection section) {
        Map<Integer, CircleDefinition> loaded = new LinkedHashMap<>();
        if (section == null) return loaded;
        for (String key : section.getKeys(false)) {
            int circle;
            try {
                circle = Integer.parseInt(key);
            } catch (NumberFormatException e) {
                Alkatraz.logWarning("Skipping non-integer key '" + key + "' in circle.levels");
                continue;
            }
            if (!CircleLevel.isValid(circle)) continue;
            ConfigurationSection circleSection = section.getConfigurationSection(key);
            if (circleSection == null) continue;
            List<ProgressionRequirement> requirements = parseRequirements(circleSection.getMapList("requirements"));
            loaded.put(circle, new CircleDefinition(
                    circle,
                    requirements,
                    circleSection.getInt("stat_points", 0),
                    circleSection.getDouble("max_mana", 100),
                    circleSection.getDouble("mana_regeneration", 1),
                    circleSection.getDouble("magic_affinity", 0),
                    circleSection.getDouble("magic_resistance", 0),
                    circleSection.getDouble("max_focus", 100)
            ));
        }
        return loaded;
    }

    private static List<ProgressionRequirement> parseRequirements(List<Map<?, ?>> rawRequirements) {
        List<ProgressionRequirement> requirements = new ArrayList<>();
        for (Map<?, ?> raw : rawRequirements) {
            requirements.add(ProgressionRequirementRegistry.create(toStringMap(raw)));
        }
        return List.copyOf(requirements);
    }

    private static void applyCircleDefinition(MagicProfile profile, int circle) {
        CircleDefinition previous = circles.get(profile.getCircleLevel());
        CircleDefinition next = circles.get(circle);
        if (next == null) return;

        double previousMaxMana = previous != null ? previous.getMaxMana() : 100;
        double previousManaRegen = previous != null ? previous.getManaRegeneration() : 1;
        double previousMagicAffinity = previous != null ? previous.getMagicAffinity() : 0;
        double previousMagicResistance = previous != null ? previous.getMagicResistance() : 0;
        double previousMaxFocus = previous != null ? previous.getMaxFocus() : 100;

        profile.setMaxMana(profile.getMaxMana() + (next.getMaxMana() - previousMaxMana));
        profile.setManaRegeneration(profile.getManaRegeneration() + (next.getManaRegeneration() - previousManaRegen));
        profile.setMagicAffinity(profile.getMagicAffinity() + (next.getMagicAffinity() - previousMagicAffinity));
        profile.setMagicResistance(profile.getMagicResistance() + (next.getMagicResistance() - previousMagicResistance));
        profile.setMaxFocus(profile.getMaxFocus() + (next.getMaxFocus() - previousMaxFocus));
        profile.setCircleLevel(circle);
        profile.setStatPoints(profile.getStatPoints() + next.getStatPoints());
    }

    private static void showArcaneKnowledgeBar(OfflinePlayer player, MagicProfile profile) {
        if (!player.isOnline()) return;
        if (!Bukkit.isPrimaryThread()) {
            if (Alkatraz.getInstance() != null) {
                Bukkit.getScheduler().runTask(Alkatraz.getInstance(), () -> showArcaneKnowledgeBar(player, profile));
            }
            return;
        }

        BossBar bar = profile.getArcaneKnowledgeBar();
        String max = profile.getCircleLevel() < 9
                ? String.valueOf(nextArcaneKnowledgeRequirement(profile.getCircleLevel() + 1))
                : "MAX";
        String titleKey = "progression.arcane_knowledge_bar";
        String title = lang() != null
                ? lang().get(titleKey, "current", String.valueOf(profile.getArcaneKnowledge()), "max", max)
                : titleKey;
        double progress = profile.getCircleLevel() < 9
                ? profile.getArcaneKnowledge() / Math.max(1, nextArcaneKnowledgeRequirement(profile.getCircleLevel() + 1))
                : 1;

        if (bar == null) {
            bar = Bukkit.createBossBar(title, BarColor.WHITE, BarStyle.SOLID);
            profile.setArcaneKnowledgeBar(bar);
        } else {
            bar.removePlayer(player.getPlayer());
            bar.setTitle(title);
        }
        bar.setProgress(Math.max(0, Math.min(1, progress)));
        bar.addPlayer(player.getPlayer());

        int prevTask = profile.getArcaneKnowledgeBarTaskId();
        if (prevTask != -1) {
            Bukkit.getScheduler().cancelTask(prevTask);
        }
        BossBar finalBar = bar;
        int taskId = Bukkit.getScheduler().scheduleSyncDelayedTask(Alkatraz.getInstance(), () -> {
            if (player.isOnline()) {
                finalBar.removePlayer(player.getPlayer());
            }
        }, 100L);
        profile.setArcaneKnowledgeBarTaskId(taskId);
    }

    private static double nextArcaneKnowledgeRequirement(int circle) {
        CircleDefinition definition = circles.get(circle);
        if (definition == null) return 0;
        for (ProgressionRequirement requirement : definition.getRequirements()) {
            if (requirement instanceof ArcaneKnowledgeRequirement arcaneRequirement) {
                return arcaneRequirement.getAmount();
            }
        }
        return 0;
    }

    private static Map<String, Object> toStringMap(Map<?, ?> map) {
        Map<String, Object> result = new LinkedHashMap<>();
        map.forEach((k, v) -> result.put(String.valueOf(k), v));
        return result;
    }
}
