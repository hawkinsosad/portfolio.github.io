package ua.khutir.animals;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.Module;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Панда-садівник: нагодуй дорослу панду бамбуком 5 разів — вона стане твоєю і доглядатиме ферму:
 * збирає бамбук і цукрову тростину (лишає нижній блок) у скриню поруч. Характер панди дає бонус.
 */
public final class PandaModule extends Module {
    private NamespacedKey feedKey, ownerKey;

    public PandaModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "pandas"; }
    @Override public String title() { return "Панди-садівники"; }

    @Override
    protected void onEnable() {
        feedKey = key("panda_feed");
        ownerKey = key("panda_owner");
        Msg.def("panda-feed", "<gray>🐼 Панді смакує бамбук… <white><n>/<max></white>");
        Msg.def("panda-tamed", "<green>🐼 Панда тепер твоя садівниця! <gray>Характер: <white><gene></white> — <bonus>");
        Msg.def("panda-info", "<gray>🐼 Садівниця <white><owner></white>. Характер: <white><gene></white> — <bonus>");
        every(600, this::gardenTick);
    }

    private static String geneName(Panda.Gene g) {
        return switch (g) {
            case LAZY -> "ледача";
            case AGGRESSIVE -> "агресивна";
            case PLAYFUL -> "грайлива";
            case WEAK -> "чхає";
            case WORRIED -> "боязка";
            case BROWN -> "бура";
            default -> "звичайна";
        };
    }

    private static String geneBonus(Panda.Gene g) {
        return switch (g) {
            case LAZY -> "культури навколо ростуть швидше";
            case AGGRESSIVE -> "проганяє мобів з ферми";
            case PLAYFUL -> "іноді знаходить рідкісне насіння";
            case WEAK -> "часто чхає слизом";
            default -> "старанно збирає бамбук і тростину";
        };
    }

    public boolean isGardener(Panda p) {
        return p.getPersistentDataContainer().has(ownerKey);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFeed(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !(e.getRightClicked() instanceof Panda panda) || !panda.isAdult()) return;
        Player p = e.getPlayer();
        Panda.Gene gene = panda.getMainGene();
        PersistentDataContainer pdc = panda.getPersistentDataContainer();
        if (isGardener(panda)) {
            if (p.getInventory().getItemInMainHand().getType() == Material.AIR) {
                String owner = pdc.getOrDefault(key("panda_owner_name"), PersistentDataType.STRING, "?");
                Msg.send(p, "panda-info", "owner", owner, "gene", geneName(gene), "bonus", geneBonus(gene));
            }
            return;
        }
        if (p.getInventory().getItemInMainHand().getType() != Material.BAMBOO) return;
        int need = sec().getInt("feeds-to-tame", 5);
        int n = pdc.getOrDefault(feedKey, PersistentDataType.INTEGER, 0) + 1;
        if (n < need) {
            pdc.set(feedKey, PersistentDataType.INTEGER, n);
            Msg.actionBar(p, "panda-feed", "n", String.valueOf(n), "max", String.valueOf(need));
            return;
        }
        pdc.remove(feedKey);
        pdc.set(ownerKey, PersistentDataType.STRING, p.getUniqueId().toString());
        pdc.set(key("panda_owner_name"), PersistentDataType.STRING, p.getName());
        panda.setPersistent(true);
        panda.setRemoveWhenFarAway(false);
        if (panda.customName() == null) panda.customName(Component.text("Садівниця " + p.getName()));
        panda.getWorld().spawnParticle(Particle.HEART, panda.getLocation().add(0, 1.5, 0), 8, 0.5, 0.4, 0.5);
        Msg.send(p, "panda-tamed", "gene", geneName(gene), "bonus", geneBonus(gene));
    }

    private void gardenTick() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (World w : plugin.getServer().getWorlds()) {
            for (Panda panda : w.getEntitiesByClass(Panda.class)) {
                if (!isGardener(panda) || !panda.isValid()) continue;
                List<ItemStack> harvest = harvest(panda.getLocation().getBlock(), sec().getInt("radius", 6));
                if (!harvest.isEmpty()) store(panda, harvest);
                switch (panda.getMainGene()) {
                    case LAZY -> growCrops(panda.getLocation().getBlock(), 6, 3);
                    case AGGRESSIVE -> {
                        for (Entity en : panda.getNearbyEntities(10, 5, 10)) {
                            if (en instanceof Monster m) {
                                panda.setTarget(m);
                                break;
                            }
                        }
                    }
                    case PLAYFUL -> {
                        if (r.nextDouble() < 0.02) {
                            Material[] seeds = {Material.TORCHFLOWER_SEEDS, Material.PITCHER_POD, Material.MELON_SEEDS,
                                    Material.PUMPKIN_SEEDS, Material.BEETROOT_SEEDS, Material.COCOA_BEANS};
                            w.dropItemNaturally(panda.getLocation(), ItemStack.of(seeds[r.nextInt(seeds.length)]));
                        }
                    }
                    case WEAK -> {
                        if (r.nextDouble() < 0.03) {
                            w.dropItemNaturally(panda.getLocation(), ItemStack.of(Material.SLIME_BALL));
                            w.playSound(panda.getLocation(), Sound.ENTITY_PANDA_SNEEZE, 1f, 1f);
                        }
                    }
                    default -> {}
                }
            }
        }
    }

    /** Зрізає бамбук і тростину вище нижнього блоку. Максимум 32 блоки за раз. */
    private static List<ItemStack> harvest(Block center, int radius) {
        List<ItemStack> out = new ArrayList<>();
        int cut = 0;
        for (int dx = -radius; dx <= radius && cut < 32; dx++) {
            for (int dz = -radius; dz <= radius && cut < 32; dz++) {
                for (int dy = -2; dy <= 3 && cut < 32; dy++) {
                    Block b = center.getRelative(dx, dy, dz);
                    Material t = b.getType();
                    if (t != Material.BAMBOO && t != Material.SUGAR_CANE) continue;
                    if (b.getRelative(0, -1, 0).getType() == t) continue; // це не основа стебла
                    // основа — лишаємо; зрізаємо все над нею (згори вниз)
                    Block top = b;
                    while (top.getRelative(0, 1, 0).getType() == t) top = top.getRelative(0, 1, 0);
                    while (!top.equals(b) && cut < 32) {
                        out.add(ItemStack.of(t == Material.BAMBOO ? Material.BAMBOO : Material.SUGAR_CANE));
                        top.setType(Material.AIR, false);
                        top = top.getRelative(0, -1, 0);
                        cut++;
                    }
                }
            }
        }
        return out;
    }

    private static void store(Panda panda, List<ItemStack> items) {
        Location l = panda.getLocation();
        Container best = null;
        double bestDist = 64;
        int cx = l.getBlockX() >> 4, cz = l.getBlockZ() >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!l.getWorld().isChunkLoaded(cx + dx, cz + dz)) continue;
                for (BlockState st : l.getWorld().getChunkAt(cx + dx, cz + dz).getTileEntities(
                        bs -> bs.getType() == Material.CHEST || bs.getType() == Material.BARREL, false)) {
                    double d = st.getLocation().distanceSquared(l);
                    if (d < bestDist && st instanceof Container c) {
                        best = c;
                        bestDist = d;
                    }
                }
            }
        }
        for (ItemStack it : items) {
            Map<Integer, ItemStack> left = best == null ? Map.of(0, it) : best.getInventory().addItem(it);
            for (ItemStack rest : left.values()) l.getWorld().dropItemNaturally(l, rest);
        }
    }

    private static void growCrops(Block center, int radius, int count) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (int i = 0; i < 40 && count > 0; i++) {
            Block b = center.getRelative(r.nextInt(-radius, radius + 1), r.nextInt(-2, 3), r.nextInt(-radius, radius + 1));
            if (b.getBlockData() instanceof Ageable a && a.getAge() < a.getMaximumAge()
                    && b.getType() != Material.BAMBOO && b.getType() != Material.SUGAR_CANE && b.getType() != Material.FIRE) {
                a.setAge(a.getAge() + 1);
                b.setBlockData(a, true);
                b.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, b.getLocation().add(0.5, 0.5, 0.5), 3, 0.2, 0.2, 0.2);
                count--;
            }
        }
    }
}
