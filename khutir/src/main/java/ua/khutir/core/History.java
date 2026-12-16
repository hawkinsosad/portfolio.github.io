package ua.khutir.core;

import org.bukkit.configuration.file.YamlConfiguration;
import ua.khutir.KhutirPlugin;

import java.util.ArrayList;
import java.util.List;

/** Літопис сервера: модулі записують сюди важливі події, а модуль «Книга історії» показує їх. */
public final class History {
    private static KhutirPlugin plugin;

    private History() {}

    public static void init(KhutirPlugin p) {
        plugin = p;
    }

    private static DataStore store() {
        return plugin.data("history");
    }

    /** Додати подію (з датою). */
    public static void add(String icon, String text) {
        if (plugin == null) return;
        YamlConfiguration y = store().get();
        List<String> list = new ArrayList<>(y.getStringList("events"));
        list.add(Time.date() + "|" + icon + "|" + text);
        if (list.size() > 500) list = list.subList(list.size() - 500, list.size());
        y.set("events", list);
    }

    /** Записати подію лише один раз (напр. «перший незерит»). Повертає true, якщо записано зараз. */
    public static boolean first(String key, String icon, String text) {
        if (plugin == null) return false;
        YamlConfiguration y = store().get();
        if (y.getBoolean("firsts." + key)) return false;
        y.set("firsts." + key, true);
        add(icon, text);
        return true;
    }

    public static List<String[]> events() {
        List<String[]> out = new ArrayList<>();
        if (plugin == null) return out;
        for (String s : store().get().getStringList("events")) {
            String[] f = s.split("\\|", 3);
            if (f.length == 3) out.add(f);
        }
        return out;
    }
}
