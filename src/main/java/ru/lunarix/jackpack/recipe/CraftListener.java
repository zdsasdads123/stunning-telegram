package ru.lunarix.jackpack.recipe;

import org.bukkit.block.Crafter;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.CrafterCraftEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.Recipe;
import org.bukkit.inventory.SmithingInventory;
import org.bukkit.inventory.SmithingTransformRecipe;
import ru.lunarix.jackpack.LunarixJackpack;
import ru.lunarix.jackpack.item.ItemFactory;

/**
 * Guards crafting: plugin recipes only work with the real parts, and parts or jetpacks cannot be
 * used up in vanilla recipes (crafting table, crafter, smithing upgrade, anvil merging).
 */
public final class CraftListener implements Listener {

    private final LunarixJackpack plugin;

    public CraftListener(LunarixJackpack plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        ItemStack[] matrix = event.getInventory().getMatrix();
        Recipe recipe = event.getRecipe();
        boolean ours = plugin.recipes().isOurs(recipe);
        if (!ours && !containsCustom(matrix)) {
            return;
        }
        event.getInventory().setResult(ours ? plugin.recipes().resultFor(matrix) : null);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCrafterCraft(CrafterCraftEvent event) {
        if (!(event.getBlock().getState(false) instanceof Crafter crafter)) {
            return;
        }
        ItemStack[] matrix = crafter.getInventory().getContents();
        boolean ours = plugin.recipes().isOurs(event.getRecipe());
        if (!ours && !containsCustom(matrix)) {
            return;
        }
        ItemStack result = ours ? plugin.recipes().resultFor(matrix) : null;
        if (result == null) {
            event.setCancelled(true);
        } else {
            event.setResult(result);
        }
    }

    /** Netherite upgrades would turn a jetpack into a different armor without changing its level; trims stay allowed. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareSmithing(PrepareSmithingEvent event) {
        SmithingInventory inventory = event.getInventory();
        if (!(inventory.getRecipe() instanceof SmithingTransformRecipe)) {
            return;
        }
        ItemFactory items = plugin.items();
        if (items.isCustom(inventory.getInputTemplate())
            || items.isCustom(inventory.getInputEquipment())
            || items.isCustom(inventory.getInputMineral())) {
            event.setResult(null);
        }
    }

    /** Renaming, enchanting and repairing with ingots stay allowed; sacrificing a jetpack or part does not. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPrepareAnvil(PrepareAnvilEvent event) {
        if (plugin.items().isCustom(event.getInventory().getSecondItem())) {
            event.setResult(null);
        }
    }

    private boolean containsCustom(ItemStack[] matrix) {
        for (ItemStack item : matrix) {
            if (plugin.items().isCustom(item)) {
                return true;
            }
        }
        return false;
    }
}
