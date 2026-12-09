package me.nagasonic.alkatraz.mobs.goals;
import java.util.concurrent.ConcurrentHashMap;

import me.nagasonic.alkatraz.api.mobs.Goal;
import me.nagasonic.alkatraz.api.mobs.GoalBrain;
import me.nagasonic.alkatraz.api.mobs.NativeGoalSpec;
import me.nagasonic.alkatraz.api.mobs.SpellCastConfig;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.LivingEntity;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

public final class GoalFactory {

    private static final Map<String, Function<ConfigurationSection, Goal>> CUSTOM = new ConcurrentHashMap<>();
    private static final Map<String, Function<ConfigurationSection, NativeGoalSpec>> NATIVE = new ConcurrentHashMap<>();
    private static final java.util.Set<String> WARNED_UNKNOWN = ConcurrentHashMap.newKeySet();

    static {
        CUSTOM.put("cast_spell", section -> {
            double minCastDist = section.getDouble("min-cast-dist", 0);
            double maxCastDist = section.getDouble("max-cast-dist", 0);
            double castRange = section.getDouble("cast-range", 14);
            int cooldownTicks = section.getInt("cooldown-ticks", 40);
            return new CastSpellGoal(new SpellCastConfig(minCastDist, maxCastDist, castRange, cooldownTicks));
        });
        CUSTOM.put("keep_spell_range", section -> {
            double minDist = section.getDouble("min-distance", 6);
            double maxDist = section.getDouble("max-distance", 12);
            double speed = section.getDouble("speed", 1.1);
            return new KeepSpellRangeGoal(minDist, maxDist, speed);
        });
        CUSTOM.put("follow_entity", section -> {
            String uuidKey = section.getString("follow-entity-uuid-key", "summoner_uuid");
            double followRange = section.getDouble("follow-range", 16.0);
            double teleportRange = section.getDouble("teleport-range", 32.0);
            double speed = section.getDouble("speed", 1.0);
            boolean clearTarget = section.getBoolean("clear-target-when-followed", true);
            return new FollowEntityGoal(new FollowEntityGoal.FollowEntityConfig(
                    uuidKey, followRange, teleportRange, speed, clearTarget));
        });

        NATIVE.put("float", section -> new NativeGoalSpec.Float());
        NATIVE.put("melee_attack", section -> new NativeGoalSpec.MeleeAttack(
                section.getDouble("speed", 1.0), section.getBoolean("pause-when-mob-idle", false)));
        NATIVE.put("water_avoiding_stroll", section -> new NativeGoalSpec.WaterAvoidingRandomStroll(
                section.getDouble("speed", 0.8)));
        NATIVE.put("look_at_player", section -> new NativeGoalSpec.LookAtPlayer(
                (float) section.getDouble("range", 8.0)));
        NATIVE.put("random_look_around", section -> new NativeGoalSpec.RandomLookAround());
        NATIVE.put("hurt_by_target", section -> new NativeGoalSpec.HurtByTarget());
        NATIVE.put("nearest_attackable_target", section -> {
            String className = section.getString("target-class", "org.bukkit.entity.Player");
            boolean mustSee = section.getBoolean("must-see", true);
            return loadEntityClass(className)
                    .map(clazz -> new NativeGoalSpec.NearestAttackableTarget(clazz, mustSee))
                    .orElse(new NativeGoalSpec.NearestAttackableTarget(org.bukkit.entity.Player.class, mustSee));
        });
        NATIVE.put("panic", section -> new NativeGoalSpec.Panic(section.getDouble("speed", 1.25)));
        NATIVE.put("avoid_entity", section -> {
            String className = section.getString("avoid-class", "org.bukkit.entity.Player");
            float maxDist = (float) section.getDouble("max-dist", 8.0);
            double walkSpeed = section.getDouble("walk-speed", 0.8);
            double sprintSpeed = section.getDouble("sprint-speed", 1.2);
            Class<? extends LivingEntity> livingClass = loadEntityClass(className).orElse(org.bukkit.entity.Player.class);
            return new NativeGoalSpec.AvoidEntity(livingClass, maxDist, walkSpeed, sprintSpeed);
        });
    }

    private static java.util.Optional<Class<? extends LivingEntity>> loadEntityClass(String className) {
        if (className == null || !className.startsWith("org.bukkit.entity.")) {
            return java.util.Optional.empty();
        }
        try {
            Class<?> clazz = Class.forName(className);
            if (LivingEntity.class.isAssignableFrom(clazz)) {
                @SuppressWarnings("unchecked")
                Class<? extends LivingEntity> livingClass = (Class<? extends LivingEntity>) clazz;
                return java.util.Optional.of(livingClass);
            }
        } catch (ClassNotFoundException ignored) {}
        return java.util.Optional.empty();
    }

    private GoalFactory() {}

    public static void addCustomGoal(String type, Function<ConfigurationSection, Goal> factory) {
        CUSTOM.put(type, factory);
        WARNED_UNKNOWN.remove(type);
    }

    public static void addNativeGoal(String type, Function<ConfigurationSection, NativeGoalSpec> factory) {
        NATIVE.put(type, factory);
        WARNED_UNKNOWN.remove(type);
    }

    public static void applyFromConfig(GoalBrain.Builder builder, ConfigurationSection section) {
        applyFromConfig(builder, section, false);
    }

    public static void applyFromConfig(GoalBrain.Builder builder, ConfigurationSection section, boolean targetSection) {
        int priority = section.getInt("priority", 1);
        String type = section.getString("type", "");
        boolean target = targetSection || section.getBoolean("target", false);

        Function<ConfigurationSection, Goal> customFactory = CUSTOM.get(type);
        if (customFactory != null) {
            Goal goal = customFactory.apply(section);
            if (target) builder.addTargetGoal(priority, goal);
            else builder.addGoal(priority, goal);
            return;
        }

        Function<ConfigurationSection, NativeGoalSpec> nativeFactory = NATIVE.get(type);
        if (nativeFactory != null) {
            NativeGoalSpec spec = nativeFactory.apply(section);
            if (target) builder.addNativeTarget(priority, spec);
            else builder.addNative(priority, spec);
            return;
        }

        if (WARNED_UNKNOWN.add(type)) {
            java.util.logging.Logger.getLogger(GoalFactory.class.getName()).warning(
                    "Unknown goal type '" + type + "' in mob brain config; goal skipped");
        }
    }
}
