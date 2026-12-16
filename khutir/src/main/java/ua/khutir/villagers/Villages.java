package ua.khutir.villagers;

import org.bukkit.Location;
import org.bukkit.entity.Villager;
import org.bukkit.entity.memory.MemoryKey;

/** Село визначається за дзвоном (місцем зборів) жителя. */
public final class Villages {
    private Villages() {}

    public static Location bell(Villager v) {
        Location l = v.getMemory(MemoryKey.MEETING_POINT);
        if (l == null || l.getWorld() == null || !l.getWorld().equals(v.getWorld())) return null;
        return l;
    }

    public static String key(Location bell) {
        return bell.getWorld().getName() + "_" + bell.getBlockX() + "_" + bell.getBlockY() + "_" + bell.getBlockZ();
    }
}
