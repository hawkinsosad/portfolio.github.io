package ua.khutir.villagers;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import org.jetbrains.annotations.NotNull;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Furniture;
import ua.khutir.core.History;
import ua.khutir.core.Module;
import ua.khutir.util.Items;

import java.util.*;

/**
 * Дошка оголошень у селі: щодня жителі вивішують кілька простих доручень («принесіть 32 пшениці»).
 * Носити може будь-хто — прогрес спільний, а смарагди діляться між усіма, хто носив, за внеском.
 * Дошка сама з'являється біля дзвону села, коли поруч уперше проходить гравець; її можна й скрафтити.
 */
public class NoticeBoardModule extends Module {
    public static final String ID = "villagers:board";
    public static final String KIND = "board";
    private static final int[] TASK_SLOTS = {10, 12, 14, 16};
    private NamespacedKey recipeKey;

    /** Доручення з пулу: що принести, скільки (від–до) і скільки смарагдів за штуку. */
    private record Need(Material mat, int min, int max, double value) {}

    private static final List<Need> POOL = List.of(
            new Need(Material.WHEAT, 20, 40, 0.12), new Need(Material.CARROT, 20, 40, 0.12),
            new Need(Material.POTATO, 20, 40, 0.12), new Need(Material.BEETROOT, 16, 32, 0.15),
            new Need(Material.BREAD, 8, 16, 0.4), new Need(Material.COD, 5, 12, 0.5),
            new Need(Material.SALMON, 4, 10, 0.6), new Need(Material.PUMPKIN, 4, 10, 0.5),
            new Need(Material.MELON_SLICE, 24, 48, 0.1), new Need(Material.SUGAR_CANE, 20, 40, 0.12),
            new Need(Material.EGG, 8, 16, 0.3), new Need(Material.LEATHER, 5, 12, 0.5),
            new Need(Material.WHITE_WOOL, 8, 16, 0.3), new Need(Material.PAPER, 16, 32, 0.15),
            new Need(Material.COAL, 16, 32, 0.2), new Need(Material.IRON_INGOT, 4, 10, 1.0),
            new Need(Material.TORCH, 32, 64, 0.06), new Need(Material.APPLE, 4, 10, 0.5),
            new Need(Material.HONEY_BOTTLE, 2, 4, 1.2), new Need(Material.COOKED_BEEF, 8, 16, 0.4),
            new Need(Material.BONE_MEAL, 24, 48, 0.08), new Need(Material.STRING, 8, 16, 0.25),
            new Need(Material.ARROW, 24, 48, 0.08), new Need(Material.OAK_LOG, 24, 48, 0.1),
            new Need(Material.COBBLESTONE, 64, 64, 0.03), new Need(Material.GLASS, 16, 32, 0.2),
            new Need(Material.BOOK, 2, 5, 1.0), new Need(Material.SWEET_BERRIES, 16, 32, 0.1),
            new Need(Material.DRIED_KELP, 32, 64, 0.05), new Need(Material.CLAY_BALL, 16, 32, 0.1),
            new Need(Material.FLINT, 8, 16, 0.3), new Need(Material.COOKED_COD, 6, 12, 0.5));

    /** Меню дошки: прив'язане до села й до самої дошки (щоб оновити кількість папірців). */
    private static final class BoardMenu implements InventoryHolder {
        final String village;
        final Interaction box;
        Inventory inv;

        BoardMenu(String village, Interaction box) {
            this.village = village;
            this.box = box;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }
    }

