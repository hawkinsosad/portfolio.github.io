package ua.khutir;

import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import ua.khutir.horse.*;
import ua.khutir.util.Items;

import java.util.Arrays;
import java.util.List;

public final class KhutirPlugin extends JavaPlugin implements TabCompleter {
    private Horseshoes horseshoes;
    private HorseStats stats;
    private HorseVisuals visuals;
    private HorseListener horses;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Keys.init(this);
        Msg.load(getConfig());

        horseshoes = new Horseshoes(this);
        stats = new HorseStats(this, horseshoes);
        visuals = new HorseVisuals(this);
        horses = new HorseListener(this, stats, visuals);

        getServer().getPluginManager().registerEvents(horseshoes, this);
        getServer().getPluginManager().registerEvents(horses, this);
        horseshoes.registerRecipes();

        getServer().getScheduler().runTaskTimer(this, visuals::tick, 1L, 1L);
        getServer().getScheduler().runTaskTimer(this, stats::rideTick, 10L, 10L);
        getServer().getScheduler().runTaskTimer(this, stats::regenTick, 200L, 200L);

        // Коні, які вже завантажені (наприклад, після /reload)
        for (World w : getServer().getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (HorseVisuals.isOurDisplay(e)) e.remove();
                else if (e instanceof Horse h) horses.prepare(h);
            }
        }

        var cmd = getCommand("khutir");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
        getLogger().info("Хутір увімкнено. Модуль «Конюшня» готовий.");
    }

    @Override
    public void onDisable() {
        if (horses != null) horses.closeAllMenus();
        if (visuals != null) visuals.cleanupAll();
        if (horseshoes != null) horseshoes.unregisterRecipes();
        for (World w : getServer().getWorlds()) {
            for (Horse h : w.getEntitiesByClass(Horse.class)) HorseStats.clear(h);
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, String @NotNull [] args) {
        if (args.length == 0) {
            sender.sendMessage("/khutir reload | /khutir give <iron|gold|diamond|spiked|netherite> [гравець]");
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "reload" -> {
                reloadConfig();
                Msg.load(getConfig());
                for (World w : getServer().getWorlds())
                    for (Horse h : w.getEntitiesByClass(Horse.class)) horses.prepare(h);
                Msg.send(sender, "reloaded");
            }
            case "give" -> {
                HorseshoeType t = args.length > 1 ? HorseshoeType.byId(args[1]) : null;
                if (t == null) {
                    sender.sendMessage("Тип: iron, gold, diamond, spiked, netherite");
                    return true;
                }
                Player target = args.length > 2 ? getServer().getPlayerExact(args[2])
                        : sender instanceof Player p ? p : null;
                if (target == null) {
                    sender.sendMessage("Гравця не знайдено.");
                    return true;
                }
                Items.give(target, horseshoes.create(t));
                Msg.send(sender, "given", "item", t.title);
            }
            default -> sender.sendMessage("/khutir reload | /khutir give <тип> [гравець]");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, String @NotNull [] args) {
        if (args.length == 1) return filter(List.of("reload", "give"), args[0]);
        if (args.length == 2 && args[0].equalsIgnoreCase("give"))
            return filter(Arrays.stream(HorseshoeType.values()).map(t -> t.id).toList(), args[1]);
        if (args.length == 3 && args[0].equalsIgnoreCase("give")) return null; // ніки гравців
        return List.of();
    }

    private static List<String> filter(List<String> options, String prefix) {
        return options.stream().filter(o -> o.startsWith(prefix.toLowerCase())).toList();
    }
}
