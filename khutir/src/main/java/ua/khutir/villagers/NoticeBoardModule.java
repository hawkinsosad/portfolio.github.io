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
import org.bukkit.entity.ItemDisplay;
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
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Furniture;
import ua.khutir.core.History;
import ua.khutir.core.Module;
import ua.khutir.util.Items;

import java.util.*;

/**
 * Дошка оголошень у селі: раз на кілька ігрових днів жителі вивішують доручення — легке, середнє і складне.
 * Кількість доручень не залежить від кількості жителів чи дощок, а сусідні дзвони вважаються одним селом,
 * тож розводити жителів заради нагород немає сенсу.
 * Носити може будь-хто — прогрес спільний, а нагорода ділиться між усіма, хто носив, за внеском.
 * Дошка сама з'являється біля дзвону села, коли поруч уперше проходить гравець; її можна й скрафтити.
 */
public class NoticeBoardModule extends Module {
    public static final String ID = "villagers:board";
    public static final String KIND = "board";
    private static final int[] TASK_SLOTS = {10, 12, 14, 16};
    private NamespacedKey recipeKey;

    /** Складність доручення: у яких межах нагорода (у смарагдах). */
    private enum Tier {
        EASY(2, 4, "<green>легке"), MEDIUM(5, 8, "<yellow>середнє"), HARD(10, 16, "<red>складне");
        final int lo, hi;
        final String label;

        Tier(int lo, int hi, String label) {
            this.lo = lo;
            this.hi = hi;
            this.label = label;
        }
    }

    /** Доручення з пулу: що принести і скільки (від–до). Більша кількість — ближче до верхньої нагороди. */
    private record Need(Material mat, int min, int max) {}

    private static final Map<Tier, List<Need>> POOL = Map.of(
            Tier.EASY, List.of(
                    new Need(Material.WHEAT, 20, 40), new Need(Material.CARROT, 20, 40), new Need(Material.POTATO, 20, 40),
                    new Need(Material.BEETROOT, 16, 32), new Need(Material.MELON_SLICE, 24, 48), new Need(Material.SUGAR_CANE, 20, 40),
                    new Need(Material.EGG, 8, 16), new Need(Material.COAL, 16, 32), new Need(Material.TORCH, 32, 64),
                    new Need(Material.BONE_MEAL, 24, 48), new Need(Material.STRING, 8, 16), new Need(Material.OAK_LOG, 24, 48),
                    new Need(Material.COBBLESTONE, 64, 64), new Need(Material.SWEET_BERRIES, 16, 32), new Need(Material.CLAY_BALL, 16, 32),
                    new Need(Material.FLINT, 8, 16), new Need(Material.COD, 5, 10), new Need(Material.WHITE_WOOL, 8, 16)),
            Tier.MEDIUM, List.of(
                    new Need(Material.BREAD, 24, 40), new Need(Material.PUMPKIN, 24, 40), new Need(Material.LEATHER, 12, 20),
                    new Need(Material.PAPER, 48, 64), new Need(Material.IRON_INGOT, 14, 24), new Need(Material.APPLE, 10, 18),
                    new Need(Material.HONEY_BOTTLE, 5, 9), new Need(Material.COOKED_BEEF, 24, 40), new Need(Material.ARROW, 48, 64),
                    new Need(Material.GLASS, 48, 64), new Need(Material.BOOK, 8, 14), new Need(Material.SALMON, 12, 20),
                    new Need(Material.GUNPOWDER, 10, 18), new Need(Material.SLIME_BALL, 8, 16), new Need(Material.COOKED_COD, 20, 32),
                    new Need(Material.REDSTONE, 40, 64), new Need(Material.COPPER_INGOT, 40, 64)),
            Tier.HARD, List.of(
                    new Need(Material.ENDER_PEARL, 8, 14), new Need(Material.BLAZE_ROD, 6, 12), new Need(Material.GHAST_TEAR, 1, 3),
                    new Need(Material.PHANTOM_MEMBRANE, 4, 8), new Need(Material.CAKE, 3, 5), new Need(Material.NAUTILUS_SHELL, 2, 3),
                    new Need(Material.GOLDEN_APPLE, 2, 4), new Need(Material.OBSIDIAN, 20, 32), new Need(Material.RABBIT_FOOT, 1, 2),
                    new Need(Material.PRISMARINE_CRYSTALS, 16, 32), new Need(Material.AMETHYST_SHARD, 48, 64),
                    new Need(Material.MAGMA_CREAM, 10, 18), new Need(Material.DIAMOND, 2, 4)));

