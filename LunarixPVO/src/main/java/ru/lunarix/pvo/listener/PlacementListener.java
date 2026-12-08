package ru.lunarix.pvo.listener;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.BoundingBox;
import ru.lunarix.pvo.LunarixPVO;
import ru.lunarix.pvo.config.Messages;
import ru.lunarix.pvo.config.Settings;
import ru.lunarix.pvo.config.TierSettings;

/** Right-clicking a block with a turret item places the turret. */
public final class PlacementListener implements Listener {

    private final LunarixPVO plugin;

    public PlacementListener(LunarixPVO plugin) {
        this.plugin = plugin;
    }

    // Material#isInteractable is deprecated in favour of the still-experimental BlockType API.
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null || event.getHand() == null) return;
        TierSettings tier = plugin.items().tierOf(event.getItem());
        if (tier == null) return;
        Player player = event.getPlayer();
        if (event.getHand() == EquipmentSlot.OFF_HAND && plugin.items().tierOf(player.getInventory().getItemInMainHand()) != null) {
            event.setCancelled(true);
            return;
        }
        Block clicked = event.getClickedBlock();
        // let chests, doors and buttons work as usual unless the player sneaks, like vanilla block placement
        if (!player.isSneaking() && clicked.getType().isInteractable()) return;
        boolean denied = event.useItemInHand() == Event.Result.DENY;
        event.setCancelled(true); // the turret item itself must never be placed or used
        if (denied) return;
        place(player, event.getHand(), tier, clicked, event.getBlockFace());
    }

    private void place(Player player, EquipmentSlot hand, TierSettings tier, Block clicked, BlockFace face) {
        Settings settings = plugin.settings();
        Messages messages = plugin.messages();
        if (!player.hasPermission("lunarixpvo.place")) {
            messages.send(player, "no-permission");
            return;
        }
        Block target = clicked.isReplaceable() && !clicked.isLiquid() ? clicked : clicked.getRelative(face);
        if (settings.disabledWorlds.contains(target.getWorld().getName())) {
            messages.send(player, "world-disabled");
            return;
        }
        if (!target.isReplaceable() || target.isLiquid() || plugin.turrets().at(target) != null
                || target.getY() >= target.getWorld().getMaxHeight() - 1) {
            messages.send(player, "cannot-place-here");
            return;
        }
        if (settings.requireSolidGround && !target.getRelative(BlockFace.DOWN).getType().isSolid()) {
            messages.send(player, "need-solid-ground");
            return;
        }
        Location center = target.getLocation().add(0.5, 0.5, 0.5);
        if (settings.minDistance > 0 && !plugin.turrets().near(center, settings.minDistance).isEmpty()) {
            messages.send(player, "too-close");
            return;
        }
        if (!target.getWorld().getNearbyEntities(BoundingBox.of(target), e -> e instanceof LivingEntity).isEmpty()) {
            messages.send(player, "cannot-place-here");
            return;
        }
        if (!player.hasPermission("lunarixpvo.admin") && settings.maxPerPlayer > 0
                && plugin.turrets().countOwned(player.getUniqueId()) >= settings.maxPerPlayer) {
            messages.send(player, "limit-reached", Placeholder.unparsed("max", Integer.toString(settings.maxPerPlayer)));
            return;
        }
        ItemStack item = player.getInventory().getItem(hand);
        if (!canBuild(player, target, clicked, item, hand)) {
            messages.send(player, "no-build-permission");
            return;
        }

        double health = plugin.items().healthOf(item, tier);
        plugin.turrets().create(target, tier, player, player.getLocation().getYaw(), health);
        if (player.getGameMode() != GameMode.CREATIVE) item.setAmount(item.getAmount() - 1);

        target.getWorld().playSound(center, "minecraft:block.anvil.place", SoundCategory.BLOCKS, 0.6f, 1.2f);
        target.getWorld().spawnParticle(Particle.CLOUD, center, 12, 0.4, 0.3, 0.4, 0.02);
        messages.send(player, "placed", Placeholder.parsed("tier", tier.name()));
    }

    /**
     * Asks protection plugins (WorldGuard, GriefPrevention, Towny...) through a regular BlockPlaceEvent.
     * The barrier is placed first so listeners see a real block; it stays as the turret's collision block.
     */
    private boolean canBuild(Player player, Block target, Block against, ItemStack item, EquipmentSlot hand) {
        BlockState replaced = target.getState();
        target.setType(Material.BARRIER, false);
        BlockPlaceEvent check = new BlockPlaceEvent(target, replaced, against, item, player, true, hand);
        Bukkit.getPluginManager().callEvent(check);
        boolean allowed = !check.isCancelled() && check.canBuild();
        if (!allowed || !plugin.settings().collision) replaced.update(true, false);
        return allowed;
    }
}
