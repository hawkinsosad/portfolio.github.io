package ua.khutir.world;

import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockGrowEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import net.kyori.adventure.title.Title;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.Module;
import ua.khutir.core.Time;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Сезони: кожна пора триває N реальних днів (за замовчуванням 2). Впливають на швидкість росту культур
 * у звичайному світі під відкритим небом. Підземні ферми (без денного світла) сезонів не помічають.
 */
public final class SeasonsModule extends Module {
    private Season announced;

    public SeasonsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "seasons"; }
    @Override public String title() { return "Сезони"; }

    public Season current() {
        double len = Math.max(0.05, sec().getDouble("days-per-season", 2.0));
        int start = 0;
        try {
            start = Season.valueOf(sec().getString("start", "SPRING").toUpperCase()).ordinal();
        } catch (IllegalArgumentException ignored) {}
        int idx = (int) Math.floor(Time.daysSinceStart() / len);
        return Season.values()[Math.floorMod(start + idx, 4)];
    }

    /** Скільки годин до наступного сезону. */
    public double hoursLeft() {
        double len = Math.max(0.05, sec().getDouble("days-per-season", 2.0));
        double d = Time.daysSinceStart();
        return (len - (d % len)) * 24;
    }

    @Override
    protected void onEnable() {
        Msg.def("season-change", "<white>Настала <season>! <gray><effect>");
        Msg.def("season-info", "<gray>Зараз: <season> <dark_gray>(ще ~<hours> год)<newline><gray><effect>");
        announced = current();
        command("season", this::onCommand, (s, c, a, args) -> List.of());
        every(1200, this::checkChange);
    }

    private void checkChange() {
        Season now = current();
        if (now == announced) return;
        announced = now;
        Msg.broadcast("season-change", "season", now.icon + " " + now.title, "effect", now.effect);
        for (Player p : plugin.getServer().getOnlinePlayers())
            p.showTitle(Title.title(Msg.item(now.color + now.icon + " " + now.title), Msg.item("<gray>" + now.effect)));
    }

    private boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        Season s = current();
        Msg.send(sender, "season-info", "season", s.icon + " " + s.title,
                "hours", String.valueOf((int) Math.ceil(hoursLeft())), "effect", s.effect);
        return true;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Season s = current();
        later(40, () -> e.getPlayer().sendActionBar(Msg.item(s.color + s.icon + " " + s.title + " <gray>— " + s.effect)));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onGrow(BlockGrowEvent e) {
        Block b = e.getBlock();
        if (b.getWorld().getEnvironment() != World.Environment.NORMAL) return;
        if (!(e.getNewState().getBlockData() instanceof Ageable)) return; // тільки культури з віком
        if (b.getLightFromSky() < 8) return; // підвал / печера — сезони не діють
        double g = current().growth;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (g < 1) {
            if (r.nextDouble() > g) e.setCancelled(true);
        } else if (g > 1 && r.nextDouble() < g - 1) {
            // Додатковий крок росту наступного тіку
            later(1, () -> {
                if (b.getBlockData() instanceof Ageable a && a.getAge() < a.getMaximumAge()) {
                    a.setAge(a.getAge() + 1);
                    b.setBlockData(a, true);
                }
            });
        }
    }
}
