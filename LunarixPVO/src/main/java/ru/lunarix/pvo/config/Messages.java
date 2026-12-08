package ru.lunarix.pvo.config;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** MiniMessage texts from the {@code messages} section; every text may use {@code <prefix>}. */
public final class Messages {

    private static final MiniMessage MINI = MiniMessage.miniMessage();

    private final Map<String, String> raw = new HashMap<>();
    private final TagResolver prefix;

    public Messages(ConfigurationSection section) {
        String prefixText = "";
        if (section != null) {
            prefixText = section.getString("prefix", "");
            for (String key : section.getKeys(false)) {
                String value = section.getString(key);
                if (value != null) raw.put(key, value);
            }
        }
        prefix = Placeholder.parsed("prefix", prefixText);
    }

    public String raw(String key) {
        return raw.getOrDefault(key, "");
    }

    public Component format(String key, TagResolver... resolvers) {
        String text = raw.get(key);
        if (text == null) return Component.text(key);
        return MINI.deserialize(text, TagResolver.resolver(prefix, TagResolver.resolver(resolvers)));
    }

    public void send(CommandSender to, String key, TagResolver... resolvers) {
        if (raw(key).isEmpty()) return;
        to.sendMessage(format(key, resolvers));
    }

    public void actionBar(Player to, String key, TagResolver... resolvers) {
        if (raw(key).isEmpty()) return;
        to.sendActionBar(format(key, resolvers));
    }

    /** For item names and lore, which Minecraft renders in italics unless told otherwise. */
    public static Component item(String text, TagResolver... resolvers) {
        return MINI.deserialize(text, resolvers).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static String num(double value) {
        if (value == Math.rint(value)) return Long.toString((long) value);
        return String.format(Locale.ROOT, "%.1f", value);
    }
}
