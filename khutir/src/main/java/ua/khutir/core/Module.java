package ua.khutir.core;

import org.bukkit.NamespacedKey;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.Listener;
import org.bukkit.scheduler.BukkitTask;
import ua.khutir.KhutirPlugin;

import java.util.ArrayList;
import java.util.List;

/**
 * Модуль плагіна. Вмикається/вимикається через "<id>.enabled" у config.yml.
 * Слухачі реєструються тільки для увімкнених модулів, задачі скасовуються при вимкненні.
 */
public abstract class Module implements Listener {
    protected final KhutirPlugin plugin;
    private final List<BukkitTask> tasks = new ArrayList<>();
    private final List<String> commands = new ArrayList<>();
    private boolean active;

    protected Module(KhutirPlugin plugin) {
        this.plugin = plugin;
    }

    /** Розділ у config.yml. */
    public abstract String id();

    /** Назва для логів і /khutir. */
    public abstract String title();

    public boolean configEnabled() {
        return plugin.getConfig().getBoolean(id() + ".enabled", true);
    }

    public boolean active() {
        return active;
    }

    /** Слухачі модуля (за замовчуванням — сам модуль). */
    public List<Listener> listeners() {
        return List.of(this);
    }

    /** Викликається при увімкненні (у т.ч. після /khutir reload). */
    protected void onEnable() {}

    /** Викликається при вимкненні — прибрати сутності, зберегти дані. */
    protected void onDisable() {}

    /** Викликається кожні 5 хв і при вимкненні сервера. */
    public void save() {}

    final void start() {
        active = true;
        onEnable();
    }

    final void stop() {
        try {
            onDisable();
        } finally {
            for (BukkitTask t : tasks) t.cancel();
            tasks.clear();
            for (String name : commands) {
                PluginCommand c = plugin.getCommand(name);
                if (c != null) {
                    c.setExecutor(plugin);
                    c.setTabCompleter(plugin);
                }
            }
            commands.clear();
            active = false;
        }
    }

    protected FileConfiguration cfg() {
        return plugin.getConfig();
    }

    protected ConfigurationSection sec() {
        ConfigurationSection s = cfg().getConfigurationSection(id());
        return s != null ? s : cfg().createSection(id());
    }

    protected NamespacedKey key(String name) {
        return new NamespacedKey(plugin, name);
    }

    protected void every(long periodTicks, Runnable r) {
        tasks.add(plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            try {
                r.run();
            } catch (Throwable t) {
                plugin.getLogger().warning("[" + id() + "] помилка в задачі: " + t);
                t.printStackTrace();
            }
        }, periodTicks, periodTicks));
    }

    /** Одноразова відкладена дія; не виконується, якщо модуль уже вимкнено. */
    protected void later(long ticks, Runnable r) {
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (active) r.run();
        }, ticks);
    }

    protected void command(String name, CommandExecutor exec, TabCompleter tab) {
        PluginCommand c = plugin.getCommand(name);
        if (c == null) return;
        commands.add(name);
        c.setExecutor(exec);
        if (tab != null) c.setTabCompleter(tab);
    }

    protected DataStore data(String name) {
        return plugin.data(name);
    }
}
