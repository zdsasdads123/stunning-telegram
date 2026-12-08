package ru.lunarix.pvo.turret;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import ru.lunarix.pvo.LunarixPVO;
import ru.lunarix.pvo.config.Messages;
import ru.lunarix.pvo.config.Settings;
import ru.lunarix.pvo.config.TierSettings;
import ru.lunarix.pvo.hook.BetterModelHook;
import ru.lunarix.pvo.hook.ItemsAdderHook;
import ru.lunarix.pvo.visual.DisplayVisual;
import ru.lunarix.pvo.visual.TurretVisual;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

/** Owns every turret: storage in turrets.yml, spawning hitbox/model while the chunk is loaded, damage and removal. */
public final class TurretManager {

    private record BlockKey(String world, int x, int y, int z) {
    }

    private record ChunkKey(String world, int x, int z) {
    }

    private final LunarixPVO plugin;
    private final File file;
    private final Map<UUID, Turret> byId = new LinkedHashMap<>();
    private final Map<BlockKey, Turret> byBlock = new HashMap<>();
    private final Map<ChunkKey, List<Turret>> byChunk = new HashMap<>();
    private final Map<UUID, Turret> byHitbox = new HashMap<>();
    private final Set<Turret> active = new LinkedHashSet<>();
    private final Set<String> warned = new HashSet<>();
    private boolean dirty;

