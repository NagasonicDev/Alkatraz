package me.nagasonic.alkatraz.spells.types.properties.implementation;

import me.nagasonic.alkatraz.spells.types.AttackType;
import me.nagasonic.alkatraz.spells.types.properties.SpellProperties;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class AttackProperties extends SpellProperties {

    private double remainingPower;
    private final double initialPower;
    private boolean countered;
    private AttackType type;
    private final Map<UUID, Integer> hitCounts = new HashMap<>();

    public AttackProperties(LivingEntity caster, Location castLocation, double initialPower, AttackType type) {
        super(caster, castLocation);
        this.remainingPower = initialPower;
        this.initialPower = initialPower;
        this.type = type;
        countered = false;
    }

    public double getRemainingPower() {
        return remainingPower;
    }

    public void reducePower(double factor) {
        remainingPower *= factor;
        if (remainingPower <= 0) {
            cancel();
        }
    }

    public boolean isCountered() {
        return countered;
    }

    public void counter() {
        this.countered = true;
        cancel();
    }

    public AttackType getType() {
        return type;
    }

    public double getInitialPower() {
        return initialPower;
    }

    public boolean hasHit(Entity entity){
        return hitCount(entity) > 0;
    }

    public void hit(Entity entity){
        if (entity == null) return;
        hitCounts.merge(entity.getUniqueId(), 1, Integer::sum);
    }

    public boolean hit(Entity entity, int maxHits){
        if (entity == null) return false;
        UUID id = entity.getUniqueId();
        int count = hitCounts.getOrDefault(id, 0);
        if (count >= maxHits) return false;
        hitCounts.put(id, count + 1);
        return true;
    }

    public int hitCount(Entity entity){
        return entity == null ? 0 : hitCounts.getOrDefault(entity.getUniqueId(), 0);
    }
}
