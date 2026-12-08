package ru.lunarix.jackpack.config;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

public record Settings(
    double launchHeight,
    long toggleCooldownMillis,
    double idleFuelMultiplier,
    boolean emergencyLanding,
    int emergencyMaxSeconds,
    double lowFuelWarningSeconds,
    boolean particles,
    Set<String> disabledWorlds,
    Map<Material, Double> fuel,
    Map<String, JetpackTier> tiers,
    Map<String, ComponentType> components
) {

    public static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_-]+");

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    // Terminal horizontal speed of vanilla flight in blocks/second per unit of Bukkit fly speed.
    private static final double BLOCKS_PER_SECOND_PER_FLY_SPEED = 101.1;

    public static Settings load(FileConfiguration config, Logger log) {
        double launchHeight = Math.clamp(config.getDouble("launch-height", 5.0), 0.5, 50.0);
        Map<Material, Double> fuel = loadFuel(config.getConfigurationSection("fuel"), log);
        return new Settings(
            launchHeight,
            Math.max(0L, config.getLong("toggle-cooldown-ms", 750L)),
            Math.clamp(config.getDouble("idle-fuel-multiplier", 0.25), 0.0, 1.0),
            config.getBoolean("emergency-landing.enabled", true),
            Math.clamp(config.getInt("emergency-landing.max-seconds", 60), 1, 600),
            Math.max(0.0, config.getDouble("low-fuel-warning-seconds", 15.0)),
            config.getBoolean("particles", true),
            Set.copyOf(config.getStringList("disabled-worlds")),
            fuel,
            loadTiers(config.getConfigurationSection("jetpacks"), fuel, launchHeight, log),
            loadComponents(config.getConfigurationSection("components"), log)
        );
    }

    private static Map<Material, Double> loadFuel(ConfigurationSection section, Logger log) {
        Map<Material, Double> fuel = new LinkedHashMap<>();
        if (section != null) {
            for (String key : section.getKeys(false)) {
                Material material = Material.matchMaterial(key);
                double units = section.getDouble(key);
                if (material == null || !material.isItem() || material.isAir()) {
                    log.warning("fuel: неизвестный материал '" + key + "' — пропущен.");
                } else if (units <= 0) {
                    log.warning("fuel: у '" + key + "' должно быть больше 0 единиц топлива — пропущен.");
                } else {
                    fuel.put(material, units);
                }
            }
        }
        if (fuel.isEmpty()) {
            log.warning("fuel: не задано ни одного вида топлива — джетпаки не смогут взлететь.");
        }
        return Collections.unmodifiableMap(fuel);
    }

    private static Map<String, JetpackTier> loadTiers(ConfigurationSection section, Map<Material, Double> fuel,
                                                      double launchHeight, Logger log) {
        Map<String, JetpackTier> tiers = new LinkedHashMap<>();
        if (section == null) {
            log.warning("jetpacks: секция не найдена — джетпаков не будет.");
            return Map.of();
        }
        for (String rawId : section.getKeys(false)) {
            ConfigurationSection tier = section.getConfigurationSection(rawId);
            String id = rawId.toLowerCase(Locale.ROOT);
            if (tier == null || !ID_PATTERN.matcher(id).matches()) {
                log.warning("jetpacks: '" + rawId + "' пропущен (id может содержать только a-z, 0-9, _ и -).");
                continue;
            }
            Material material = Material.matchMaterial(tier.getString("material", "IRON_CHESTPLATE"));
            if (material == null || !material.isItem() || material.isAir()) {
                log.warning("jetpacks." + rawId + ": неизвестный material — уровень пропущен.");
                continue;
            }
            float flySpeed = (float) Math.clamp(tier.getDouble("fly-speed", 0.1), 0.01, 1.0);
            double fuelPerSecond = Math.max(0.01, tier.getDouble("fuel-per-second", 1.0));

            TagResolver.Builder placeholders = TagResolver.builder()
                .resolver(Placeholder.unparsed("speed", format(flySpeed * BLOCKS_PER_SECOND_PER_FLY_SPEED, 0)))
                .resolver(Placeholder.unparsed("consumption", format(fuelPerSecond, 2)))
                .resolver(Placeholder.unparsed("height", format(launchHeight, 1)));
            fuel.forEach((fuelMaterial, units) -> placeholders.resolver(Placeholder.unparsed(
                "time_" + fuelMaterial.name().toLowerCase(Locale.ROOT), format(units / fuelPerSecond, 1))));
            TagResolver resolver = placeholders.build();

            tiers.put(id, new JetpackTier(
                id,
                text(tier.getString("name", id), resolver),
                material,
                flySpeed,
                fuelPerSecond,
                particle(tier.getString("particle", "FLAME"), "jetpacks." + rawId, log),
                model(tier.getString("model", ""), "jetpacks." + rawId, log),
                lines(tier.getStringList("lore"), resolver)
            ));
        }
        return Collections.unmodifiableMap(tiers);
    }

    private static Map<String, ComponentType> loadComponents(ConfigurationSection section, Logger log) {
        Map<String, ComponentType> components = new LinkedHashMap<>();
        if (section == null) {
            return Map.of();
        }
        for (String rawId : section.getKeys(false)) {
            ConfigurationSection component = section.getConfigurationSection(rawId);
            String id = rawId.toLowerCase(Locale.ROOT);
            if (component == null || !ID_PATTERN.matcher(id).matches()) {
                log.warning("components: '" + rawId + "' пропущен (id может содержать только a-z, 0-9, _ и -).");
                continue;
            }
            components.put(id, new ComponentType(
                id,
                text(component.getString("name", id), TagResolver.empty()),
                model(component.getString("model", ""), "components." + rawId, log),
                lines(component.getStringList("lore"), TagResolver.empty())
            ));
        }
        return Collections.unmodifiableMap(components);
    }

    private static Particle particle(String name, String path, Logger log) {
        try {
            Particle particle = Particle.valueOf(name.trim().toUpperCase(Locale.ROOT));
            if (particle.getDataType() == Void.class) {
                return particle;
            }
            log.warning(path + ".particle: частица " + name + " требует дополнительных данных — используется FLAME.");
        } catch (IllegalArgumentException e) {
            log.warning(path + ".particle: неизвестная частица '" + name + "' — используется FLAME.");
        }
        return Particle.FLAME;
    }

    private static NamespacedKey model(String value, String path, Logger log) {
        if (value == null || value.isBlank()) {
            return null;
        }
        NamespacedKey key = NamespacedKey.fromString(value.trim().toLowerCase(Locale.ROOT));
        if (key == null) {
            log.warning(path + ".model: некорректный ключ модели '" + value + "' — модель не задана.");
        }
        return key;
    }

    private static Component text(String value, TagResolver resolver) {
        return MINI_MESSAGE.deserialize(value, resolver).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private static List<Component> lines(List<String> values, TagResolver resolver) {
        return values.stream().map(line -> text(line, resolver)).toList();
    }

    static String format(double value, int maxDecimals) {
        return BigDecimal.valueOf(value).setScale(maxDecimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