    public TurretManager(LunarixPVO plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "turrets.yml");
    }

    // ------------------------------------------------------------------ storage

    public void load() {
        byId.clear();
        byBlock.clear();
        byChunk.clear();
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection root = yaml.getConfigurationSection("turrets");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            try {
                index(new Turret(
                        UUID.fromString(key),
                        Objects.requireNonNull(s.getString("world"), "world"),
                        s.getInt("x"), s.getInt("y"), s.getInt("z"),
                        Objects.requireNonNull(s.getString("tier"), "tier"),
                        UUID.fromString(Objects.requireNonNull(s.getString("owner"), "owner")),
                        s.getString("owner-name", "?"),
                        s.getDouble("health", 1),
                        (float) s.getDouble("yaw")));
            } catch (RuntimeException e) {
                plugin.getLogger().warning("Пропущена повреждённая запись ПВО " + key + ": " + e.getMessage());
            }
        }
    }

    public void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        for (Turret t : byId.values()) {
            String p = "turrets." + t.id() + ".";
            yaml.set(p + "world", t.world());
            yaml.set(p + "x", t.x());
            yaml.set(p + "y", t.y());
            yaml.set(p + "z", t.z());
            yaml.set(p + "tier", t.tier());
            yaml.set(p + "owner", t.owner().toString());
            yaml.set(p + "owner-name", t.ownerName());
            yaml.set(p + "health", t.health());
            yaml.set(p + "yaw", (double) t.yaw());
        }
        try {
            yaml.save(file);
            dirty = false;
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Не удалось сохранить " + file.getName(), e);
        }
    }

    public void saveIfDirty() {
        if (dirty) save();
    }

    private void index(Turret t) {
        byId.put(t.id(), t);
        byBlock.put(new BlockKey(t.world(), t.x(), t.y(), t.z()), t);
        byChunk.computeIfAbsent(new ChunkKey(t.world(), t.chunkX(), t.chunkZ()), k -> new ArrayList<>()).add(t);
    }

    private void unindex(Turret t) {
        byId.remove(t.id());
        byBlock.remove(new BlockKey(t.world(), t.x(), t.y(), t.z()));
        ChunkKey key = new ChunkKey(t.world(), t.chunkX(), t.chunkZ());
        List<Turret> list = byChunk.get(key);
        if (list != null) {
            list.remove(t);
            if (list.isEmpty()) byChunk.remove(key);
        }
    }

    // ------------------------------------------------------------------ lookup

    public int count() {
        return byId.size();
    }

    public Collection<Turret> active() {
        return Collections.unmodifiableSet(active);
    }

    public Turret at(Block block) {
        return byBlock.get(new BlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()));
    }

    public Turret byHitbox(Entity entity) {
        return entity instanceof Interaction ? byHitbox.get(entity.getUniqueId()) : null;
    }

    public List<Turret> owned(UUID owner) {
        List<Turret> list = new ArrayList<>();
        for (Turret t : byId.values()) if (t.owner().equals(owner)) list.add(t);
        return list;
    }

    public int countOwned(UUID owner) {
        int n = 0;
        for (Turret t : byId.values()) if (t.owner().equals(owner)) n++;
        return n;
    }

    public boolean hasTurrets(Chunk chunk) {
        return byChunk.containsKey(new ChunkKey(chunk.getWorld().getName(), chunk.getX(), chunk.getZ()));
    }

    /** Turrets whose block centre is within {@code radius} of {@code at}. */
    public List<Turret> near(Location at, double radius) {
        List<Turret> list = new ArrayList<>();
        String world = at.getWorld().getName();
        double r2 = radius * radius;
        for (Turret t : byId.values()) {
            if (!t.world().equals(world)) continue;
            double dx = t.x() + 0.5 - at.getX(), dy = t.y() + 0.5 - at.getY(), dz = t.z() + 0.5 - at.getZ();
            if (dx * dx + dy * dy + dz * dz <= r2) list.add(t);
        }
        return list;
    }

    // ------------------------------------------------------------------ lifecycle

    public Turret create(Block block, TierSettings tier, Player owner, float yaw, double health) {
        Turret t = new Turret(UUID.randomUUID(), block.getWorld().getName(), block.getX(), block.getY(), block.getZ(),
                tier.id(), owner.getUniqueId(), owner.getName(), Math.min(health, tier.maxHealth()), yaw);
        index(t);
        save();
        activate(t);
        return t;
    }

    public void remove(Turret t) {
        deactivate(t);
        unindex(t);
        World w = Bukkit.getWorld(t.world());
        if (w != null && w.isChunkLoaded(t.chunkX(), t.chunkZ())) {
            Block block = w.getBlockAt(t.x(), t.y(), t.z());
            if (block.getType() == Material.BARRIER) block.setType(Material.AIR, false);
        }
        save();
    }

    public void pickUp(Turret t, Player player) {
        TierSettings tier = plugin.settings().tier(t.tier());
        remove(t);
        if (tier == null) return;
        ItemStack item = plugin.items().create(tier, 1, t.health());
        player.getInventory().addItem(item).values()
                .forEach(rest -> player.getWorld().dropItemNaturally(player.getLocation(), rest));
        player.playSound(player.getLocation(), "minecraft:entity.item.pickup", SoundCategory.PLAYERS, 0.8f, 1f);
        plugin.messages().send(player, "picked-up", Placeholder.parsed("tier", tier.name()));
    }

    /** Damage from a melee hit or an explosion; {@code attacker} may be null. */
    public void damage(Turret t, double amount, Player attacker) {
        if (amount <= 0 || byId.get(t.id()) != t) return;
        TierSettings tier = plugin.settings().tier(t.tier());
        double max = tier != null ? tier.maxHealth() : t.health();
        t.health(Math.max(0, t.health() - amount));
        dirty = true;
        World w = Bukkit.getWorld(t.world());
        if (w != null) {
            Location c = t.center(w).add(0, 0.7, 0);
            w.spawnParticle(Particle.CRIT, c, 10, 0.3, 0.3, 0.3, 0.15);
            w.playSound(c, "minecraft:entity.iron_golem.damage", SoundCategory.BLOCKS, 0.8f, 1.4f);
        }
        if (t.health() <= 0) {
            destroy(t, tier, attacker);
        } else if (attacker != null) {
            plugin.messages().actionBar(attacker, "turret-health",
                    Placeholder.unparsed("owner", t.ownerName()),
                    Placeholder.unparsed("health", Messages.num(Math.ceil(t.health()))),
                    Placeholder.unparsed("max_health", Messages.num(max)));
        }
    }

    private void destroy(Turret t, TierSettings tier, Player attacker) {
        World w = Bukkit.getWorld(t.world());
        if (w != null) {
            Location c = t.center(w).add(0, 0.5, 0);
            w.spawnParticle(Particle.EXPLOSION, c, 3, 0.4, 0.3, 0.4, 0, null, true);
            w.spawnParticle(Particle.LARGE_SMOKE, c, 20, 0.4, 0.4, 0.4, 0.05, null, true);
            w.playSound(c, "minecraft:entity.generic.explode", SoundCategory.BLOCKS, 1.2f, 0.9f);
            if (tier != null && plugin.settings().dropItemOnDestroy) w.dropItemNaturally(c, plugin.items().create(tier, 1));
        }
        Messages messages = plugin.messages();
        Player owner = Bukkit.getPlayer(t.owner());
        if (owner != null) {
            Component by = attacker == null ? Component.empty()
                    : messages.format("turret-destroyed-attacker", Placeholder.unparsed("player", attacker.getName()));
            messages.send(owner, "turret-destroyed",
                    Placeholder.parsed("tier", tier != null ? tier.name() : t.tier()),
                    Placeholder.component("attacker", by),
                    Placeholder.unparsed("x", Integer.toString(t.x())),
                    Placeholder.unparsed("y", Integer.toString(t.y())),
                    Placeholder.unparsed("z", Integer.toString(t.z())));
        }
        if (attacker != null) messages.send(attacker, "destroyed-by-you", Placeholder.unparsed("owner", t.ownerName()));
        remove(t);
    }

    // ------------------------------------------------------------------ world presence

    public void activate(Turret t) {
        if (active.contains(t)) return;
        World w = Bukkit.getWorld(t.world());
        if (w == null || !w.isChunkLoaded(t.chunkX(), t.chunkZ())) return;
        TierSettings tier = plugin.settings().tier(t.tier());
        if (tier == null) {
            if (warned.add("tier:" + t.tier())) {
                plugin.getLogger().warning("Уровень ПВО '" + t.tier() + "' отсутствует в config.yml — такие ПВО отключены.");
            }
            return;
        }
        syncCollision(t, w);
        Interaction hitbox = w.spawn(t.center(w), Interaction.class, e -> {
            e.setPersistent(false);
            e.setInteractionWidth(tier.hitboxWidth());
            e.setInteractionHeight(tier.hitboxHeight());
            e.setResponsive(true);
            e.getPersistentDataContainer().set(plugin.turretKey(), PersistentDataType.STRING, t.id().toString());
        });
        t.hitbox(hitbox);
        byHitbox.put(hitbox.getUniqueId(), t);
        t.visual(createVisual(t, tier, w));
        active.add(t);
    }

    public void deactivate(Turret t) {
        if (!active.remove(t)) return;
        if (t.visual() != null) {
            t.visual().remove();
            t.visual(null);
        }
        Interaction hitbox = t.hitbox();
        if (hitbox != null) {
            byHitbox.remove(hitbox.getUniqueId());
            hitbox.remove();
            t.hitbox(null);
        }
        t.targetId(null);
    }

    public void activateLoaded() {
        for (Turret t : List.copyOf(byId.values())) activate(t);
    }

    public void deactivateAll() {
        for (Turret t : List.copyOf(active)) deactivate(t);
        warned.clear();
    }

    public void chunkLoaded(Chunk chunk) {
        List<Turret> list = byChunk.get(new ChunkKey(chunk.getWorld().getName(), chunk.getX(), chunk.getZ()));
        if (list != null) for (Turret t : List.copyOf(list)) activate(t);
    }

    public void chunkUnloaded(Chunk chunk) {
        List<Turret> list = byChunk.get(new ChunkKey(chunk.getWorld().getName(), chunk.getX(), chunk.getZ()));
        if (list != null) for (Turret t : List.copyOf(list)) deactivate(t);
    }

    public void worldUnloaded(World world) {
        for (Turret t : List.copyOf(active)) if (t.world().equals(world.getName())) deactivate(t);
    }

    /** Re-create models, e.g. after BetterModel or ItemsAdder reloaded their content. */
    public void refreshVisuals() {
        for (Turret t : active) {
            World w = Bukkit.getWorld(t.world());
            TierSettings tier = plugin.settings().tier(t.tier());
            if (w == null || tier == null) continue;
            if (t.visual() != null) t.visual().remove();
            t.visual(createVisual(t, tier, w));
        }
    }

    public void tickVisuals() {
        for (Turret t : active) if (t.visual() != null) t.visual().tick();
    }

    private void syncCollision(Turret t, World w) {
        Block block = w.getBlockAt(t.x(), t.y(), t.z());
        if (plugin.settings().collision) {
            if (block.getType().isAir()) block.setType(Material.BARRIER, false);
        } else if (block.getType() == Material.BARRIER) {
            block.setType(Material.AIR, false);
        }
    }

    private TurretVisual createVisual(Turret t, TierSettings tier, World w) {
        Settings.VisualMode mode = plugin.settings().visualMode;
        Location base = t.base(w);
        BetterModelHook betterModel = plugin.betterModel();
        if (betterModel != null && (mode == Settings.VisualMode.AUTO || mode == Settings.VisualMode.BETTERMODEL)) {
            TurretVisual visual = betterModel.create(base, t.yaw(), tier.betterModel());
            if (visual != null) return visual;
            if (betterModel.isLoaded() && warned.add("bm:" + tier.betterModel())) {
                plugin.getLogger().warning("Модель BetterModel '" + tier.betterModel()
                        + "' не загружена, показываю предмет. Проверьте plugins/BetterModel/models и выполните /bettermodel reload.");
            }
        }
        ItemStack item = null;
        ItemsAdderHook itemsAdder = plugin.itemsAdder();
        if (itemsAdder != null && mode != Settings.VisualMode.VANILLA) item = itemsAdder.item(tier.itemsAdderItem());
        if (item == null) item = new ItemStack(tier.material());
        return DisplayVisual.spawn(base, t.yaw(), item, tier.displayScale(), plugin.turretKey(), t.id());
    }
}
