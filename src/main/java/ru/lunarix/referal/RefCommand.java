package ru.lunarix.referal;

import io.papermc.paper.command.brigadier.BasicCommand;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * /ref — своя статистика, /ref &lt;ник&gt; — указать пригласившего, /ref top — топ.
 * Для админов: /ref reload, /ref info &lt;ник&gt;, /ref reset &lt;ник&gt;.
 */
final class RefCommand implements BasicCommand {

    private static final String USE_PERMISSION = "lunarixreferal.use";
    private static final String ADMIN_PERMISSION = "lunarixreferal.admin";
    private static final List<String> ADMIN_SUBCOMMANDS = List.of("reload", "info", "reset");

    private final LunarixReferal plugin;
    private final ReferralService service;
    private final Messages messages;

    RefCommand(LunarixReferal plugin, ReferralService service, Messages messages) {
        this.plugin = plugin;
        this.service = service;
        this.messages = messages;
    }

    @Override
    public void execute(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        if (args.length == 0) {
            if (sender instanceof Player player) {
                service.showOwnStats(player);
            }
            if (sender.hasPermission(ADMIN_PERMISSION)) {
                messages.send(sender, "admin-help");
            } else if (!(sender instanceof Player)) {
                messages.send(sender, "players-only");
            }
            return;
        }

        String subcommand = args[0].toLowerCase(Locale.ROOT);
        if (subcommand.equals("top")) {
            service.showTop(sender);
            return;
        }
        if (ADMIN_SUBCOMMANDS.contains(subcommand)) {
            if (!sender.hasPermission(ADMIN_PERMISSION)) {
                messages.send(sender, "no-permission");
            } else if (subcommand.equals("reload")) {
                plugin.reloadSettings();
                messages.send(sender, "reloaded");
            } else if (args.length < 2) {
                messages.send(sender, "admin-help");
            } else if (subcommand.equals("info")) {
                service.showStats(sender, args[1]);
            } else {
                service.reset(sender, args[1]);
            }
            return;
        }

        if (sender instanceof Player player) {
            service.setReferrer(player, args[0]);
        } else {
            messages.send(sender, "players-only");
        }
    }

    @Override
    public Collection<String> suggest(CommandSourceStack source, String[] args) {
        CommandSender sender = source.getSender();
        boolean admin = sender.hasPermission(ADMIN_PERMISSION);
        List<String> options = new ArrayList<>();
        // Paper передаёт пустой массив для "/ref " и добавляет "" в конец, если после аргумента стоит пробел
        if (args.length <= 1) {
            options.add("top");
            if (admin) {
                options.addAll(ADMIN_SUBCOMMANDS);
            }
            addPlayerNames(options, sender, false);
        } else if (args.length == 2 && admin
                && (args[0].equalsIgnoreCase("info") || args[0].equalsIgnoreCase("reset"))) {
            addPlayerNames(options, sender, true);
        }
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream()
                .filter(option -> option.toLowerCase(Locale.ROOT).startsWith(prefix))
                .toList();
    }

    @Override
    public String permission() {
        return USE_PERMISSION;
    }

    private static void addPlayerNames(List<String> options, CommandSender sender, boolean includeSelf) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            boolean visible = !(sender instanceof Player viewer) || viewer.canSee(online);
            if (visible && (includeSelf || online != sender)) {
                options.add(online.getName());
            }
        }
    }
}
