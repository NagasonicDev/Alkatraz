package me.nagasonic.alkatraz.spells.util;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Per-target damage allowance shared by every hit of one cast. Keyed by UUID so a
 * tick task can spend from it without holding a Player reference.
 */
public final class PvpDamageBudget {

    private final double cap;
    private final Map<UUID, Double> spent = new LinkedHashMap<>();

    public PvpDamageBudget(double cap) {
        this.cap = cap;
    }

    public double cap() {
        return cap;
    }

    public double spent(UUID target) {
        return spent.getOrDefault(target, 0.0);
    }

    public double remaining(UUID target) {
        return cap - spent(target);
    }

    /** Returns the damage actually allowed for this hit and records it. */
    public double grant(UUID target, double requested) {
        double allowed = requested > 0 ? Math.min(requested, Math.max(0, remaining(target))) : 0;
        if (allowed > 0) spent.merge(target, allowed, Double::sum);
        return allowed;
    }

    public void reset() {
        spent.clear();
    }
}
