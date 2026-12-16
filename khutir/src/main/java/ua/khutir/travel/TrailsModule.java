package ua.khutir.travel;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerMoveEvent;
import ua.khutir.KhutirPlugin;
import ua.khutir.core.Module;

import java.util.HashMap;
import java.util.Map;

/**
 * Тропи: там, де часто ходять (і їздять верхи), трава поступово перетворюється на стежку.
 * Присядь — і не витопчеш траву (щоб не псувати газон біля бази).
 */
public final class TrailsModule extends Module {
    private final Map<String, Map<Long, Integer>> steps = new HashMap<>();

    public TrailsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "trails"; }
    @Override public String title() { return "Тропи"; }

    @Override
    protected void onEnable() {
        steps.clear();
        // Раз на 10 хвилин сліди «заростають» наполовину
        every(12000, () -> {
            for (Map<Long, Integer> m : steps.values()) {
                m.replaceAll((k, v) -> v / 2);
                m.values().removeIf(v -> v <= 0);
            }
        });
    }

    private static long pack(Block b) {
        return ((long) b.getX() & 0x3FFFFFF) << 38 | ((long) b.getZ() & 0x3FFFFFF) << 12 | ((long) b.getY() & 0xFFF);
    }

    /** Крок по блоку (вага: людина 1, кінь 2). */
    public void step(Block ground, int weight) {
        if (ground.getWorld().getEnvironment() != World.Environment.NORMAL) return;
        if (ground.getType() != Material.GRASS_BLOCK) return;
        Block above = ground.getRelative(0, 1, 0);
        Map<Long, Integer> m = steps.computeIfAbsent(ground.getWorld().getName(), k -> new HashMap<>());
        long key = pack(ground);
        int n = m.merge(key, weight, Integer::sum);
        if (n < sec().getInt("steps-to-path", 40)) return;
        m.remove(key);
        if (above.getType() == Material.SHORT_GRASS || above.getType() == Material.TALL_GRASS || above.getType() == Material.FERN) {
            above.setType(Material.AIR); // витоптана трава
        }
        if (above.getType().isAir()) ground.setType(Material.DIRT_PATH);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (!e.hasChangedBlock()) return;
        Player p = e.getPlayer();
        if (p.isSneaking() || p.isFlying() || p.isGliding() || p.getGameMode() == GameMode.SPECTATOR || p.isInsideVehicle()) return;
        if (!p.isOnGround()) return;
        step(e.getTo().clone().subtract(0, 0.2, 0).getBlock(), 1);
    }
}
