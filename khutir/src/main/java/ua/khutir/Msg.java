package ua.khutir;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;

/** Повідомлення з config.yml у форматі MiniMessage. Плейсхолдери: <name>, <count> тощо. */
public final class Msg {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static FileConfiguration cfg;

    private Msg() {}

    static void load(FileConfiguration config) {
        cfg = config;
    }

    public static Component get(String key, String... kv) {
        String raw = cfg.getString("messages." + key, key);
        TagResolver.Builder b = TagResolver.builder();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            b.resolver(Placeholder.unparsed(kv[i], kv[i + 1]));
        }
        return MM.deserialize(raw, b.build());
    }

    public static void send(CommandSender to, String key, String... kv) {
        to.sendMessage(MM.deserialize(cfg.getString("messages.prefix", "")).append(get(key, kv)));
    }

    /** Текст для назв і описів предметів (без курсиву, який Minecraft додає за замовчуванням). */
    public static Component item(String miniMessage) {
        return MM.deserialize(miniMessage).decoration(TextDecoration.ITALIC, false);
    }
}
