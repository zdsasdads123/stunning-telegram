package ru.lunarix.referal;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Сообщения из секции messages в config.yml (формат MiniMessage).
 * Плейсхолдеры передаются парами: "%name%", значение. Значения вставляются как MiniMessage,
 * поэтому всё, что ввёл игрок, нужно пропускать через {@link #escape}.
 */
final class Messages {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();

    private final JavaPlugin plugin;

    Messages(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Сообщение может быть строкой или списком строк. */
    void send(Audience audience, String key, String... placeholders) {
        FileConfiguration config = plugin.getConfig();
        String path = "messages." + key;
        if (config.isList(path)) {
            for (String line : config.getStringList(path)) {
                audience.sendMessage(parse(line, placeholders));
            }
        } else {
            sendRaw(audience, raw(key), placeholders);
        }
    }

    /** Пустой шаблон не отправляется. */
    void sendRaw(Audience audience, String template, String... placeholders) {
        if (template != null && !template.isEmpty()) {
            audience.sendMessage(parse(template, placeholders));
        }
    }

    String raw(String key) {
        String value = plugin.getConfig().getString("messages." + key);
        return value == null ? "" : value;
    }

    Component parse(String template, String... placeholders) {
        return MINI_MESSAGE.deserialize(apply(template.replace("%prefix%", raw("prefix")), placeholders));
    }

    static String apply(String text, String... placeholders) {
        String result = text;
        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            result = result.replace(placeholders[i], placeholders[i + 1]);
        }
        return result;
    }

    static String escape(String input) {
        return MINI_MESSAGE.escapeTags(input);
    }
}
