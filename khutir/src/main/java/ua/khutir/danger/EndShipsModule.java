package ua.khutir.danger;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.hanging.HangingPlaceEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerItemMendEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.LootGenerateEvent;
import org.bukkit.generator.structure.Structure;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.LeatherArmorMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.StructureSearchResult;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.History;
import ua.khutir.core.Module;
import ua.khutir.util.Items;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Кораблі Енду:
 *  • елітри на кораблі замкнені, а ключ — у капітана цього ж корабля: торкнешся елітр — він прокинеться;
 *  • капітан — сильний візер-скелет зі звичайними вміннями; з нього падають ключ і осколок Енду;
 *  • елітри пошкоджені: полагодити можна 4 фантомними мембранами + осколком Енду;
 *  • разом з елітрами — журнал капітана з координатами інших міст.
 */
public final class EndShipsModule extends Module {
    public static final String KEY_ID = "end:key", SHARD_ID = "end:shard", BROKEN_ID = "end:broken_elytra", JOURNAL_ID = "end:journal";
    private NamespacedKey lockKey, placedKey, captainKey, repairRecipe;
    /** Рамка з елітрами → її капітан (живий). */
    private final Map<UUID, Captain> captains = new HashMap<>();
    /** Рамка → коли капітан зможе повернутися (якщо ключ загубили). */
    private final Map<UUID, Long> returns = new HashMap<>();

    private static final class Captain {
        final WitherSkeleton mob;
        final Location home;
        final BossBar bar = BossBar.bossBar(Component.text("Капітан корабля"), 1f, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
        final Set<Player> watching = new HashSet<>();
        int alone;

        Captain(WitherSkeleton mob, Location home) {
            this.mob = mob;
            this.home = home;
        }

        void hide() {
            for (Player p : watching) p.hideBossBar(bar);
            watching.clear();
        }
    }

    public EndShipsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "end-ships"; }
    @Override public String title() { return "Кораблі Енду"; }

    @Override
    protected void onEnable() {
        lockKey = key("ship_locked");
        captainKey = key("ship_captain");
        placedKey = key("player_frame");
        Msg.def("ship-captain-wakes", "<light_purple>🔒 Елітри замкнені… <gray>За спиною брязнула шабля. Ключ — у <white>капітана</white>!");
        Msg.def("ship-captain-alive", "<light_purple>🔒 Елітри замкнені. <gray>Ключ у <white>капітана</white> — спершу здолай його.");
        Msg.def("ship-key-lost", "<light_purple>🔒 Елітри замкнені. <gray>Капітана вже здолано — пошукай його ключ. Якщо ключ загублено, капітан згодом повернеться.");
        Msg.def("ship-unlocked", "<light_purple>🔓 Замок клацнув — елітри твої!");
        Msg.def("ship-first", "<gold>🪽 <white><player></white> першим на сервері здобув елітри!");

        CustomItems.register(KEY_ID, () -> CustomItems.build(Material.IRON_NUGGET, KEY_ID, "<light_purple>Пурпуровий ключ",
                "trial_key", 1, List.of("<gray>Відмикає елітри на кораблі Енду.", "<gray>Його береже капітан корабля.")));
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
        every(10, this::captainTick);
    }

    @Override
    protected void onDisable() {
        if (repairRecipe != null) plugin.getServer().removeRecipe(repairRecipe);
        for (Captain c : captains.values()) {
            c.hide();
            c.mob.remove();
        }
        captains.clear();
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
            if (e.getHand() == EquipmentSlot.HAND) touch(e.getPlayer(), (ItemFrame) e.getRightClicked());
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
        touch(p, (ItemFrame) e.getEntity());
    }

