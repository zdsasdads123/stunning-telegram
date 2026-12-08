package ru.lunarix.pvo.combat;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Enemy;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.metadata.MetadataValue;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import ru.lunarix.pvo.LunarixPVO;
import ru.lunarix.pvo.config.Settings;
import ru.lunarix.pvo.config.TierSettings;
import ru.lunarix.pvo.turret.Turret;

import java.util.List;

/** Every {@code scan-interval} ticks: pick a target for each loaded turret, turn towards it and fire when reloaded. */
public final class TargetingTask implements Runnable {

    private final LunarixPVO plugin;
    private BukkitTask task;

    public TargetingTask(LunarixPVO plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stop();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this, 20L, plugin.settings().scanInterval);
    }

    public void stop() {
        if (task != null) task.cancel();
        task = null;
    }

    @Override
    public void run() {
        Settings settings = plugin.settings();
        long now = Bukkit.getCurrentTick();
        for (Turret turret : List.copyOf(plugin.turrets().active())) {
            TierSettings tier = settings.tier(turret.tier());
            World world = Bukkit.getWorld(turret.world());
            if (tier == null || world == null) continue;
            Location muzzle = new Location(world, turret.x() + 0.5, turret.y() + tier.muzzleHeight(), turret.z() + 0.5);
            LivingEntity target = acquire(turret, tier, muzzle, settings);
            if (target == null) {
                turret.targetId(null);
                continue;
            }
            turret.targetId(target.getUniqueId());
            Vector direction = aimPoint(target).toVector().subtract(muzzle.toVector()).normalize();
            float yaw = (float) Math.toDegrees(Math.atan2(-direction.getX(), direction.getZ()));
            if (Math.abs(wrapDegrees(yaw - turret.yaw())) > 2f) {
                turret.yaw(yaw);
                if (turret.visual() != null) turret.visual().aim(yaw);
            }
            if (now >= turret.nextShotTick()) {
                turret.nextShotTick(now + tier.cooldownTicks());
                plugin.missiles().launch(tier, exitPoint(muzzle, direction, turret), direction, target);
                if (turret.visual() != null) turret.visual().shoot();
            }
        }
    }

    /** Nearest valid target in range and in sight; flying targets first when prioritize-flying is on. */
    private LivingEntity acquire(Turret turret, TierSettings tier, Location muzzle, Settings settings) {
        World world = muzzle.getWorld();
        double rangeSq = tier.range() * tier.range();
        LivingEntity best = null;
        boolean bestFlying = false;
        double bestDistance = Double.MAX_VALUE;

        List<? extends LivingEntity> candidates = settings.targetHostileMobs
                ? List.copyOf(world.getNearbyLivingEntities(muzzle, tier.range(), e -> e instanceof Player || e instanceof Enemy))
                : world.getPlayers();
        for (LivingEntity entity : candidates) {
            if (!isTarget(turret, entity, settings)) continue;
            double distance = aimPoint(entity).distanceSquared(muzzle);
            if (distance > rangeSq) continue;
            boolean flying = isFlying(entity);
            boolean better = best == null
                    || (settings.prioritizeFlying && flying != bestFlying ? flying : distance < bestDistance);
            if (!better) continue;
            if (settings.requireLineOfSight && !inSight(turret, muzzle, entity)) continue;
            best = entity;
            bestFlying = flying;
            bestDistance = distance;
        }
        return best;
    }

    private boolean isTarget(Turret turret, LivingEntity entity, Settings settings) {
        if (entity.isDead() || !entity.isValid()) return false;
        if (entity instanceof Player player) {
            if (!settings.targetPlayers) return false;
            if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) return false;
            if (player.getUniqueId().equals(turret.owner())) return false;
            if (plugin.friends().isFriend(turret.owner(), player.getUniqueId())) return false;
            if (player.hasPermission("lunarixpvo.bypass") || isVanished(player)) return false;
        } else if (!(settings.targetHostileMobs && entity instanceof Enemy)) {
            return false;
        }
        return isFlying(entity) ? settings.targetFlying : settings.targetWalking;
    }

    public static boolean isFlying(LivingEntity entity) {
        if (entity.isGliding()) return true;
        if (entity instanceof Player player) return player.isFlying();
        return !entity.isOnGround(); // phantoms, ghasts, blazes and other airborne mobs
    }

    private static boolean isVanished(Player player) {
        for (MetadataValue value : player.getMetadata("vanished")) {
            if (value.asBoolean()) return true;
        }
        return false;
    }

    private static boolean inSight(Turret turret, Location muzzle, LivingEntity entity) {
        return clearPath(turret, muzzle, aimPoint(entity)) || clearPath(turret, muzzle, entity.getEyeLocation());
    }

    private static boolean clearPath(Turret turret, Location muzzle, Location to) {
        double distance = muzzle.distance(to);
        if (distance < 1.0e-3) return true;
        Vector direction = to.toVector().subtract(muzzle.toVector()).multiply(1.0 / distance);
        Location start = exitPoint(muzzle, direction, turret);
        double remaining = distance - start.distance(muzzle);
        if (remaining <= 0.3) return true;
        return muzzle.getWorld().rayTraceBlocks(start, direction, remaining, FluidCollisionMode.NEVER, true) == null;
    }

    /**
     * Where a shot leaves the turret's own block. The muzzle is usually inside the collision barrier,
     * and a ray or missile starting there would hit the turret itself.
     */
    static Location exitPoint(Location muzzle, Vector direction, Turret turret) {
        double[] p = {muzzle.getX(), muzzle.getY(), muzzle.getZ()};
        double[] d = {direction.getX(), direction.getY(), direction.getZ()};
        double[] min = {turret.x(), turret.y(), turret.z()};
        boolean inside = true;
        for (int i = 0; i < 3; i++) inside &= p[i] >= min[i] && p[i] <= min[i] + 1;
        double t = 0;
        if (inside) {
            t = Double.MAX_VALUE;
            for (int i = 0; i < 3; i++) {
                if (d[i] > 1.0e-9) t = Math.min(t, (min[i] + 1 - p[i]) / d[i]);
                else if (d[i] < -1.0e-9) t = Math.min(t, (min[i] - p[i]) / d[i]);
            }
        }
        return muzzle.clone().add(direction.clone().multiply(t + 0.15));
    }

    static Location aimPoint(LivingEntity entity) {
        return entity.getLocation().add(0, entity.getHeight() * 0.5, 0);
    }

    private static float wrapDegrees(float degrees) {
        degrees %= 360f;
        if (degrees >= 180f) degrees -= 360f;
        if (degrees < -180f) degrees += 360f;
        return degrees;
    }
}
