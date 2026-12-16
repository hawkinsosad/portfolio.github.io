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
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapelessRecipe;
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
    private NamespacedKey trapKey, trapRecipe;
    private final Set<String> traps = new HashSet<>();

    public FishingModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "fishing"; }
    @Override public String title() { return "Рибалка"; }

    @Override
    protected void onEnable() {
        trapKey = key("fishing_trap");
        Msg.def("fish-record", "<gold>🎣 Новий рекорд! <white><player></white> впіймав <white><fish></white> вагою <gold><weight> кг</gold>!");
        Msg.def("fish-rare", "<aqua>🎣 Рідкісний улов: <white><fish></white> <gray>(<weight> кг)");
        Msg.def("fish-legend", "<gold>🎣 <white><player></white> впіймав легендарну рибу: <white><fish></white> <gold>(<weight> кг)</gold>!");
        Msg.def("fish-tool", "<gray>🎣 На гачку щось важке… Це старий інструмент!");
        Msg.def("note-read", "<gray>📜 У записці нерозбірливо написано: <white>«<hint>»</white>");
        Msg.def("note-empty", "<gray>📜 Записка розмокла — нічого не розібрати.");
        Msg.def("trap-placed", "<green>Риболовну пастку встановлено. <gray>Вона ловить рибу, якщо поруч щонайменше 2 блоки води.");
        Msg.def("records-header", "<gold>🏆 Рекорди риболовлі");
        Msg.def("records-empty", "<gray>Рекордів ще немає. Час рибалити!");

        CustomItems.register(NOTE_ID, () -> CustomItems.build(Material.IRON_NUGGET, NOTE_ID, "<yellow>Записка в пляшці",
                "glass_bottle", 16, List.of("<gray>Хтось кинув її в море…", "", "<dark_gray>ПКМ — прочитати")));
        CustomItems.register(TRAP_ID, () -> CustomItems.build(Material.BARREL, TRAP_ID, "<aqua>Риболовна пастка",
                null, 0, List.of("<gray>Постав у воду (поруч ≥ 2 блоки води).", "<gray>Час від часу сама ловить рибу.")));
        CustomItems.placeable(TRAP_ID);

        trapRecipe = key("fishing_trap_recipe");
        ShapelessRecipe r = new ShapelessRecipe(trapRecipe, CustomItems.create(TRAP_ID));
        r.addIngredient(Material.BARREL);
        r.addIngredient(Material.FISHING_ROD);
        r.addIngredient(2, Material.STRING);
        plugin.getServer().addRecipe(r);
        for (Player p : plugin.getServer().getOnlinePlayers()) p.discoverRecipe(trapRecipe);

        traps.clear();
        traps.addAll(data("fishing").get().getStringList("traps"));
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
        barrel.update();
        traps.add(locKey(e.getBlockPlaced()));
        Msg.send(e.getPlayer(), "trap-placed");
    }

    /** Зламана пастка повертається пасткою (вміст випадає як у звичайної бочки). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent e) {
        if (!(e.getBlockState() instanceof Barrel barrel) || !barrel.getPersistentDataContainer().has(trapKey)) return;
        traps.remove(locKey(e.getBlock()));
        for (Item it : e.getItems()) {
            if (it.getItemStack().getType() == Material.BARREL && !CustomItems.isCustom(it.getItemStack())) {
                ItemStack trap = CustomItems.create(TRAP_ID);
                trap.setAmount(it.getItemStack().getAmount());
                it.setItemStack(trap);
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
            if (!(b.getState() instanceof Barrel barrel) || !barrel.getPersistentDataContainer().has(trapKey)) {
                it.remove();
                continue;
            }
            int water = 0;
            for (BlockFace face : new BlockFace[]{BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST, BlockFace.DOWN}) {
                if (b.getRelative(face).getType() == Material.WATER) water++;
            }
            if (water < 2 || r.nextDouble() > sec().getDouble("trap-catch-chance", 0.5)) continue;
            Species s = pick(waterAt(b.getLocation()), 0);
            ItemStack fish = s != null && r.nextBoolean() ? fish(s, null) : ItemStack.of(r.nextDouble() < 0.7 ? Material.COD : Material.SALMON);
            barrel.getInventory().addItem(fish); // якщо бочка повна — улов просто не поміщається
        }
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
