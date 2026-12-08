package ru.lunarix.jackpack.menu;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import ru.lunarix.jackpack.LunarixJackpack;
import ru.lunarix.jackpack.config.Messages;
import ru.lunarix.jackpack.item.ItemRef;
import ru.lunarix.jackpack.recipe.JetpackRecipe;

/** Read-only recipe book: /jetpack recipes. Clicking a part inside a recipe opens that part's recipe. */
public final class RecipeMenu implements Listener {

    private static final int SIZE = 54;
    private static final int[] JETPACK_SLOTS_FOR_THREE = {11, 13, 15};
    private static final int FIRST_JETPACK_SLOT = 10;
    private static final int[] COMPONENT_SLOTS = {28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
    private static final int INFO_SLOT = 49;
    private static final int[] GRID_SLOTS = {10, 11, 12, 19, 20, 21, 28, 29, 30};
    private static final int WORKBENCH_SLOT = 23;
    private static final int RESULT_SLOT = 25;
    private static final int BACK_SLOT = 49;

    private final LunarixJackpack plugin;

    public RecipeMenu(LunarixJackpack plugin) {
        this.plugin = plugin;
    }

    public void openMain(Player player) {
        Holder holder = new Holder();
        Inventory inventory = Bukkit.createInventory(holder, SIZE, messages().get("menu-title"));
        holder.inventory = inventory;
        fill(inventory);

        List<JetpackRecipe> jetpacks = new ArrayList<>();
        List<JetpackRecipe> components = new ArrayList<>();
        for (JetpackRecipe recipe : plugin.recipes().all()) {
            (recipe.result().kind() == ItemRef.Kind.JETPACK ? jetpacks : components).add(recipe);
        }
        for (int i = 0; i < jetpacks.size() && i < 7; i++) {
            int slot = jetpacks.size() == 3 ? JETPACK_SLOTS_FOR_THREE[i] : FIRST_JETPACK_SLOT + i;
            place(holder, slot, jetpacks.get(i));
        }
        for (int i = 0; i < components.size() && i < COMPONENT_SLOTS.length; i++) {
            place(holder, COMPONENT_SLOTS[i], components.get(i));
        }
        inventory.setItem(INFO_SLOT, icon(Material.BOOK, messages().get("menu-info-name"),
            messages().list("menu-info-lore", Placeholder.unparsed("height", formatHeight()))));
        player.openInventory(inventory);
    }

    public void openRecipe(Player player, JetpackRecipe recipe) {
        Holder holder = new Holder();
        Component title = messages().get("recipe-title",
            Placeholder.component("item", plugin.items().displayName(recipe.result())));
        Inventory inventory = Bukkit.createInventory(holder, SIZE, title);
        holder.inventory = inventory;
        fill(inventory);
        for (int slot : GRID_SLOTS) {
            inventory.setItem(slot, null);
        }

        int offsetX = (3 - recipe.width()) / 2;
        int offsetY = (3 - recipe.height()) / 2;
        for (int y = 0; y < recipe.height(); y++) {
            for (int x = 0; x < recipe.width(); x++) {
                ItemRef ref = recipe.cell(x, y);
                if (ref == null) {
                    continue;
                }
                int slot = GRID_SLOTS[(y + offsetY) * 3 + x + offsetX];
                ItemStack item = plugin.items().create(ref, 1);
                JetpackRecipe subRecipe = ref.isCustom() ? plugin.recipes().findByResult(ref) : null;
                if (subRecipe != null) {
                    appendLore(item, messages().list("menu-ingredient-hint"));
                    holder.actions.put(slot, clicker -> openRecipe(clicker, subRecipe));
                }
                inventory.setItem(slot, item);
            }
        }
        inventory.setItem(WORKBENCH_SLOT, icon(Material.CRAFTING_TABLE, messages().get("menu-workbench"), List.of()));
        inventory.setItem(RESULT_SLOT, plugin.items().create(recipe.result(), recipe.amount()));
        inventory.setItem(BACK_SLOT, icon(Material.ARROW, messages().get("menu-back"), List.of()));
        holder.actions.put(BACK_SLOT, this::openMain);
        player.openInventory(inventory);
    }

    public void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder(false) instanceof Holder) {
                player.closeInventory();
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder(false) instanceof Holder holder)) {
            return;
        }
        event.setCancelled(true);
        int slot = event.getRawSlot();
        if (slot < 0 || slot >= event.getView().getTopInventory().getSize()) {
            return;
        }
        Consumer<Player> action = holder.actions.get(slot);
        if (action != null && event.getWhoClicked() instanceof Player player) {
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
            // Opening another inventory inside a click event is unsafe; do it on the next tick.
            Bukkit.getScheduler().runTask(plugin, () -> action.accept(player));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder(false) instanceof Holder) {
            event.setCancelled(true);
        }
    }

    private void place(Holder holder, int slot, JetpackRecipe recipe) {
        ItemStack item = plugin.items().create(recipe.result(), recipe.amount());
        appendLore(item, messages().list("menu-open-hint"));
        holder.inventory.setItem(slot, item);
        holder.actions.put(slot, player -> openRecipe(player, recipe));
    }

    private static void fill(Inventory inventory) {
        ItemStack filler = ItemStack.of(Material.GRAY_STAINED_GLASS_PANE);
        filler.editMeta(meta -> meta.setHideTooltip(true));
        for (int slot = 0; slot < inventory.getSize(); slot++) {
            inventory.setItem(slot, filler);
        }
    }

    private static ItemStack icon(Material material, Component name, List<Component> lore) {
        ItemStack item = ItemStack.of(material);
        item.editMeta(meta -> {
            meta.itemName(name);
            meta.lore(lore);
        });
        return item;
    }

    private static void appendLore(ItemStack item, List<Component> lines) {
        if (item == null || lines.isEmpty()) {
            return;
        }
        item.editMeta(meta -> {
            List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.addAll(lines);
            meta.lore(lore);
        });
    }

    private String formatHeight() {
        double height = plugin.settings().launchHeight();
        return height == Math.rint(height) ? String.valueOf((long) height) : String.valueOf(height);
    }

    private Messages messages() {
        return plugin.messages();
    }

    private static final class Holder implements InventoryHolder {

        private final Map<Integer, Consumer<Player>> actions = new HashMap<>();
        private Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
