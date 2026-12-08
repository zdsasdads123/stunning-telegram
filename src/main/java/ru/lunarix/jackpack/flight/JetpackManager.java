package ru.lunarix.jackpack.flight;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Input;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import ru.lunarix.jackpack.LunarixJackpack;
import ru.lunarix.jackpack.config.JetpackTier;
import ru.lunarix.jackpack.config.Messages;
import ru.lunarix.jackpack.config.Settings;

/**
 * Switches jetpacks on and off with Shift + Jump and runs the flight every tick: launch, fuel, effects, HUD.
 * Flight itself is vanilla survival flight ({@code allowFlight}), so movement is smooth and client-side.
 */
public final class JetpackManager {

    public enum StopReason {
        MANUAL(false), OUT_OF_FUEL(true), REMOVED(true), DISABLED_WORLD(true), EXTERNAL(true), SILENT(false);

        private final boolean emergency;

        StopReason(boolean emergency) {
            this.emergency = emergency;
        }
    }

    private static final double DEFAULT_GRAVITY = 0.08;
    /** Height a vanilla jump covers in its first tick; the jump starts before the launch velocity arrives. */
    private static final double JUMP_HEAD_START = 0.42;
    private static final double MAX_LAUNCH_VELOCITY = 3.9;
    private static final int MAX_LAUNCH_TICKS = 40;
    private static final float VANILLA_FLY_SPEED = 0.1f;

    private final LunarixJackpack plugin;
    private final NamespacedKey burnKey;
    private final NamespacedKey activeKey;
    private final NamespacedKey previousAllowFlightKey;
    private final NamespacedKey previousFlySpeedKey;

    private final Map<UUID, FlightSession> sessions = new HashMap<>();
    private final Map<UUID, Boolean> comboHeld = new HashMap<>();
    private final Map<UUID, Long> lastToggle = new HashMap<>();
    /** Players under the emergency Slow Falling we applied, with the ticks it has left. */
    private final Map<UUID, Integer> parachutes = new HashMap<>();

    private BukkitTask task;
    private long ticks;

    public JetpackManager(LunarixJackpack plugin) {
        this.plugin = plugin;
        this.burnKey = new NamespacedKey(plugin, "fuel_burn");
        this.activeKey = new NamespacedKey(plugin, "flight_active");
        this.previousAllowFlightKey = new NamespacedKey(plugin, "previous_allow_flight");
        this.previousFlySpeedKey = new NamespacedKey(plugin, "previous_fly_speed");
    }

