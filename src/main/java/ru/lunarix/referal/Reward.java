package ru.lunarix.referal;

import java.util.List;
import org.bukkit.configuration.ConfigurationSection;

/** Награда: консольные команды и необязательные сообщения игроку и всему серверу. */
record Reward(List<String> commands, String message, String broadcast) {

    static final Reward EMPTY = new Reward(List.of(), "", "");

    static Reward from(ConfigurationSection section) {
        if (section == null) {
            return EMPTY;
        }
        return new Reward(
                List.copyOf(section.getStringList("commands")),
                section.getString("message", ""),
                section.getString("broadcast", ""));
    }
}
