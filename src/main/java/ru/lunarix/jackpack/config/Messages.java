package ru.lunarix.jackpack.config;

import java.util.List;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

/** Texts from the {@code messages} section; missing keys fall back to the bundled config.yml. */
public final class Messages {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final FileConfiguration config;
    private final Component prefix;

    public Messages(FileConfiguration config) {
        this.config = config;
        this.prefix = MINI_MESSAGE.deserialize(raw("prefix"));
    }

    public Component get(String key, TagResolver... resolvers) {
        return parse(raw(key), resolvers);
    }

    public List<Component> list(String key, TagResolver... resolvers) {
        return config.getStringList("messages." + key).stream().map(line -> parse(line, resolvers)).toList();
    }

    /** Sends a prefixed chat message; an empty text in the config disables the message. */
    public void send(Audience audience, String key, TagResolver... resolvers) {
        String text = raw(key);
        if (!text.isBlank()) {
            audience.sendMessage(prefix.append(MINI_MESSAGE.deserialize(text, resolvers)));
        }
    }

    public void actionBar(Player player, String key, TagResolver... resolvers) {
        String text = raw(key);
        if (!text.isBlank()) {
            player.sendActionBar(MINI_MESSAGE.deserialize(text, resolvers));
        }
    }

    private String raw(String key) {
        return config.getString("messages." + key, "");
    }

    private static Component parse(String text, TagResolver... resolvers) {
        return MINI_MESSAGE.deserialize(text, resolvers).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }
}
