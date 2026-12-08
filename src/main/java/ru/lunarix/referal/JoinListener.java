package ru.lunarix.referal;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public final class JoinListener implements Listener {

    private static final long DELIVERY_DELAY_TICKS = 40L;

    private final LunarixReferal plugin;
    private final ReferralService service;

    JoinListener(LunarixReferal plugin, ReferralService service) {
        this.plugin = plugin;
        this.service = service;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        service.track(player);
        // Задержка, чтобы уведомления не потерялись среди сообщений при входе
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                service.deliverOnJoin(player);
            }
        }, DELIVERY_DELAY_TICKS);
    }
}