    /** Розмір моделі дошки відносно «1 блок = 16 пікселів». */
    private static final float SCALE = 1.25f;
    private static final float BOX_W = 1.4f, BOX_H = 2.35f;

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
        Msg.def("board-all-done", "<gold>📌 Усі оголошення села виконано! Жителі дякують — бонус по <green><bonus></green> кожному, хто помітно допоміг.");
        Msg.def("board-earned", "<green>📌 Тобі за оголошення: <white><n></white>.");
        Msg.def("board-earned-offline", "<green>📌 Поки тебе не було, тобі заплатили за оголошення: <white><n></white>.");

        CustomItems.register(ID, () -> CustomItems.build(Material.IRON_NUGGET, ID, "<gold>Дошка оголошень", "oak_sign", 16, List.of(
                "<gray>Постав у селі (біля дзвону).",
                "<gray>Раз на кілька днів жителі вивішують доручення —",
                "<gray>несіть потрібне всі разом, нагорода ділиться за внеском.",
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
        if (sec().getBoolean("auto-place", true)) every(20L * 5, this::autoPlaceTick);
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
        String id = p.getUniqueId().toString();
        Map<Material, Integer> owed = new LinkedHashMap<>();
        int old = db().getInt("pending." + id, 0); // до версії з різними нагородами тут були лише смарагди
        if (old > 0) owed.put(Material.EMERALD, old);
        ConfigurationSection s = db().getConfigurationSection("owed." + id);
        if (s != null) for (String k : s.getKeys(false)) {
            Material m = Material.matchMaterial(k);
            if (m != null && s.getInt(k) > 0) owed.merge(m, s.getInt(k), Integer::sum);
        }
        if (owed.isEmpty()) return;
        later(40, () -> {
            if (!p.isOnline()) return; // борг лишається до наступного входу
            db().set("pending." + id, null);
            db().set("owed." + id, null);
            data("boards").save();
            owed.forEach((m, n) -> {
                give(p, m, n);
                Msg.sendWith(p, "board-earned-offline", Placeholder.component("n", amount(m, n)));
            });
        });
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
        Interaction box = Furniture.spawnBox(at, BOX_W, BOX_H, KIND, "");
        Furniture.spawnModel(box, at, "board_3", yaw, "board");
        resize(box);
        at.getWorld().playSound(at, Sound.BLOCK_WOOD_PLACE, 1f, 0.9f);
        return box;
    }

    /** Модель більша за 1 блок; дошки, поставлені старішою версією, теж підганяємо. */
    private static void resize(Interaction box) {
        if (box.getInteractionHeight() != BOX_H) {
            box.setInteractionWidth(BOX_W);
            box.setInteractionHeight(BOX_H);
        }
        if (Furniture.part(box, "board") instanceof ItemDisplay d && d.getTransformation().getScale().x() != SCALE)
            d.setTransformation(new Transformation(new Vector3f(0, (SCALE - 1) / 2, 0), new AxisAngle4f(),
                    new Vector3f(SCALE, SCALE, SCALE), new AxisAngle4f()));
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
                if (KIND.equals(Furniture.kind(box))) {
                    if (!Furniture.supported(box)) breakBoard(box, null);
                    else if (box.getInteractionHeight() != BOX_H) resize(box);
                }
    }

    // ═════════ Дошка сама з'являється біля дзвону ═════════

    private void autoPlaceTick() {
        Set<String> seen = new HashSet<>();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (p.getWorld().getEnvironment() != World.Environment.NORMAL) continue;
            for (Location bell : Villages.bells(p.getLocation(), 5)) {
                String key = Villages.key(bell);
                if (!seen.add(key) || db().getBoolean("auto." + key)) continue;
                // сутності вантажаться пізніше за блоки: без них не видно ні жителів, ні вже поставленої дошки
                if (!entitiesLoaded(bell, 40) || bell.getNearbyEntitiesByType(Villager.class, 48).isEmpty()) continue;
                if (hasBoardNear(bell, 40)) {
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

    private static boolean entitiesLoaded(Location l, int r) {
        for (int x = l.getBlockX() - r >> 4; x <= l.getBlockX() + r >> 4; x++)
            for (int z = l.getBlockZ() - r >> 4; z <= l.getBlockZ() + r >> 4; z++)
                if (!l.getWorld().isChunkLoaded(x, z) || !l.getWorld().getChunkAt(x, z).isEntitiesLoaded()) return false;
        return true;
    }

    private static boolean hasBoardNear(Location l, double r) {
        for (Entity e : l.getWorld().getNearbyEntities(l, r, 16, r))
            if (KIND.equals(Furniture.kind(e))) return true;
        return false;
    }

    /** Вільне місце біля дзвону: твердий блок знизу, два блоки повітря зверху. */
    private static Location findSpot(Location bell) {
        World w = bell.getWorld();
        List<int[]> offs = new ArrayList<>(List.of(new int[][]{{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {3, 2}, {-3, 2}, {3, -2}, {-3, -2},
                {2, 3}, {-2, 3}, {2, -3}, {-2, -3}, {4, 0}, {-4, 0}, {0, 4}, {0, -4}}));
        // тісно біля самого дзвону — шукаємо трохи далі
        for (int r = 4; r <= 9; r++) for (int k = -r; k <= r; k++) offs.addAll(List.of(new int[][]{{r, k}, {-r, k}, {k, r}, {k, -r}}));
        for (int[] o : offs) {
            int x = bell.getBlockX() + o[0], z = bell.getBlockZ() + o[1];
            for (int dy = 2; dy >= -3; dy--) {
                Block ground = w.getBlockAt(x, bell.getBlockY() + dy - 1, z);
                Block a = ground.getRelative(0, 1, 0), b = ground.getRelative(0, 2, 0);
                if (!ground.isSolid() || ground.getType().isInteractable() || ground.getType() == Material.FARMLAND) continue;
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

    private int period() {
        return Math.max(1, sec().getInt("days-between", 2));
    }

    /** Поточні доручення села. Нові з'являються, лише коли від попередніх минуло days-between ігрових днів. */
    private ConfigurationSection board(String village, World w) {
        String base = "villages." + village;
        long day = today(w);
        ConfigurationSection s = db().getConfigurationSection(base);
        if (s != null) {
            long age = day - s.getLong("day", Long.MIN_VALUE / 2);
            if (age >= 0 && age < period()) return s;
            if (age < 0) { // час у світі відмотали назад — це не привід давати нові доручення
                s.set("day", day);
                return s;
            }
        }
        db().set(base, null);
        s = db().createSection(base);
        s.set("day", day);
        Random r = new Random(village.hashCode() * 31L + day);
        int n = Math.max(1, Math.min(TASK_SLOTS.length, sec().getInt("tasks", 3)));
        double mult = sec().getDouble("reward-multiplier", 1.0);
        Set<Material> used = new HashSet<>();
        for (int i = 0; i < n; i++) {
            Tier tier = Tier.values()[i % Tier.values().length];
            List<Need> pool = POOL.get(tier);
            Need need;
            do need = pool.get(r.nextInt(pool.size())); while (!used.add(need.mat()));
            int amount = need.min() + r.nextInt(need.max() - need.min() + 1);
            double part = need.max() == need.min() ? 0.5 : (amount - need.min()) / (double) (need.max() - need.min());
            double worth = (tier.lo + (tier.hi - tier.lo) * part) * mult;
            // чим платять: здебільшого смарагди, інколи щось інше приблизно тієї ж ціни
            Material pay = Material.EMERALD;
            int kind = r.nextInt(10);
            if (tier != Tier.EASY && kind >= 6) {
                if (kind <= 7) {
                    pay = Material.EXPERIENCE_BOTTLE;
                    worth *= 0.7;
                } else if (kind == 8) {
                    pay = Material.LAPIS_LAZULI;
                    worth *= 1.5;
                } else pay = Material.GOLDEN_CARROT;
            }
            ConfigurationSection t = s.createSection("tasks." + i);
            t.set("item", need.mat().name());
            t.set("need", amount);
            t.set("have", 0);
            t.set("tier", tier.name());
            t.set("reward", (int) Math.max(1, Math.round(worth)));
            t.set("pay", pay.name());
        }
        data("boards").save();
        return s;
    }

    private static Material payOf(ConfigurationSection t) {
        Material m = Material.matchMaterial(t.getString("pay", "EMERALD"));
        return m == null ? Material.EMERALD : m;
    }

    /** «5 смарагдів» або «5 × Пляшечка досвіду» мовою гравця. */
    private static Component amount(Material m, int n) {
        return m == Material.EMERALD ? Component.text(Msg.emeralds(n))
                : Component.text(n + " × ").append(Component.translatable(m.translationKey()));
    }

    /**
     * Дзвони поруч — одне село: ще один дзвін із жителями не дає ще одного набору доручень.
     * Повертає ключ уже відомого села в радіусі share-radius або власний ключ дзвону.
     */
    private String shared(Location bell) {
        String own = Villages.key(bell);
        ConfigurationSection all = db().getConfigurationSection("villages");
        if (all == null || all.contains(own)) return own;
        double r = sec().getDouble("share-radius", 128), best = r * r;
        String prefix = bell.getWorld().getName() + "_", out = own;
        for (String k : all.getKeys(false)) {
            if (!k.startsWith(prefix)) continue;
            String[] f = k.substring(prefix.length()).split("_");
            if (f.length != 3) continue;
            try {
                double dx = Integer.parseInt(f[0]) - bell.getBlockX(), dz = Integer.parseInt(f[2]) - bell.getBlockZ();
                if (dx * dx + dz * dz <= best) {
                    best = dx * dx + dz * dz;
                    out = k;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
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

    /** Село, до якого належить дошка: найближчий дзвін у радіусі 48 блоків, якщо поруч є жителі. */
    private String villageOf(Interaction box) {
        Location l = box.getLocation();
        Location best = null;
        double bestD = Double.MAX_VALUE;
        if (l.getNearbyEntitiesByType(Villager.class, 48).isEmpty()) return null;
        for (Location bell : Villages.bells(l, 3)) {
            double d = bell.distanceSquared(l);
            if (d <= 48 * 48 && d < bestD) {
                bestD = d;
                best = bell;
            }
        }
        return best == null ? null : shared(best);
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
            for (Tier tier : Tier.values()) if (tier.name().equals(t.getString("tier"))) lore.add(Msg.item("<gray>Доручення: " + tier.label));
            lore.add(Msg.item("<gray>Зібрано: <white>" + Math.min(t.getInt("have"), t.getInt("need")) + "/" + t.getInt("need")));
            Material pay = payOf(t);
            lore.add(Msg.item("<gray>Нагорода: <green>" + (pay == Material.EMERALD ? Msg.emeralds(t.getInt("reward"))
                    : t.getInt("reward") + " × <lang:" + pay.translationKey() + ">")));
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
        int left = (int) Math.max(1, board.getLong("day") + period() - today(w));
        cm.customName(Msg.item("<gold>Нові оголошення — " + (left == 1 ? "завтра" : "через " + Msg.plural(left, "день", "дні", "днів"))));
        cm.lore(List.of(Msg.item("<gray>Виконай усі — і жителі дадуть бонус"),
                Msg.item("<gray>кожному, хто помітно допоміг: <green>" + Msg.emeralds(sec().getInt("all-done-bonus", 2)))));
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
        Material kind = payOf(t);
        pay(split(reward, by), kind);
        Component task = Component.text(t.getInt("need") + " × ").append(Component.translatable(m.translationKey()));
        Location at = menu.box != null && menu.box.isValid() ? menu.box.getLocation() : null;
        for (Player p : (at == null ? plugin.getServer().getOnlinePlayers() : at.getNearbyPlayers(64)))
            Msg.sendWith(p, "board-task-done", Placeholder.component("task", task), Placeholder.component("reward", amount(kind, reward)),
                    Placeholder.unparsed("n", String.valueOf(by.size())));
        if (at != null) at.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, at.clone().add(0, 1.2, 0), 12, 0.5, 0.5, 0.5, 0);
        History.first("notice-board", "📌", "На дошці оголошень уперше виконали доручення жителів.");

        // усі доручення виконано — бонус тим, хто допомагав
        boolean all = true;
        Set<String> helpers = new LinkedHashSet<>();
        for (ConfigurationSection o : tasks(board)) {
            if (!done(o)) all = false;
            ConfigurationSection oc = o.getConfigurationSection("by");
            // бонус — лише за помітний внесок (від 10% доручення), а не за одну здану морквину
            if (oc != null) for (String k : oc.getKeys(false)) if (oc.getInt(k) * 10 >= o.getInt("need")) helpers.add(k);
        }
        if (all && !board.getBoolean("bonus-paid")) {
            board.set("bonus-paid", true);
            int bonus = sec().getInt("all-done-bonus", 2);
            Map<String, Integer> pays = new LinkedHashMap<>();
            for (String h : helpers) pays.put(h, bonus);
            if (bonus > 0) pay(pays, Material.EMERALD);
            for (Player p : (at == null ? plugin.getServer().getOnlinePlayers() : at.getNearbyPlayers(64)))
                Msg.send(p, "board-all-done", "bonus", Msg.emeralds(bonus));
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

    private void pay(Map<String, Integer> pays, Material kind) {
        for (Map.Entry<String, Integer> en : pays.entrySet()) {
            int n = en.getValue();
            if (n <= 0) continue;
            Player p = Bukkit.getPlayer(UUID.fromString(en.getKey()));
            if (p != null) {
                give(p, kind, n);
                Msg.sendWith(p, "board-earned", Placeholder.component("n", amount(kind, n)));
            } else {
                String path = "owed." + en.getKey() + "." + kind.name();
                db().set(path, db().getInt(path, 0) + n);
            }
        }
    }

    private static void give(Player p, Material m, int n) {
        for (; n > 0; n -= m.getMaxStackSize()) Items.give(p, ItemStack.of(m, Math.min(m.getMaxStackSize(), n)));
    }
}
