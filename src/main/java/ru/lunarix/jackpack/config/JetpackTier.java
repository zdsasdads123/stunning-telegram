package ru.lunarix.jackpack.config;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;

/** One jetpack level from config.yml; {@code model} is null when the vanilla chestplate model is used. */
public record JetpackTier(
    String id,
    Component name,
    Material material,
    float flySpeed,
    double fuelPerSecond,
    Particle particle,
    NamespacedKey model,
    List<Component> lore
) {
}
