package ua.khutir.villagers;

import io.papermc.paper.event.player.PlayerTradeEvent;
import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.type.Bed;
import org.bukkit.block.data.type.Door;
import org.bukkit.block.data.type.Slab;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.History;
import ua.khutir.core.Module;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Села ростуть від торгівлі: кожні N угод у селі (за дзвоном) жителі будують нову хатку
 * з ліжком і робочим місцем, і в ній оселяється новий житель.
 */
public final class GrowingVillagesModule extends Module {
    private static final List<Material> JOBS = List.of(Material.COMPOSTER, Material.LECTERN, Material.BARREL,
            Material.SMOKER, Material.CARTOGRAPHY_TABLE, Material.FLETCHING_TABLE, Material.LOOM, Material.STONECUTTER,
            Material.GRINDSTONE, Material.SMITHING_TABLE, Material.CAULDRON, Material.BREWING_STAND, Material.BLAST_FURNACE);

    public GrowingVillagesModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "growing-villages"; }
    @Override public String title() { return "Села, що ростуть"; }

    @Override
    protected void onEnable() {
        Msg.def("village-grew", "<green>🏡 Село біля <white><x>, <z></white> виросло: жителі збудували нову хату! <gray>(<n>/<max>)");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTrade(PlayerTradeEvent e) {
        if (!(e.getVillager() instanceof Villager v)) return;
        Location bell = Villages.bell(v);
        if (bell == null) return;
        YamlConfiguration y = data("villages").get();
        String k = "villages." + Villages.key(bell);
        int houses = y.getInt(k + ".houses");
        int max = sec().getInt("max-houses", 8);
        if (houses >= max) return;
        int trades = y.getInt(k + ".trades") + 1;
        int need = sec().getInt("trades-per-house", 64) + houses * sec().getInt("extra-trades-per-house", 16);
        if (trades < need) {
            y.set(k + ".trades", trades);
            return;
        }
        Location spot = findSpot(bell);
        if (spot == null) {
            y.set(k + ".trades", need - 8); // спробуємо пізніше
            return;
        }
        y.set(k + ".trades", 0);
        y.set(k + ".houses", houses + 1);
        build(spot, bell);
        for (Player p : bell.getWorld().getPlayers())
            if (p.getLocation().distanceSquared(bell) < 160 * 160)
                Msg.send(p, "village-grew", "x", String.valueOf(bell.getBlockX()), "z", String.valueOf(bell.getBlockZ()),
                        "n", String.valueOf(houses + 1), "max", String.valueOf(max));
        History.add("🏡", "Село біля " + bell.getBlockX() + ", " + bell.getBlockZ() + " збудувало нову хату (торгував " + e.getPlayer().getName() + ")");
    }

    /** Рівна ділянка 7×7 з травою/землею/піском, без води, з вільним місцем угорі. */
    private Location findSpot(Location bell) {
        World w = bell.getWorld();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int attempt = 0; attempt < 40; attempt++) {
            double a = r.nextDouble(Math.PI * 2), d = r.nextDouble(14, 36);
            int cx = bell.getBlockX() + (int) (Math.cos(a) * d), cz = bell.getBlockZ() + (int) (Math.sin(a) * d);
            if (!w.isChunkLoaded(cx >> 4, cz >> 4)) continue;
            int y = w.getHighestBlockYAt(cx, cz);
            if (Math.abs(y - bell.getBlockY()) > 6) continue;
            if (flat(w, cx, y, cz)) return new Location(w, cx, y, cz);
        }
        return null;
    }

    private boolean flat(World w, int cx, int y, int cz) {
        for (int dx = -3; dx <= 3; dx++)
            for (int dz = -3; dz <= 3; dz++) {
                int x = cx + dx, z = cz + dz;
                if (!w.isChunkLoaded(x >> 4, z >> 4)) return false;
                Block top = w.getBlockAt(x, y, z);
                Material m = top.getType();
                if (m != Material.GRASS_BLOCK && m != Material.DIRT && m != Material.SAND && m != Material.COARSE_DIRT
                        && m != Material.PODZOL && m != Material.SNOW_BLOCK && m != Material.RED_SAND) return false;
                for (int dy = 1; dy <= 6; dy++) {
                    Block b = w.getBlockAt(x, y + dy, z);
                    if (!b.isEmpty() && !Tag.REPLACEABLE.isTagged(b.getType())) return false;
                }
            }
        return true;
    }

    private record Palette(Material planks, Material log, Material slab, Material door) {}

    private Palette palette(Location at) {
        Biome b = at.getBlock().getBiome();
        String n = b.getKey().getKey();
        if (n.contains("desert") || n.contains("badlands"))
            return new Palette(Material.SMOOTH_SANDSTONE, Material.CUT_SANDSTONE, Material.SMOOTH_SANDSTONE_SLAB, Material.JUNGLE_DOOR);
        if (n.contains("savanna")) return new Palette(Material.ACACIA_PLANKS, Material.ACACIA_LOG, Material.ACACIA_SLAB, Material.ACACIA_DOOR);
        if (n.contains("taiga") || n.contains("snow") || n.contains("frozen") || n.contains("grove"))
            return new Palette(Material.SPRUCE_PLANKS, Material.SPRUCE_LOG, Material.SPRUCE_SLAB, Material.SPRUCE_DOOR);
        if (n.contains("cherry")) return new Palette(Material.CHERRY_PLANKS, Material.CHERRY_LOG, Material.CHERRY_SLAB, Material.CHERRY_DOOR);
        return new Palette(Material.OAK_PLANKS, Material.OAK_LOG, Material.OAK_SLAB, Material.OAK_DOOR);
    }

    /** Хатка 5×5 (внутрі 3×3): підлога, стіни з колодами по кутах, двері до дзвону, дах зі сходинок-плит. */
    private void build(Location c, Location bell) {
        World w = c.getWorld();
        Palette p = palette(c);
        int bx = c.getBlockX(), by = c.getBlockY(), bz = c.getBlockZ();
        // двері дивляться на дзвін
        double dx = bell.getX() - bx, dz = bell.getZ() - bz;
        BlockFace face = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? BlockFace.EAST : BlockFace.WEST) : (dz > 0 ? BlockFace.SOUTH : BlockFace.NORTH);
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++) {
                w.getBlockAt(bx + x, by, bz + z).setType(Material.COBBLESTONE, false);
                boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2, corner = Math.abs(x) == 2 && Math.abs(z) == 2;
                for (int y = 1; y <= 3; y++) {
                    Material m = !edge ? Material.AIR : corner ? p.log() : (y == 2 && (x == 0 || z == 0)) ? Material.GLASS_PANE : p.planks();
                    w.getBlockAt(bx + x, by + y, bz + z).setType(m, true);
                }
                Block roof = w.getBlockAt(bx + x, by + 4, bz + z);
                roof.setType(p.slab(), false);
                if (roof.getBlockData() instanceof Slab s) {
                    s.setType(Math.abs(x) <= 1 && Math.abs(z) <= 1 ? Slab.Type.TOP : Slab.Type.BOTTOM);
                    roof.setBlockData(s, false);
                }
            }
        w.getBlockAt(bx, by + 5, bz).setType(p.slab(), false);
        // двері
        Block d1 = w.getBlockAt(bx + face.getModX() * 2, by + 1, bz + face.getModZ() * 2);
        Block d2 = d1.getRelative(BlockFace.UP);
        Door lower = (Door) p.door().createBlockData();
        lower.setFacing(face);
        lower.setHalf(Bisected.Half.BOTTOM);
        Door upper = (Door) p.door().createBlockData();
        upper.setFacing(face);
        upper.setHalf(Bisected.Half.TOP);
        d1.setBlockData(lower, false);
        d2.setBlockData(upper, false);
        // ліжко біля задньої стіни (головою до стіни), робоче місце в куті, ліхтар
        BlockFace back = face.getOppositeFace();
        BlockFace side = rotate(face);
        Block head = w.getBlockAt(bx + back.getModX() + side.getModX(), by + 1, bz + back.getModZ() + side.getModZ());
        Block foot = head.getRelative(face);
        Bed bh = (Bed) Material.WHITE_BED.createBlockData();
        bh.setFacing(back);
        bh.setPart(Bed.Part.HEAD);
        Bed bf = (Bed) Material.WHITE_BED.createBlockData();
        bf.setFacing(back);
        bf.setPart(Bed.Part.FOOT);
        head.setBlockData(bh, false);
        foot.setBlockData(bf, false);
        Block job = w.getBlockAt(bx + back.getModX() - side.getModX(), by + 1, bz + back.getModZ() - side.getModZ());
        Material jm = JOBS.get(ThreadLocalRandom.current().nextInt(JOBS.size()));
        job.setType(jm, false);
        if (job.getBlockData() instanceof Directional dir && dir.getFaces().contains(face)) {
            dir.setFacing(face);
            job.setBlockData(dir, false);
        }
        w.getBlockAt(bx, by + 3, bz).setType(Material.LANTERN, false);
        if (w.getBlockAt(bx, by + 3, bz).getBlockData() instanceof org.bukkit.block.data.type.Lantern l) {
            l.setHanging(true);
            w.getBlockAt(bx, by + 3, bz).setBlockData(l, false);
        }
        w.spawnParticle(Particle.HAPPY_VILLAGER, c.clone().add(0.5, 2, 0.5), 40, 2, 1.5, 2);
        w.playSound(c, Sound.BLOCK_WOOD_PLACE, 1f, 1f);
        Villager v = w.spawn(new Location(w, bx + 0.5, by + 1, bz + 0.5), Villager.class);
        v.setAdult();
    }

    private static BlockFace rotate(BlockFace f) {
        return switch (f) {
            case NORTH -> BlockFace.EAST;
            case EAST -> BlockFace.SOUTH;
            case SOUTH -> BlockFace.WEST;
            default -> BlockFace.NORTH;
        };
    }
}
