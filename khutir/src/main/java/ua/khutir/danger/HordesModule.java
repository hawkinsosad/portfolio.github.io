package ua.khutir.danger;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.History;
import ua.khutir.core.Module;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Нічні орди: кожну 7-му ніч біля гравців хвилями з'являються моби. Кожна наступна орда більша.
 * Моби з'являються ЛИШЕ в темряві (світло від факелів/ламп захищає базу).
 */
public final class HordesModule extends Module {
    private long activeNight = -1;
    private long lastWave;
    private BossBar bar;
    private NamespacedKey hordeKey;

    public HordesModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "hordes"; }
    @Override public String title() { return "Нічні орди"; }

    @Override
    protected void onEnable() {
        hordeKey = key("horde_mob");
        Msg.def("horde-start", "<dark_red>☠ Настала ніч орди №<n>! <gray>Ховайтеся у світлі або тримайте оборону разом.");
        Msg.def("horde-end", "<green>☀ Орду №<n> відбито! <gray>Ранок настав.");
        Msg.def("horde-soon", "<red>☠ Сьогодні вночі прийде орда. <gray>Готуйтеся!");
        bar = BossBar.bossBar(Msg.item("<dark_red>☠ Ніч орди"), 1f, BossBar.Color.RED, BossBar.Overlay.NOTCHED_10);
        every(200, this::tick);
    }

    @Override
    protected void onDisable() {
        for (var p : plugin.getServer().getOnlinePlayers()) p.hideBossBar(bar);
    }

    public int every() {
        return Math.max(2, sec().getInt("every-nights", 7));
    }

    /** Чи є ніч з таким номером ніччю орди. */
    public boolean isHordeNight(long nightIndex) {
        return (nightIndex + 1) % every() == 0;
    }

    private int number() {
        return data("hordes").get().getInt("count", 0);
    }

    private void tick() {
        World w = Night.overworld();
        if (w == null || w.getDifficulty() == Difficulty.PEACEFUL) return;
        long idx = Night.nightIndex(w);
        long t = w.getTime();
        if (isHordeNight(idx) && t >= 11000 && t < 11200) Msg.broadcast("horde-soon");

        if (activeNight < 0) {
            if (Night.isNight(w) && isHordeNight(idx)) {
                activeNight = idx;
                if (data("hordes").get().getLong("active-night", -1) == idx) return; // продовження після /khutir reload
                data("hordes").get().set("active-night", idx);
                data("hordes").get().set("count", number() + 1);
                lastWave = 0;
                Msg.broadcast("horde-start", "n", String.valueOf(number()));
                for (Player p : w.getPlayers()) {
                    p.showBossBar(bar);
                    p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 1f, 0.8f);
                }
            }
            return;
        }
        if (!Night.isNight(w) || idx != activeNight) {
            Msg.broadcast("horde-end", "n", String.valueOf(number()));
            History.add("☠", "Сервер відбив нічну орду №" + number());
            for (var p : plugin.getServer().getOnlinePlayers()) p.hideBossBar(bar);
            activeNight = -1;
            return;
        }
        bar.progress((float) Math.max(0, Math.min(1, (23000 - t) / 10000.0)));
        for (Player p : w.getPlayers()) p.showBossBar(bar);
        long now = System.currentTimeMillis();
        if (now - lastWave < sec().getInt("wave-seconds", 90) * 1000L) return;
        lastWave = now;
        int size = Math.min(sec().getInt("max-wave", 16), sec().getInt("base-wave", 4) + 2 * (number() - 1));
        for (Player p : w.getPlayers()) {
            if (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE) wave(p, size);
        }
    }

    private void wave(Player p, int size) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int spawned = 0;
        for (int attempt = 0; attempt < size * 4 && spawned < size; attempt++) {
            double a = r.nextDouble(Math.PI * 2), dist = r.nextDouble(20, 32);
            int x = p.getLocation().getBlockX() + (int) (Math.cos(a) * dist);
            int z = p.getLocation().getBlockZ() + (int) (Math.sin(a) * dist);
            if (!p.getWorld().isChunkLoaded(x >> 4, z >> 4)) continue;
            Block ground = p.getWorld().getHighestBlockAt(x, z);
            Block feet = ground.getRelative(0, 1, 0);
            if (Math.abs(feet.getY() - p.getLocation().getBlockY()) > 12) continue;
            if (!ground.getType().isSolid() || ground.isLiquid() || !feet.isPassable() || !feet.getRelative(0, 1, 0).isPassable()) continue;
            if (feet.getLightFromBlocks() > 0) continue; // світло захищає
            double roll = r.nextDouble();
            Class<? extends Monster> type = roll < 0.4 ? Zombie.class : roll < 0.65 ? Skeleton.class : roll < 0.85 ? Spider.class : Creeper.class;
            Monster m = p.getWorld().spawn(feet.getLocation().add(0.5, 0, 0.5), type, mob -> {
                mob.getPersistentDataContainer().set(hordeKey, PersistentDataType.BYTE, (byte) 1);
                mob.setRemoveWhenFarAway(true);
            });
            m.setTarget(p);
            spawned++;
        }
    }
}
