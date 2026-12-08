package ru.lunarix.referal;

import org.bukkit.plugin.java.JavaPlugin;

public final class LunarixReferal extends JavaPlugin {

    private static final long AUTOSAVE_PERIOD_TICKS = 20L * 60 * 5;

    private Settings settings;
    private DataStore store;
    private ReferralService service;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        settings = Settings.load(getConfig(), getLogger());

        store = new DataStore(getDataFolder().toPath().resolve("data.yml"), getLogger());
        store.load();

        Messages messages = new Messages(this);
        service = new ReferralService(this, store, messages);

        getServer().getPluginManager().registerEvents(new JoinListener(this, service), this);
        registerCommand("ref", "Реферальная система: /ref <ник>", new RefCommand(this, service, messages));
        getServer().getScheduler().runTaskTimer(this, store::saveIfDirty, AUTOSAVE_PERIOD_TICKS, AUTOSAVE_PERIOD_TICKS);

        // Плагин могли включить при игроках онлайн (например, через /reload)
        getServer().getOnlinePlayers().forEach(player -> {
            service.track(player);
            service.deliverOnJoin(player);
        });
    }

    @Override
    public void onDisable() {
        if (store != null) {
            store.close();
        }
    }

    void reloadSettings() {
        reloadConfig();
        settings = Settings.load(getConfig(), getLogger());
        // Новые ступени наград сразу выдаются тем, кто уже их достиг и сейчас онлайн
        getServer().getOnlinePlayers().forEach(service::deliverPending);
    }

    Settings settings() {
        return settings;
    }
}
