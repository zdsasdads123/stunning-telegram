package ru.lunarix.pvo.config;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.List;
import java.util.logging.Logger;

/** One air-defence level (weak / medium / strong); damage, range and the rest come from config.yml. */
public record TierSettings(
        String id,
        String name,
        List<String> lore,
        double range,
        double damage,
        int cooldownTicks,
        double missileSpeed,
        double maxHealth,
        double muzzleHeight,
        float hitboxWidth,
        float hitboxHeight,
        String betterModel,
        String itemsAdderItem,
        Material material,
        float displayScale
) {

    static TierSettings load(String id, ConfigurationSection s, Logger log) {
        String materialName = s.getString("material", "DISPENSER");
        Material material = Material.matchMaterial(materialName);
        if (material == null || !material.isItem() || material.isAir()) {
            log.warning("tiers." + id + ".material: неизвестный предмет '" + materialName + "', использую DISPENSER");
            material = Material.DISPENSER;
        }
        return new TierSettings(
                id,
                s.getString("name", id),
                s.getStringList("lore"),
                Math.max(1, s.getDouble("range", 16)),
                Math.max(0, s.getDouble("damage", 4)),
                Math.max(1, s.getInt("cooldown", 40)),
                Math.max(0.2, s.getDouble("missile-speed", 1.2)),
                Math.max(1, s.getDouble("health", 40)),
                s.getDouble("muzzle-height", 0.85),
                (float) Math.max(0.2, s.getDouble("hitbox.width", 1.1)),
                (float) Math.max(0.2, s.getDouble("hitbox.height", 1.3)),
                s.getString("bettermodel", ""),
                s.getString("itemsadder", ""),
                material,
                (float) Math.max(0.1, s.getDouble("display-scale", 1.0)));
    }
}
