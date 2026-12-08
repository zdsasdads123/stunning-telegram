package ru.lunarix.pvo.visual;

/** How a turret is drawn in the world: a BetterModel model or an item on an ItemDisplay. */
public interface TurretVisual {

    /** Turn towards a target; yaw uses Minecraft's convention (0 = +Z). */
    void aim(float yaw);

    /** Firing animation, if the visual has one. */
    default void shoot() {
    }

    /** Called every 10 ticks while the turret is loaded. */
    default void tick() {
    }

    void remove();
}
