package ru.lunarix.pvo.hook;

import dev.lone.itemsadder.api.CustomStack;
import dev.lone.itemsadder.api.Events.ItemsAdderLoadDataEvent;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;
import ru.lunarix.pvo.LunarixPVO;

/** ItemsAdder integration. Only loaded when ItemsAdder is installed. */
public final class ItemsAdderHook implements Listener {

    private final LunarixPVO plugin;

    public ItemsAdderHook(LunarixPVO plugin) {
        this.plugin = plugin;
        CustomStack.class.getName(); // fail fast if the API is missing
    }

    public void register() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    /** @return a copy of the custom item, or null if the id is empty or not loaded yet */
    public ItemStack item(String id) {
        if (id == null || id.isBlank()) return null;
        CustomStack stack = CustomStack.getInstance(id);
        return stack == null ? null : stack.getItemStack();
    }

    /** @return the namespaced id ("namespace:id") of an ItemsAdder item, or null */
    public String idOf(ItemStack item) {
        CustomStack stack = CustomStack.byItemStack(item);
        return stack == null ? null : stack.getNamespacedID();
    }

    /** Items become available only after ItemsAdder loads its data (also after /iareload). */
    @EventHandler
    public void onLoad(ItemsAdderLoadDataEvent event) {
        Bukkit.getScheduler().runTask(plugin, () -> plugin.turrets().refreshVisuals());
    }
}
