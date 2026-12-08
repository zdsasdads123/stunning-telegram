package ru.lunarix.pvo.command;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import ru.lunarix.pvo.LunarixPVO;
import ru.lunarix.pvo.config.Messages;
import ru.lunarix.pvo.config.TierSettings;
import ru.lunarix.pvo.turret.Turret;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

/** /pvo give | friend add/remove/list | list | reload | help */
public final class PvoCommand implements TabExecutor {

    private static final String ADMIN = "lunarixpvo.admin";

    private final LunarixPVO plugin;

    public PvoCommand(LunarixPVO plugin) {
        this.plugin = plugin;
    }

    private Messages messages() {
        return plugin.messages();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "give" -> give(sender, args);
            case "friend", "friends", "f" -> friend(sender, args);
            case "list" -> list(sender, args);
            case "reload" -> {
                if (!checkAdmin(sender)) return true;
                plugin.reload();
                messages().send(sender, "reloaded");
            }
            default -> help(sender);
        }
        return true;
    }

    private void help(CommandSender sender) {
        messages().send(sender, "help");
        if (sender.hasPermission(ADMIN)) messages().send(sender, "help-admin");
    }

    private boolean checkAdmin(CommandSender sender) {
        if (sender.hasPermission(ADMIN)) return true;
        messages().send(sender, "no-permission");
        return false;
    }

    // /pvo give <player> <tier> [amount]
    private void give(CommandSender sender, String[] args) {
        if (!checkAdmin(sender)) return;
        if (args.length < 3) {
            help(sender);
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            messages().send(sender, "unknown-player", Placeholder.unparsed("player", args[1]));
            return;
        }
        TierSettings tier = plugin.settings().tier(args[2]);
        if (tier == null) {
            messages().send(sender, "unknown-tier", Placeholder.unparsed("tier", args[2]),
                    Placeholder.unparsed("tiers", String.join(", ", plugin.settings().tierIds())));
            return;
        }
        int amount = 1;
        if (args.length >= 4) {
            try {
                amount = Integer.parseInt(args[3]);
            } catch (NumberFormatException e) {
                amount = -1;
            }
            if (amount < 1 || amount > 2304) {
                messages().send(sender, "invalid-amount", Placeholder.unparsed("amount", args[3]));
                return;
            }
        }
        for (int left = amount; left > 0; ) {
            ItemStack item = plugin.items().create(tier, left);
            left -= item.getAmount();
            target.getInventory().addItem(item).values()
                    .forEach(rest -> target.getWorld().dropItemNaturally(target.getLocation(), rest));
        }
        String count = Integer.toString(amount);
        messages().send(sender, "given", Placeholder.unparsed("amount", count),
                Placeholder.parsed("tier", tier.name()), Placeholder.unparsed("player", target.getName()));
        if (sender != target) {
            messages().send(target, "received", Placeholder.unparsed("amount", count), Placeholder.parsed("tier", tier.name()));
        }
    }

    // /pvo friend add|remove <name>, /pvo friend list
    private void friend(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            messages().send(sender, "player-only");
            return;
        }
        if (!player.hasPermission("lunarixpvo.friend")) {
            messages().send(player, "no-permission");
            return;
        }
        String action = args.length >= 2 ? args[1].toLowerCase(Locale.ROOT) : "list";
        if (!action.equals("list") && args.length < 3) {
            help(player);
            return;
        }
        UUID owner = player.getUniqueId();
        switch (action) {
            case "add" -> {
                OfflinePlayer friend = resolve(args[2]);
                if (friend == null) {
                    messages().send(player, "unknown-player", Placeholder.unparsed("player", args[2]));
                    return;
                }
                String name = nameOf(friend.getUniqueId(), args[2]);
                if (friend.getUniqueId().equals(owner)) {
                    messages().send(player, "friend-self");
                } else if (plugin.friends().isFriend(owner, friend.getUniqueId())) {
                    messages().send(player, "friend-already", Placeholder.unparsed("player", name));
                } else if (plugin.friends().of(owner).size() >= plugin.settings().maxFriends) {
                    messages().send(player, "friend-limit", Placeholder.unparsed("max", Integer.toString(plugin.settings().maxFriends)));
                } else {
                    plugin.friends().add(owner, friend.getUniqueId());
                    messages().send(player, "friend-added", Placeholder.unparsed("player", name));
                }
            }
            case "remove", "del", "delete" -> {
                UUID friend = findFriend(owner, args[2]);
                if (friend == null || !plugin.friends().remove(owner, friend)) {
                    messages().send(player, "friend-not-found", Placeholder.unparsed("player", args[2]));
                } else {
                    messages().send(player, "friend-removed", Placeholder.unparsed("player", nameOf(friend, args[2])));
                }
            }
            default -> {
                List<UUID> friends = plugin.friends().list(owner);
                if (friends.isEmpty()) {
                    messages().send(player, "friend-list-empty");
                    return;
                }
                List<String> names = friends.stream().map(id -> nameOf(id, id.toString())).toList();
                messages().send(player, "friend-list", Placeholder.unparsed("count", Integer.toString(names.size())),
                        Placeholder.unparsed("list", String.join(", ", names)));
            }
        }
    }

    // /pvo list [player]
    private void list(CommandSender sender, String[] args) {
        UUID owner;
        String name;
        if (args.length >= 2) {
            if (!checkAdmin(sender)) return;
            OfflinePlayer target = resolve(args[1]);
            if (target == null) {
                messages().send(sender, "unknown-player", Placeholder.unparsed("player", args[1]));
                return;
            }
            owner = target.getUniqueId();
            name = nameOf(owner, args[1]);
        } else if (sender instanceof Player player) {
            owner = player.getUniqueId();
            name = player.getName();
        } else {
            messages().send(sender, "player-only");
            return;
        }
        List<Turret> turrets = plugin.turrets().owned(owner);
        if (turrets.isEmpty()) {
            messages().send(sender, "list-empty");
            return;
        }
        messages().send(sender, "list-header", Placeholder.unparsed("player", name),
                Placeholder.unparsed("count", Integer.toString(turrets.size())));
        for (Turret t : turrets) {
            TierSettings tier = plugin.settings().tier(t.tier());
            messages().send(sender, "list-entry",
                    Placeholder.parsed("tier", tier != null ? tier.name() : t.tier()),
                    Placeholder.unparsed("world", t.world()),
                    Placeholder.unparsed("x", Integer.toString(t.x())),
                    Placeholder.unparsed("y", Integer.toString(t.y())),
                    Placeholder.unparsed("z", Integer.toString(t.z())),
                    Placeholder.unparsed("health", Messages.num(Math.ceil(t.health()))),
                    Placeholder.unparsed("max_health", tier != null ? Messages.num(tier.maxHealth()) : "?"));
        }
    }

    /** Online players first, then players who have joined before (no web lookup). */
    private static OfflinePlayer resolve(String name) {
        Player online = Bukkit.getPlayerExact(name);
        return online != null ? online : Bukkit.getOfflinePlayerIfCached(name);
    }

    private UUID findFriend(UUID owner, String name) {
        for (UUID id : plugin.friends().list(owner)) {
            if (name.equalsIgnoreCase(Bukkit.getOfflinePlayer(id).getName())) return id;
        }
        OfflinePlayer player = resolve(name);
        return player == null ? null : player.getUniqueId();
    }

    private static String nameOf(UUID id, String fallback) {
        String name = Bukkit.getOfflinePlayer(id).getName();
        return name != null ? name : fallback;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        boolean admin = sender.hasPermission(ADMIN);
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of("friend", "list", "help"));
            if (admin) subs.addAll(List.of("give", "reload"));
            return filter(subs.stream(), args[0]);
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("give") && admin) {
            if (args.length == 2) return filter(onlineNames(), args[1]);
            if (args.length == 3) return filter(plugin.settings().tierIds().stream(), args[2]);
            if (args.length == 4) return filter(Stream.of("1", "2", "5", "10"), args[3]);
        }
        if (sub.equals("list") && admin && args.length == 2) return filter(onlineNames(), args[1]);
        if ((sub.equals("friend") || sub.equals("friends") || sub.equals("f")) && sender instanceof Player player) {
            if (args.length == 2) return filter(Stream.of("add", "remove", "list"), args[1]);
            if (args.length == 3 && args[1].equalsIgnoreCase("add")) {
                return filter(onlineNames().filter(n -> !n.equals(player.getName())), args[2]);
            }
            if (args.length == 3 && args[1].equalsIgnoreCase("remove")) {
                return filter(plugin.friends().list(player.getUniqueId()).stream().map(id -> nameOf(id, id.toString())), args[2]);
            }
        }
        return List.of();
    }

    private static Stream<String> onlineNames() {
        return Bukkit.getOnlinePlayers().stream().map(Player::getName);
    }

    private static List<String> filter(Stream<String> options, String prefix) {
        String p = prefix.toLowerCase(Locale.ROOT);
        return options.filter(o -> o.toLowerCase(Locale.ROOT).startsWith(p)).sorted().toList();
    }
}
