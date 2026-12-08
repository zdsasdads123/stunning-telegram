package ru.lunarix.referal;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

final class PlayerData {

    final UUID uuid;
    String name;
    String ip;
    /** Кто пригласил этого игрока, null — ещё не указан. */
    UUID referrer;
    /** Награда новичка выдаётся один раз, даже если админ сбросил пригласившего и игрок указал его заново. */
    boolean invitedRewarded;
    /** Скольким рефералам уже выдана награда per-referral (и показано уведомление). */
    int rewardedReferrals;
    final Set<Integer> rewardedMilestones = new TreeSet<>();
    /** Кого пригласил этот игрок. В файл не пишется — восстанавливается по полю referrer. */
    final Set<UUID> referrals = new LinkedHashSet<>();

    PlayerData(UUID uuid) {
        this.uuid = uuid;
    }

    Snapshot snapshot() {
        return new Snapshot(uuid, name, ip, referrer, invitedRewarded, rewardedReferrals, List.copyOf(rewardedMilestones));
    }

    /** Неизменяемая копия для записи на диск в фоновом потоке. */
    record Snapshot(UUID uuid, String name, String ip, UUID referrer, boolean invitedRewarded, int rewardedReferrals,
                    List<Integer> rewardedMilestones) {
    }
}
