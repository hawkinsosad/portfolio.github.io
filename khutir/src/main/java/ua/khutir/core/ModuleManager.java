package ua.khutir.core;

import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import ua.khutir.KhutirPlugin;

import java.util.ArrayList;
import java.util.List;

/** Запуск/зупинка модулів. Помилка в одному модулі не ламає інші. */
public final class ModuleManager {
    private final KhutirPlugin plugin;
    private final List<Module> modules = new ArrayList<>();

    public ModuleManager(KhutirPlugin plugin) {
        this.plugin = plugin;
    }

    public void add(Module m) {
        modules.add(m);
    }

    public List<Module> all() {
        return modules;
    }

    @SuppressWarnings("unchecked")
    public <T extends Module> T get(Class<T> type) {
        for (Module m : modules) if (type.isInstance(m)) return (T) m;
        return null;
    }

    /** Активний модуль або null. */
    public <T extends Module> T active(Class<T> type) {
        T m = get(type);
        return m != null && m.active() ? m : null;
    }

    public void startAll() {
        for (Module m : modules) {
            if (!m.configEnabled()) continue;
            try {
                for (Listener l : m.listeners()) plugin.getServer().getPluginManager().registerEvents(l, plugin);
                m.start();
            } catch (Throwable t) {
                plugin.getLogger().severe("Модуль «" + m.title() + "» не запустився: " + t);
                t.printStackTrace();
                stop(m);
            }
        }
    }

    public void stopAll() {
        for (int i = modules.size() - 1; i >= 0; i--) stop(modules.get(i));
    }

    private void stop(Module m) {
        for (Listener l : m.listeners()) HandlerList.unregisterAll(l);
        if (!m.active()) return;
        try {
            m.save();
            m.stop();
        } catch (Throwable t) {
            plugin.getLogger().warning("Модуль «" + m.title() + "» зупинився з помилкою: " + t);
        }
    }

    public void saveAll() {
        for (Module m : modules) {
            if (!m.active()) continue;
            try {
                m.save();
            } catch (Throwable t) {
                plugin.getLogger().warning("Не вдалося зберегти «" + m.title() + "»: " + t);
            }
        }
    }
}
