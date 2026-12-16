package ua.khutir.server;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerExpChangeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.History;
import ua.khutir.core.Module;
import ua.khutir.core.Time;
import ua.khutir.util.Items;

import java.util.*;

/**
 * Спільна ціль сервера на тиждень: усі разом здають ресурси через /goal donate.
 * Виконали — до кінця тижня всім +50% досвіду і краща риболовля. Найкращі — у літопис.
 */
public final class GoalsModule extends Module {
    private record Goal(String name, int perPlayer, Set<Material> items) {}

    private static final List<Goal> GOALS = List.of(
            new Goal("Зерно для хутора: пшениця", 160, EnumSet.of(Material.WHEAT)),
            new Goal("Камінь на дороги: кругляк", 400, EnumSet.of(Material.COBBLESTONE, Material.COBBLED_DEEPSLATE)),
            new Goal("Ліс на будову: колоди", 160, logs()),
            new Goal("Залізо для кузні", 48, EnumSet.of(Material.IRON_INGOT)),
            new Goal("Вугілля на зиму", 96, EnumSet.of(Material.COAL, Material.CHARCOAL)),
            new Goal("Золото для скарбниці", 24, EnumSet.of(Material.GOLD_INGOT)),
            new Goal("Борошно і хліб: хліб", 48, EnumSet.of(Material.BREAD)),
            new Goal("Овочі в комору: картопля і морква", 160, EnumSet.of(Material.POTATO, Material.CARROT)),
            new Goal("Кістки від нічних гостей", 64, EnumSet.of(Material.BONE)),
            new Goal("Мідь для дахів", 96, EnumSet.of(Material.COPPER_INGOT)),
            new Goal("Смарагди для торгівлі", 24, EnumSet.of(Material.EMERALD)),
            new Goal("Вовна на ковдри", 48, wool()));

    private static GoalsModule instance;
    private BossBar bar;
    private final Map<UUID, Long> barShownUntil = new HashMap<>();

