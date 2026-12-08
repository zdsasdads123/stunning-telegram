package ru.lunarix.pvo.friend;

import org.bukkit.configuration.file.YamlConfiguration;
import ru.lunarix.pvo.LunarixPVO;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/** Per-owner friend lists (friends.yml); none of the owner's turrets attack these players. */
public final class FriendStore {

    private final LunarixPVO plugin;
    private final File file;
    private final Map<UUID, Set<UUID>> friends = new HashMap<>();

    public FriendStore(LunarixPVO plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "friends.yml");
    }

    public void load() {
        friends.clear();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        for (String owner : yaml.getKeys(false)) {
            try {
                Set<UUID> set = new LinkedHashSet<>();
                for (String friend : yaml.getStringList(owner)) set.add(UUID.fromString(friend));
                if (!set.isEmpty()) friends.put(UUID.fromString(owner), set);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("friends.yml: пропущена запись " + owner + ": " + e.getMessage());
            }
        }
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        friends.forEach((owner, set) -> yaml.set(owner.toString(), set.stream().map(UUID::toString).toList()));
        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Не удалось сохранить friends.yml", e);
        }
    }

    public boolean isFriend(UUID owner, UUID other) {
        Set<UUID> set = friends.get(owner);
        return set != null && set.contains(other);
    }

    public Set<UUID> of(UUID owner) {
        return Collections.unmodifiableSet(friends.getOrDefault(owner, Set.of()));
    }

    public boolean add(UUID owner, UUID friend) {
        boolean added = friends.computeIfAbsent(owner, k -> new LinkedHashSet<>()).add(friend);
        if (added) save();
        return added;
    }

    public boolean remove(UUID owner, UUID friend) {
        Set<UUID> set = friends.get(owner);
        if (set == null || !set.remove(friend)) return false;
        if (set.isEmpty()) friends.remove(owner);
        save();
        return true;
    }

    public List<UUID> list(UUID owner) {
        return List.copyOf(of(owner));
    }
}
