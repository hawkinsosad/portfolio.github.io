package ua.khutir.itest;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.*;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import org.bukkit.plugin.java.JavaPlugin;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Furniture;

import java.util.*;
import java.util.concurrent.Callable;

/** Перевірка плагіна на справжньому сервері: -> /itest-report.txt, потім сервер зупиняється. */
public final class ITest extends JavaPlugin implements Listener {
    static ITest instance;
    private final List<String> report = new ArrayList<>();
    private int fails;
    private World w;
    private FakePlayer p;
    private int lane;
    boolean denyInteract;

    interface Body { void run(Block floor) throws Exception; }

    @Override public void onEnable() {
        instance = this;
        Bukkit.getServerTickManager().setTickRate(100); // тести чекають тіками, тож так уп'ятеро швидше
        getServer().getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            w = Bukkit.createWorld(new WorldCreator("itest").type(WorldType.FLAT).generateStructures(false));
            w.setSpawnFlags(false, false);
            w.setSpawnLocation(0, w.getHighestBlockYAt(0, 0) + 1, 0);
            Thread t = new Thread(this::all, "itest");
            t.start();
        }, 40);
    }

    /** Як плагін захисту території. */
    @EventHandler(priority = EventPriority.LOWEST) public void deny(PlayerInteractEvent e) {
        if (denyInteract) e.setCancelled(true);
    }

    // ── інструменти ──
    /** Не callSyncMethod: той ковтає Error (і AssertionError), і провалені перевірки виглядали б успішними. */
    <T> T sync(Callable<T> c) throws Exception {
        var f = new java.util.concurrent.CompletableFuture<T>();
        Bukkit.getScheduler().runTask(this, () -> { try { f.complete(c.call()); } catch (Throwable t) { f.completeExceptionally(t); } });
        return f.get();
    }
    void run(Runnable r) throws Exception { sync(() -> { r.run(); return null; }); }
    void ticks(int n) throws Exception { int t = Bukkit.getCurrentTick() + n; while (Bukkit.getCurrentTick() < t) Thread.sleep(10); }
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }

    void test(String name, Body b) {
        String only = System.getProperty("itest.only", "");
        if (!java.util.regex.Pattern.compile(only).matcher(name).find()) return;
        try {
            int x = ++lane * 64;
            Block floor = sync(() -> {
                w.setTime(6000);
                w.getChunkAt(x >> 4, 0).addPluginChunkTicket(this);
                Block f = w.getHighestBlockAt(x + 8, 8);
                for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) f.getRelative(dx, 0, dz).setType(Material.STONE);
                for (Entity e : w.getNearbyEntities(f.getLocation(), 25, 20, 25)) if (!(e instanceof Player)) e.remove();
                Player q = p.bukkit();
                q.closeInventory();
                q.getInventory().clear();
                p.sneak(false);
                q.teleport(f.getLocation().add(0.5, 1, 2.5));
                p.chat.clear();
                return f;
            });
            ticks(25);
            b.run(floor);
            report.add("OK    " + name);
        } catch (Throwable t) {
            Throwable c = t instanceof java.util.concurrent.ExecutionException ? t.getCause() : t;
            fails++;
            report.add("FAIL  " + name + " — " + c);
            if (!(c instanceof AssertionError)) c.printStackTrace();
        }
        getLogger().info(report.getLast());
    }

    ItemStack hand(String id) { ItemStack i = CustomItems.create(id); p.bukkit().getInventory().setItemInMainHand(i); return i; }
    void hand(ItemStack i) { p.bukkit().getInventory().setItemInMainHand(i); }
    ItemStack inHand() { return p.bukkit().getInventory().getItemInMainHand(); }
    int count(String id) { int n = 0; for (ItemStack i : p.bukkit().getInventory().getContents()) if (i != null && CustomItems.is(i, id)) n += i.getAmount(); return n; }
    int count(Material m) { int n = 0; for (ItemStack i : p.bukkit().getInventory().getContents()) if (i != null && i.getType() == m && !CustomItems.isCustom(i)) n += i.getAmount(); return n; }
    ItemStack find(String id) { for (ItemStack i : p.bukkit().getInventory().getContents()) if (i != null && CustomItems.is(i, id)) return i; return null; }
    Interaction box(Block floor, String kind) {
        for (Entity e : w.getNearbyEntities(floor.getLocation(), 6, 6, 6)) if (kind.equals(Furniture.kind(e))) return (Interaction) e;
        return null;
    }
    static String model(ItemDisplay d) { return d.getItemStack().getItemMeta().getItemModel().toString(); }
    static ItemStack named(Material m, String n) { ItemStack i = ItemStack.of(m); i.editMeta(x -> x.customName(net.kyori.adventure.text.Component.text(n))); return i; }
    ItemStack craft(Material... m) { ItemStack[] g = new ItemStack[9]; for (int i = 0; i < 9; i++) g[i] = m[i] == null ? ItemStack.empty() : ItemStack.of(m[i]); return Bukkit.craftItem(g, w, p.bukkit()); }

    void all() {
        try {
            p = sync(() -> new FakePlayer("Tester", new Location(w, 0.5, w.getHighestBlockYAt(0, 0) + 1, 0.5)));
            ticks(40);
            Cases.all(this);
        } catch (Throwable t) { t.printStackTrace(); fails++; report.add("FAIL  запуск — " + t); }
        report.add("РАЗОМ: " + (report.size() - fails) + " ок, " + fails + " провалено");
        try { java.nio.file.Files.write(java.nio.file.Path.of("itest-report.txt"), report); } catch (Exception e) { e.printStackTrace(); }
        Bukkit.getScheduler().runTask(this, Bukkit::shutdown);
    }

    World world() { return w; }
    FakePlayer player() { return p; }
}
