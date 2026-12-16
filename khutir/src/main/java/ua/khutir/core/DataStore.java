package ua.khutir.core;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;

/** Простий YAML-файл даних у plugins/Khutir/data/<name>.yml. */
public final class DataStore {
    private final File file;
    private final Plugin plugin;
    private YamlConfiguration yaml;

    public DataStore(Plugin plugin, String name) {
        this.plugin = plugin;
        this.file = new File(new File(plugin.getDataFolder(), "data"), name + ".yml");
        load();
    }

    public void load() {
        yaml = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
    }

    public YamlConfiguration get() {
        return yaml;
    }

    public void save() {
        try {
            file.getParentFile().mkdirs();
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Не вдалося зберегти " + file.getName() + ": " + e.getMessage());
        }
    }
}
