package ru.lunarix.referal;

import java.net.InetSocketAddress;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Логика реферальной системы. Все методы вызываются из основного потока сервера. */
final class ReferralService {

    private static final int TICKS_PER_MINUTE = 20 * 60;
    private static final int MAX_NAME_LENGTH = 32;

    private final LunarixReferal plugin;
    private final DataStore store;
    private final Messages messages;

    ReferralService(LunarixReferal plugin, DataStore store, Messages messages) {
        this.plugin = plugin;
        this.store = store;
        this.messages = messages;
    }

    /** Сразу при входе: запоминаем актуальный ник и IP (нужны для поиска по нику и проверки IP). */
    void track(Player player) {
        PlayerData data = store.getOrCreate(player.getUniqueId(), player.getName());
        store.setName(data, player.getName());
        String ip = ipOf(player);
        if (ip != null && !ip.equals(data.ip)) {
            data.ip = ip;
            store.markDirty();
        }
    }

    /** Чуть позже входа: сообщаем о рефералах, пришедших без игрока, и выдаём накопленные награды. */
    void deliverOnJoin(Player player) {
        PlayerData data = store.get(player.getUniqueId());
        if (data == null) {
            return;
        }
        int fresh = data.referrals.size() - data.rewardedReferrals;
        if (fresh > 0) {
            messages.send(player, "offline-referrals",
                    "%amount%", String.valueOf(fresh),
                    "%count%", String.valueOf(data.referrals.size()));
        }
        deliverPending(player, data);
    }

    void deliverPending(Player player) {
        PlayerData data = store.get(player.getUniqueId());
        if (data != null) {
            deliverPending(player, data);
        }
    }

    /**
     * Выдаёт всё заработанное, но ещё не полученное: награду за каждого нового реферала и достигнутые ступени.
     * Ступень выдаётся один раз — даже если после сброса рефералов стало меньше и потом снова больше.
     */
    private void deliverPending(Player player, PlayerData data) {
        Settings settings = plugin.settings();
        int count = data.referrals.size();
        boolean changed = false;

        if (data.rewardedReferrals > count) {
            data.rewardedReferrals = count;
            changed = true;
        }
        while (data.rewardedReferrals < count) {
            data.rewardedReferrals++;
            give(settings.perReferralReward(), player,
                    "%player%", player.getName(), "%count%", String.valueOf(data.rewardedReferrals));
            changed = true;
        }
        for (Map.Entry<Integer, Reward> milestone : settings.milestones().headMap(count, true).entrySet()) {
            if (data.rewardedMilestones.add(milestone.getKey())) {
                give(milestone.getValue(), player,
                        "%player%", player.getName(), "%count%", String.valueOf(milestone.getKey()));
                changed = true;
            }
        }
        if (changed) {
            store.save();
        }
    }

    void setReferrer(Player player, String input) {
        Settings settings = plugin.settings();
        PlayerData self = store.getOrCreate(player.getUniqueId(), player.getName());

        if (self.referrer != null) {
            messages.send(player, "already-has-referrer", "%referrer%", nameOf(self.referrer));
            return;
        }
        int limit = settings.maxPlaytimeMinutes();
        if (limit > 0 && player.getStatistic(Statistic.PLAY_ONE_MINUTE) / TICKS_PER_MINUTE >= limit) {
            messages.send(player, "too-late", "%minutes%", String.valueOf(limit));
            return;
        }
        Target target = resolve(input);
        if (target == null) {
            messages.send(player, "player-not-found", "%name%", Messages.escape(input));
            return;
        }
        if (target.uuid().equals(player.getUniqueId())) {
            messages.send(player, "self-referral");
            return;
        }
        PlayerData inviter = store.getOrCreate(target.uuid(), target.name());
        if (player.getUniqueId().equals(inviter.referrer)) {
            messages.send(player, "cyclic-referral");
            return;
        }
        if (settings.sameIpCheck() && sharesIp(ipOf(player), inviter)) {
            messages.send(player, "same-ip");
            return;
        }

        self.referrer = inviter.uuid;
        inviter.referrals.add(self.uuid);
        boolean firstReferrer = !self.invitedRewarded;
        self.invitedRewarded = true;
        store.save();

        messages.send(player, "referrer-set", "%referrer%", target.name());
        if (firstReferrer) {
            give(settings.invitedReward(), player, "%player%", player.getName(), "%referrer%", target.name());
        }

        Player onlineInviter = Bukkit.getPlayer(inviter.uuid);
        if (onlineInviter != null) {
            messages.send(onlineInviter, "new-referral",
                    "%player%", player.getName(), "%count%", String.valueOf(inviter.referrals.size()));
            deliverPending(onlineInviter, inviter);
        }
    }

    void showOwnStats(Player player) {
        showStats(player, "stats", player.getUniqueId(), player.getName());
    }

    void showStats(CommandSender viewer, String input) {
        Target target = resolve(input);
        if (target == null) {
            messages.send(viewer, "player-not-found", "%name%", Messages.escape(input));
            return;
        }
        showStats(viewer, "info", target.uuid(), target.name());
    }

