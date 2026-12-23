package ua.khutir.villagers;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Villager;
import org.bukkit.entity.memory.MemoryKey;

import java.util.ArrayList;
import java.util.List;

/** Село визначається за дзвоном (місцем зборів) жителя. */
public final class Villages {
    private Villages() {}

    public static Location bell(Villager v) {
        Location l = v.getMemory(MemoryKey.MEETING_POINT);
        if (l == null || l.getWorld() == null || !l.getWorld().equals(v.getWorld())) return null;
        return l;
    }

    /** Усі дзвони в завантажених чанках навколо. Жителі «запам'ятовують» дзвін не одразу, тож шукаємо самі блоки. */
    public static List<Location> bells(Location around, int chunks) {
        World w = around.getWorld();
        int cx = around.getBlockX() >> 4, cz = around.getBlockZ() >> 4;
        List<Location> out = new ArrayList<>();
        for (int x = cx - chunks; x <= cx + chunks; x++)
            for (int z = cz - chunks; z <= cz + chunks; z++) {
                if (!w.isChunkLoaded(x, z)) continue;
                for (BlockState s : w.getChunkAt(x, z).getTileEntities(b -> b.getType() == Material.BELL, false)) out.add(s.getLocation());
            }
        return out;
    }

    public static String key(Location bell) {
        return bell.getWorld().getName() + "_" + bell.getBlockX() + "_" + bell.getBlockY() + "_" + bell.getBlockZ();
    }
}
