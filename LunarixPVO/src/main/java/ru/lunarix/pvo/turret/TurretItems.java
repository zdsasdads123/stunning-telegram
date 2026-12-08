package ru.lunarix.pvo.turret;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import ru.lunarix.pvo.LunarixPVO;
import ru.lunarix.pvo.config.Messages;
import ru.lunarix.pvo.config.TierSettings;
import ru.lunarix.pvo.hook.ItemsAdderHook;

import java.util.ArrayList;
import java.util.List;

/** Turret items: the ItemsAdder 3D item when available, otherwise the configured vanilla material. */
public final class TurretItems {

    private final LunarixPVO plugin;

    public TurretItems(LunarixPVO plugin) {
        this.plugin = plugin;
    }

    public ItemStack create(TierSettings tier, int amount) {
        return create(tier, amount, tier.maxHealth());
    }

    /** A damaged turret keeps its health when picked up, so picking it up cannot be used to repair it. */
    public ItemStack create(TierSettings tier, int amount, double health) {
        ItemStack item = null;
        ItemsAdderHook itemsAdder = plugin.itemsAdder();
        if (itemsAdder != null) item = itemsAdder.item(tier.itemsAdderItem());
        if (item == null) item = new ItemStack(tier.material());
        item.setAmount(Math.max(1, Math.min(amount, item.getMaxStackSize())));

        ItemMeta meta = item.getItemMeta();
        TagResolver stats = stats(tier, health);
        meta.displayName(Messages.item(tier.name(), stats));
        List<Component> lore = new ArrayList<>();
        for (String line : tier.lore()) lore.add(Messages.item(line, stats));
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        pdc.set(plugin.tierKey(), PersistentDataType.STRING, tier.id());
        if (health < tier.maxHealth()) {
            pdc.set(plugin.healthKey(), PersistentDataType.DOUBLE, health);
            lore.add(Messages.item(plugin.messages().raw("item-damaged"), stats));
        }
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    /** The tier of a turret item: our own tag first, then a raw ItemsAdder item (e.g. from /iaget). */
    public TierSettings tierOf(ItemStack item) {
        if (item == null || item.getType().isAir()) return null;
        if (item.hasItemMeta()) {
            String id = item.getItemMeta().getPersistentDataContainer().get(plugin.tierKey(), PersistentDataType.STRING);
            if (id != null) return plugin.settings().tier(id);
        }
        ItemsAdderHook itemsAdder = plugin.itemsAdder();
        if (itemsAdder != null) {
            String id = itemsAdder.idOf(item);
            if (id != null) {
                for (TierSettings tier : plugin.settings().tiers()) {
                    if (id.equalsIgnoreCase(tier.itemsAdderItem())) return tier;
                }
            }
        }
        return null;
    }

    public double healthOf(ItemStack item, TierSettings tier) {
        if (!item.hasItemMeta()) return tier.maxHealth();
        Double health = item.getItemMeta().getPersistentDataContainer().get(plugin.healthKey(), PersistentDataType.DOUBLE);
        return health == null ? tier.maxHealth() : Math.max(1, Math.min(health, tier.maxHealth()));
    }

    private static TagResolver stats(TierSettings tier, double health) {
        return TagResolver.resolver(
                Placeholder.unparsed("damage", Messages.num(tier.damage())),
                Placeholder.unparsed("range", Messages.num(tier.range())),
                Placeholder.unparsed("cooldown", Messages.num(tier.cooldownTicks() / 20.0)),
                Placeholder.unparsed("health", Messages.num(Math.ceil(health))),
                Placeholder.unparsed("max_health", Messages.num(tier.maxHealth())));
    }
}
