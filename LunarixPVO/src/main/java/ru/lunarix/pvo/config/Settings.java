package ru.lunarix.pvo.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

public final class Settings {

    public enum VisualMode { AUTO, BETTERMODEL, ITEMSADDER, VANILLA }

    public final VisualMode visualMode;
    public final double viewDistance;
    public final boolean installBetterModel;
    public final boolean installItemsAdder;
    public final int scanInterval;

    public final boolean targetPlayers;
    public final boolean targetHostileMobs;
    public final boolean targetFlying;
    public final boolean targetWalking;
    public final boolean prioritizeFlying;
    public final boolean requireLineOfSight;

    public final boolean stopElytra;
    public final boolean stopFlight;
    public final int groundTicks;

    public final int maxPerPlayer;
    public final double minDistance;
    public final boolean requireSolidGround;
    public final boolean collision;
    public final Set<String> disabledWorlds;

    public final double explosionDamage;
    public final double explosionRadius;
    public final boolean dropItemOnDestroy;

    public final int maxFriends;

    private final Map<String, TierSettings> tiers = new LinkedHashMap<>();

    public Settings(FileConfiguration c, Logger log) {
        visualMode = parseMode(c.getString("visual.mode", "auto"), log);
        viewDistance = Math.max(16, c.getDouble("visual.view-distance", 64));
        installBetterModel = c.getBoolean("install.bettermodel", true);
        installItemsAdder = c.getBoolean("install.itemsadder", true);
        scanInterval = Math.max(1, c.getInt("scan-interval", 4));

        targetPlayers = c.getBoolean("targets.players", true);
        targetHostileMobs = c.getBoolean("targets.hostile-mobs", false);
        targetFlying = c.getBoolean("targets.flying", true);
        targetWalking = c.getBoolean("targets.walking", true);
        prioritizeFlying = c.getBoolean("targets.prioritize-flying", true);
        requireLineOfSight = c.getBoolean("targets.require-line-of-sight", true);

        stopElytra = c.getBoolean("shoot-down.stop-elytra", true);
        stopFlight = c.getBoolean("shoot-down.stop-flight", true);
        groundTicks = Math.max(0, c.getInt("shoot-down.ground-ticks", 60));

        maxPerPlayer = Math.max(0, c.getInt("placement.max-per-player", 3));
        minDistance = Math.max(0, c.getDouble("placement.min-distance", 3));
        requireSolidGround = c.getBoolean("placement.require-solid-ground", true);
        collision = c.getBoolean("placement.collision", true);
        disabledWorlds = new HashSet<>(c.getStringList("placement.disabled-worlds"));

        explosionDamage = Math.max(0, c.getDouble("durability.explosion-damage", 30));
        explosionRadius = Math.max(0.5, c.getDouble("durability.explosion-radius", 5));
        dropItemOnDestroy = c.getBoolean("durability.drop-item-on-destroy", false);

        maxFriends = Math.max(0, c.getInt("friends.max", 20));

        ConfigurationSection section = c.getConfigurationSection("tiers");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                ConfigurationSection tier = section.getConfigurationSection(id);
                if (tier == null) continue;
                String key = id.toLowerCase(Locale.ROOT);
                tiers.put(key, TierSettings.load(key, tier, log));
            }
        }
        if (tiers.isEmpty()) log.severe("В config.yml нет ни одного уровня ПВО (раздел tiers).");
    }

    private static VisualMode parseMode(String value, Logger log) {
        try {
            return VisualMode.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            log.warning("visual.mode: неизвестный режим '" + value + "', использую auto");
            return VisualMode.AUTO;
        }
    }

    public TierSettings tier(String id) {
        return id == null ? null : tiers.get(id.toLowerCase(Locale.ROOT));
    }

    public Collection<TierSettings> tiers() {
        return Collections.unmodifiableCollection(tiers.values());
    }

    public Set<String> tierIds() {
        return Collections.unmodifiableSet(tiers.keySet());
    }
}
