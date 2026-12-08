package ru.lunarix.jackpack.item;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import ru.lunarix.jackpack.LunarixJackpack;
import ru.lunarix.jackpack.config.ComponentType;
import ru.lunarix.jackpack.config.JetpackTier;
import ru.lunarix.jackpack.config.Settings;

/** Creates and recognises jetpacks and parts; identity is stored in the item's persistent data, never its name. */
public final class ItemFactory {

    /** Inert base item for parts: not placeable, not usable, not a fuel. The look comes from item_model. */
    public static final Material COMPONENT_MATERIAL = Material.IRON_NUGGET;

    private final LunarixJackpack plugin;
    private final NamespacedKey jetpackKey;
    private final NamespacedKey componentKey;

    public ItemFactory(LunarixJackpack plugin) {
        this.plugin = plugin;
        this.jetpackKey = new NamespacedKey(plugin, "jetpack");
        this.componentKey = new NamespacedKey(plugin, "component");
    }

    public ItemStack jetpack(JetpackTier tier) {
        ItemStack item = ItemStack.of(tier.material());
        item.editMeta(meta -> {
            meta.itemName(tier.name());
            meta.lore(tier.lore());
            meta.setEnchantmentGlintOverride(true);
            if (tier.model() != null) {
                meta.setItemModel(tier.model());
            }
            meta.getPersistentDataContainer().set(jetpackKey, PersistentDataType.STRING, tier.id());
        });
        return item;
    }

    public ItemStack component(ComponentType type) {
        ItemStack item = ItemStack.of(COMPONENT_MATERIAL);
        item.editMeta(meta -> {
            meta.itemName(type.name());
            meta.lore(type.lore());
            meta.setEnchantmentGlintOverride(true);
            if (type.model() != null) {
                meta.setItemModel(type.model());
            }
            meta.getPersistentDataContainer().set(componentKey, PersistentDataType.STRING, type.id());
        });
        return item;
    }

    /** @return the item, or null when the referenced jetpack tier or part is not configured */
    public ItemStack create(ItemRef ref, int amount) {
        ItemStack item = switch (ref.kind()) {
            case VANILLA -> ItemStack.of(ref.material());
            case JETPACK -> {
                JetpackTier tier = settings().tiers().get(ref.id());
                yield tier == null ? null : jetpack(tier);
            }
            case COMPONENT -> {
                ComponentType type = settings().components().get(ref.id());
                yield type == null ? null : component(type);
            }
        };
        if (item != null) {
            item.setAmount(amount);
        }
        return item;
    }

    /** The material the vanilla recipe system sees for this reference, or null if it is not configured. */
    public Material baseMaterial(ItemRef ref) {
        return switch (ref.kind()) {
            case VANILLA -> ref.material();
            case JETPACK -> {
                JetpackTier tier = settings().tiers().get(ref.id());
                yield tier == null ? null : tier.material();
            }
            case COMPONENT -> settings().components().containsKey(ref.id()) ? COMPONENT_MATERIAL : null;
        };
    }

    /** Plain materials only accept plain items, so a jetpack or part can never stand in for its base item. */
    public boolean matches(ItemRef ref, ItemStack item) {
        if (item == null || item.isEmpty()) {
            return false;
        }
        return switch (ref.kind()) {
            case VANILLA -> item.getType() == ref.material() && !isCustom(item);
            case JETPACK -> ref.id().equals(jetpackTier(item));
            case COMPONENT -> ref.id().equals(componentId(item));
        };
    }

    public Component displayName(ItemRef ref) {
        return switch (ref.kind()) {
            case VANILLA -> Component.translatable(ref.material());
            case JETPACK -> {
                JetpackTier tier = settings().tiers().get(ref.id());
                yield tier == null ? Component.text(ref.id()) : tier.name();
            }
            case COMPONENT -> {
                ComponentType type = settings().components().get(ref.id());
                yield type == null ? Component.text(ref.id()) : type.name();
            }
        };
    }

    public String jetpackTier(ItemStack item) {
        return read(item, jetpackKey);
    }

    public String componentId(ItemStack item) {
        return read(item, componentKey);
    }

    public boolean isCustom(ItemStack item) {
        return jetpackTier(item) != null || componentId(item) != null;
    }

    /** Ids accepted by /jetpack give: jetpack tiers first, then parts. */
    public List<String> giveableIds() {
        List<String> ids = new ArrayList<>(settings().tiers().keySet());
        settings().components().keySet().stream().filter(id -> !ids.contains(id)).forEach(ids::add);
        return ids;
    }

    /** Accepts {@code weak}, {@code jet_engine}, {@code jetpack:weak} or {@code component:jet_engine}. */
    public ItemRef resolveGiveable(String input) {
        String id = input.trim().toLowerCase(Locale.ROOT);
        if (id.contains(":")) {
            try {
                ItemRef ref = ItemRef.parse(id);
                return ref.isCustom() && baseMaterial(ref) != null ? ref : null;
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        if (settings().tiers().containsKey(id)) {
            return ItemRef.jetpack(id);
        }
        if (settings().components().containsKey(id)) {
            return ItemRef.component(id);
        }
        return null;
    }

    /** Gives items split into valid stack sizes; whatever does not fit is dropped at the player's feet. */
    public void give(Player player, ItemRef ref, int amount) {
        ItemStack prototype = create(ref, 1);
        if (prototype == null) {
            return;
        }
        List<ItemStack> stacks = new ArrayList<>();
        int left = amount;
        while (left > 0) {
            int size = Math.min(left, prototype.getMaxStackSize());
            ItemStack stack = prototype.clone();
            stack.setAmount(size);
            stacks.add(stack);
            left -= size;
        }
        player.getInventory().addItem(stacks.toArray(ItemStack[]::new)).values()
            .forEach(overflow -> player.getWorld().dropItem(player.getLocation(), overflow));
    }

    private static String read(ItemStack item, NamespacedKey key) {
        if (item == null || item.isEmpty()) {
            return null;
        }
        return item.getPersistentDataContainer().get(key, PersistentDataType.STRING);
    }

    private Settings settings() {
        return plugin.settings();
    }
}