    public void start() {
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void shutdown() {
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (UUID id : List.copyOf(sessions.keySet())) {
            Player player = Bukkit.getPlayer(id);
            if (player != null) {
                stop(player, StopReason.SILENT);
            }
        }
        sessions.clear();
    }

    public boolean isActive(Player player) {
        return sessions.containsKey(player.getUniqueId());
    }

    // ------------------------------------------------------------------ input

    /** Reacts to the moment Shift and Jump become held together, not to holding them. */
    public void handleInput(Player player, Input input) {
        boolean combo = input.isJump() && input.isSneak();
        Boolean wasHeld = comboHeld.put(player.getUniqueId(), combo);
        if (combo && !Boolean.TRUE.equals(wasHeld)) {
            onCombo(player);
        }
    }

    private void onCombo(Player player) {
        GameMode mode = player.getGameMode();
        if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) {
            return;
        }
        FlightSession session = sessions.get(player.getUniqueId());
        if (session != null) {
            if (!isGrounded(player)) {
                messages().actionBar(player, "land-first");
            } else if (!onCooldown(player)) {
                stop(player, StopReason.MANUAL);
            }
            return;
        }

        JetpackTier tier = equippedTier(player);
        if (tier == null || onCooldown(player)) {
            return;
        }
        if (!player.hasPermission(LunarixJackpack.PERMISSION_USE)) {
            messages().send(player, "no-permission");
            return;
        }
        if (settings().disabledWorlds().contains(player.getWorld().getName())) {
            messages().send(player, "disabled-world");
            return;
        }
        if (player.isInsideVehicle() || player.isSleeping() || player.isGliding() || player.isDead()) {
            messages().send(player, "cant-use-now");
            return;
        }
        double burn = storedBurn(player);
        if (burn <= 0 && plugin.fuel().availableUnits(player) <= 0) {
            messages().send(player, "no-fuel");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 0.5f);
            return;
        }
        begin(player, tier, burn);
    }

    private void begin(Player player, JetpackTier tier, double burn) {
        UUID id = player.getUniqueId();
        Location location = player.getLocation();
        // From the ground the player's own jump already adds height before the launch velocity arrives.
        double launchTarget = isGrounded(player)
            ? Math.max(0.5, settings().launchHeight() - JUMP_HEAD_START)
            : settings().launchHeight();
        FlightSession session = new FlightSession(id, tier.id(), player.getAllowFlight(), player.getFlySpeed(),
            burn, location.getY());
        sessions.put(id, session);
        lastToggle.put(id, System.currentTimeMillis());
        clearParachute(player);
        markActive(player, session);

        player.setAllowFlight(true);
        player.setFlySpeed(tier.flySpeed());
        player.setFallDistance(0f);
        player.setVelocity(new Vector(0, launchVelocity(player, launchTarget), 0));

        World world = player.getWorld();
        world.playSound(location, Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 1f, 0.8f);
        world.playSound(location, Sound.ENTITY_BLAZE_SHOOT, 0.6f, 1.4f);
        if (settings().particles()) {
            world.spawnParticle(Particle.CLOUD, location, 25, 0.35, 0.05, 0.35, 0.04);
            world.spawnParticle(tier.particle(), location, 15, 0.25, 0.05, 0.25, 0.03);
        }
        messages().send(player, "enabled");
    }

    // ------------------------------------------------------------------ stopping

    public void stop(Player player, StopReason reason) {
        FlightSession session = sessions.remove(player.getUniqueId());
        if (session == null) {
            return;
        }
        boolean airborne = !isGrounded(player);
        storeBurn(player, session.burn);
        clearActive(player);
        lastToggle.put(player.getUniqueId(), System.currentTimeMillis());

        GameMode mode = player.getGameMode();
        boolean survivalLike = mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE;
        // EXTERNAL: another plugin already took flight away, so it is not ours to touch.
        if (survivalLike && reason != StopReason.EXTERNAL && !session.previousAllowFlight) {
            player.setFlying(false);
            player.setAllowFlight(false);
        }
        player.setFlySpeed(session.previousFlySpeed);

        Location location = player.getLocation();
        switch (reason) {
            case MANUAL -> {
                messages().send(player, "disabled");
                player.getWorld().playSound(location, Sound.BLOCK_FIRE_EXTINGUISH, 0.6f, 1.5f);
            }
            case OUT_OF_FUEL -> {
                messages().send(player, "out-of-fuel");
                player.getWorld().playSound(location, Sound.BLOCK_FIRE_EXTINGUISH, 1f, 0.7f);
            }
            case REMOVED -> messages().send(player, "removed");
            case DISABLED_WORLD -> messages().send(player, "disabled-world");
            case EXTERNAL, SILENT -> {
            }
        }
        if (reason.emergency && airborne && survivalLike) {
            deployParachute(player);
        }
    }

    public void forget(Player player) {
        UUID id = player.getUniqueId();
        comboHeld.remove(id);
        lastToggle.remove(id);
        parachutes.remove(id);
    }

    /** Undoes flight left over from a session that never ended cleanly, e.g. after a server crash. */
    public void recover(Player player) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        if (!data.has(activeKey) || isActive(player)) {
            return;
        }
        boolean allowFlight = data.getOrDefault(previousAllowFlightKey, PersistentDataType.BOOLEAN, false);
        float flySpeed = data.getOrDefault(previousFlySpeedKey, PersistentDataType.FLOAT, VANILLA_FLY_SPEED);
        clearActive(player);
        GameMode mode = player.getGameMode();
        if ((mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) && !allowFlight) {
            boolean airborne = !isGrounded(player);
            player.setFlying(false);
            player.setAllowFlight(false);
            if (airborne) {
                deployParachute(player);
            }
        }
        player.setFlySpeed(Math.clamp(flySpeed, -1f, 1f));
    }

    /** Some teleports between worlds reset flight abilities; give them back while the jetpack is on. */
    public void handleWorldChange(Player player) {
        FlightSession session = sessions.get(player.getUniqueId());
        JetpackTier tier = session == null ? null : settings().tiers().get(session.tierId);
        if (tier != null) {
            player.setAllowFlight(true);
            player.setFlySpeed(tier.flySpeed());
        }
    }

    // ------------------------------------------------------------------ ticking

    private void tick() {
        ticks++;
        if (!parachutes.isEmpty()) {
            tickParachutes();
        }
        if (sessions.isEmpty()) {
            return;
        }
        for (FlightSession session : List.copyOf(sessions.values())) {
            Player player = Bukkit.getPlayer(session.playerId);
            if (player == null) {
                sessions.remove(session.playerId);
            } else {
                tickSession(player, session);
            }
        }
    }

    private void tickSession(Player player, FlightSession session) {
        if (player.isDead()) {
            stop(player, StopReason.SILENT);
            return;
        }
        JetpackTier tier = equippedTier(player);
        if (tier == null) {
            stop(player, StopReason.REMOVED);
            return;
        }
        if (settings().disabledWorlds().contains(player.getWorld().getName())) {
            stop(player, StopReason.DISABLED_WORLD);
            return;
        }
        if (!player.getAllowFlight()) {
            stop(player, StopReason.EXTERNAL);
            return;
        }
        if (!tier.id().equals(session.tierId)) {
            session.tierId = tier.id();
            player.setFlySpeed(tier.flySpeed());
        }

        boolean grounded;
        if (session.phase == FlightSession.Phase.LAUNCHING) {
            updateLaunch(player, session);
            grounded = false;
        } else {
            grounded = isGrounded(player);
        }

        session.burn -= tier.fuelPerSecond() / 20.0 * (grounded ? settings().idleFuelMultiplier() : 1.0);
        while (session.burn <= 0) {
            double refill = plugin.fuel().consumeOne(player);
            if (refill <= 0) {
                break;
            }
            session.burn += refill;
        }
        if (session.burn <= 0) {
            session.burn = 0;
            stop(player, StopReason.OUT_OF_FUEL);
            return;
        }

        if (!grounded && settings().particles() && ticks % 2 == 0) {
            spawnExhaust(player, tier);
        }
        if (ticks % 10 == 0) {
            showHud(player, session, tier, grounded);
        }
    }

    /**
     * Switches to hovering flight at the top of the launch. The server sees the position a little late,
     * so it also switches when the target height is nearly reached or the player starts falling (ceiling).
     */
    private void updateLaunch(Player player, FlightSession session) {
        session.launchTicks++;
        double y = player.getLocation().getY();
        session.maxY = Math.max(session.maxY, y);
        boolean nearTop = y >= session.launchStartY + settings().launchHeight() - 0.3;
        boolean falling = session.launchTicks > 2 && y < session.maxY - 0.05;
        if (player.isFlying() || nearTop || falling || session.launchTicks >= MAX_LAUNCH_TICKS) {
            session.phase = FlightSession.Phase.FLYING;
            if (!player.isFlying()) {
                player.setFlying(true);
            }
        }
    }

    /** Initial upward speed that peaks {@code height} blocks higher under the player's gravity. */
    private static double launchVelocity(Player player, double height) {
        AttributeInstance attribute = player.getAttribute(Attribute.GRAVITY);
        double gravity = attribute != null && attribute.getValue() > 0 ? attribute.getValue() : DEFAULT_GRAVITY;
        double low = 0;
        double high = MAX_LAUNCH_VELOCITY;
        for (int i = 0; i < 40; i++) {
            double middle = (low + high) / 2;
            if (apexHeight(middle, gravity) < height) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return high;
    }

    /** Same vertical physics as a vanilla player: move, then subtract gravity and apply 0.98 drag. */
    static double apexHeight(double velocity, double gravity) {
        double height = 0;
        double speed = velocity;
        for (int i = 0; i < 1000 && speed > 0; i++) {
            height += speed;
            speed = (speed - gravity) * 0.98;
        }
        return height;
    }

    // ------------------------------------------------------------------ effects

    private void spawnExhaust(Player player, JetpackTier tier) {
        Location location = player.getLocation();
        double yaw = Math.toRadians(location.getYaw());
        double forwardX = -Math.sin(yaw);
        double forwardZ = Math.cos(yaw);
        double rightX = -forwardZ;
        double rightZ = forwardX;
        double baseX = location.getX() - forwardX * 0.35;
        double baseY = location.getY() + 0.75;
        double baseZ = location.getZ() - forwardZ * 0.35;
        World world = player.getWorld();
        for (int side = -1; side <= 1; side += 2) {
            double x = baseX + rightX * 0.22 * side;
            double z = baseZ + rightZ * 0.22 * side;
            // With count 0 the offset is a direction: a jet pointing down.
            world.spawnParticle(tier.particle(), x, baseY, z, 0, 0, -1, 0, 0.12);
            world.spawnParticle(Particle.SMOKE, x, baseY - 0.2, z, 0, 0, -1, 0, 0.06);
        }
    }

    private void showHud(Player player, FlightSession session, JetpackTier tier, boolean grounded) {
        double seconds = (session.burn + plugin.fuel().availableUnits(player)) / tier.fuelPerSecond();
        double warning = settings().lowFuelWarningSeconds();
        NamedTextColor color = seconds <= warning ? NamedTextColor.RED
            : seconds <= warning * 3 ? NamedTextColor.YELLOW
            : NamedTextColor.GREEN;
        messages().actionBar(player, grounded ? "hud-ground" : "hud",
            Placeholder.component("tier", tier.name()),
            Placeholder.component("time", Component.text(formatDuration(seconds), color)));
        if (!grounded && seconds <= warning && ticks % 40 == 0) {
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.8f, 0.5f);
        }
    }

    static String formatDuration(double seconds) {
        long total = (long) Math.floor(Math.max(0, seconds));
        return String.format("%d:%02d", total / 60, total % 60);
    }

    // ------------------------------------------------------------------ emergency landing

    private void deployParachute(Player player) {
        if (!settings().emergencyLanding() || player.hasPotionEffect(PotionEffectType.SLOW_FALLING)) {
            return;
        }
        int duration = settings().emergencyMaxSeconds() * 20;
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, duration, 0, false, false, true));
        parachutes.put(player.getUniqueId(), duration);
    }

    private void clearParachute(Player player) {
        if (parachutes.remove(player.getUniqueId()) != null) {
            player.removePotionEffect(PotionEffectType.SLOW_FALLING);
        }
    }

    private void tickParachutes() {
        Iterator<Map.Entry<UUID, Integer>> iterator = parachutes.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Integer> entry = iterator.next();
            Player player = Bukkit.getPlayer(entry.getKey());
            int left = entry.getValue() - 1;
            if (player == null || left <= 0) {
                iterator.remove();
                continue;
            }
            entry.setValue(left);
            if (isGrounded(player) || player.isInWater()) {
                player.removePotionEffect(PotionEffectType.SLOW_FALLING);
                iterator.remove();
            }
        }
    }

    // ------------------------------------------------------------------ helpers

    /** Server-side check for a block (or boat, shulker...) right under the feet; does not trust the client. */
    private static boolean isGrounded(Player player) {
        BoundingBox box = player.getBoundingBox();
        BoundingBox feet = new BoundingBox(
            box.getMinX() + 0.01, box.getMinY() - 0.06, box.getMinZ() + 0.01,
            box.getMaxX() - 0.01, box.getMinY(), box.getMaxZ() - 0.01);
        return player.getWorld().hasCollisionsIn(feet);
    }

    private JetpackTier equippedTier(Player player) {
        String id = plugin.items().jetpackTier(player.getInventory().getChestplate());
        return id == null ? null : settings().tiers().get(id);
    }

    private boolean onCooldown(Player player) {
        Long last = lastToggle.get(player.getUniqueId());
        return last != null && System.currentTimeMillis() - last < settings().toggleCooldownMillis();
    }

    private double storedBurn(Player player) {
        return player.getPersistentDataContainer().getOrDefault(burnKey, PersistentDataType.DOUBLE, 0.0);
    }

    private void storeBurn(Player player, double burn) {
        player.getPersistentDataContainer().set(burnKey, PersistentDataType.DOUBLE, Math.max(0, burn));
    }

    private void markActive(Player player, FlightSession session) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        data.set(activeKey, PersistentDataType.BOOLEAN, true);
        data.set(previousAllowFlightKey, PersistentDataType.BOOLEAN, session.previousAllowFlight);
        data.set(previousFlySpeedKey, PersistentDataType.FLOAT, session.previousFlySpeed);
    }

    private void clearActive(Player player) {
        PersistentDataContainer data = player.getPersistentDataContainer();
        data.remove(activeKey);
        data.remove(previousAllowFlightKey);
        data.remove(previousFlySpeedKey);
    }

    private Settings settings() {
        return plugin.settings();
    }

    private Messages messages() {
        return plugin.messages();
    }
}
