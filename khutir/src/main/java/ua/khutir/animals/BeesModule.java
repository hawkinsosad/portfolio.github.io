package ua.khutir.animals;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Beehive;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Ageable;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Module;
import ua.khutir.util.Items;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Бджоли: запилення (+врожай біля вуликів), королева рою (королівський вулик сам поповнюється
 * бджолами і швидше дає мед), помста рою (зламав вулик без вогнища — рій переслідує далеко).
 */
public final class BeesModule extends Module {
    public static final String QUEEN_ID = "bees:queen";
    private NamespacedKey royalKey;
    private final Set<String> royal = new HashSet<>();
    private final Map<Long, long[]> hiveCache = new HashMap<>(); // chunkKey -> [expiry, hasHive(0/1)]
    private static final Set<Material> CROPS = EnumSet.of(Material.WHEAT, Material.CARROTS, Material.POTATOES,
            Material.BEETROOTS, Material.MELON, Material.PUMPKIN, Material.SWEET_BERRY_BUSH, Material.COCOA);

    public BeesModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "bees"; }
    @Override public String title() { return "Бджоли"; }

    @Override
    protected void onEnable() {
        royalKey = key("royal_hive");
        Msg.def("bees-queen-found", "<gold>👑 У гнізді була королева рою! <gray>Посади її у свій вулик.");
        Msg.def("bees-queen-set", "<gold>👑 Королева оселилася у вулику. <gray>Тепер він сам поповнюється бджолами і швидше дає мед.");
        Msg.def("bees-queen-already", "<gray>У цьому вулику вже є королева.");
        Msg.def("bees-queen-wrong", "<gray>Королеву можна посадити тільки у вулик (не в дике гніздо).");
        Msg.def("bees-revenge", "<red>🐝 Рій розлючений! Тікай!");
        CustomItems.register(QUEEN_ID, () -> CustomItems.build(Material.IRON_NUGGET, QUEEN_ID, "<gold>👑 Королева рою",
                "bee_spawn_egg", 1, List.of("<gray>Рідко трапляється в диких гніздах.", "",
                        "<dark_gray>ПКМ по своєму вулику — оселити")));
        royal.clear();
        royal.addAll(data("bees").get().getStringList("royal"));
        every(20L * 300, this::royalTick);
        every(20L * 60, () -> hiveCache.entrySet().removeIf(e -> e.getValue()[0] < System.currentTimeMillis()));
    }

    @Override
    public void save() {
        data("bees").get().set("royal", new ArrayList<>(royal));
    }

    private static String locKey(Block b) {
        return b.getWorld().getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ();
    }

    // ═════════ Запилення ═════════

    private boolean hiveNear(Block b) {
        int radius = sec().getInt("pollination-radius", 10);
        int cx = b.getX() >> 4, cz = b.getZ() >> 4;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!b.getWorld().isChunkLoaded(cx + dx, cz + dz)) continue;
                Chunk c = b.getWorld().getChunkAt(cx + dx, cz + dz);
                for (BlockState st : c.getTileEntities(bs -> bs.getType() == Material.BEEHIVE || bs.getType() == Material.BEE_NEST, false)) {
                    if (st.getLocation().distanceSquared(b.getLocation()) <= radius * radius) return true;
                }
            }
        }
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onHarvest(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (!CROPS.contains(b.getType())) return;
        if (b.getBlockData() instanceof Ageable a && a.getAge() < a.getMaximumAge()) return;
        if (ThreadLocalRandom.current().nextDouble() > sec().getDouble("pollination-bonus-chance", 0.25)) return;
        if (!hiveNear(b)) return;
        Material bonus = switch (b.getType()) {
            case WHEAT -> Material.WHEAT;
            case CARROTS -> Material.CARROT;
            case POTATOES -> Material.POTATO;
            case BEETROOTS -> Material.BEETROOT;
            case MELON -> Material.MELON_SLICE;
            case PUMPKIN -> Material.PUMPKIN;
            case SWEET_BERRY_BUSH -> Material.SWEET_BERRIES;
            case COCOA -> Material.COCOA_BEANS;
            default -> null;
        };
        if (bonus == null) return;
        Location l = b.getLocation().add(0.5, 0.5, 0.5);
        later(1, () -> {
            l.getWorld().dropItemNaturally(l, ItemStack.of(bonus));
            l.getWorld().spawnParticle(Particle.WAX_ON, l, 6, 0.3, 0.3, 0.3);
        });
    }

    // ═════════ Королева рою ═════════

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHoneyHarvest(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND || e.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) return;
        Block b = e.getClickedBlock();
        if (b == null || b.getType() != Material.BEE_NEST) return;
        ItemStack it = e.getItem();
        if (it == null || (it.getType() != Material.SHEARS && it.getType() != Material.GLASS_BOTTLE)) return;
        if (!(b.getBlockData() instanceof org.bukkit.block.data.type.Beehive data) || data.getHoneyLevel() < data.getMaximumHoneyLevel()) return;
        Player p = e.getPlayer();
        later(1, () -> {
            if (!(b.getBlockData() instanceof org.bukkit.block.data.type.Beehive after) || after.getHoneyLevel() != 0) return;
            if (ThreadLocalRandom.current().nextDouble() < sec().getDouble("queen-chance", 0.05)) {
                Items.give(p, CustomItems.create(QUEEN_ID));
                Msg.send(p, "bees-queen-found");
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQueenUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        if (!CustomItems.is(e.getItem(), QUEEN_ID)) return;
        e.setCancelled(true);
        Block b = e.getClickedBlock();
        Player p = e.getPlayer();
        if (b == null || b.getType() != Material.BEEHIVE || !(b.getState() instanceof Beehive hive)) {
            Msg.send(p, "bees-queen-wrong");
            return;
        }
        if (hive.getPersistentDataContainer().has(royalKey)) {
            Msg.send(p, "bees-queen-already");
            return;
        }
        hive.getPersistentDataContainer().set(royalKey, PersistentDataType.BYTE, (byte) 1);
        hive.update();
        royal.add(locKey(b));
        Items.consumeOne(p);
        b.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, b.getLocation().add(0.5, 1.2, 0.5), 15, 0.4, 0.3, 0.4);
        b.getWorld().playSound(b.getLocation(), Sound.BLOCK_BEEHIVE_WORK, 1f, 1.2f);
        Msg.send(p, "bees-queen-set");
    }

    private void royalTick() {
        for (Iterator<String> it = royal.iterator(); it.hasNext(); ) {
            String[] f = it.next().split(";");
            World w = plugin.getServer().getWorld(f[0]);
            if (w == null) continue;
            int x = Integer.parseInt(f[1]), y = Integer.parseInt(f[2]), z = Integer.parseInt(f[3]);
            if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
            Block b = w.getBlockAt(x, y, z);
            if (!(b.getState() instanceof Beehive hive) || !hive.getPersistentDataContainer().has(royalKey)) {
                it.remove();
                continue;
            }
            // Швидший мед
            if (b.getBlockData() instanceof org.bukkit.block.data.type.Beehive data && data.getHoneyLevel() < data.getMaximumHoneyLevel()) {
                data.setHoneyLevel(data.getHoneyLevel() + 1);
                b.setBlockData(data);
            }
            // Поповнення бджіл до 3
            int bees = hive.getEntityCount();
            Location center = b.getLocation().add(0.5, 0.5, 0.5);
            for (Entity e : w.getNearbyEntities(center, 24, 16, 24, en -> en instanceof Bee)) {
                Location h = ((Bee) e).getHive();
                if (h != null && h.getBlockX() == x && h.getBlockY() == y && h.getBlockZ() == z) bees++;
            }
            if (bees < 3) {
                Location spawn = center.clone().add(0, 1, 0);
                if (spawn.getBlock().isPassable()) {
                    Bee bee = w.spawn(spawn, Bee.class);
                    bee.setHive(b.getLocation());
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onRoyalBreak(BlockBreakEvent e) {
        if (e.getBlock().getType() == Material.BEEHIVE) royal.remove(locKey(e.getBlock()));
    }

    // ═════════ Помста рою ═════════

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHiveBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (b.getType() != Material.BEE_NEST && b.getType() != Material.BEEHIVE) return;
        if (!(b.getState() instanceof Beehive hive) || hive.isSedated() || hive.getEntityCount() == 0) return;
        Player p = e.getPlayer();
        if (p.getInventory().getItemInMainHand().containsEnchantment(Enchantment.SILK_TOUCH)) return;
        boolean wild = b.getType() == Material.BEE_NEST;
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        later(2, () -> {
            if (!p.isOnline()) return;
            if (wild) for (int i = 0; i < sec().getInt("revenge-extra-bees", 2); i++) c.getWorld().spawn(c, Bee.class);
            int ticks = sec().getInt("revenge-seconds", 60) * 20;
            for (Entity en : c.getWorld().getNearbyEntities(c, 10, 8, 10, x -> x instanceof Bee)) {
                Bee bee = (Bee) en;
                bee.setAnger(ticks);
                bee.setTarget(p);
                AttributeInstance range = bee.getAttribute(Attribute.FOLLOW_RANGE);
                if (range != null) range.setBaseValue(64);
            }
            Msg.send(p, "bees-revenge");
        });
    }
}
