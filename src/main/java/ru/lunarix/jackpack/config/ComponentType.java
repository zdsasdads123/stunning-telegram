package ru.lunarix.jackpack.config;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.NamespacedKey;

/** A crafting part from config.yml; {@code model} is null when the base item model is used. */
public record ComponentType(String id, Component name, NamespacedKey model, List<Component> lore) {
}
