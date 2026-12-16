package ua.khutir.util;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.generator.structure.Structure;
import org.bukkit.util.StructureSearchResult;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/** «Плітки»: напрямок і приблизна відстань до випадкової структури поблизу. */
public final class Hints {
    private record Target(Structure s, String name) {}

    private static final List<Target> OVERWORLD = List.of(
            new Target(Structure.SHIPWRECK, "затонулий корабель"),
            new Target(Structure.BURIED_TREASURE, "закопаний скарб"),
            new Target(Structure.DESERT_PYRAMID, "пустельна піраміда"),
            new Target(Structure.JUNGLE_PYRAMID, "храм у джунглях"),
            new Target(Structure.PILLAGER_OUTPOST, "аванпост розбійників"),
            new Target(Structure.MANSION, "лісовий особняк"),
            new Target(Structure.MONUMENT, "підводний монумент"),
            new Target(Structure.TRIAL_CHAMBERS, "зали випробувань"),
            new Target(Structure.ANCIENT_CITY, "стародавнє місто"),
            new Target(Structure.IGLOO, "іглу"),
            new Target(Structure.SWAMP_HUT, "хатинка відьми"),
            new Target(Structure.TRAIL_RUINS, "руїни стежки"),
            new Target(Structure.RUINED_PORTAL, "зруйнований портал"));

    private Hints() {}

    /** Повертає текст підказки або null, якщо нічого не знайдено. Шукає в радіусі radiusChunks. */
    public static String randomHint(Location from, int radiusChunks) {
        if (from.getWorld().getEnvironment() != World.Environment.NORMAL) return null;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 3; attempt++) {
            Target t = OVERWORLD.get(r.nextInt(OVERWORLD.size()));
            StructureSearchResult res = from.getWorld().locateNearestStructure(from, t.s(), radiusChunks, false);
            if (res == null) continue;
            Location at = res.getLocation();
            double dx = at.getX() - from.getX(), dz = at.getZ() - from.getZ();
            int dist = (int) Math.round(Math.sqrt(dx * dx + dz * dz) / 100.0) * 100;
            if (dist < 100) dist = 100;
            return t.name() + " — " + direction(dx, dz) + ", кроків за " + dist;
        }
        return null;
    }

    public static String direction(double dx, double dz) {
        double angle = Math.toDegrees(Math.atan2(dx, -dz)); // 0 = північ (−Z)
        angle = (angle + 360) % 360;
        String[] names = {"на півночі", "на північному сході", "на сході", "на південному сході",
                "на півдні", "на південному заході", "на заході", "на північному заході"};
        return names[(int) Math.round(angle / 45) % 8];
    }
}
