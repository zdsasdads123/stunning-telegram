package ru.lunarix.pvo.hook;

import kr.toxicity.model.api.BetterModel;
import kr.toxicity.model.api.animation.AnimationModifier;
import kr.toxicity.model.api.bukkit.BetterModelBukkit;
import kr.toxicity.model.api.bukkit.platform.BukkitAdapter;
import kr.toxicity.model.api.data.renderer.ModelRenderer;
import kr.toxicity.model.api.event.PluginEndReloadEvent;
import kr.toxicity.model.api.tracker.DummyTracker;
import kr.toxicity.model.api.tracker.TrackerModifier;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import ru.lunarix.pvo.LunarixPVO;
import ru.lunarix.pvo.config.TierSettings;
import ru.lunarix.pvo.visual.TurretVisual;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** BetterModel integration. Only loaded when BetterModel is installed, so its API never leaks into other classes. */
public final class BetterModelHook {

    /*
     * Sight tracing culls a model when a block sits between the viewer and the model's anchor. The anchor is the
     * floor of the turret's own collision barrier, so with tracing on nobody would receive aim or animation updates.
     */
    private static final TrackerModifier MODIFIER = TrackerModifier.builder().sightTrace(false).build();

    private final LunarixPVO plugin;
    private final Set<Visual> visuals = new HashSet<>();
    private volatile boolean loaded;

    public BetterModelHook(LunarixPVO plugin) {
        this.plugin = plugin;
        BetterModel.platform(); // throws if BetterModel failed to start
        loaded = !BetterModel.modelKeys().isEmpty();
    }

    public void register() {
        BetterModelBukkit.platform().eventBus().subscribe(plugin, PluginEndReloadEvent.class, event -> {
            loaded = true;
            if (plugin.isEnabled()) Bukkit.getScheduler().runTask(plugin, () -> plugin.turrets().refreshVisuals());
        });
    }

    /** BetterModel loads models asynchronously at startup; until then a missing model is expected, not an error. */
    public boolean isLoaded() {
        return loaded;
    }

    /** BetterModel may have read its models folder before this plugin started, so reload it once if ours are missing. */
    public void onModelsInstalled(int count, File dir) {
        plugin.getLogger().info("Модели BetterModel установлены в " + dir.getPath() + " (" + count + ").");
        Bukkit.getScheduler().runTask(plugin, () -> {
            List<String> missing = missingModels();
            if (missing.isEmpty()) return;
            plugin.getLogger().info("BetterModel ещё не знает модели " + missing + ", перезагружаю BetterModel...");
            try {
                BetterModel.platform().reload();
            } catch (Throwable t) {
                plugin.getLogger().warning("Не удалось перезагрузить BetterModel (" + t + "). Выполните /bettermodel reload.");
            }
        });
    }

    public List<String> missingModels() {
        List<String> missing = new ArrayList<>();
        for (TierSettings tier : plugin.settings().tiers()) {
            String name = tier.betterModel();
            if (name != null && !name.isBlank() && BetterModel.modelOrNull(name) == null) missing.add(name);
        }
        return missing;
    }

    /** @return null when the model is not loaded */
    public TurretVisual create(Location base, float yaw, String model) {
        if (model == null || model.isBlank()) return null;
        ModelRenderer renderer = BetterModel.modelOrNull(model);
        if (renderer == null) return null;
        Location at = base.clone().add(0.5, 0, 0.5);
        at.setYaw(yaw);
        at.setPitch(0);
        Visual visual = new Visual(renderer.create(BukkitAdapter.adapt(at), MODIFIER), at);
        visuals.add(visual);
        visual.tick();
        return visual;
    }

    /** The client dropped its copy of the model (quit, world change, respawn, long teleport); spawn it again later. */
    public void forget(Player player) {
        for (Visual visual : visuals) visual.forget(player);
    }

    /** A dummy tracker has no entity behind it, so viewers are added and removed by distance here. */
    private final class Visual implements TurretVisual {

        private final DummyTracker tracker;
        private final Location base;
        private final Set<UUID> viewers = new HashSet<>();

        private Visual(DummyTracker tracker, Location base) {
            this.tracker = tracker;
            this.base = base;
        }

        @Override
        public void aim(float yaw) {
            Location at = base.clone();
            at.setYaw(yaw);
            tracker.location(BukkitAdapter.adapt(at));
        }

        @Override
        public void shoot() {
            tracker.animate("shoot", AnimationModifier.DEFAULT_WITH_PLAY_ONCE);
        }

        @Override
        public void tick() {
            if (tracker.isClosed()) return;
            World world = base.getWorld();
            double max = plugin.settings().viewDistance * plugin.settings().viewDistance;
            for (Player player : world.getPlayers()) {
                boolean near = player.getLocation().distanceSquared(base) <= max;
                UUID id = player.getUniqueId();
                if (near && viewers.add(id)) {
                    tracker.spawn(BukkitAdapter.adapt(player));
                } else if (!near && viewers.remove(id)) {
                    tracker.remove(BukkitAdapter.adapt(player));
                }
            }
            viewers.removeIf(id -> {
                Player player = Bukkit.getPlayer(id);
                if (player == null) return true;
                if (player.getWorld().equals(world)) return false;
                tracker.remove(BukkitAdapter.adapt(player));
                return true;
            });
        }

        private void forget(Player player) {
            if (viewers.remove(player.getUniqueId()) && !tracker.isClosed()) tracker.remove(BukkitAdapter.adapt(player));
        }

        @Override
        public void remove() {
            visuals.remove(this);
            viewers.clear();
            tracker.close();
        }
    }
}
