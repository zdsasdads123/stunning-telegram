package ru.lunarix.pvo.combat;

import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.damage.DamageSource;
import org.bukkit.damage.DamageType;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import ru.lunarix.pvo.LunarixPVO;
import ru.lunarix.pvo.config.TierSettings;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Homing missiles drawn with particles. They follow the target, explode on blocks they hit
 * (without breaking anything) and damage only the target they were fired at.
 */
public final class MissileTask extends BukkitRunnable {

    private static final double TURN_RATE = 0.35;
    private static final double HIT_RADIUS = 0.6;

    private static final class Missile {
        final World world;
        final UUID target;
        final double speed;
        final double damage;
        Vector position;
        Vector direction;
        int life;

        Missile(World world, Vector position, Vector direction, UUID target, double speed, double damage, int life) {
            this.world = world;
            this.position = position;
            this.direction = direction;
            this.target = target;
            this.speed = speed;
            this.damage = damage;
            this.life = life;
        }
    }

    private final LunarixPVO plugin;
    private final List<Missile> missiles = new ArrayList<>();

    public MissileTask(LunarixPVO plugin) {
        this.plugin = plugin;
    }

    /** @param from launch point, already outside the turret's own block */
    public void launch(TierSettings tier, Location from, Vector direction, LivingEntity target) {
        World world = from.getWorld();
        int life = (int) Math.ceil(tier.range() / tier.missileSpeed() * 2.5) + 20;
        missiles.add(new Missile(world, from.toVector(), direction.clone(), target.getUniqueId(),
                tier.missileSpeed(), tier.damage(), life));
        world.playSound(from, "minecraft:entity.firework_rocket.launch", SoundCategory.HOSTILE, 1.6f, 0.7f);
        world.spawnParticle(Particle.CLOUD, from, 6, 0.15, 0.15, 0.15, 0.03, null, true);
    }

    public void clear() {
        missiles.clear();
        if (!isCancelled()) cancel();
    }

    @Override
    public void run() {
        Iterator<Missile> it = missiles.iterator();
        while (it.hasNext()) {
            if (step(it.next())) it.remove();
        }
    }

    /** @return true when the missile is gone */
    private boolean step(Missile m) {
        Entity entity = Bukkit.getEntity(m.target);
        if (!(entity instanceof LivingEntity target) || target.isDead() || !target.getWorld().equals(m.world) || --m.life <= 0) {
            fizzle(m);
            return true;
        }
        Vector aim = TargetingTask.aimPoint(target).toVector();
        Vector toTarget = aim.clone().subtract(m.position);
        double distance = toTarget.length();
        if (distance <= m.speed + HIT_RADIUS) {
            hit(m, target, aim.toLocation(m.world));
            return true;
        }
        m.direction = m.direction.multiply(1 - TURN_RATE).add(toTarget.multiply(TURN_RATE / distance)).normalize();

        RayTraceResult blocked = m.world.rayTraceBlocks(m.position.toLocation(m.world), m.direction, m.speed,
                FluidCollisionMode.NEVER, true);
        if (blocked != null) {
            explode(m.world, blocked.getHitPosition().toLocation(m.world));
            return true;
        }
        for (double d = 0; d < m.speed; d += 0.35) {
            Vector p = m.position.clone().add(m.direction.clone().multiply(d));
            m.world.spawnParticle(Particle.SMOKE, p.getX(), p.getY(), p.getZ(), 1, 0.02, 0.02, 0.02, 0.0, null, true);
        }
        m.position.add(m.direction.clone().multiply(m.speed));
        m.world.spawnParticle(Particle.FLAME, m.position.getX(), m.position.getY(), m.position.getZ(), 2, 0.03, 0.03, 0.03, 0.01, null, true);
        return false;
    }

    private void hit(Missile m, LivingEntity target, Location at) {
        // "fireworks" counts as explosion damage (blast protection applies) but, unlike "explosion",
        // is not scaled by server difficulty, so the configured damage is what players take.
        DamageSource source = DamageSource.builder(DamageType.FIREWORKS).withDamageLocation(at).build();
        target.damage(m.damage, source);
        if (target instanceof Player player) plugin.shootDown().hit(player);
        explode(m.world, at);
    }

    private static void explode(World world, Location at) {
        world.spawnParticle(Particle.EXPLOSION, at, 1, 0, 0, 0, 0, null, true);
        world.spawnParticle(Particle.LARGE_SMOKE, at, 6, 0.2, 0.2, 0.2, 0.02, null, true);
        world.playSound(at, "minecraft:entity.generic.explode", SoundCategory.HOSTILE, 0.8f, 1.4f);
    }

    private static void fizzle(Missile m) {
        m.world.spawnParticle(Particle.SMOKE, m.position.getX(), m.position.getY(), m.position.getZ(), 8, 0.1, 0.1, 0.1, 0.02, null, true);
    }
}
