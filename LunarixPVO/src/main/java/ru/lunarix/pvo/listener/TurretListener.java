package ru.lunarix.pvo.listener;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.ChunkLoadEvent;
import org.bukkit.event.world.ChunkUnloadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import ru.lunarix.pvo.LunarixPVO;
import ru.lunarix.pvo.config.Messages;
import ru.lunarix.pvo.config.Settings;
import ru.lunarix.pvo.config.TierSettings;
import ru.lunarix.pvo.turret.Turret;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Clicks and hits on the turret hitbox, explosions, protection of the turret block, chunk loading. */
public final class TurretListener implements Listener {

    private final LunarixPVO plugin;
    private final Map<UUID, Long> lastHit = new HashMap<>();

    public TurretListener(LunarixPVO plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEntityEvent event) {
        Turret turret = plugin.turrets().byHitbox(event.getRightClicked());
        if (turret == null) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        Player player = event.getPlayer();
        boolean owner = player.getUniqueId().equals(turret.owner());
        if (player.isSneaking() && (owner || player.hasPermission("lunarixpvo.admin"))) {
            plugin.turrets().pickUp(turret, player);
            return;
        }
        TierSettings tier = plugin.settings().tier(turret.tier());
        if (tier == null) return;
        plugin.messages().send(player, "info",
                Placeholder.parsed("tier", tier.name()),
                Placeholder.unparsed("owner", turret.ownerName()),
                Placeholder.unparsed("health", Messages.num(Math.ceil(turret.health()))),
                Placeholder.unparsed("max_health", Messages.num(tier.maxHealth())),
                Placeholder.unparsed("range", Messages.num(tier.range())));
    }

    /** Interaction entities report left clicks as damage; respect other plugins (e.g. region protection) cancelling it. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        Turret turret = plugin.turrets().byHitbox(event.getEntity());
        if (turret == null) return;
        event.setCancelled(true);
        Player attacker = event.getDamager() instanceof Player p ? p
                : event.getDamager() instanceof Projectile projectile && projectile.getShooter() instanceof Player p ? p : null;
        if (attacker == null || attacker.getGameMode() == GameMode.SPECTATOR) return;
        if (attacker.getUniqueId().equals(turret.owner()) || plugin.friends().isFriend(turret.owner(), attacker.getUniqueId())) {
            plugin.messages().actionBar(attacker, "own-turret-hit");
            return;
        }
        plugin.turrets().damage(turret, meleeDamage(attacker), attacker);
    }

    /** Weapon damage scaled by attack charge like vanilla; the server never resets the charge for interaction hits. */
    private double meleeDamage(Player player) {
        AttributeInstance damage = player.getAttribute(Attribute.ATTACK_DAMAGE);
        AttributeInstance speed = player.getAttribute(Attribute.ATTACK_SPEED);
        double base = damage != null ? damage.getValue() : 1.0;
        double cooldownTicks = 20.0 / Math.max(0.1, speed != null ? speed.getValue() : 4.0);
        long now = Bukkit.getCurrentTick();
        Long last = lastHit.put(player.getUniqueId(), now);
        double charge = last == null ? 1.0 : Math.min(1.0, (now - last) / cooldownTicks);
        return Math.max(0.5, base * (0.2 + 0.8 * charge * charge));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        Player source = event.getEntity() instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p ? p : null;
        explode(event.getLocation(), source);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        explode(event.getBlock().getLocation().add(0.5, 0.5, 0.5), null);
    }

    private void explode(Location at, Player source) {
        Settings settings = plugin.settings();
        if (settings.explosionDamage <= 0) return;
        for (Turret turret : plugin.turrets().near(at, settings.explosionRadius)) {
            if (source != null && (source.getUniqueId().equals(turret.owner())
                    || plugin.friends().isFriend(turret.owner(), source.getUniqueId()))) continue;
            double dx = turret.x() + 0.5 - at.getX(), dy = turret.y() + 0.5 - at.getY(), dz = turret.z() + 0.5 - at.getZ();
            double falloff = 1.0 - Math.sqrt(dx * dx + dy * dy + dz * dz) / (settings.explosionRadius + 1.0);
            plugin.turrets().damage(turret, settings.explosionDamage * falloff, source);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        if (plugin.turrets().at(event.getBlock()) != null) event.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (plugin.turrets().at(event.getBlockPlaced()) != null) event.setCancelled(true);
    }

    @EventHandler
    public void onChunkLoad(ChunkLoadEvent event) {
        Chunk chunk = event.getChunk();
        if (!plugin.turrets().hasTurrets(chunk)) return;
        // spawn on the next tick, once the chunk is fully in the world
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (chunk.isLoaded()) plugin.turrets().chunkLoaded(chunk);
        });
    }

    @EventHandler
    public void onChunkUnload(ChunkUnloadEvent event) {
        if (plugin.turrets().hasTurrets(event.getChunk())) plugin.turrets().chunkUnloaded(event.getChunk());
    }

    @EventHandler
    public void onWorldUnload(WorldUnloadEvent event) {
        plugin.turrets().worldUnloaded(event.getWorld());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastHit.remove(event.getPlayer().getUniqueId());
        forgetModels(event.getPlayer());
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        forgetModels(event.getPlayer());
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        forgetModels(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Location from = event.getFrom(), to = event.getTo();
        double view = plugin.settings().viewDistance;
        if (!from.getWorld().equals(to.getWorld()) || from.distanceSquared(to) > view * view) forgetModels(event.getPlayer());
    }

    private void forgetModels(Player player) {
        if (plugin.betterModel() != null) plugin.betterModel().forget(player);
    }
}
