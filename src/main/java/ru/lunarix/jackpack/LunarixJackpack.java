package ru.lunarix.jackpack;

import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.File;
import java.util.List;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;
import ru.lunarix.jackpack.command.JetpackCommand;
import ru.lunarix.jackpack.config.Messages;
import ru.lunarix.jackpack.config.Settings;
import ru.lunarix.jackpack.flight.FlightListener;
import ru.lunarix.jackpack.flight.FuelManager;
import ru.lunarix.jackpack.flight.JetpackManager;
import ru.lunarix.jackpack.item.ItemFactory;
import ru.lunarix.jackpack.menu.RecipeMenu;
import ru.lunarix.jackpack.recipe.CraftListener;
import ru.lunarix.jackpack.recipe.RecipeManager;

public final class LunarixJackpack extends JavaPlugin {

    public static final String PERMISSION_USE = "lunarixjackpack.use";
    public static final String PERMISSION_ADMIN = "lunarixjackpack.admin";

    private Settings settings;
    private Messages messages;
    private ItemFactory items;
    private FuelManager fuel;
    private RecipeManager recipes;
    private JetpackManager jetpacks;
    private RecipeMenu menu;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        if (!new File(getDataFolder(), "recipes.yml").exists()) {
            saveResource("recipes.yml", false);
        }

        items = new ItemFactory(this);
        fuel = new FuelManager(this);
        recipes = new RecipeManager(this);
        jetpacks = new JetpackManager(this);
        menu = new RecipeMenu(this);
        loadConfiguration();

        PluginManager pluginManager = getServer().getPluginManager();
        pluginManager.registerEvents(new FlightListener(jetpacks), this);
        pluginManager.registerEvents(new CraftListener(this), this);
        pluginManager.registerEvents(menu, this);

        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
            event.registrar().register(JetpackCommand.create(this), "Джетпаки LunarixJackpack", List.of("jp")));

        jetpacks.start();
        getServer().getOnlinePlayers().forEach(jetpacks::recover);
    }

    @Override
    public void onDisable() {
        if (jetpacks != null) {
            jetpacks.shutdown();
        }
        if (menu != null) {
            menu.closeAll();
        }
        if (recipes != null) {
            recipes.unregister(false);
        }
    }

    public void reload() {
        reloadConfig();
        loadConfiguration();
    }

    private void loadConfiguration() {
        settings = Settings.load(getConfig(), getLogger());
        messages = new Messages(getConfig());
        recipes.load(YamlConfiguration.loadConfiguration(new File(getDataFolder(), "recipes.yml")));
        getLogger().info("Загружено: уровней джетпаков — " + settings.tiers().size()
            + ", деталей — " + settings.components().size()
            + ", видов топлива — " + settings.fuel().size()
            + ", рецептов — " + recipes.all().size() + ".");
    }

    public Settings settings() {
        return settings;
    }

    public Messages messages() {
        return messages;
    }

    public ItemFactory items() {
        return items;
    }

    public FuelManager fuel() {
        return fuel;
    }

    public RecipeManager recipes() {
        return recipes;
    }

    public JetpackManager jetpacks() {
        return jetpacks;
    }

    public RecipeMenu menu() {
        return menu;
    }
}
