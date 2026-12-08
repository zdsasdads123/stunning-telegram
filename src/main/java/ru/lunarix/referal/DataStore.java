package ru.lunarix.referal;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Данные игроков в data.yml. Все методы вызываются из основного потока сервера,
 * в фоне выполняется только запись готового снимка на диск.
 */
final class DataStore {

    private final Path file;
    private final Logger logger;
    private final Map<UUID, PlayerData> players = new HashMap<>();
    private final Map<String, UUID> byName = new HashMap<>();
    // Один поток: записи идут строго по очереди, старый снимок не перезапишет более новый
    private final ExecutorService writer = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "LunarixReferal-Save");
        thread.setDaemon(true);
        return thread;
    });
    private boolean dirty;

    DataStore(Path file, Logger logger) {
        this.file = file;
        this.logger = logger;
    }

    void load() {
        if (!Files.exists(file)) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
        } catch (IOException | InvalidConfigurationException e) {
            // Не даём следующему сохранению затереть файл, который не удалось прочитать
            Path backup = file.resolveSibling(file.getFileName() + ".broken-" + System.currentTimeMillis());
            try {
                Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException copyError) {
                e.addSuppressed(copyError);
            }
            logger.log(Level.SEVERE, "Не удалось прочитать " + file.getFileName()
                    + ", копия сохранена как " + backup.getFileName(), e);
            return;
        }

        ConfigurationSection section = yaml.getConfigurationSection("players");
        if (section != null) {
            for (String key : section.getKeys(false)) {
                UUID uuid = parseUuid(key);
                ConfigurationSection entry = section.getConfigurationSection(key);
                if (uuid == null || entry == null) {
                    logger.warning(file.getFileName() + ": пропущена некорректная запись " + key);
                    continue;
                }
                PlayerData data = getOrCreate(uuid, entry.getString("name"));
                data.ip = entry.getString("ip");
                data.referrer = parseUuid(entry.getString("referrer"));
                data.invitedRewarded = entry.getBoolean("invited-rewarded");
                data.rewardedReferrals = Math.max(0, entry.getInt("rewarded-referrals"));
                data.rewardedMilestones.addAll(entry.getIntegerList("rewarded-milestones"));
            }
        }
        for (PlayerData data : List.copyOf(players.values())) {
            if (data.referrer != null) {
                getOrCreate(data.referrer, null).referrals.add(data.uuid);
            }
        }
        dirty = false;
    }

    PlayerData get(UUID uuid) {
        return players.get(uuid);
    }

    /** Имя применяется только к новой записи; актуальный ник при входе обновляет {@link #setName}. */
    PlayerData getOrCreate(UUID uuid, String name) {
        PlayerData data = players.get(uuid);
        if (data == null) {
            data = new PlayerData(uuid);
            players.put(uuid, data);
            dirty = true;
        }
        if (data.name == null && name != null) {
            setName(data, name);
        }
        return data;
    }

    void setName(PlayerData data, String name) {
        if (name.equals(data.name)) {
            return;
        }
        if (data.name != null) {
            byName.remove(data.name.toLowerCase(Locale.ROOT), data.uuid);
        }
        data.name = name;
        byName.put(name.toLowerCase(Locale.ROOT), data.uuid);
        dirty = true;
    }

    PlayerData findByName(String name) {
        UUID uuid = byName.get(name.toLowerCase(Locale.ROOT));
        return uuid == null ? null : players.get(uuid);
    }

    Collection<PlayerData> all() {
        return Collections.unmodifiableCollection(players.values());
    }

    void markDirty() {
        dirty = true;
    }

    void saveIfDirty() {
        if (dirty) {
            save();
        }
    }

    void save() {
        dirty = false;
        List<PlayerData.Snapshot> snapshot = snapshot();
        try {
            writer.execute(() -> write(snapshot));
        } catch (RejectedExecutionException e) {
            write(snapshot);
        }
    }

    /** При выключении: дожидаемся фоновых записей и сохраняем последнее состояние синхронно. */
    void close() {
        List<PlayerData.Snapshot> snapshot = snapshot();
        writer.shutdown();
        try {
            if (!writer.awaitTermination(10, TimeUnit.SECONDS)) {
                logger.warning("Фоновое сохранение не завершилось за 10 секунд");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        write(snapshot);
    }

    private List<PlayerData.Snapshot> snapshot() {
        List<PlayerData.Snapshot> snapshot = new ArrayList<>(players.size());
        for (PlayerData data : players.values()) {
            snapshot.add(data.snapshot());
        }
        return snapshot;
    }

    private void write(List<PlayerData.Snapshot> snapshot) {
        YamlConfiguration yaml = new YamlConfiguration();
        for (PlayerData.Snapshot data : snapshot) {
            String path = "players." + data.uuid();
            yaml.set(path + ".name", data.name());
            yaml.set(path + ".ip", data.ip());
            if (data.referrer() != null) {
                yaml.set(path + ".referrer", data.referrer().toString());
            }
            if (data.invitedRewarded()) {
                yaml.set(path + ".invited-rewarded", true);
            }
            if (data.rewardedReferrals() > 0) {
                yaml.set(path + ".rewarded-referrals", data.rewardedReferrals());
            }
            if (!data.rewardedMilestones().isEmpty()) {
                yaml.set(path + ".rewarded-milestones", data.rewardedMilestones());
            }
        }
        try {
            Files.createDirectories(file.getParent());
            // Сначала во временный файл, потом замена — при сбое data.yml не окажется обрезанным
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temp, yaml.saveToString(), StandardCharsets.UTF_8);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Не удалось сохранить " + file.getFileName(), e);
        }
    }

    private static UUID parseUuid(String value) {
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
