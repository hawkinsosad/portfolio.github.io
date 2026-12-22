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
    private static final java.util.Map<String, String> DEFAULTS = new java.util.LinkedHashMap<>();

    /** Текст за замовчуванням; якщо його немає в config.yml — дописується туди, щоб можна було змінити. */
    public static void def(String key, String text) {
        DEFAULTS.put(key, text);
    }

    /** Дописати в config.yml повідомлення, яких там ще немає. Повертає true, якщо щось додано. */
    public static boolean writeMissing(FileConfiguration config) {
        boolean changed = false;
        for (var e : DEFAULTS.entrySet()) {
            if (!config.isSet("messages." + e.getKey())) {
                config.set("messages." + e.getKey(), e.getValue());
                changed = true;
            }
        }
        return changed;
    }

    private Msg() {}

    public static void load(FileConfiguration config) {
        cfg = config;
    }

    public static Component get(String key, String... kv) {
        String raw = cfg.getString("messages." + key, DEFAULTS.getOrDefault(key, key));
        TagResolver.Builder b = TagResolver.builder();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            b.resolver(Placeholder.unparsed(kv[i], kv[i + 1]));
        }
        return MM.deserialize(raw, b.build());
    }

    public static void broadcast(String key, String... kv) {
        org.bukkit.Bukkit.broadcast(MM.deserialize(cfg.getString("messages.prefix", "")).append(get(key, kv)));
    }

    public static void actionBar(org.bukkit.entity.Player p, String key, String... kv) {
        p.sendActionBar(get(key, kv));
    }

    public static void send(CommandSender to, String key, String... kv) {
        to.sendMessage(MM.deserialize(cfg.getString("messages.prefix", "")).append(get(key, kv)));
    }

    /** Як send, але значення — готові компоненти (напр. перекладна назва предмета). */
    public static void sendWith(CommandSender to, String key, TagResolver... values) {
        String raw = cfg.getString("messages." + key, DEFAULTS.getOrDefault(key, key));
        to.sendMessage(MM.deserialize(cfg.getString("messages.prefix", "")).append(MM.deserialize(raw, values)));
    }

    /** «1 смарагд», «3 смарагди», «5 смарагдів». */
    public static String plural(int n, String one, String few, String many) {
        int d = n % 10, h = n % 100;
        return n + " " + (d == 1 && h != 11 ? one : d >= 2 && d <= 4 && (h < 12 || h > 14) ? few : many);
    }

    public static String emeralds(int n) {
        return plural(n, "смарагд", "смарагди", "смарагдів");
    }

    /** Текст для назв і описів предметів (без курсиву, який Minecraft додає за замовчуванням). */
    public static Component item(String miniMessage) {
        return MM.deserialize(miniMessage).decoration(TextDecoration.ITALIC, false);
    }
}
