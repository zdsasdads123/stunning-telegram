package ru.lunarix.pvo.turret;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Interaction;
import ru.lunarix.pvo.visual.TurretVisual;

import java.util.UUID;

/** A placed air-defence turret. Position, owner and health are saved; the rest exists only while its chunk is loaded. */
public final class Turret {

    private final UUID id;
    private final String world;
    private final int x;
    private final int y;
    private final int z;
    private final String tier;
    private final UUID owner;
    private final String ownerName;
    private double health;
    private float yaw;

    private TurretVisual visual;
    private Interaction hitbox;
    private UUID targetId;
    private long nextShotTick;

    public Turret(UUID id, String world, int x, int y, int z, String tier, UUID owner, String ownerName, double health, float yaw) {
        this.id = id;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.tier = tier;
        this.owner = owner;
        this.ownerName = ownerName;
        this.health = health;
        this.yaw = yaw;
    }

    public UUID id() {
        return id;
    }

    public String world() {
        return world;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    public int chunkX() {
        return x >> 4;
    }

    public int chunkZ() {
        return z >> 4;
    }

    public String tier() {
        return tier;
    }

    public UUID owner() {
        return owner;
    }

    public String ownerName() {
        return ownerName;
    }

    public double health() {
        return health;
    }

    public void health(double health) {
        this.health = health;
    }

    public float yaw() {
        return yaw;
    }

    public void yaw(float yaw) {
        this.yaw = yaw;
    }

    public TurretVisual visual() {
        return visual;
    }

    public void visual(TurretVisual visual) {
        this.visual = visual;
    }

    public Interaction hitbox() {
        return hitbox;
    }

    public void hitbox(Interaction hitbox) {
        this.hitbox = hitbox;
    }

    public UUID targetId() {
        return targetId;
    }

    public void targetId(UUID targetId) {
        this.targetId = targetId;
    }

    public long nextShotTick() {
        return nextShotTick;
    }

    public void nextShotTick(long nextShotTick) {
        this.nextShotTick = nextShotTick;
    }

    /** Corner of the turret's block. */
    public Location base(World w) {
        return new Location(w, x, y, z);
    }

    /** Bottom centre of the turret's block. */
    public Location center(World w) {
        return new Location(w, x + 0.5, y, z + 0.5);
    }
}
