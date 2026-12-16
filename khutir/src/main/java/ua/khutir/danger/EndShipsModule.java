package ua.khutir.danger;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerItemMendEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.generator.structure.Structure;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.StructureSearchResult;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.History;
import ua.khutir.core.Module;
import ua.khutir.util.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Кораблі Енду:
 *  • елітри на кораблі замкнені — потрібен пурпуровий ключ, знайдений в ІНШОМУ місті Енду;
 *  • відкриваєш — шалкери на кораблі піднімають тривогу;
 *  • елітри пошкоджені: полагодити можна 4 фантомними мембранами + осколком Енду (з міст);
 *  • разом з елітрами — журнал капітана з координатами інших міст.
 */
public final class EndShipsModule extends Module {
    public static final String KEY_ID = "end:key", SHARD_ID = "end:shard", BROKEN_ID = "end:broken_elytra", JOURNAL_ID = "end:journal";
    private NamespacedKey lockKey, originKey, placedKey, repairRecipe;

    public EndShipsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "end-ships"; }
    @Override public String title() { return "Кораблі Енду"; }

    @Override
    protected void onEnable() {
        lockKey = key("ship_locked");
        originKey = key("key_origin");
        placedKey = key("player_frame");
        Msg.def("ship-locked", "<light_purple>🔒 Елітри замкнені. <gray>Потрібен пурпуровий ключ з <white>іншого</white> міста Енду.");
        Msg.def("ship-same-city", "<gray>🔑 Цей ключ — з цього ж міста. Він не підходить: пошукай ключ в іншому місті.");
        Msg.def("ship-opened", "<light_purple>🔓 Замок клацнув… <red>Шалкери підняли тривогу!");
        Msg.def("ship-first", "<gold>🪽 <white><player></white> першим на сервері здобув елітри!");

        CustomItems.register(KEY_ID, () -> CustomItems.build(Material.IRON_NUGGET, KEY_ID, "<light_purple>Пурпуровий ключ",
                "trial_key", 1, List.of("<gray>Відмикає елітри на кораблі Енду", "<gray>з <white>іншого</white> міста.")));
        CustomItems.register(SHARD_ID, () -> CustomItems.build(Material.IRON_NUGGET, SHARD_ID, "<light_purple>Осколок Енду",
                "popped_chorus_fruit", 16, List.of("<gray>Потрібен, щоб полагодити елітри.")));
        CustomItems.register(BROKEN_ID, this::brokenElytra);
        CustomItems.noAnvil(BROKEN_ID);

        repairRecipe = key("repair_elytra");
        ItemStack fixed = ItemStack.of(Material.ELYTRA);
        ItemMeta fm = fixed.getItemMeta();
        fm.lore(List.of(Msg.item("<dark_gray>Відновлені елітри")));
        fixed.setItemMeta(fm);
        ShapelessRecipe r = new ShapelessRecipe(repairRecipe, fixed);
        r.addIngredient(new org.bukkit.inventory.RecipeChoice.ExactChoice(brokenElytra()));
        r.addIngredient(4, Material.PHANTOM_MEMBRANE);
        r.addIngredient(new org.bukkit.inventory.RecipeChoice.ExactChoice(CustomItems.create(SHARD_ID)));
        r.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.EQUIPMENT);
        plugin.getServer().addRecipe(r);
        CustomItems.allowCraft(repairRecipe, CustomItems.requires(BROKEN_ID, SHARD_ID));
        for (Player p : plugin.getServer().getOnlinePlayers()) p.discoverRecipe(repairRecipe);

        for (World w : plugin.getServer().getWorlds()) if (w.getEnvironment() == World.Environment.THE_END)
            for (ItemFrame f : w.getEntitiesByClass(ItemFrame.class)) lockIfShip(f);
    }

    @Override
    protected void onDisable() {
        if (repairRecipe != null) plugin.getServer().removeRecipe(repairRecipe);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (repairRecipe != null) e.getPlayer().discoverRecipe(repairRecipe);
    }

    /** Порвані елітри не лагодяться «Лагодженням» — лише рецептом з осколком. */
    @EventHandler(ignoreCancelled = true)
    public void onMend(PlayerItemMendEvent e) {
        if (CustomItems.is(e.getItem(), BROKEN_ID)) e.setCancelled(true);
    }

    private ItemStack brokenElytra() {
        ItemStack it = CustomItems.build(Material.ELYTRA, BROKEN_ID, "<gray>Пошкоджені елітри", null, 0, List.of(
                "<red>Порвані — літати не можна.", "<gray>Полагодь: 4 фантомні мембрани + осколок Енду", "<gray>(на верстаку)."));
        ItemMeta m = it.getItemMeta();
        if (m instanceof Damageable d) d.setDamage(Material.ELYTRA.getMaxDurability() - 1);
        it.setItemMeta(m);
        return it;
    }

    // ═════════ Лут міст ═════════

    @EventHandler(ignoreCancelled = true)
    public void onLoot(LootGenerateEvent e) {
        if (!e.getLootTable().getKey().getKey().equals("chests/end_city_treasure")) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        Location at = e.getLootContext().getLocation();
        if (r.nextDouble() < sec().getDouble("key-chance", 0.35)) {
            ItemStack key = CustomItems.create(KEY_ID);
            ItemMeta m = key.getItemMeta();
            m.getPersistentDataContainer().set(originKey, PersistentDataType.STRING, at.getBlockX() + ";" + at.getBlockZ());
            key.setItemMeta(m);
            e.getLoot().add(key);
        }
        if (r.nextDouble() < sec().getDouble("shard-chance", 0.25)) e.getLoot().add(CustomItems.create(SHARD_ID));
    }

    // ═════════ Замок на елітрах ═════════

    private void lockIfShip(ItemFrame f) {
        if (f.getWorld().getEnvironment() != World.Environment.THE_END) return;
        if (f.getItem().getType() != Material.ELYTRA || CustomItems.isCustom(f.getItem())) return;
        if (f.getPersistentDataContainer().has(lockKey) || f.getPersistentDataContainer().has(placedKey)) return;
        f.getPersistentDataContainer().set(lockKey, PersistentDataType.BYTE, (byte) 1);
    }

    private boolean locked(Entity e) {
        return e instanceof ItemFrame f && f.getPersistentDataContainer().getOrDefault(lockKey, PersistentDataType.BYTE, (byte) 0) == 1;
    }

    @EventHandler
    public void onLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) if (en instanceof ItemFrame f) lockIfShip(f);
    }

    /** Рамки, які поставили гравці, ніколи не замикаються. */
    @EventHandler(ignoreCancelled = true)
    public void onPlace(HangingPlaceEvent e) {
        if (e.getEntity() instanceof ItemFrame f) f.getPersistentDataContainer().set(placedKey, PersistentDataType.BYTE, (byte) 1);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRotate(PlayerInteractEntityEvent e) {
        if (locked(e.getRightClicked())) {
            e.setCancelled(true);
            Msg.send(e.getPlayer(), "ship-locked");
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreakFrame(HangingBreakEvent e) {
        if (locked(e.getEntity())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onHitFrame(EntityDamageEvent e) {
        if (!locked(e.getEntity())) return;
        e.setCancelled(true);
        if (!(e instanceof EntityDamageByEntityEvent be) || !(be.getDamager() instanceof Player p)) return;
        ItemFrame frame = (ItemFrame) e.getEntity();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!CustomItems.is(hand, KEY_ID)) {
            Msg.send(p, "ship-locked");
            return;
        }
        String origin = hand.getItemMeta().getPersistentDataContainer().get(originKey, PersistentDataType.STRING);
        if (origin != null) {
            String[] f = origin.split(";");
            double dx = Double.parseDouble(f[0]) - frame.getLocation().getX(), dz = Double.parseDouble(f[1]) - frame.getLocation().getZ();
            if (dx * dx + dz * dz < Math.pow(sec().getInt("same-city-radius", 250), 2)) {
                Msg.send(p, "ship-same-city");
                return;
            }
        }
        unlock(p, frame);
    }

    private void unlock(Player p, ItemFrame frame) {
        Items.consumeOne(p);
        frame.getPersistentDataContainer().remove(lockKey);
        frame.setItem(null);
        Location at = frame.getLocation();
        World w = at.getWorld();
        w.dropItemNaturally(at, CustomItems.create(BROKEN_ID));
        w.dropItemNaturally(at, journal(at));
        w.playSound(at, Sound.BLOCK_IRON_DOOR_OPEN, 1f, 0.7f);
        Msg.send(p, "ship-opened");
        if (History.first("elytra", "🪽", p.getName() + " першим на сервері здобув елітри")) Msg.broadcast("ship-first", "player", p.getName());
        // Тривога: шалкери світяться і цілять у гравця, на палубі з'являються ще двоє
        for (Entity en : w.getNearbyEntities(at, 40, 30, 40, x -> x instanceof Shulker)) {
            Shulker s = (Shulker) en;
            s.setGlowing(true);
            s.setTarget(p);
        }
        for (int i = 0; i < sec().getInt("alarm-extra-shulkers", 2); i++) {
            Location l = at.clone().add(ThreadLocalRandom.current().nextInt(-3, 4), 0, ThreadLocalRandom.current().nextInt(-3, 4));
            if (!l.getBlock().isPassable()) l = at.clone();
            Shulker s = w.spawn(l, Shulker.class);
            s.setTarget(p);
        }
    }

    private ItemStack journal(Location ship) {
        ItemStack book = CustomItems.build(Material.WRITTEN_BOOK, JOURNAL_ID, "<gold>Журнал капітана", null, 0, null);
        BookMeta meta = (BookMeta) book.getItemMeta();
        meta.author(Component.text("Капітан"));
        meta.title(Component.text("Журнал капітана"));
        List<Component> pages = new ArrayList<>();
        StringBuilder sb = new StringBuilder("Журнал капітана\n\nМи бачили інші міста серед порожнечі:\n\n");
        ThreadLocalRandom r = ThreadLocalRandom.current();
        int found = 0;
        for (int i = 0; i < 4 && found < 2; i++) {
            double a = r.nextDouble(Math.PI * 2), d = r.nextDouble(500, 900);
            Location probe = ship.clone().add(Math.cos(a) * d, 0, Math.sin(a) * d);
            StructureSearchResult res = ship.getWorld().locateNearestStructure(probe, Structure.END_CITY, 12, false);
            if (res == null) continue;
            Location c = res.getLocation();
            if (c.distanceSquared(ship) < 300 * 300) continue;
            sb.append("• X ").append(c.getBlockX()).append(", Z ").append(c.getBlockZ()).append("\n");
            found++;
        }
        if (found == 0) sb.append("…сторінки обгоріли.\n");
        sb.append("\nЛише чужий ключ відмикає наші скарби.");
        pages.add(Component.text(sb.toString()));
        meta.pages(pages);
        book.setItemMeta(meta);
        return book;
    }
}
