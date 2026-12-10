package me.nagasonic.alkatraz.progression;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoosterSchedulerTest {
    @AfterEach
    void cleanup() {
        BoosterScheduler.clear();
        BoosterManager.clear();
        ProgressionMultiplierService.reset();
    }

    @Test
    void recurringScheduleFiresAndExpires() {
        long now = 1_000_000L;
        BoosterScheduler.Schedule schedule = new BoosterScheduler.Schedule(
                "test_schedule", "test_booster", BoosterManager.Scope.GLOBAL, "", "progression",
                2.0, 1_000L, 5_000L,
                BoosterScheduler.StackPolicy.REPLACE, true, now, 0L);
        BoosterScheduler.register(schedule);
        BoosterScheduler.tick(now);
        assertEquals(1, BoosterScheduler.getActive().size());
        BoosterScheduler.tick(now + 1_500L);
        assertEquals(0, BoosterScheduler.getActive().size());
    }

    @Test
    void replaceScheduleReplacesTargetKeyedBoost() {
        long now = 2_000_000L;
        // scope_key blank, identified only by target: the effective key is the target.
        BoosterScheduler.Schedule first = new BoosterScheduler.Schedule(
                "sched_a", "boost_a", BoosterManager.Scope.WORLD, "", "w",
                2.0, 60_000L, 0L,
                BoosterScheduler.StackPolicy.REPLACE, true, now, 0L);
        BoosterScheduler.register(first);
        BoosterScheduler.tick(now);
        assertEquals(2.0, ProgressionMultiplierService.getWorldMultiplier("w"), 1e-9);

        BoosterScheduler.Schedule second = new BoosterScheduler.Schedule(
                "sched_b", "boost_b", BoosterManager.Scope.WORLD, "", "w",
                4.0, 60_000L, 0L,
                BoosterScheduler.StackPolicy.REPLACE, true, now, 0L);
        BoosterScheduler.register(second);
        BoosterScheduler.tick(now);
        assertEquals(1, BoosterScheduler.getActive().size());
        assertEquals("sched_b", BoosterScheduler.getActive().get(0).scheduleId());
        assertEquals(4.0, ProgressionMultiplierService.getWorldMultiplier("w"), 1e-9);
    }

    @Test
    void intervalOnlyScheduleDoesNotFireAtLoad() throws Exception {
        String yaml = "schedules:\n"
                + "  weekly:\n"
                + "    booster_id: test_booster\n"
                + "    scope: server\n"
                + "    target: progression\n"
                + "    multiplier: 1.5\n"
                + "    duration_seconds: 3600\n"
                + "    interval_seconds: 604800\n"
                + "    enabled: true\n";
        org.bukkit.configuration.file.YamlConfiguration config =
                new org.bukkit.configuration.file.YamlConfiguration();
        config.load(new java.io.StringReader(yaml));
        BoosterScheduler.loadFromConfig(config);
        BoosterScheduler.tick(System.currentTimeMillis());
        assertTrue(BoosterScheduler.getActive().isEmpty(),
                "interval-only schedule must not fire immediately at load");
    }

    @Test
    void scheduleWithPastFirstRunFires() throws Exception {
        String yaml = "schedules:\n"
                + "  past:\n"
                + "    booster_id: test_booster\n"
                + "    scope: server\n"
                + "    target: progression\n"
                + "    multiplier: 1.5\n"
                + "    duration_seconds: 3600\n"
                + "    interval_seconds: 604800\n"
                + "    first_run_at: 1000000000\n"
                + "    enabled: true\n";
        org.bukkit.configuration.file.YamlConfiguration config =
                new org.bukkit.configuration.file.YamlConfiguration();
        config.load(new java.io.StringReader(yaml));
        BoosterScheduler.loadFromConfig(config);
        BoosterScheduler.tick(System.currentTimeMillis());
        assertEquals(1, BoosterScheduler.getActive().size());
    }
}
