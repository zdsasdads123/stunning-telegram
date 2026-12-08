package ru.lunarix.referal;

import java.util.Collections;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

/** Настройки и награды из config.yml (сообщения читаются напрямую в {@link Messages}). */
record Settings(
        int maxPlaytimeMinutes,
        boolean sameIpCheck,
        int topSize,
        Reward invitedReward,
        Reward perReferralReward,
        NavigableMap<Integer, Reward> milestones) {

    static Settings load(FileConfiguration config, Logger logger) {
        NavigableMap<Integer, Reward> milestones = new TreeMap<>();
        ConfigurationSection section = config.getConfigurationSection("milestones");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                int count;
                try {
                    count = Integer.parseInt(key.trim());
                } catch (NumberFormatException e) {
                    count = 0;
                }
                if (count <= 0) {
                    logger.warning("milestones." + key + ": ключ должен быть положительным числом, ступень пропущена");
                    continue;
                }
                milestones.put(count, Reward.from(section.getConfigurationSection(key)));
            }
        }

        return new Settings(
                Math.max(0, config.getInt("settings.max-playtime-minutes")),
                config.getBoolean("settings.same-ip-check"),
                Math.max(1, config.getInt("settings.top-size")),
                Reward.from(config.getConfigurationSection("rewards.invited")),
                Reward.from(config.getConfigurationSection("rewards.per-referral")),
                Collections.unmodifiableNavigableMap(milestones));
    }
}
