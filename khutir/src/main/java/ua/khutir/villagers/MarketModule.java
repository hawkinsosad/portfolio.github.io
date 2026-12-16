package ua.khutir.villagers;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MerchantRecipe;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.Module;
import ua.khutir.core.Time;

import java.util.*;

/**
 * Ринок жителів: щотижня (у понеділок) змінюється попит на категорії товарів.
 * Високий попит → жителі просять менше товару за смарагди і продають цей товар дорожче.
 * Низький попит → навпаки. Ціни перераховуються, коли гравець відкриває торгівлю.
 */
public final class MarketModule extends Module {
    public enum Category {
        FARM("🌾 Врожай"), ANIMAL("🐄 Тварини й риба"), MINING("⛏ Руда й каміння"),
        MOB("💀 Здобич з мобів"), BOOKS("📚 Книги й папір"), GEAR("⚔ Зброя й броня");

        public final String title;

        Category(String title) {
            this.title = title;
        }
    }

    private NamespacedKey weekKey, origKey;

    public MarketModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "market"; }
    @Override public String title() { return "Ринок жителів"; }

    @Override
    protected void onEnable() {
        weekKey = key("market_week");
        origKey = key("market_orig");
        Msg.def("market-header", "<gold>📊 Ринок тижня <dark_gray>(оновлення щопонеділка)");
        Msg.def("market-join", "<gray>📊 Ринок тижня: <white><best></white> у ціні. <dark_gray>/market — деталі");
        command("market", this::onCommand, (s, c, a, args) -> List.of());
    }

    /** Попит від −1 до +1 для категорії цього тижня. */
    public double demand(Category c) {
        Random r = new Random(Time.weekSeed() ^ (c.ordinal() * 0x9E3779B97F4A7C15L));
        r.nextDouble();
        return r.nextDouble() * 2 - 1;
    }

    private double strength() {
        return Math.max(0, Math.min(0.9, sec().getDouble("strength", 0.25)));
    }

    public static Category category(Material m) {
        String n = m.name();
        if (n.endsWith("_SWORD") || n.endsWith("_AXE") || n.endsWith("_PICKAXE") || n.endsWith("_SHOVEL") || n.endsWith("_HOE")
                || n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS")
                || m == Material.BOW || m == Material.CROSSBOW || m == Material.SHIELD || m == Material.BELL) return Category.GEAR;
        if (n.endsWith("_WOOL") || n.startsWith("COOKED_") || n.endsWith("_CARPET")) return Category.ANIMAL;
        return switch (m) {
            case WHEAT, POTATO, CARROT, BEETROOT, PUMPKIN, MELON, MELON_SLICE, SUGAR_CANE, SWEET_BERRIES, BREAD, APPLE,
                 GOLDEN_CARROT, GLISTERING_MELON_SLICE, PUMPKIN_PIE, CAKE, COOKIE, SUSPICIOUS_STEW, BEETROOT_SOUP,
                 WHEAT_SEEDS, BEETROOT_SEEDS, PUMPKIN_SEEDS, MELON_SEEDS, DRIED_KELP_BLOCK, HAY_BLOCK -> Category.FARM;
            case CHICKEN, PORKCHOP, BEEF, MUTTON, RABBIT, COD, SALMON, PUFFERFISH, TROPICAL_FISH, RABBIT_HIDE, LEATHER,
                 RABBIT_STEW, EGG, FEATHER, COD_BUCKET -> Category.ANIMAL;
            case COAL, IRON_INGOT, GOLD_INGOT, DIAMOND, EMERALD_BLOCK, FLINT, CLAY_BALL, CLAY, STONE, GRANITE, DIORITE,
                 ANDESITE, QUARTZ, QUARTZ_BLOCK, QUARTZ_PILLAR, LAPIS_LAZULI, REDSTONE, GLOWSTONE, TERRACOTTA, BRICK,
                 DRIPSTONE_BLOCK, POLISHED_ANDESITE, POLISHED_DIORITE, POLISHED_GRANITE, STONE_BRICKS, CHISELED_STONE_BRICKS,
                 GRAVEL, AMETHYST_SHARD, ENDER_PEARL -> Category.MINING;
            case ROTTEN_FLESH, STRING, TURTLE_SCUTE, RABBIT_FOOT, ARROW, TRIPWIRE_HOOK, GLASS_BOTTLE, NETHER_WART,
                 BONE, GUNPOWDER, SPIDER_EYE, SLIME_BALL, PHANTOM_MEMBRANE, EXPERIENCE_BOTTLE, TIPPED_ARROW -> Category.MOB;
            case BOOK, PAPER, ENCHANTED_BOOK, BOOKSHELF, CLOCK, COMPASS, INK_SAC, WRITABLE_BOOK, MAP, FILLED_MAP,
                 GLOW_INK_SAC, LANTERN, NAME_TAG -> Category.BOOKS;
            default -> null;
        };
    }

    // ═════════ Застосування цін ═════════

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTrade(PlayerInteractEntityEvent e) {
        if (!(e.getRightClicked() instanceof Villager v) || v.getRecipeCount() == 0) return;
        apply(v);
    }

    public void apply(Villager v) {
        String week = Time.weekKey();
        PersistentDataContainer pdc = v.getPersistentDataContainer();
        Map<Integer, String[]> orig = decode(pdc.get(origKey, PersistentDataType.STRING));
        boolean weekChanged = !week.equals(pdc.get(weekKey, PersistentDataType.STRING));
        double k = strength();
        List<MerchantRecipe> recipes = new ArrayList<>(v.getRecipes());
        boolean changed = false;

        for (int i = 0; i < recipes.size(); i++) {
            MerchantRecipe r = recipes.get(i);
            List<ItemStack> ing = r.getIngredients();
            if (ing.isEmpty() || ing.get(0) == null) continue;
            ItemStack first = ing.get(0);
            boolean selling = r.getResult().getType() == Material.EMERALD && first.getType() != Material.EMERALD;
            boolean buying = first.getType() == Material.EMERALD && r.getResult().getType() != Material.EMERALD;
            if (!selling && !buying) continue;
            Category c = category(selling ? first.getType() : r.getResult().getType());
            if (c == null) continue;

            String[] o = orig.get(i);
            boolean known = o != null && o[0].equals(first.getType().name());
            if (known && !weekChanged) continue;
            int base = known ? Integer.parseInt(o[1]) : first.getAmount();
            double d = demand(c);
            // Продаєш товар: високий попит → треба менше товару. Купуєш товар: високий попит → дорожче.
            double mult = selling ? 1 - k * d : 1 + k * d;
            int amount = Math.max(1, Math.min(first.getMaxStackSize(), (int) Math.round(base * mult)));
            orig.put(i, new String[]{first.getType().name(), String.valueOf(base)});
            if (amount != first.getAmount()) {
                ItemStack nf = first.clone();
                nf.setAmount(amount);
                List<ItemStack> ni = new ArrayList<>(ing);
                ni.set(0, nf);
                MerchantRecipe copy = new MerchantRecipe(r);
                copy.setIngredients(ni);
                recipes.set(i, copy);
                changed = true;
            }
        }
        if (changed) v.setRecipes(recipes);
        pdc.set(weekKey, PersistentDataType.STRING, week);
        pdc.set(origKey, PersistentDataType.STRING, encode(orig));
    }

    private static Map<Integer, String[]> decode(String s) {
        Map<Integer, String[]> m = new HashMap<>();
        if (s == null || s.isEmpty()) return m;
        for (String part : s.split(";")) {
            String[] f = part.split(":");
            if (f.length == 3) m.put(Integer.parseInt(f[0]), new String[]{f[1], f[2]});
        }
        return m;
    }

    private static String encode(Map<Integer, String[]> m) {
        StringJoiner j = new StringJoiner(";");
        for (var e : m.entrySet()) j.add(e.getKey() + ":" + e.getValue()[0] + ":" + e.getValue()[1]);
        return j.toString();
    }

    // ═════════ Інформація ═════════

    private String line(Category c) {
        double d = demand(c);
        int pct = (int) Math.round(Math.abs(d) * strength() * 100);
        if (d > 0.35) return "<green>📈 " + c.title + " — високий попит: продавай! <dark_gray>(жителі просять на " + pct + "% менше)";
        if (d < -0.35) return "<red>📉 " + c.title + " — низький попит: краще купуй <dark_gray>(дешевше на " + pct + "%)";
        return "<gray>➖ " + c.title + " — звичайні ціни";
    }

    private boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        Msg.send(sender, "market-header");
        for (Category c : Category.values()) sender.sendMessage(Msg.item(line(c)));
        return true;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Category best = Arrays.stream(Category.values()).max(Comparator.comparingDouble(this::demand)).orElse(Category.FARM);
        later(100, () -> Msg.send(e.getPlayer(), "market-join", "best", best.title));
    }
}