    /** Гравець торкнувся замкнених елітр: є ключ — відмикаємо, немає — прокидається капітан. */
    private void touch(Player p, ItemFrame frame) {
        if (CustomItems.is(p.getInventory().getItemInMainHand(), KEY_ID)) {
            unlock(p, frame);
            return;
        }
        UUID id = frame.getUniqueId();
        Captain c = captains.get(id);
        if (c != null && c.mob.isValid()) {
            Msg.send(p, "ship-captain-alive");
            return;
        }
        if (returns.getOrDefault(id, 0L) > System.currentTimeMillis()) {
            Msg.send(p, "ship-key-lost");
            return;
        }
        wake(p, frame);
    }

    // ═════════ Капітан ═════════

    /** Місце на кораблі: твердий блок під ногами і 3 блоки повітря, 2–6 блоків від рамки; немає — там, де гравець. */
    private static Location deck(ItemFrame frame, Player p) {
        Block c = frame.getLocation().getBlock();
        List<Location> spots = new ArrayList<>();
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) for (int dy = -2; dy <= 1; dy++) {
            Block b = c.getRelative(dx, dy, dz);
            if (dx * dx + dz * dz < 4 || !b.getRelative(BlockFace.DOWN).isSolid()) continue;
            if (!b.getType().isAir() || !b.getRelative(0, 1, 0).getType().isAir() || !b.getRelative(0, 2, 0).getType().isAir()) continue;
            Location l = b.getLocation().add(0.5, 0, 0.5);
            if (l.distanceSquared(p.getLocation()) < 4) continue;
            // не за стіною: капітан має бачити гравця
            if (b.getWorld().rayTraceBlocks(l.clone().add(0, 2, 0), p.getEyeLocation().toVector().subtract(l.clone().add(0, 2, 0).toVector()),
                    l.clone().add(0, 2, 0).distance(p.getEyeLocation()), FluidCollisionMode.NEVER, true) != null) continue;
            spots.add(l);
        }
        return spots.isEmpty() ? p.getLocation() : spots.get(ThreadLocalRandom.current().nextInt(spots.size()));
    }

    private void wake(Player p, ItemFrame frame) {
        Location at = deck(frame, p);
        World w = at.getWorld();
        int near = 0;
        for (Player o : at.getNearbyPlayers(40)) if (o.getGameMode() != GameMode.SPECTATOR) near++;
        double hp = sec().getDouble("captain-health", 100) + Math.min(160, Math.max(0, near - 1) * sec().getDouble("captain-health-per-player", 40));
        WitherSkeleton mob = w.spawn(at, WitherSkeleton.class, m -> {
            m.setPersistent(false); // чанк вивантажився — капітан «засинає», торкнуться знову — прокинеться
            m.setRemoveWhenFarAway(false);
            m.setCanPickupItems(false);
            m.customName(Msg.item("<light_purple>Капітан корабля"));
            m.getPersistentDataContainer().set(captainKey, PersistentDataType.STRING, frame.getUniqueId().toString());
            EntityEquipment eq = m.getEquipment();
            eq.setItemInMainHand(ItemStack.of(Material.IRON_SWORD));
            eq.setHelmet(ItemStack.of(Material.GOLDEN_HELMET));
            ItemStack coat = ItemStack.of(Material.LEATHER_CHESTPLATE);
            coat.editMeta(LeatherArmorMeta.class, x -> x.setColor(Color.fromRGB(0x5B2A6E)));
            eq.setChestplate(coat);
            eq.setItemInMainHandDropChance(0);
            eq.setHelmetDropChance(0);
            eq.setChestplateDropChance(0);
        });
        set(mob, Attribute.MAX_HEALTH, hp);
        set(mob, Attribute.KNOCKBACK_RESISTANCE, 0.8); // щоб не скинули з корабля одним ударом
        set(mob, Attribute.FOLLOW_RANGE, 40);
        mob.setHealth(mob.getAttribute(Attribute.MAX_HEALTH).getValue());
        mob.setTarget(p);
        captains.put(frame.getUniqueId(), new Captain(mob, at));
        w.playSound(at, Sound.ENTITY_WITHER_SKELETON_AMBIENT, 1.5f, 0.6f);
        w.playSound(at, Sound.ITEM_ARMOR_EQUIP_CHAIN, 1.5f, 0.7f);
        w.spawnParticle(Particle.PORTAL, at.clone().add(0, 1, 0), 60, 0.4, 0.9, 0.4, 0.4);
        Msg.send(p, "ship-captain-wakes");
    }

    private static void set(LivingEntity e, Attribute a, double v) {
        AttributeInstance i = e.getAttribute(a);
        if (i != null) i.setBaseValue(v);
    }

    private void captainTick() {
        for (Iterator<Map.Entry<UUID, Captain>> it = captains.entrySet().iterator(); it.hasNext(); ) {
            Captain c = it.next().getValue();
            if (!c.mob.isValid()) {
                c.hide();
                if (!c.mob.isDead()) c.mob.remove();
                it.remove();
                continue;
            }
            // впав у порожнечу чи відбіг далеко — повертається на палубу
            Location l = c.mob.getLocation();
            if (l.getY() < c.home.getY() - 8 || l.distanceSquared(c.home) > 24 * 24) {
                c.mob.setFallDistance(0);
                c.mob.teleport(c.home);
                c.home.getWorld().spawnParticle(Particle.PORTAL, c.home.clone().add(0, 1, 0), 40, 0.4, 0.9, 0.4, 0.4);
            }
            Set<Player> now = new HashSet<>(c.home.getNearbyPlayers(32));
            for (Player p : List.copyOf(c.watching)) if (!now.contains(p)) {
                p.hideBossBar(c.bar);
                c.watching.remove(p);
            }
            for (Player p : now) if (c.watching.add(p)) p.showBossBar(c.bar);
            c.bar.progress((float) Math.clamp(c.mob.getHealth() / c.mob.getAttribute(Attribute.MAX_HEALTH).getValue(), 0, 1));
            // нікого немає хвилину — «засинає»; наступного разу бій почнеться спочатку
            c.alone = now.stream().anyMatch(p -> !p.isDead()) ? 0 : c.alone + 1;
            if (c.alone > 120) {
                c.hide();
                c.mob.remove();
                it.remove();
            }
        }
    }

    /** Капітан не гине від порожнечі: captainTick поверне його на палубу разом із ключем. */
    @EventHandler(ignoreCancelled = true)
    public void onCaptainVoid(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.VOID && e.getEntity().getPersistentDataContainer().has(captainKey)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCaptainDeath(EntityDeathEvent e) {
        String id = e.getEntity().getPersistentDataContainer().get(captainKey, PersistentDataType.STRING);
        if (id == null) return;
        UUID frame = UUID.fromString(id);
        Captain c = captains.remove(frame);
        if (c != null) c.hide();
        returns.put(frame, System.currentTimeMillis() + sec().getInt("captain-return-minutes", 10) * 60_000L);
        e.getDrops().clear();
        e.setDroppedExp(50);
        // ключ не горить і не зникає; віддаємо одразу тому, хто переміг, щоб не впав у порожнечу
        Player p = e.getEntity().getKiller();
        for (ItemStack it : List.of(CustomItems.create(KEY_ID), CustomItems.create(SHARD_ID))) {
            if (p != null) Items.give(p, it);
            else (c == null ? e.getEntity().getLocation() : c.home).getWorld().dropItem(c == null ? e.getEntity().getLocation() : c.home, it, x -> x.setUnlimitedLifetime(true));
        }
        e.getEntity().getWorld().playSound(e.getEntity(), Sound.ITEM_TRIDENT_RETURN, 1f, 0.8f);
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
        Msg.send(p, "ship-unlocked");
        returns.remove(frame.getUniqueId());
        if (History.first("elytra", "🪽", p.getName() + " першим на сервері здобув елітри")) Msg.broadcast("ship-first", "player", p.getName());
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
        sb.append("\nСвій ключ я не віддам нікому. Навіть по смерті.");
        pages.add(Component.text(sb.toString()));
        meta.pages(pages);
        book.setItemMeta(meta);
        return book;
    }
}