    private void showStats(CommandSender viewer, String messageKey, UUID uuid, String name) {
        PlayerData data = store.get(uuid);
        int count = data == null ? 0 : data.referrals.size();
        String referrer = data == null || data.referrer == null ? messages.raw("no-referrer") : nameOf(data.referrer);
        Integer next = nextMilestone(data, count);
        String nextReward = next == null
                ? messages.raw("no-next-reward")
                : Messages.apply(messages.raw("next-reward"),
                        "%milestone%", String.valueOf(next), "%left%", String.valueOf(next - count));
        messages.send(viewer, messageKey,
                "%name%", name,
                "%referrer%", referrer,
                "%count%", String.valueOf(count),
                "%next%", nextReward);
    }

    /** Ближайшая ступень, которую игрок ещё не получал (после /ref reset пройденные ступени пропускаются). */
    private Integer nextMilestone(PlayerData data, int count) {
        for (Integer milestone : plugin.settings().milestones().tailMap(count, false).keySet()) {
            if (data == null || !data.rewardedMilestones.contains(milestone)) {
                return milestone;
            }
        }
        return null;
    }

    void showTop(CommandSender viewer) {
        List<PlayerData> top = store.all().stream()
                .filter(data -> !data.referrals.isEmpty())
                .sorted(Comparator.comparingInt((PlayerData data) -> data.referrals.size()).reversed()
                        .thenComparing(data -> nameOf(data.uuid), String.CASE_INSENSITIVE_ORDER))
                .limit(plugin.settings().topSize())
                .toList();
        if (top.isEmpty()) {
            messages.send(viewer, "top-empty");
            return;
        }
        messages.send(viewer, "top-header");
        int place = 1;
        for (PlayerData data : top) {
            messages.send(viewer, "top-line",
                    "%place%", String.valueOf(place++),
                    "%name%", nameOf(data.uuid),
                    "%count%", String.valueOf(data.referrals.size()));
        }
    }

    /** Админская отмена реферала. Уже выданные награды не отбираются. */
    void reset(CommandSender sender, String input) {
        Target target = resolve(input);
        if (target == null) {
            messages.send(sender, "player-not-found", "%name%", Messages.escape(input));
            return;
        }
        PlayerData data = store.get(target.uuid());
        if (data == null || data.referrer == null) {
            messages.send(sender, "reset-none", "%name%", target.name());
            return;
        }
        String inviterName = nameOf(data.referrer);
        PlayerData inviter = store.get(data.referrer);
        if (inviter != null) {
            inviter.referrals.remove(data.uuid);
            inviter.rewardedReferrals = Math.min(inviter.rewardedReferrals, inviter.referrals.size());
        }
        data.referrer = null;
        store.save();
        messages.send(sender, "reset-done", "%name%", target.name(), "%referrer%", inviterName);
    }

    private record Target(UUID uuid, String name) {
    }

    /** Ищет игрока, который хотя бы раз заходил на сервер. Без запросов к Mojang, поэтому не блокирует сервер. */
    private Target resolve(String input) {
        if (input.isEmpty() || input.length() > MAX_NAME_LENGTH) {
            return null;
        }
        Player online = Bukkit.getPlayerExact(input);
        if (online != null) {
            return new Target(online.getUniqueId(), online.getName());
        }
        PlayerData known = store.findByName(input);
        if (known != null) {
            return new Target(known.uuid, known.name);
        }
        // Игроки, заходившие до установки плагина, есть только в кеше сервера (usercache.json)
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(input);
        if (cached != null && cached.hasPlayedBefore()) {
            return new Target(cached.getUniqueId(), cached.getName() != null ? cached.getName() : input);
        }
        return null;
    }

    private String nameOf(UUID uuid) {
        PlayerData data = store.get(uuid);
        if (data != null && data.name != null) {
            return data.name;
        }
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name != null ? name : uuid.toString();
    }

    /** Совпадает ли IP с IP пригласившего или кого-то из уже приглашённых им игроков. */
    private boolean sharesIp(String ip, PlayerData inviter) {
        if (ip == null) {
            return false;
        }
        Player online = Bukkit.getPlayer(inviter.uuid);
        String inviterIp = online != null ? ipOf(online) : inviter.ip;
        if (ip.equals(inviterIp)) {
            return true;
        }
        for (UUID referral : inviter.referrals) {
            PlayerData other = store.get(referral);
            if (other != null && ip.equals(other.ip)) {
                return true;
            }
        }
        return false;
    }

    private void give(Reward reward, Player player, String... placeholders) {
        for (String command : reward.commands()) {
            String line = Messages.apply(command, placeholders).trim();
            if (line.startsWith("/")) {
                line = line.substring(1);
            }
            if (line.isEmpty()) {
                continue;
            }
            try {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line);
            } catch (RuntimeException e) {
                // Ошибка в одной команде не должна мешать остальным наградам
                plugin.getLogger().log(Level.WARNING, "Ошибка в команде награды: " + line, e);
            }
        }
        messages.sendRaw(player, reward.message(), placeholders);
        if (!reward.broadcast().isEmpty()) {
            Bukkit.broadcast(messages.parse(reward.broadcast(), placeholders));
        }
    }

    private static String ipOf(Player player) {
        InetSocketAddress address = player.getAddress();
        return address == null || address.getAddress() == null ? null : address.getAddress().getHostAddress();
    }
}
