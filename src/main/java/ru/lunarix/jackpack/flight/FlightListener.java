package ru.lunarix.jackpack.flight;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerInputEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import ru.lunarix.jackpack.flight.JetpackManager.StopReason;

public final class FlightListener implements Listener {

    private final JetpackManager jetpacks;

    public FlightListener(JetpackManager jetpacks) {
        this.jetpacks = jetpacks;
    }

    @EventHandler
    public void onInput(PlayerInputEvent event) {
        jetpacks.handleInput(event.getPlayer(), event.getInput());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        jetpacks.recover(event.getPlayer());
    }

    /** Ends the session before the player data is saved, so nobody logs in with leftover flight. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        jetpacks.stop(event.getPlayer(), StopReason.SILENT);
        jetpacks.forget(event.getPlayer());
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        jetpacks.stop(event.getEntity(), StopReason.SILENT);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        jetpacks.stop(event.getPlayer(), StopReason.SILENT);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        jetpacks.handleWorldChange(event.getPlayer());
    }
}
