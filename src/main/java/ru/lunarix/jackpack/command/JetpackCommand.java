package ru.lunarix.jackpack.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import ru.lunarix.jackpack.LunarixJackpack;
import ru.lunarix.jackpack.item.ItemRef;

/** /jetpack (alias /jp): help, recipes, give, reload. */
public final class JetpackCommand {

    private JetpackCommand() {
    }

    public static LiteralCommandNode<CommandSourceStack> create(LunarixJackpack plugin) {
        return Commands.literal("jetpack")
            .executes(context -> help(plugin, context.getSource().getSender()))
            .then(Commands.literal("help")
                .executes(context -> help(plugin, context.getSource().getSender())))
            .then(Commands.literal("recipes")
                .executes(context -> recipes(plugin, context.getSource())))
            .then(Commands.literal("give")
                .requires(source -> source.getSender().hasPermission(LunarixJackpack.PERMISSION_ADMIN))
                .then(Commands.argument("targets", ArgumentTypes.players())
                    .then(Commands.argument("item", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
                            plugin.items().giveableIds().stream()
                                .filter(id -> id.startsWith(typed))
                                .forEach(builder::suggest);
                            return builder.buildFuture();
                        })
                        .executes(context -> give(plugin, context, 1))
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 64))
                            .executes(context -> give(plugin, context, IntegerArgumentType.getInteger(context, "amount")))))))
            .then(Commands.literal("reload")
                .requires(source -> source.getSender().hasPermission(LunarixJackpack.PERMISSION_ADMIN))
                .executes(context -> {
                    plugin.reload();
                    plugin.messages().send(context.getSource().getSender(), "reloaded");
                    return Command.SINGLE_SUCCESS;
                }))
            .build();
    }

    private static int help(LunarixJackpack plugin, CommandSender sender) {
        plugin.messages().list("help").forEach(sender::sendMessage);
        if (sender.hasPermission(LunarixJackpack.PERMISSION_ADMIN)) {
            plugin.messages().list("help-admin").forEach(sender::sendMessage);
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int recipes(LunarixJackpack plugin, CommandSourceStack source) {
        if (!(source.getExecutor() instanceof Player player)) {
            plugin.messages().send(source.getSender(), "only-players");
            return 0;
        }
        plugin.menu().openMain(player);
        return Command.SINGLE_SUCCESS;
    }

    private static int give(LunarixJackpack plugin, CommandContext<CommandSourceStack> context, int amount)
        throws CommandSyntaxException {
        CommandSender sender = context.getSource().getSender();
        String input = StringArgumentType.getString(context, "item");
        ItemRef ref = plugin.items().resolveGiveable(input);
        if (ref == null) {
            plugin.messages().send(sender, "unknown-item", Placeholder.unparsed("id", input),
                Placeholder.unparsed("ids", String.join(", ", plugin.items().giveableIds())));
            return 0;
        }
        List<Player> targets = context.getArgument("targets", PlayerSelectorArgumentResolver.class)
            .resolve(context.getSource());
        for (Player target : targets) {
            plugin.items().give(target, ref, amount);
            plugin.messages().send(sender, "given",
                Placeholder.unparsed("amount", String.valueOf(amount)),
                Placeholder.component("item", plugin.items().displayName(ref)),
                Placeholder.unparsed("player", target.getName()));
        }
        return targets.size();
    }
}
