package ru.lunarix.jackpack.flight;

import java.util.Map;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import ru.lunarix.jackpack.LunarixJackpack;

/** Burns fuel items (redstone, glowstone blocks, ...) straight from the player's inventory. */
public final class FuelManager {

    private static final int OFF_HAND_SLOT = 40;
    private static final int LAST_STORAGE_SLOT = 35;
    /** Off hand first, then hotbar and main inventory; armor slots are never touched. */
    private static final int[] SLOTS = buildSlots();

    private final LunarixJackpack plugin;

    public FuelManager(LunarixJackpack plugin) {
        this.plugin = plugin;
    }

    /** Total fuel units carried in the off hand and the main inventory. */
    public double availableUnits(Player player) {
        Map<Material, Double> fuel = plugin.settings().fuel();
        PlayerInventory inventory = player.getInventory();
        double total = 0;
        for (int slot : SLOTS) {
            ItemStack item = inventory.getItem(slot);
            Double units = item == null ? null : fuel.get(item.getType());
            if (units != null && !plugin.items().isCustom(item)) {
                total += units * item.getAmount();
            }
        }
        return total;
    }

    /**
     * Removes one fuel item, trying fuel types in config order and the off hand first.
     *
     * @return the fuel units gained, or 0 when the player has no fuel
     */
    public double consumeOne(Player player) {
        PlayerInventory inventory = player.getInventory();
        for (Map.Entry<Material, Double> fuel : plugin.settings().fuel().entrySet()) {
            for (int slot : SLOTS) {
                ItemStack item = inventory.getItem(slot);
                if (item == null || item.getType() != fuel.getKey() || plugin.items().isCustom(item)) {
                    continue;
                }
                int left = item.getAmount() - 1;
                if (left <= 0) {
                    inventory.setItem(slot, null);
                } else {
                    item.setAmount(left);
                    inventory.setItem(slot, item);
                }
                return fuel.getValue();
            }
        }
        return 0;
    }

    private static int[] buildSlots() {
        int[] slots = new int[LAST_STORAGE_SLOT + 2];
        slots[0] = OFF_HAND_SLOT;
        for (int slot = 0; slot <= LAST_STORAGE_SLOT; slot++) {
            slots[slot + 1] = slot;
        }
        return slots;
    }
}