    public NoticeBoardModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "notice-board"; }
    @Override public String title() { return "Дошка оголошень"; }

    @Override
    protected void onEnable() {
        Msg.def("board-no-village", "<gray>Поруч немає села — оголошень ніхто не пише. Постав дошку біля дзвону.");
        Msg.def("board-gave", "<green>Віддано <white><n></white> шт. <gray>(<have>/<need>)");
        Msg.def("board-nothing", "<gray>У тебе немає потрібного.");
        Msg.def("board-task-done", "<gold>📌 Оголошення виконано: <white><task></white>. Нагорода — <green><reward></green>. <gray>Допомогли: <n>");
        Msg.def("board-day-done", "<gold>📌 Усі оголошення села виконано! Жителі дякують — бонус по <green><bonus></green> кожному, хто допомагав.");
        Msg.def("board-earned", "<green>📌 Тобі за оголошення: <white><n></white>.");
        Msg.def("board-earned-offline", "<green>📌 Поки тебе не було, тобі заплатили за оголошення: <white><n></white>.");

        CustomItems.register(ID, () -> CustomItems.build(Material.IRON_NUGGET, ID, "<gold>Дошка оголошень", "oak_sign", 16, List.of(
                "<gray>Постав у селі (біля дзвону).",
                "<gray>Щодня жителі вивішують доручення —",
                "<gray>несіть потрібне всі разом, смарагди діляться за внеском.",
                "",
                "<dark_gray>ЛКМ — забрати")));

        recipeKey = key("board_recipe");
        ShapedRecipe r = new ShapedRecipe(recipeKey, CustomItems.create(ID));
        r.shape("WWW", "WAW", "S S");
        r.setIngredient('W', new RecipeChoice.MaterialChoice(Tag.PLANKS));
        r.setIngredient('A', Material.PAPER);
        r.setIngredient('S', Material.STICK);
        r.setCategory(CraftingBookCategory.MISC);
        plugin.getServer().addRecipe(r);
        for (Player p : plugin.getServer().getOnlinePlayers()) p.discoverRecipe(recipeKey);

        every(40, this::supportTick);
        if (sec().getBoolean("auto-place", true)) every(20L * 30, this::autoPlaceTick);
    }

    @Override
    protected void onDisable() {
        if (recipeKey != null) plugin.getServer().removeRecipe(recipeKey);
    }

    private YamlConfiguration db() {
        return data("boards").get();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        if (recipeKey != null) p.discoverRecipe(recipeKey);
        String path = "pending." + p.getUniqueId();
        int n = db().getInt(path, 0);
        if (n > 0) {
            db().set(path, null);
            data("boards").save();
            later(40, () -> {
                if (!p.isOnline()) return;
                giveEmeralds(p, n);
                Msg.send(p, "board-earned-offline", "n", Msg.emeralds(n));
            });
        }
    }

    // ═════════ Ставимо / забираємо ═════════

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK || !CustomItems.is(e.getItem(), ID)) return;
        Location at = Furniture.spot(e, 0.7, 2);
        if (at == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        place(at, Furniture.facing(p));
        Items.consumeOne(p);
        p.swingMainHand();
    }

    private Interaction place(Location at, float yaw) {
        Interaction box = Furniture.spawnBox(at, 1.0f, 1.9f, KIND, "");
        Furniture.spawnModel(box, at, "board_3", yaw, "board");
        at.getWorld().playSound(at, Sound.BLOCK_WOOD_PLACE, 1f, 0.9f);
        return box;
    }

    // подія приходить уже скасованою (Interaction не можна «вдарити») — тому без ignoreCancelled
    @EventHandler(priority = EventPriority.HIGH)
    public void onHit(PrePlayerAttackEntityEvent e) {
        if (!KIND.equals(Furniture.kind(e.getAttacked()))) return;
        e.setCancelled(true);
        breakBoard((Interaction) e.getAttacked(), e.getPlayer());
    }

    private void breakBoard(Interaction box, Player p) {
        Location at = box.getLocation();
        Furniture.remove(box);
        at.getWorld().playSound(at, Sound.BLOCK_WOOD_BREAK, 1f, 0.9f);
        if (p == null) at.getWorld().dropItemNaturally(at.add(0, 0.5, 0), CustomItems.create(ID));
        else if (p.getGameMode() != GameMode.CREATIVE) Items.give(p, CustomItems.create(ID));
    }

    private void supportTick() {
        for (World w : plugin.getServer().getWorlds())
            for (Interaction box : w.getEntitiesByClass(Interaction.class))
                if (KIND.equals(Furniture.kind(box)) && !Furniture.supported(box)) breakBoard(box, null);
    }

    // ═════════ Дошка сама з'являється біля дзвону ═════════

    private void autoPlaceTick() {
        Set<String> seen = new HashSet<>();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (p.getWorld().getEnvironment() != World.Environment.NORMAL) continue;
            for (Villager v : p.getLocation().getNearbyEntitiesByType(Villager.class, 48)) {
                Location bell = Villages.bell(v);
                if (bell == null) continue;
                String key = Villages.key(bell);
                if (!seen.add(key) || db().getBoolean("auto." + key)) continue;
                if (!bell.isChunkLoaded() || hasBoardNear(bell, 40)) {
                    db().set("auto." + key, true);
                    continue;
                }
                Location spot = findSpot(bell);
                if (spot == null) continue;
                double dx = bell.getX() + 0.5 - spot.getX(), dz = bell.getZ() + 0.5 - spot.getZ();
                place(spot, (float) Math.toDegrees(Math.atan2(-dx, dz)));
                db().set("auto." + key, true);
                data("boards").save();
            }
        }
    }

    private static boolean hasBoardNear(Location l, double r) {
        for (Entity e : l.getWorld().getNearbyEntities(l, r, 16, r))
            if (KIND.equals(Furniture.kind(e))) return true;
        return false;
    }

    /** Вільне місце біля дзвону: твердий блок знизу, два блоки повітря зверху. */
    private static Location findSpot(Location bell) {
        World w = bell.getWorld();
        int[][] offs = {{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {3, 2}, {-3, 2}, {3, -2}, {-3, -2}, {2, 3}, {-2, 3}, {2, -3}, {-2, -3},
                {4, 0}, {-4, 0}, {0, 4}, {0, -4}};
        for (int[] o : offs) {
            int x = bell.getBlockX() + o[0], z = bell.getBlockZ() + o[1];
            for (int dy = 2; dy >= -3; dy--) {
                Block ground = w.getBlockAt(x, bell.getBlockY() + dy - 1, z);
                Block a = ground.getRelative(0, 1, 0), b = ground.getRelative(0, 2, 0);
                if (!ground.isSolid() || ground.getType().isInteractable()) continue;
                if (!(a.getType().isAir() || a.isReplaceable()) || !b.getType().isAir()) continue;
                if (a.isLiquid() || ground.isLiquid()) continue;
                Location l = new Location(w, x + 0.5, ground.getY() + 1, z + 0.5);
                if (hasBoardNear(l, 2)) continue;
                return l;
            }
        }
        return null;
    }

    // ═════════ Доручення ═════════

    private static long today(World w) {
        return w.getFullTime() / 24000L;
    }

    /** Секція села на сьогодні (якщо день змінився — нові доручення). */
    private ConfigurationSection board(String village, World w) {
        String base = "villages." + village;
        long day = today(w);
        ConfigurationSection s = db().getConfigurationSection(base);
        if (s != null && s.getLong("day", -1) == day) return s;
        db().set(base, null);
        s = db().createSection(base);
        s.set("day", day);
        Random r = new Random(village.hashCode() * 31L + day);
        List<Need> pool = new ArrayList<>(POOL);
        Collections.shuffle(pool, r);
        int n = Math.max(1, Math.min(TASK_SLOTS.length, sec().getInt("tasks-per-day", 3)));
        double mult = sec().getDouble("reward-multiplier", 1.0);
        for (int i = 0; i < n; i++) {
            Need need = pool.get(i);
            int amount = need.min() + (need.max() > need.min() ? r.nextInt(need.max() - need.min() + 1) : 0);
            int reward = (int) Math.max(1, Math.min(20, Math.round(amount * need.value() * mult)));
            ConfigurationSection t = s.createSection("tasks." + i);
            t.set("item", need.mat().name());
            t.set("need", amount);
            t.set("have", 0);
            t.set("reward", reward);
        }
        data("boards").save();
        return s;
    }

    private static List<ConfigurationSection> tasks(ConfigurationSection board) {
        List<ConfigurationSection> out = new ArrayList<>();
        ConfigurationSection ts = board.getConfigurationSection("tasks");
        if (ts == null) return out;
        for (String k : ts.getKeys(false)) out.add(ts.getConfigurationSection(k));
        return out;
    }

    private static boolean done(ConfigurationSection t) {
        return t.getInt("have") >= t.getInt("need");
    }

    /** Село, до якого належить дошка: найближчий дзвін серед жителів у радіусі 48 блоків. */
    private static String villageOf(Interaction box) {
        Location l = box.getLocation();
        Location best = null;
        double bestD = Double.MAX_VALUE;
        for (Villager v : l.getNearbyEntitiesByType(Villager.class, 48)) {
            Location bell = Villages.bell(v);
            if (bell == null) continue;
            double d = bell.distanceSquared(l);
            if (d < bestD) {
                bestD = d;
                best = bell;
            }
        }
        return best == null ? null : Villages.key(best);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onUse(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !KIND.equals(Furniture.kind(e.getRightClicked()))) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Interaction box = (Interaction) e.getRightClicked();
        String village = Furniture.data(box);
        if (village.isEmpty()) {
            village = villageOf(box);
            if (village == null) {
                Msg.send(p, "board-no-village");
                return;
            }
            Furniture.setData(box, village);
        }
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
        open(p, village, box);
    }

    private void open(Player p, String village, Interaction box) {
        BoardMenu menu = new BoardMenu(village, box);
        Inventory inv = Bukkit.createInventory(menu, 27, Msg.item("<dark_gray>Дошка оголошень"));
        menu.inv = inv;
        fill(menu, p.getWorld());
        p.openInventory(inv);
    }

    private void fill(BoardMenu menu, World w) {
        Inventory inv = menu.inv;
        ConfigurationSection board = board(menu.village, w);
        ItemStack pane = ItemStack.of(Material.BROWN_STAINED_GLASS_PANE);
        ItemMeta pm = pane.getItemMeta();
        pm.setHideTooltip(true);
        pane.setItemMeta(pm);
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);
        List<ConfigurationSection> list = tasks(board);
        int open = 0;
        for (int i = 0; i < list.size() && i < TASK_SLOTS.length; i++) {
            ConfigurationSection t = list.get(i);
            Material m = Material.matchMaterial(t.getString("item", "WHEAT"));
            if (m == null) m = Material.WHEAT;
            boolean ok = done(t);
            if (!ok) open++;
            ItemStack icon = ItemStack.of(ok ? Material.PAPER : m);
            ItemMeta im = icon.getItemMeta();
            String what = t.getInt("need") + " × <lang:" + m.translationKey() + ">";
            im.customName(Msg.item(ok ? "<green>✔ Виконано: <white>" + what : "<yellow>Принесіть " + what));
            List<Component> lore = new ArrayList<>();
            lore.add(Msg.item("<gray>Зібрано: <white>" + Math.min(t.getInt("have"), t.getInt("need")) + "/" + t.getInt("need")));
            lore.add(Msg.item("<gray>Нагорода: <green>" + Msg.emeralds(t.getInt("reward"))));
            lore.add(Msg.item("<dark_gray>ділиться між усіма, хто носив"));
            ConfigurationSection c = t.getConfigurationSection("by");
            if (c != null && !c.getKeys(false).isEmpty()) {
                lore.add(Component.empty());
                for (String uuid : c.getKeys(false)) {
                    String name = Bukkit.getOfflinePlayer(UUID.fromString(uuid)).getName();
                    lore.add(Msg.item("<gray>• " + (name == null ? "?" : name) + ": <white>" + c.getInt(uuid)));
                }
            }
            if (!ok) {
                lore.add(Component.empty());
                lore.add(Msg.item("<yellow>Клац — віддати зі свого інвентаря"));
            }
            im.lore(lore);
            if (ok) im.setEnchantmentGlintOverride(true);
            icon.setItemMeta(im);
            inv.setItem(TASK_SLOTS[i], icon);
        }
        ItemStack info = ItemStack.of(Material.CLOCK);
        ItemMeta cm = info.getItemMeta();
        cm.customName(Msg.item("<gold>Нові оголошення — завтра"));
        cm.lore(List.of(Msg.item("<gray>Виконай усі — і жителі дадуть бонус"),
                Msg.item("<gray>кожному, хто допомагав: <green>" + Msg.emeralds(sec().getInt("all-done-bonus", 2)))));
        info.setItemMeta(cm);
        inv.setItem(22, info);
        if (menu.box != null && menu.box.isValid())
            Furniture.setModel(menu.box, "board", "board_" + Math.min(open, 5));
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof BoardMenu menu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getInventory()) return;
        int idx = -1;
        for (int i = 0; i < TASK_SLOTS.length; i++) if (TASK_SLOTS[i] == e.getSlot()) idx = i;
        if (idx < 0) return;
        ConfigurationSection board = board(menu.village, p.getWorld());
        List<ConfigurationSection> list = tasks(board);
        if (idx >= list.size()) return;
        ConfigurationSection t = list.get(idx);
        if (done(t)) return;
        Material m = Material.matchMaterial(t.getString("item", ""));
        if (m == null) return;
        int left = t.getInt("need") - t.getInt("have");
        int took = takeFrom(p, m, left);
        if (took <= 0) {
            Msg.actionBar(p, "board-nothing");
            p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.7f, 1f);
            return;
        }
        t.set("have", t.getInt("have") + took);
        String uuid = p.getUniqueId().toString();
        t.set("by." + uuid, t.getInt("by." + uuid) + took);
        Msg.actionBar(p, "board-gave", "n", String.valueOf(took), "have", String.valueOf(t.getInt("have")), "need", String.valueOf(t.getInt("need")));
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_YES, 0.7f, 1f);
        if (done(t)) complete(board, t, m, menu);
        data("boards").save();
        fill(menu, p.getWorld());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder(false) instanceof BoardMenu) e.setCancelled(true);
    }

    /**
     * Чи підходить предмет: звичайний, без імені й зачарувань (щоб не забрати чиюсь пам'ятну річ).
     * Місцева риба (окунь, плітка…) теж рахується, а зважені трофеї — ні. Яйця — будь-якого кольору.
     */
    private boolean fits(ItemStack it, Material m) {
        if (Items.isEmpty(it)) return false;
        boolean type = it.getType() == m || m == Material.EGG && it.getType().name().endsWith("_EGG") && !it.getType().name().contains("SPAWN")
                && Tag.ITEMS_EGGS.isTagged(it.getType());
        if (!type) return false;
        String id = CustomItems.id(it);
        if (id != null) return id.startsWith("fish:") && !it.getPersistentDataContainer().has(key("fish_weight"));
        return !it.hasItemMeta() || !it.getItemMeta().hasCustomName() && !it.getItemMeta().hasEnchants();
    }

    /** Забрати до max підхожих штук. */
    private int takeFrom(Player p, Material m, int max) {
        int took = 0;
        ItemStack[] c = p.getInventory().getStorageContents();
        for (int i = 0; i < c.length && took < max; i++) {
            ItemStack it = c[i];
            if (!fits(it, m)) continue;
            int n = Math.min(it.getAmount(), max - took);
            it.setAmount(it.getAmount() - n);
            p.getInventory().setItem(i, it.getAmount() <= 0 ? null : it);
            took += n;
        }
        return took;
    }

    private void complete(ConfigurationSection board, ConfigurationSection t, Material m, BoardMenu menu) {
        int reward = t.getInt("reward");
        Map<String, Integer> by = new LinkedHashMap<>();
        ConfigurationSection c = t.getConfigurationSection("by");
        if (c != null) for (String k : c.getKeys(false)) by.put(k, c.getInt(k));
        pay(split(reward, by));
        Component task = Component.text(t.getInt("need") + " × ").append(Component.translatable(m.translationKey()));
        Location at = menu.box != null && menu.box.isValid() ? menu.box.getLocation() : null;
        for (Player p : (at == null ? plugin.getServer().getOnlinePlayers() : at.getNearbyPlayers(64)))
            Msg.sendWith(p, "board-task-done", Placeholder.component("task", task), Placeholder.unparsed("reward", Msg.emeralds(reward)),
                    Placeholder.unparsed("n", String.valueOf(by.size())));
        if (at != null) at.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at.clone().add(0, 1.2, 0), 12, 0.5, 0.5, 0.5, 0);
        History.first("notice-board", "📌", "На дошці оголошень уперше виконали доручення жителів.");

        // усі доручення дня виконано — бонус усім, хто допомагав
        boolean all = true;
        Set<String> helpers = new LinkedHashSet<>();
        for (ConfigurationSection o : tasks(board)) {
            if (!done(o)) all = false;
            ConfigurationSection oc = o.getConfigurationSection("by");
            if (oc != null) helpers.addAll(oc.getKeys(false));
        }
        if (all && !board.getBoolean("bonus-paid")) {
            board.set("bonus-paid", true);
            int bonus = sec().getInt("all-done-bonus", 2);
            Map<String, Integer> pays = new LinkedHashMap<>();
            for (String h : helpers) pays.put(h, bonus);
            if (bonus > 0) pay(pays);
            for (Player p : (at == null ? plugin.getServer().getOnlinePlayers() : at.getNearbyPlayers(64)))
                Msg.send(p, "board-day-done", "bonus", Msg.emeralds(bonus));
            if (at != null) for (Villager v : at.getNearbyEntitiesByType(Villager.class, 32))
                v.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, v.getLocation().add(0, 2, 0), 5, 0.3, 0.3, 0.3, 0);
        }
    }

    /** Ділимо нагороду за внеском; залишок — тим, хто приніс найбільше. */
    static Map<String, Integer> split(int reward, Map<String, Integer> by) {
        Map<String, Integer> out = new LinkedHashMap<>();
        int total = 0;
        for (int v : by.values()) total += v;
        if (total <= 0) return out;
        int given = 0;
        for (Map.Entry<String, Integer> en : by.entrySet()) {
            int share = reward * en.getValue() / total;
            out.put(en.getKey(), share);
            given += share;
        }
        List<String> order = new ArrayList<>(by.keySet());
        order.sort((a, b) -> by.get(b) - by.get(a));
        for (int i = 0; given < reward; i = (i + 1) % order.size(), given++) out.merge(order.get(i), 1, Integer::sum);
        return out;
    }

    private void pay(Map<String, Integer> pays) {
        for (Map.Entry<String, Integer> en : pays.entrySet()) {
            int n = en.getValue();
            if (n <= 0) continue;
            Player p = Bukkit.getPlayer(UUID.fromString(en.getKey()));
            if (p != null) {
                giveEmeralds(p, n);
                Msg.send(p, "board-earned", "n", Msg.emeralds(n));
            } else {
                String path = "pending." + en.getKey();
                db().set(path, db().getInt(path, 0) + n);
            }
        }
    }

    private static void giveEmeralds(Player p, int n) {
        while (n > 0) {
            int k = Math.min(64, n);
            Items.give(p, ItemStack.of(Material.EMERALD, k));
            n -= k;
        }
    }
}
