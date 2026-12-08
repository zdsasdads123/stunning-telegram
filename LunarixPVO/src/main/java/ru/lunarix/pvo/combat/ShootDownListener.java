package ru.lunarix.pvo.combat;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import ru.lunarix.pvo.LunarixPVO;
import ru.lunarix.pvo.config.Settings;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** "Shooting down": a hit folds the elytra / turns off flight and keeps them off for a few seconds. */
public final class ShootDownListener implements Listener {

    private final LunarixPVO plugin;
    private final Map<UUID, Long> groundedUntil = new HashMap<>();

    public ShootDownListener(LunarixPVO plugin) {
        this.plugin = plugin;
    }

    public void hit(Player player) {
        Settings settings = plugin.settings();
        boolean downed = false;
        if (settings.stopElytra && player.isGliding()) {
            player.setGliding(false);
            downed = true;
        }
        if (settings.stopFlight && player.isFlying()) {
            player.setFlying(false);
            downed = true;
        }
        if (!downed) return;
        if (settings.groundTicks > 0) groundedUntil.put(player.getUniqueId(), (long) Bukkit.getCurrentTick() + settings.groundTicks);
        plugin.messages().actionBar(player, "shot-down");
    }

    public boolean isGrounded(Player player) {
        Long until = groundedUntil.get(player.getUniqueId());
        if (until == null) return false;
        if (Bukkit.getCurrentTick() <= until) return true;
        groundedUntil.remove(player.getUniqueId());
        return false;
    }

    @EventHandler(ignoreCancelled = true)
    public void onGlide(EntityToggleGlideEvent event) {
        if (event.isGliding() && event.getEntity() instanceof Player player && isGrounded(player)) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onFlight(PlayerToggleFlightEvent event) {
        if (event.isFlying() && isGrounded(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        groundedUntil.remove(event.getPlayer().getUniqueId());
    }
}
