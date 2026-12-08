package ru.lunarix.pvo.visual;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.UUID;

/** Shows the turret as an item (ItemsAdder 3D model or a vanilla item) on an ItemDisplay that turns towards targets. */
public final class DisplayVisual implements TurretVisual {

    private final ItemDisplay display;

    private DisplayVisual(ItemDisplay display) {
        this.display = display;
    }

    public static DisplayVisual spawn(Location base, float yaw, ItemStack item, float scale, NamespacedKey key, UUID turretId) {
        Location at = base.clone().add(0.5, 0.5, 0.5);
        at.setYaw(yaw);
        at.setPitch(0);
        ItemDisplay display = base.getWorld().spawn(at, ItemDisplay.class, d -> {
            d.setPersistent(false);
            d.setItemStack(item);
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            // NONE renders the model centred on the entity; shift it so a scaled model still stands on the block floor.
            d.setTransformation(new Transformation(
                    new Vector3f(0, 0.5f * (scale - 1f), 0), new AxisAngle4f(),
                    new Vector3f(scale, scale, scale), new AxisAngle4f()));
            d.setTeleportDuration(3);
            d.getPersistentDataContainer().set(key, PersistentDataType.STRING, turretId.toString());
        });
        return new DisplayVisual(display);
    }

    @Override
    public void aim(float yaw) {
        if (display.isValid()) display.setRotation(yaw, 0);
    }

    @Override
    public void remove() {
        display.remove();
    }
}
