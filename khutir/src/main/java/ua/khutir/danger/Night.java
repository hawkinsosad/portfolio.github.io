package ua.khutir.danger;

import org.bukkit.Bukkit;
import org.bukkit.World;

/** Ніч і номер дня в головному (звичайному) світі. */
public final class Night {
    private Night() {}

    public static World overworld() {
        for (World w : Bukkit.getWorlds()) if (w.getEnvironment() == World.Environment.NORMAL) return w;
        return null;
    }

    public static boolean isNight(World w) {
        long t = w.getTime();
        return t >= 13000 && t < 23000;
    }

    /** Номер «ночі»: ніч після дня N має номер N. */
    public static long nightIndex(World w) {
        return w.getFullTime() / 24000L;
    }
}
