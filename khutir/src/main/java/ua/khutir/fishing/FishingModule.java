package ua.khutir.fishing;

import org.bukkit.*;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Entity;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import ua.khutir.core.ResourcePack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.History;
import ua.khutir.core.Module;
import ua.khutir.core.Time;
import ua.khutir.util.Hints;
import ua.khutir.util.Items;
import ua.khutir.world.Season;
import ua.khutir.world.SeasonsModule;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Рибалка: риба залежить від біому, часу доби, погоди й сезону; рідкісна та легендарна риба має вагу
 * і рекорди сервера; іноді клюють записки в пляшках і старі (зношені) інструменти. Риболовні пастки.
 */
public final class FishingModule extends Module {
    public static final String NOTE_ID = "fishing:note";
    public static final String TRAP_ID = "fishing:trap";
    private NamespacedKey trapKey, trapUsesKey, trapRecipe, trapDisplayKey;
    private final Set<String> traps = new HashSet<>();

    public FishingModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "fishing"; }
    @Override public String title() { return "Рибалка"; }

    @Override
    protected void onEnable() {
        trapKey = key("fishing_trap");
        trapUsesKey = key("fishing_trap_uses");
        Msg.def("fish-record", "<gold>🎣 Новий рекорд! <white><player></white> впіймав <white><fish></white> вагою <gold><weight> кг</gold>!");
        Msg.def("fish-rare", "<aqua>🎣 Рідкісний улов: <white><fish></white> <gray>(<weight> кг)");
        Msg.def("fish-legend", "<gold>🎣 <white><player></white> впіймав легендарну рибу: <white><fish></white> <gold>(<weight> кг)</gold>!");
        Msg.def("fish-tool", "<gray>🎣 На гачку щось важке… Це старий інструмент!");
        Msg.def("note-read", "<gray>📜 У записці нерозбірливо написано: <white>«<hint>»</white>");
        Msg.def("note-empty", "<gray>📜 Записка розмокла — нічого не розібрати.");
        Msg.def("trap-placed", "<green>Риболовну пастку встановлено. <gray>Вона ловить рибу, якщо поруч щонайменше 2 блоки води.");
        Msg.def("trap-empty-first", "<gray>Пастка зламана. Спершу забери з неї улов.");
        Msg.def("records-header", "<gold>🏆 Рекорди риболовлі");
        Msg.def("records-empty", "<gray>Рекордів ще немає. Час рибалити!");

        CustomItems.register(NOTE_ID, () -> CustomItems.build(Material.IRON_NUGGET, NOTE_ID, "<yellow>Записка в пляшці",
                "glass_bottle", 16, List.of("<gray>Хтось кинув її в море…", "", "<dark_gray>ПКМ — прочитати")));
        CustomItems.register(TRAP_ID, () -> trapItem(0));
        CustomItems.placeable(TRAP_ID);

        trapRecipe = key("fishing_trap_recipe");
        // _ В _ / Н Б Н  (В — вудка, Н — нитка, Б — бочка)
        ShapedRecipe r = new ShapedRecipe(trapRecipe, CustomItems.create(TRAP_ID));
        r.shape(" R ", "SBS");
        r.setIngredient('R', Material.FISHING_ROD);
        r.setIngredient('S', Material.STRING);
        r.setIngredient('B', Material.BARREL);
        r.setCategory(CraftingBookCategory.MISC);
        plugin.getServer().addRecipe(r);
        for (Player p : plugin.getServer().getOnlinePlayers()) p.discoverRecipe(trapRecipe);

        traps.clear();
        traps.addAll(data("fishing").get().getStringList("traps"));
        trapDisplayKey = key("trap_display");
        later(40, () -> {
            for (String k : traps) {
                Block b = blockOf(k);
                if (b != null) ensureDisplay(b);
            }
        });
        command("records", this::onRecords, (s, c, a, args) -> List.of());
        every(20L * Math.max(30, sec().getInt("trap-interval-seconds", 180)), this::trapTick);
    }

    @Override
    protected void onDisable() {
        if (trapRecipe != null) plugin.getServer().removeRecipe(trapRecipe);
    }

    @Override
    public void save() {
        data("fishing").get().set("traps", new ArrayList<>(traps));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (trapRecipe != null) e.getPlayer().discoverRecipe(trapRecipe);
    }

    // ═════════ Улов ═════════

    private static Species.Water waterAt(Location l) {
        String b = l.getBlock().getBiome().getKey().getKey();
        if (b.contains("frozen") || b.contains("snowy") || b.contains("cold") || b.contains("taiga") || b.contains("grove")) return Species.Water.COLD;
        if (b.contains("swamp") || b.contains("mangrove")) return Species.Water.SWAMP;
        if (b.contains("warm") || b.contains("lukewarm") || b.contains("jungle") || b.contains("desert") || b.contains("badlands") || b.contains("savanna")) return Species.Water.WARM;
        if (b.contains("ocean") || b.contains("beach")) return Species.Water.OCEAN;
        if (b.contains("river")) return Species.Water.RIVER;
        return Species.Water.ANY;
    }

    private boolean winter() {
        SeasonsModule s = plugin.modules().active(SeasonsModule.class);
        return s != null && s.current() == Season.WINTER;
    }

    /** Вибрати вид для місця; rarity — бажана рідкість. */
    private static Species pick(Species.Water water, int rarity) {
        List<Species> local = new ArrayList<>(), any = new ArrayList<>();
        for (Species s : Species.values()) {
            if (s.rarity != rarity) continue;
            if (s.water == water) local.add(s);
            if (s.water == Species.Water.ANY || s.water == Species.Water.RIVER) any.add(s);
        }
        List<Species> from = !local.isEmpty() ? local : any;
        if (from.isEmpty()) return null;
        return from.get(ThreadLocalRandom.current().nextInt(from.size()));
    }

    public ItemStack fish(Species s, Double weight) {
        List<String> lore = new ArrayList<>();
        lore.add(s.rarityText());
        if (weight != null) lore.add("<gray>Вага: <white>" + String.format(Locale.US, "%.2f", weight) + " кг");
        ItemStack it = CustomItems.build(s.base, "fish:" + s.name().toLowerCase(Locale.ROOT), s.color() + s.title, s.model, 0, lore);
        if (weight != null) {
            ItemMeta m = it.getItemMeta();
            m.getPersistentDataContainer().set(key("fish_weight"), PersistentDataType.DOUBLE, weight);
            m.setMaxStackSize(1);
            it.setItemMeta(m);
        }
        return it;
    }

    private static double weight(Species s, boolean bonus) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double t = Math.pow(r.nextDouble(), bonus ? 1.2 : 2.0); // великі — рідше
        return Math.round((s.min + (s.max - s.min) * t) * 100) / 100.0;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH || !(e.getCaught() instanceof Item caught)) return;
        Player p = e.getPlayer();
        Location at = e.getHook().getLocation();
        ThreadLocalRandom r = ThreadLocalRandom.current();
        World w = at.getWorld();
        boolean night = w.getTime() > 13000 && w.getTime() < 23000;
        boolean storm = w.hasStorm();
        boolean winter = winter();
        double luck = (storm ? 1.5 : 1) * (night ? 1.25 : 1) * (winter ? 2 : 1) * ua.khutir.server.GoalsModule.fishingLuck();

        // Рідкісні знахідки
        double roll = r.nextDouble();
        if (roll < sec().getDouble("tool-chance", 0.006)) {
            caught.setItemStack(oldTool(r.nextDouble() < 0.2));
            Msg.send(p, "fish-tool");
            return;
        }
        if (roll < sec().getDouble("tool-chance", 0.006) + sec().getDouble("note-chance", 0.01)) {
            caught.setItemStack(CustomItems.create(NOTE_ID));
            return;
        }

        Material vanilla = caught.getItemStack().getType();
        boolean isFish = vanilla == Material.COD || vanilla == Material.SALMON || vanilla == Material.TROPICAL_FISH || vanilla == Material.PUFFERFISH;
        if (!isFish) return; // скарби й мотлох лишаємо ванільними

        Species.Water water = waterAt(at);
        int rarity = r.nextDouble() < sec().getDouble("legendary-chance", 0.006) * luck ? 2
                : r.nextDouble() < sec().getDouble("rare-chance", 0.06) * luck ? 1 : 0;
        if (rarity == 0 && r.nextDouble() > sec().getDouble("local-fish-chance", 0.5)) return;
        // Білуга — тільки взимку
        Species s = pick(water, rarity);
        if (s == Species.BELUGA && !winter) s = pick(water, 1);
        if (s == null) return;

        Double weight = rarity > 0 ? weight(s, storm || winter) : null;
        caught.setItemStack(fish(s, weight));
        if (weight == null) return;
        String ws = String.format(Locale.US, "%.2f", weight);
        if (rarity == 2) {
            Msg.broadcast("fish-legend", "player", p.getName(), "fish", s.title, "weight", ws);
            History.add("🎣", p.getName() + " впіймав легендарну рибу «" + s.title + "» (" + ws + " кг)");
        } else {
            Msg.send(p, "fish-rare", "fish", s.title, "weight", ws);
        }
        record(p, s, weight);
    }

    private void record(Player p, Species s, double weight) {
        var y = data("fishing").get();
        String path = "records." + s.name();
        if (y.getDouble(path + ".weight", 0) >= weight) return;
        y.set(path + ".weight", weight);
        y.set(path + ".player", p.getName());
        y.set(path + ".date", Time.date());
        String ws = String.format(Locale.US, "%.2f", weight);
        Msg.broadcast("fish-record", "player", p.getName(), "fish", s.title, "weight", ws);
        History.add("🏆", "Рекорд: " + p.getName() + " — " + s.title + ", " + ws + " кг");
    }

    private static ItemStack oldTool(boolean diamond) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Material[] iron = {Material.IRON_PICKAXE, Material.IRON_AXE, Material.IRON_SHOVEL, Material.IRON_SWORD, Material.IRON_HOE};
        Material[] dia = {Material.DIAMOND_PICKAXE, Material.DIAMOND_AXE, Material.DIAMOND_SHOVEL, Material.DIAMOND_SWORD};
        Material m = diamond ? dia[r.nextInt(dia.length)] : iron[r.nextInt(iron.length)];
        ItemStack it = ItemStack.of(m);
        ItemMeta meta = it.getItemMeta();
        if (meta instanceof Damageable d) {
            int max = m.getMaxDurability();
            double left = diamond ? 0.10 + r.nextDouble() * 0.25 : 0.30 + r.nextDouble() * 0.40;
            d.setDamage((int) Math.round(max * (1 - left)));
        }
        meta.lore(List.of(Msg.item("<dark_gray>Виловлено з води")));
        it.setItemMeta(meta);
        if (r.nextDouble() < 0.3) enchantOnce(it, r); // зрідка зі слабким зачаруванням (рівень I)
        return it;
    }

    // ═════════ Записка в пляшці ═════════

    @EventHandler(priority = EventPriority.HIGH)
    public void onNote(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK)) return;
        if (!CustomItems.is(e.getItem(), NOTE_ID)) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Items.consumeOne(p);
        String hint = ThreadLocalRandom.current().nextDouble() < 0.8 ? Hints.randomHint(p.getLocation(), 48) : null;
        if (hint == null) Msg.send(p, "note-empty");
        else Msg.send(p, "note-read", "hint", hint);
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
    }

    // ═════════ Пастки ═════════

    private static String locKey(Block b) {
        return b.getWorld().getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!CustomItems.is(e.getItemInHand(), TRAP_ID) || !(e.getBlockPlaced().getState() instanceof Barrel barrel)) return;
        barrel.getPersistentDataContainer().set(trapKey, PersistentDataType.BYTE, (byte) 1);
        barrel.getPersistentDataContainer().set(trapUsesKey, PersistentDataType.INTEGER,
                e.getItemInHand().getPersistentDataContainer().getOrDefault(trapUsesKey, PersistentDataType.INTEGER, 0));
        barrel.customName(Msg.item("<dark_aqua>Риболовна пастка"));
        barrel.update();
        traps.add(locKey(e.getBlockPlaced()));
        ensureDisplay(e.getBlockPlaced());
        Msg.send(e.getPlayer(), "trap-placed");
    }

    private int maxCatches() {
        return Math.max(1, sec().getInt("trap-max-catches", 15));
    }

    private int uses(Barrel trap) {
        return trap.getPersistentDataContainer().getOrDefault(trapUsesKey, PersistentDataType.INTEGER, 0);
    }

    private boolean broken(Barrel trap) {
        return uses(trap) >= maxCatches();
    }

    /** Предмет-пастка; знос переноситься разом із нею, тож зняти й поставити наново — не лагодить. */
    private ItemStack trapItem(int uses) {
        int max = maxCatches();
        ItemStack it = CustomItems.build(Material.BARREL, TRAP_ID, "<aqua>Риболовна пастка", null, 0, List.of(
                "<gray>Постав у воду (поруч ≥ 2 блоки води).", "<gray>Час від часу сама ловить рибу.",
                uses == 0 ? "<gray>Зловить <white>" + max + "</white> предметів і зламається."
                        : "<gray>Лишилось: <white>" + Math.max(0, max - uses) + "</white> з " + max));
        if (uses > 0) it.editPersistentDataContainer(c -> c.set(trapUsesKey, PersistentDataType.INTEGER, uses));
        return it;
    }

    /** Зламану пастку можна розібрати лише порожньою: улов сам не випадає. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBreakTrap(BlockBreakEvent e) {
        if (!(e.getBlock().getState(false) instanceof Barrel barrel) || !barrel.getPersistentDataContainer().has(trapKey)) return;
        if (!broken(barrel) || barrel.getInventory().isEmpty()) return;
        e.setCancelled(true);
        Msg.actionBar(e.getPlayer(), "trap-empty-first");
    }

    /** Ціла пастка повертається пасткою (вміст випадає як у звичайної бочки), від зламаної лишаються палиці. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent e) {
        if (!(e.getBlockState() instanceof Barrel barrel) || !barrel.getPersistentDataContainer().has(trapKey)) return;
        traps.remove(locKey(e.getBlock()));
        removeDisplay(e.getBlock());
        for (Item it : e.getItems()) {
            if (it.getItemStack().getType() == Material.BARREL && !CustomItems.isCustom(it.getItemStack())) {
                it.setItemStack(broken(barrel) ? ItemStack.of(Material.STICK, 2) : trapItem(uses(barrel)));
                break;
            }
        }
    }

    private void trapTick() {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        for (Iterator<String> it = traps.iterator(); it.hasNext(); ) {
            String[] f = it.next().split(";");
            World w = plugin.getServer().getWorld(f[0]);
            if (w == null) continue;
            int x = Integer.parseInt(f[1]), y = Integer.parseInt(f[2]), z = Integer.parseInt(f[3]);
            if (!w.isChunkLoaded(x >> 4, z >> 4)) continue;
            Block b = w.getBlockAt(x, y, z);
            if (!(b.getState(false) instanceof Barrel barrel) || !barrel.getPersistentDataContainer().has(trapKey)) {
                removeDisplay(b);
                it.remove();
                continue;
            }
            ensureDisplay(b);
            if (broken(barrel)) continue;
            int water = 0;
            for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.DOWN}) {
                if (b.getRelative(face).getType() == Material.WATER) water++;
            }
            if (water < 2 || r.nextDouble() > sec().getDouble("trap-catch-chance", 0.5)) continue;
            ItemStack got = trapCatch(b);
            got.setAmount(1); // один улов — один предмет
            if (!barrel.getInventory().addItem(got).isEmpty()) continue; // повна — нічого не зловила й не зносилась
            int uses = uses(barrel) + 1;
            barrel.getPersistentDataContainer().set(trapUsesKey, PersistentDataType.INTEGER, uses);
            if (uses >= maxCatches()) {
                barrel.customName(Msg.item("<dark_red>Зламана пастка"));
                ensureDisplay(b);
                w.playSound(b.getLocation().add(0.5, 0.5, 0.5), Sound.ENTITY_ITEM_BREAK, 1f, 0.7f);
            }
            barrel.update(); // не знімок: лише позначає блок зміненим, щоб усе збереглося
        }
    }

    /** Улов пастки: здебільшого риба, зрідка сміття, скарби, старі інструменти чи записка. */
    private ItemStack trapCatch(Block b) {
        ThreadLocalRandom r = ThreadLocalRandom.current();
        double roll = r.nextDouble();
        double note = sec().getDouble("trap-note-chance", 0.005);
        double tool = sec().getDouble("trap-tool-chance", 0.015);
        double treasure = sec().getDouble("trap-treasure-chance", 0.05);
        double junk = sec().getDouble("trap-junk-chance", 0.12);
        if (roll < note) return CustomItems.create(NOTE_ID);
        if ((roll -= note) < tool) return oldTool(r.nextDouble() < 0.15);
        if ((roll -= tool) < treasure) return treasure(r);
        if ((roll -= treasure) < junk) return junk(r);
        Species s = pick(waterAt(b.getLocation()), 0);
        return s != null && r.nextBoolean() ? fish(s, null) : ItemStack.of(r.nextDouble() < 0.7 ? Material.COD : Material.SALMON);
    }

    private static ItemStack junk(ThreadLocalRandom r) {
        return switch (r.nextInt(12)) {
            case 0 -> ItemStack.of(Material.STICK, r.nextInt(1, 4));
            case 1 -> ItemStack.of(Material.STRING, r.nextInt(1, 4));
            case 2 -> ItemStack.of(Material.BONE);
            case 3 -> ItemStack.of(Material.LILY_PAD);
            case 4 -> ItemStack.of(Material.BOWL);
            case 5 -> ItemStack.of(Material.LEATHER);
            case 6 -> ItemStack.of(Material.ROTTEN_FLESH);
            case 7 -> ItemStack.of(Material.INK_SAC);
            case 8 -> ItemStack.of(Material.KELP, r.nextInt(1, 5));
            case 9 -> ItemStack.of(Material.TRIPWIRE_HOOK);
            case 10 -> worn(ItemStack.of(Material.LEATHER_BOOTS), r);
            default -> worn(ItemStack.of(Material.FISHING_ROD), r);
        };
    }

    private static ItemStack treasure(ThreadLocalRandom r) {
        return switch (r.nextInt(7)) {
            case 0 -> ItemStack.of(Material.NAUTILUS_SHELL);
            case 1 -> ItemStack.of(Material.NAME_TAG);
            case 2 -> ItemStack.of(Material.SADDLE);
            case 3, 4 -> enchantedBook(r);
            case 5 -> enchantOnce(worn(ItemStack.of(Material.BOW), r), r);
            default -> enchantOnce(worn(ItemStack.of(Material.FISHING_ROD), r), r);
        };
    }

    /** Побитий предмет: лишається 20–70% міцності. */
    private static ItemStack worn(ItemStack it, ThreadLocalRandom r) {
        ItemMeta m = it.getItemMeta();
        if (m instanceof Damageable d && it.getType().getMaxDurability() > 0)
            d.setDamage((int) (it.getType().getMaxDurability() * r.nextDouble(0.3, 0.8)));
        it.setItemMeta(m);
        return it;
    }

    /** Звичайні (не скарбові, не прокляті) зачарування, що підходять предмету. */
    private static List<Enchantment> normalEnchants(ItemStack forItem) {
        List<Enchantment> out = new ArrayList<>();
        for (Enchantment e : RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT)) {
            if (e.isTreasure() || e.isCursed()) continue;
            if (forItem == null || e.canEnchantItem(forItem)) out.add(e);
        }
        return out;
    }

    /** Книга з одним зачаруванням I–II рівня (без «Лагодження» та інших скарбових). */
    private static ItemStack enchantedBook(ThreadLocalRandom r) {
        ItemStack book = ItemStack.of(Material.ENCHANTED_BOOK);
        List<Enchantment> list = normalEnchants(null);
        if (list.isEmpty()) return book;
        Enchantment e = list.get(r.nextInt(list.size()));
        EnchantmentStorageMeta m = (EnchantmentStorageMeta) book.getItemMeta();
        m.addStoredEnchant(e, Math.min(e.getMaxLevel(), r.nextInt(1, 3)), false);
        book.setItemMeta(m);
        return book;
    }

    /** Одне слабке зачарування (рівень I) на предмет. */
    private static ItemStack enchantOnce(ItemStack it, ThreadLocalRandom r) {
        List<Enchantment> list = normalEnchants(it);
        if (!list.isEmpty()) it.addUnsafeEnchantment(list.get(r.nextInt(list.size())), 1);
        return it;
    }

    // ═════════ Вигляд пастки (3D-модель з паку поверх бочки) ═════════

    private Block blockOf(String key) {
        String[] f = key.split(";");
        World w = plugin.getServer().getWorld(f[0]);
        if (w == null) return null;
        int x = Integer.parseInt(f[1]), y = Integer.parseInt(f[2]), z = Integer.parseInt(f[3]);
        if (!w.isChunkLoaded(x >> 4, z >> 4)) return null;
        return w.getBlockAt(x, y, z);
    }

    private ItemDisplay findDisplay(Block b) {
        String k = locKey(b);
        for (Entity e : b.getWorld().getNearbyEntities(b.getLocation().add(0.5, 0.5, 0.5), 0.6, 0.6, 0.6)) {
            if (e instanceof ItemDisplay d && k.equals(d.getPersistentDataContainer().get(trapDisplayKey, PersistentDataType.STRING)))
                return d;
        }
        return null;
    }

    private void ensureDisplay(Block b) {
        ItemDisplay d = findDisplay(b);
        if (!ResourcePack.active()) {
            if (d != null) d.remove();
            return;
        }
        if (d == null) {
            String k = locKey(b);
            d = b.getWorld().spawn(b.getLocation().add(0.5, 0.5, 0.5), ItemDisplay.class, x -> {
                x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                x.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(1, 1, 1), new AxisAngle4f()));
                x.setPersistent(true);
                x.getPersistentDataContainer().set(trapDisplayKey, PersistentDataType.STRING, k);
            });
        }
        d.setItemStack(ResourcePack.displayItem(b.getState(false) instanceof Barrel barrel && broken(barrel) ? "fish_trap_broken" : "fish_trap"));
        // модель стоїть усередині непрозорого блоку — освітлення беремо з блоку над пасткою
        int bl = 0, sl = 0;
        for (BlockFace f : new BlockFace[]{BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            Block n = b.getRelative(f);
            bl = Math.max(bl, n.getLightFromBlocks());
            sl = Math.max(sl, n.getLightFromSky());
        }
        d.setBrightness(new Display.Brightness(bl, sl));
    }

    private void removeDisplay(Block b) {
        ItemDisplay d = findDisplay(b);
        if (d != null) d.remove();
    }

    // ═════════ Рекорди ═════════

    private boolean onRecords(CommandSender sender, Command cmd, String label, String[] args) {
        ConfigurationSection rec = data("fishing").get().getConfigurationSection("records");
        if (rec == null || rec.getKeys(false).isEmpty()) {
            Msg.send(sender, "records-empty");
            return true;
        }
        Msg.send(sender, "records-header");
        for (String k : rec.getKeys(false)) {
            Species s;
            try {
                s = Species.valueOf(k);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            sender.sendMessage(Msg.item(s.color() + s.title + " <dark_gray>— <white>" + rec.getDouble(k + ".weight")
                    + " кг <gray>(" + rec.getString(k + ".player") + ", " + rec.getString(k + ".date") + ")"));
        }
        return true;
    }
}
