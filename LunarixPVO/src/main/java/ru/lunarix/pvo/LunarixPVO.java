package ru.lunarix.pvo;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import ru.lunarix.pvo.combat.MissileTask;
import ru.lunarix.pvo.combat.ShootDownListener;
import ru.lunarix.pvo.combat.TargetingTask;
import ru.lunarix.pvo.command.PvoCommand;
import ru.lunarix.pvo.config.Messages;
import ru.lunarix.pvo.config.Settings;
import ru.lunarix.pvo.friend.FriendStore;
import ru.lunarix.pvo.hook.AssetInstaller;
import ru.lunarix.pvo.hook.BetterModelHook;
import ru.lunarix.pvo.hook.ItemsAdderHook;
import ru.lunarix.pvo.listener.PlacementListener;
import ru.lunarix.pvo.listener.TurretListener;
import ru.lunarix.pvo.turret.TurretItems;
import ru.lunarix.pvo.turret.TurretManager;

import java.io.File;

public final class LunarixPVO extends JavaPlugin {

    private NamespacedKey turretKey;
    private NamespacedKey tierKey;
    private NamespacedKey healthKey;
    private Settings settings;
    private Messages messages;
    private BetterModelHook betterModel;
    private ItemsAdderHook itemsAdder;
    private FriendStore friends;
    private TurretItems items;
    private TurretManager turrets;
    private MissileTask missiles;
    private ShootDownListener shootDown;
    private TargetingTask targeting;

    @Override
    public void onEnable() {
        turretKey = new NamespacedKey(this, "turret");
        tierKey = new NamespacedKey(this, "tier");
        healthKey = new NamespacedKey(this, "health");
        saveDefaultConfig();
        loadConfiguration();

        PluginManager pm = getServer().getPluginManager();
        if (pm.isPluginEnabled("ItemsAdder")) {
            try {
                itemsAdder = new ItemsAdderHook(this);
            } catch (Throwable t) {
                getLogger().warning("ItemsAdder найден, но его API недоступно: " + t);
            }
        }
        if (pm.isPluginEnabled("BetterModel")) {
            try {
                betterModel = new BetterModelHook(this);
            } catch (Throwable t) {
                getLogger().warning("BetterModel найден, но его API недоступно: " + t);
            }
        }
        installAssets(pm);

        friends = new FriendStore(this);
        items = new TurretItems(this);
        turrets = new TurretManager(this);
        missiles = new MissileTask(this);
        shootDown = new ShootDownListener(this);
        targeting = new TargetingTask(this);

        pm.registerEvents(new PlacementListener(this), this);
        pm.registerEvents(new TurretListener(this), this);
        pm.registerEvents(shootDown, this);
        if (itemsAdder != null) itemsAdder.register();
        if (betterModel != null) betterModel.register();

        PvoCommand command = new PvoCommand(this);
        PluginCommand pvo = getCommand("pvo");
        if (pvo != null) {
            pvo.setExecutor(command);
            pvo.setTabCompleter(command);
        }

        friends.load();
        turrets.load();
        turrets.activateLoaded();
        missiles.runTaskTimer(this, 1L, 1L);
        targeting.start();
        Bukkit.getScheduler().runTaskTimer(this, turrets::tickVisuals, 20L, 10L);
        Bukkit.getScheduler().runTaskTimer(this, turrets::saveIfDirty, 600L, 600L);

        getLogger().info("ПВО загружено: " + turrets.count() + ". BetterModel: " + (betterModel != null ? "да" : "нет")
                + ", ItemsAdder: " + (itemsAdder != null ? "да" : "нет") + ".");
    }

    @Override
    public void onDisable() {
        if (targeting != null) targeting.stop();
        if (missiles != null) missiles.clear();
        if (turrets != null) {
            turrets.deactivateAll();
            turrets.save();
        }
    }

    public void reload() {
        reloadConfig();
        loadConfiguration();
        turrets.deactivateAll();
        turrets.activateLoaded();
        targeting.start();
    }

    private void loadConfiguration() {
        settings = new Settings(getConfig(), getLogger());
        messages = new Messages(getConfig().getConfigurationSection("messages"));
    }

    private void installAssets(PluginManager pm) {
        if (betterModel != null && settings.installBetterModel) {
            Plugin plugin = pm.getPlugin("BetterModel");
            File dir = new File(plugin.getDataFolder(), "models");
            int copied = AssetInstaller.copy(getFile(), "bettermodel/", dir, false, getLogger());
            if (copied > 0) betterModel.onModelsInstalled(copied, dir);
        }
        if (itemsAdder != null && settings.installItemsAdder) {
            Plugin plugin = pm.getPlugin("ItemsAdder");
            File dir = new File(plugin.getDataFolder(), "contents/lunarixpvo");
            int copied = AssetInstaller.copy(getFile(), "itemsadder/lunarixpvo/", dir, true, getLogger());
            if (copied > 0) {
                getLogger().warning("Модели ItemsAdder установлены в " + dir.getPath() + " (" + copied
                        + " файлов). Выполните /iazip, чтобы пересобрать ресурспак.");
            }
        }
    }

    public NamespacedKey turretKey() {
        return turretKey;
    }

    public NamespacedKey tierKey() {
        return tierKey;
    }

    public NamespacedKey healthKey() {
        return healthKey;
    }

    public Settings settings() {
        return settings;
    }

    public Messages messages() {
        return messages;
    }

    /** Null when BetterModel is not installed. */
    public BetterModelHook betterModel() {
        return betterModel;
    }

    /** Null when ItemsAdder is not installed. */
    public ItemsAdderHook itemsAdder() {
        return itemsAdder;
    }

    public FriendStore friends() {
        return friends;
    }

    public TurretItems items() {
        return items;
    }

    public TurretManager turrets() {
        return turrets;
    }

    public MissileTask missiles() {
        return missiles;
    }

    public ShootDownListener shootDown() {
        return shootDown;
    }
}