    public GoalsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "goals"; }
    @Override public String title() { return "Спільна ціль"; }

    /** Множник удачі для риболовлі (1.0 або бонус, якщо ціль тижня виконано). */
    public static double fishingLuck() {
        GoalsModule g = instance;
        return g != null && g.active() && g.done() ? g.sec().getDouble("reward-fishing-luck", 1.5) : 1.0;
    }

    private static Set<Material> logs() {
        Set<Material> s = EnumSet.noneOf(Material.class);
        for (Material m : Material.values()) if (!m.isLegacy() && m.name().endsWith("_LOG") && !m.name().startsWith("STRIPPED")) s.add(m);
        return s;
    }

    private static Set<Material> wool() {
        Set<Material> s = EnumSet.noneOf(Material.class);
        for (Material m : Material.values()) if (!m.isLegacy() && m.name().endsWith("_WOOL")) s.add(m);
        return s;
    }

    @Override
    protected void onEnable() {
        instance = this;
        Msg.def("goal-new", "<gold>🎯 Нова спільна ціль тижня: <white><goal></white> — <yellow><need></yellow> шт. <gray>(/goal)");
        Msg.def("goal-info", "<gold>🎯 <white><goal></white>: <yellow><have></yellow>/<yellow><need></yellow>. <gray>Здати: /goal donate. До кінця тижня: <time>.");
        Msg.def("goal-done-info", "<green>🎯 Ціль тижня виконано! <gray>До кінця тижня: +50% досвіду і краща риболовля.");
        Msg.def("goal-milestone", "<gold>🎯 Спільна ціль: <yellow><pct>%</yellow> <gray>(<goal>)");
        Msg.def("goal-complete", "<green><bold>🎯 Спільну ціль виконано!</bold> <gray>До кінця тижня: <white>+50% досвіду</white> і <white>краща риболовля</white>. Найбільше допомогли: <white><top>");
        Msg.def("goal-failed", "<gray>🎯 Минулого тижня ціль не виконали (<have>/<need>). Нова ціль уже чекає!");
        Msg.def("goal-thanks", "<green>Дякуємо! Ти здав <yellow><n></yellow> шт. <gray>(всього від тебе: <total>)");
        Msg.def("goal-nothing", "<gray>Нічого не підійшло — предмети повернуто.");
        bar = BossBar.bossBar(Component.empty(), 0f, BossBar.Color.YELLOW, BossBar.Overlay.NOTCHED_10);
        rollover(false);
        command("goal", this::onCommand, (s, c, a, args) -> args.length == 1 ? List.of("donate") : List.of());
        every(20 * 60, () -> rollover(true));
        every(20, this::barTick);
    }

    @Override
    protected void onDisable() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            p.hideBossBar(bar);
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Donation) p.closeInventory();
        }
        if (instance == this) instance = null;
    }

    private YamlConfiguration y() {
        return data("goals").get();
    }

    private Goal goal() {
        int idx = y().getInt("index", 0);
        return GOALS.get(Math.floorMod(idx, GOALS.size()));
    }

    private int need() {
        return y().getInt("need", 1);
    }

    private int have() {
        return y().getInt("progress", 0);
    }

    private boolean done() {
        return y().getBoolean("done", false);
    }

    /** Новий тиждень → нова ціль. */
    private void rollover(boolean announce) {
        YamlConfiguration y = y();
        String week = Time.weekKey();
        if (week.equals(y.getString("week"))) return;
        if (announce && y.contains("week") && !y.getBoolean("done"))
            Msg.broadcast("goal-failed", "have", String.valueOf(have()), "need", String.valueOf(need()));
        int last = y.getInt("index", -1);
        int idx = (int) Math.floorMod(Time.weekSeed(), GOALS.size());
        if (idx == last) idx = (idx + 1) % GOALS.size();
        int players = Math.max(sec().getInt("min-players", 4), plugin.getServer().getOfflinePlayers().length);
        players = Math.min(players, sec().getInt("max-players", 12));
        int need = (int) (GOALS.get(idx).perPlayer() * players * sec().getDouble("amount-multiplier", 1.0));
        y.set("week", week);
        y.set("index", idx);
        y.set("need", need);
        y.set("progress", 0);
        y.set("done", false);
        y.set("milestone", 0);
        y.set("contributors", null);
        if (announce) Msg.broadcast("goal-new", "goal", GOALS.get(idx).name(), "need", String.valueOf(need));
    }

    private boolean onCommand(CommandSender s, Command c, String label, String[] args) {
        if (!(s instanceof Player p)) return true;
        rollover(true);
        if (args.length > 0 && args[0].equalsIgnoreCase("donate")) {
            if (done()) {
                Msg.send(p, "goal-done-info");
                return true;
            }
            Donation d = new Donation();
            d.inv = plugin.getServer().createInventory(d, 27, Msg.item("<dark_green>Здати: " + goal().name()));
            p.openInventory(d.inv);
            return true;
        }
        if (done()) Msg.send(p, "goal-done-info");
        else {
            long h = Time.untilNextWeek().toHours();
            Msg.send(p, "goal-info", "goal", goal().name(), "have", String.valueOf(have()), "need", String.valueOf(need()),
                    "time", (h / 24) + " д " + (h % 24) + " год");
        }
        showBar(p);
        return true;
    }

    private static final class Donation implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof Donation) || !(e.getPlayer() instanceof Player p)) return;
        Goal g = goal();
        int left = done() ? 0 : need() - have();
        int taken = 0;
        for (ItemStack it : e.getInventory().getContents()) {
            if (Items.isEmpty(it)) continue;
            boolean ok = g.items().contains(it.getType()) && !CustomItems.isCustom(it)
                    && (!it.hasItemMeta() || !(it.getItemMeta().hasDisplayName() || it.getItemMeta().hasLore()));
            int use = ok ? Math.min(left - taken, it.getAmount()) : 0;
            taken += use;
            if (use < it.getAmount()) {
                ItemStack back = it.clone();
                back.setAmount(it.getAmount() - use);
                Items.give(p, back);
            }
        }
        e.getInventory().clear();
        if (taken == 0) {
            Msg.send(p, "goal-nothing");
            return;
        }
        YamlConfiguration y = y();
        String path = "contributors." + p.getUniqueId();
        y.set(path + ".name", p.getName());
        y.set(path + ".amount", y.getInt(path + ".amount") + taken);
        y.set("progress", have() + taken);
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 1f, 1f);
        Msg.send(p, "goal-thanks", "n", String.valueOf(taken), "total", String.valueOf(y.getInt(path + ".amount")));
        int pct = (int) (100L * have() / need());
        int ms = Math.min(pct / 25 * 25, 100);
        if (ms > y.getInt("milestone") && ms < 100) {
            y.set("milestone", ms);
            Msg.broadcast("goal-milestone", "pct", String.valueOf(ms), "goal", g.name());
        }
        if (have() >= need()) complete();
        for (Player o : plugin.getServer().getOnlinePlayers()) showBar(o);
    }

    private void complete() {
        YamlConfiguration y = y();
        y.set("done", true);
        y.set("milestone", 100);
        List<String[]> top = new ArrayList<>();
        var sec = y.getConfigurationSection("contributors");
        if (sec != null) for (String k : sec.getKeys(false))
            top.add(new String[]{sec.getString(k + ".name", "?"), String.valueOf(sec.getInt(k + ".amount"))});
        top.sort((a, b) -> Integer.parseInt(b[1]) - Integer.parseInt(a[1]));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(3, top.size()); i++) sb.append(i > 0 ? ", " : "").append(top.get(i)[0]).append(" (").append(top.get(i)[1]).append(")");
        Msg.broadcast("goal-complete", "top", sb.toString());
        History.add("🎯", "Сервер виконав ціль «" + goal().name() + "». Найбільше допомогли: " + sb);
        for (Player p : plugin.getServer().getOnlinePlayers()) p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1f);
    }

    @EventHandler
    public void onExp(PlayerExpChangeEvent e) {
        if (done() && e.getAmount() > 0)
            e.setAmount((int) Math.round(e.getAmount() * sec().getDouble("reward-xp-multiplier", 1.5)));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        later(60, () -> {
            if (e.getPlayer().isOnline()) showBar(e.getPlayer());
        });
    }

    private void showBar(Player p) {
        barShownUntil.put(p.getUniqueId(), System.currentTimeMillis() + 10_000);
        p.showBossBar(bar);
        barTick();
    }

    private void barTick() {
        float prog = need() <= 0 ? 0 : Math.min(1f, have() / (float) need());
        bar.progress(prog);
        bar.color(done() ? BossBar.Color.GREEN : BossBar.Color.YELLOW);
        bar.name(Msg.item(done() ? "<green>🎯 Ціль виконано: +50% досвіду, краща риболовля"
                : "<gold>🎯 " + goal().name() + ": " + have() + "/" + need()));
        long now = System.currentTimeMillis();
        barShownUntil.entrySet().removeIf(en -> {
            if (en.getValue() > now) return false;
            Player p = plugin.getServer().getPlayer(en.getKey());
            if (p != null) p.hideBossBar(bar);
            return true;
        });
    }
}
