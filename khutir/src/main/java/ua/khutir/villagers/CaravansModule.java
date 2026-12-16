package ua.khutir.villagers;

import com.destroystokyo.paper.entity.villager.Reputation;
import com.destroystokyo.paper.entity.villager.ReputationType;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.History;
import ua.khutir.core.Module;
import ua.khutir.util.Hints;
import ua.khutir.util.Items;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Каравани: час від часу недалеко від гравця з'являється торговець з навантаженими ламами і йде до села.
 * Супровід до села — нагорода. По дорозі можуть напасти розбійники.
 * Пограбував караван (вдарив/вбив/поліз у скриню лами) — жителі села тебе зненавидять.
 */
public final class CaravansModule extends Module {
    private NamespacedKey destKey, robbedKey, ambushKey, caravanKey;
    /** Хто супроводжує караван: id каравану → гравець → кількість перевірок поруч. */
    private final Map<UUID, Map<UUID, Integer>> escorts = new HashMap<>();
    private long nextSpawn;

    public CaravansModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "caravans"; }
    @Override public String title() { return "Каравани"; }

    @Override
    protected void onEnable() {
        destKey = key("caravan_dest");
        robbedKey = key("caravan_robbed");
        ambushKey = key("caravan_ambush");
        caravanKey = key("caravan_of");
        Msg.def("caravan-spawn", "<gold>🐪 Неподалік (<dir>) караван прямує до села <white><x>, <z></white>. <gray>Супроводь його — отримаєш нагороду.");
        Msg.def("caravan-ambush", "<red>⚔ На караван напали розбійники! Захисти його!");
        Msg.def("caravan-arrived", "<green>🐪 Караван дійшов до села! <gray>Нагорода за супровід: <white><n> смарагдів</white>.");
        Msg.def("caravan-robbed", "<dark_red>🐪 Ти пограбував караван. Жителі села біля <x>, <z> цього не забудуть…");
        Msg.def("caravan-lost", "<gray>🐪 Караван не дійшов до села…");
        nextSpawn = System.currentTimeMillis() + 60_000L * sec().getInt("first-delay-minutes", 20);
        every(100, this::tick);
    }

    @Override
    protected void onDisable() {
        escorts.clear();
    }

    private PersistentDataContainer pdc(Entity e) {
        return e.getPersistentDataContainer();
    }

    private boolean isCaravan(Entity e) {
        return e instanceof WanderingTrader t && pdc(t).has(destKey);
    }

    private WanderingTrader caravanOf(Entity e) {
        if (isCaravan(e)) return (WanderingTrader) e;
        if (e instanceof Llama l) {
            String id = pdc(l).get(caravanKey, PersistentDataType.STRING);
            if (id != null && plugin.getServer().getEntity(UUID.fromString(id)) instanceof WanderingTrader t && isCaravan(t)) return t;
        }
        return null;
    }

    private Location dest(WanderingTrader t) {
        int[] d = pdc(t).get(destKey, PersistentDataType.INTEGER_ARRAY);
        return d == null ? null : new Location(t.getWorld(), d[0], d[1], d[2]);
    }

    // ═════════ Поява ═════════

    private void tick() {
        // рух і прибуття існуючих караванів
        for (World w : plugin.getServer().getWorlds()) {
            if (w.getEnvironment() != World.Environment.NORMAL) continue;
            for (WanderingTrader t : w.getEntitiesByClass(WanderingTrader.class)) if (isCaravan(t)) caravanTick(t);
        }
        if (System.currentTimeMillis() < nextSpawn) return;
        nextSpawn = System.currentTimeMillis() + 60_000L * sec().getInt("interval-minutes", 40);
        if (ThreadLocalRandom.current().nextDouble() > sec().getDouble("chance", 0.7)) return;
        List<Player> candidates = new ArrayList<>();
        for (Player p : plugin.getServer().getOnlinePlayers())
            if (p.getWorld().getEnvironment() == World.Environment.NORMAL && p.getGameMode() == GameMode.SURVIVAL) candidates.add(p);
        Collections.shuffle(candidates);
        for (Player p : candidates) if (spawnNear(p)) return;
    }

    private boolean spawnNear(Player p) {
        World w = p.getWorld();
        Location dest = null;
        double best = Double.MAX_VALUE;
        for (Villager v : w.getNearbyEntitiesByType(Villager.class, p.getLocation(), 256, 128, 256)) {
            Location bell = Villages.bell(v);
            if (bell == null) continue;
            double d = bell.distanceSquared(p.getLocation());
            if (d > 60 * 60 && d < best) {
                best = d;
                dest = bell;
            }
        }
        if (dest == null) return false;
        // старт: 30–45 блоків від гравця, з протилежного від села боку
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double ang = Math.atan2(p.getLocation().getZ() - dest.getZ(), p.getLocation().getX() - dest.getX()) + r.nextDouble(-0.8, 0.8);
        double dist = r.nextDouble(30, 45);
        int x = p.getLocation().getBlockX() + (int) (Math.cos(ang) * dist), z = p.getLocation().getBlockZ() + (int) (Math.sin(ang) * dist);
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return false;
        Location at = w.getHighestBlockAt(x, z).getLocation().add(0.5, 1, 0.5);
        if (at.clone().subtract(0, 1, 0).getBlock().isLiquid()) return false;

        WanderingTrader t = w.spawn(at, WanderingTrader.class, tr -> {
            tr.customName(Msg.item("<gold>Караванник"));
            tr.setCustomNameVisible(true);
            tr.setDespawnDelay(20 * 60 * sec().getInt("lifetime-minutes", 25));
            tr.setRemoveWhenFarAway(false);
        });
        pdc(t).set(destKey, PersistentDataType.INTEGER_ARRAY, new int[]{dest.getBlockX(), dest.getBlockY(), dest.getBlockZ()});
        t.setWanderingTowards(dest);
        int llamas = r.nextInt(2, 4);
        for (int i = 0; i < llamas; i++) {
            TraderLlama l = w.spawn(at.clone().add(r.nextDouble(-2, 2), 0, r.nextDouble(-2, 2)), TraderLlama.class);
            l.setTamed(true);
            l.setCarryingChest(true);
            l.setLeashHolder(t);
            l.setRemoveWhenFarAway(false);
            pdc(l).set(caravanKey, PersistentDataType.STRING, t.getUniqueId().toString());
            for (int k = 0; k < 3; k++) l.getInventory().addItem(goods(r));
        }
        String dir = Hints.direction(at.getX() - p.getLocation().getX(), at.getZ() - p.getLocation().getZ());
        Msg.send(p, "caravan-spawn", "dir", dir, "x", String.valueOf(dest.getBlockX()), "z", String.valueOf(dest.getBlockZ()));
        return true;
    }

    private ItemStack goods(ThreadLocalRandom r) {
        return switch (r.nextInt(8)) {
            case 0 -> ItemStack.of(Material.EMERALD, r.nextInt(2, 6));
            case 1 -> ItemStack.of(Material.SWEET_BERRIES, r.nextInt(6, 16));
            case 2 -> ItemStack.of(Material.COCOA_BEANS, r.nextInt(4, 12));
            case 3 -> ItemStack.of(Material.HONEY_BOTTLE, r.nextInt(1, 4));
            case 4 -> ItemStack.of(Material.GLOW_INK_SAC, r.nextInt(2, 6));
            case 5 -> ItemStack.of(Material.AMETHYST_SHARD, r.nextInt(3, 9));
            case 6 -> ItemStack.of(Material.LEATHER, r.nextInt(3, 8));
            default -> ItemStack.of(Material.STRING, r.nextInt(4, 12));
        };
    }

    // ═════════ Дорога ═════════

    private void caravanTick(WanderingTrader t) {
        Location dest = dest(t);
        if (dest == null) return;
        t.setWanderingTowards(dest);
        if (t.getPathfinder().findPath(dest) instanceof com.destroystokyo.paper.entity.Pathfinder.PathResult path)
            t.getPathfinder().moveTo(path, 0.55);
        // супровід
        Map<UUID, Integer> esc = escorts.computeIfAbsent(t.getUniqueId(), k -> new HashMap<>());
        for (Player p : t.getWorld().getNearbyPlayers(t.getLocation(), 24)) esc.merge(p.getUniqueId(), 1, Integer::sum);
        // засідка: один раз, коли караван пройшов частину шляху
        ThreadLocalRandom r = ThreadLocalRandom.current();
        if (!pdc(t).has(ambushKey) && t.getLocation().distanceSquared(dest) < 70 * 70) {
            pdc(t).set(ambushKey, PersistentDataType.BYTE, (byte) 1);
            if (r.nextDouble() < sec().getDouble("ambush-chance", 0.4)) ambush(t);
        }
        if (t.getLocation().distanceSquared(dest) < 14 * 14) arrive(t);
    }

    private void ambush(WanderingTrader t) {
        World w = t.getWorld();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int n = r.nextInt(2, 5);
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble(Math.PI * 2);
            int x = t.getLocation().getBlockX() + (int) (Math.cos(a) * 14), z = t.getLocation().getBlockZ() + (int) (Math.sin(a) * 14);
            if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
            Location at = w.getHighestBlockAt(x, z).getLocation().add(0.5, 1, 0.5);
            Pillager pl = w.spawn(at, Pillager.class);
            pl.setPatrolLeader(false);
            pl.setCanJoinRaid(false);
            pl.setTarget(t);
        }
        for (Player p : w.getNearbyPlayers(t.getLocation(), 48)) Msg.send(p, "caravan-ambush");
    }

    private void arrive(WanderingTrader t) {
        Map<UUID, Integer> esc = escorts.remove(t.getUniqueId());
        int reward = sec().getInt("reward-emeralds", 6);
        int minChecks = sec().getInt("escort-min-checks", 6); // ≈30 с поруч
        if (esc != null && !pdc(t).has(robbedKey)) for (var en : esc.entrySet()) {
            Player p = plugin.getServer().getPlayer(en.getKey());
            if (p == null || en.getValue() < minChecks || p.getLocation().distanceSquared(t.getLocation()) > 48 * 48) continue;
            Items.give(p, ItemStack.of(Material.EMERALD, reward));
            Msg.send(p, "caravan-arrived", "n", String.valueOf(reward));
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_CELEBRATE, 1f, 1f);
        }
        pdc(t).remove(destKey);
        t.setDespawnDelay(20 * 120);
        // лами залишаються з торговцем і зникнуть разом з ним (ванільна поведінка торгових лам)
    }

    // ═════════ Пограбування ═════════

    private void robbed(Player p, WanderingTrader t) {
        if (t == null || p.getGameMode() == GameMode.CREATIVE) return;
        String list = pdc(t).getOrDefault(robbedKey, PersistentDataType.STRING, "");
        if (list.contains(p.getUniqueId().toString())) return;
        pdc(t).set(robbedKey, PersistentDataType.STRING, list + p.getUniqueId() + ";");
        Location dest = dest(t);
        if (dest == null) return;
        int value = sec().getInt("robbery-reputation", 50);
        for (Villager v : t.getWorld().getNearbyEntitiesByType(Villager.class, dest, 96, 64, 96)) {
            Reputation rep = v.getReputation(p.getUniqueId());
            if (rep == null) rep = new Reputation();
            rep.setReputation(ReputationType.MAJOR_NEGATIVE, Math.min(100, rep.getReputation(ReputationType.MAJOR_NEGATIVE) + value));
            v.setReputation(p.getUniqueId(), rep);
        }
        Msg.send(p, "caravan-robbed", "x", String.valueOf(dest.getBlockX()), "z", String.valueOf(dest.getBlockZ()));
        History.add("🐪", p.getName() + " пограбував караван");
    }

    private Player attacker(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Player p = attacker(e.getDamager());
        if (p == null) return;
        WanderingTrader t = caravanOf(e.getEntity());
        if (t != null) robbed(p, t);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (!(e.getPlayer() instanceof Player p) || !(e.getInventory().getHolder() instanceof Llama l)) return;
        WanderingTrader t = caravanOf(l);
        if (t != null) robbed(p, t);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (isCaravan(e.getEntity())) {
            WanderingTrader t = (WanderingTrader) e.getEntity();
            escorts.remove(t.getUniqueId());
            for (Player p : t.getWorld().getNearbyPlayers(t.getLocation(), 48)) Msg.send(p, "caravan-lost");
        }
    }
}
