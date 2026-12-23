package ua.khutir;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import ua.khutir.core.*;
import ua.khutir.core.Module;
import ua.khutir.horse.HorseModule;
import ua.khutir.util.Items;

import java.util.*;

public final class KhutirPlugin extends JavaPlugin implements TabCompleter {
    private final Map<String, DataStore> stores = new HashMap<>();
    private ModuleManager modules;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Keys.init(this);
        ua.khutir.core.Furniture.init(this);
        DataStore core = data("core");
        if (!core.get().isSet("epoch")) {
            core.get().set("epoch", System.currentTimeMillis());
            core.save();
        }
        updateDefault(core, "horses.cart.slowdown", 0.30, 0.20);
        updateDefault(core, "trough.radius", 6, 10);
        Time.configure(getConfig().getString("timezone", "Europe/Kyiv"), core.get().getLong("epoch"));
        Msg.load(getConfig());
        History.init(this);
        ua.khutir.core.ResourcePack.load(this);

        getServer().getPluginManager().registerEvents(new CustomItems(), this);

        modules = new ModuleManager(this);
        Modules.registerAll(this, modules);
        startModules();

        getServer().getScheduler().runTaskTimer(this, this::saveAll, 6000L, 6000L);

        var cmd = getCommand("khutir");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
        long on = modules.all().stream().filter(Module::active).count();
        getLogger().info("Хутір увімкнено: " + on + "/" + modules.all().size() + " модулів.");
    }

    /** Один раз підтягує нове стандартне значення в уже створений config.yml, якщо адмін старе не змінював. */
    private void updateDefault(DataStore core, String path, double old, double now) {
        String flag = "updated." + path.replace('.', '_');
        if (core.get().getBoolean(flag)) return;
        if (getConfig().isSet(path) && Math.abs(getConfig().getDouble(path) - old) < 1e-9) {
            if (getConfig().isInt(path)) getConfig().set(path, (int) now);
            else getConfig().set(path, now);
            saveConfig();
            getLogger().info("Оновлено налаштування " + path + ": " + old + " → " + now);
        }
        core.get().set(flag, true);
        core.save();
    }

    private void startModules() {
        CustomItems.unregisterAll();
        modules.startAll();
        if (Msg.writeMissing(getConfig())) saveConfig();
    }

    @Override
    public void onDisable() {
        if (modules != null) modules.stopAll();
        saveAll();
    }

    private void saveAll() {
        if (modules != null) modules.saveAll();
        for (DataStore d : stores.values()) d.save();
    }

    public DataStore data(String name) {
        return stores.computeIfAbsent(name, n -> new DataStore(this, n));
    }

    public ModuleManager modules() {
        return modules;
    }

    // ═════════ /khutir ═════════

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String @NotNull [] args) {
        if (!command.getName().equals("khutir")) {
            sender.sendMessage(Msg.item("<gray>Цю механіку вимкнено на сервері."));
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase();
        switch (sub) {
            case "reload" -> {
                modules.stopAll();
                saveAll();
                reloadConfig();
                Msg.load(getConfig());
                Time.configure(getConfig().getString("timezone", "Europe/Kyiv"), data("core").get().getLong("epoch"));
                startModules();
                Msg.send(sender, "reloaded");
            }
            case "give" -> {
                ItemStack it = args.length > 1 ? CustomItems.create(args[1]) : null;
                if (it == null) {
                    sender.sendMessage("Предмети: " + String.join(", ", CustomItems.ids()));
                    return true;
                }
                Player target = args.length > 2 ? getServer().getPlayerExact(args[2]) : sender instanceof Player p ? p : null;
                if (target == null) {
                    sender.sendMessage("Гравця не знайдено.");
                    return true;
                }
                if (args.length > 3) it.setAmount(Math.max(1, Math.min(it.getMaxStackSize(), parse(args[3]))));
                Items.give(target, it);
                Msg.send(sender, "given", "item", args[1]);
            }
            case "modules" -> {
                for (Module m : modules.all())
                    sender.sendMessage((m.active() ? "§a✔ " : "§7✘ ") + m.title() + " §8(" + m.id() + ")");
            }
            default -> sender.sendMessage("/khutir reload | modules | give <предмет> [гравець] [кількість]");
        }
        return true;
    }

    private static int parse(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, String @NotNull [] args) {
        if (!command.getName().equals("khutir")) return List.of();
        if (args.length == 1) return filter(List.of("reload", "modules", "give"), args[0]);
        if (args.length == 2 && args[0].equalsIgnoreCase("give")) return filter(new ArrayList<>(CustomItems.ids()), args[1]);
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) return null;
        return List.of();
    }

    private static List<String> filter(Collection<String> options, String prefix) {
        return options.stream().filter(o -> o.startsWith(prefix.toLowerCase())).toList();
    }
}
