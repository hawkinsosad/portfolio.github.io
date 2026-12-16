package ua.khutir.horse;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.attribute.Attribute;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.util.Items;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Уся взаємодія з кіньми: спорядження, меню, характер, смерть, шкода. */
public final class HorseListener implements Listener {
    private final KhutirPlugin plugin;
    private final HorseStats stats;
    private final HorseVisuals visuals;
    private final Map<UUID, HorseMenu> openMenus = new HashMap<>();
    private final Map<UUID, CartMenu> openCarts = new HashMap<>();
    public static final String CART_ID = "horse:cart";
    private final Set<UUID> vanillaBypass = new HashSet<>();

    public HorseListener(KhutirPlugin plugin, HorseStats stats, HorseVisuals visuals) {
        this.plugin = plugin;
        this.stats = stats;
        this.visuals = visuals;
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    private boolean on(String path) {
        return cfg().getBoolean(path, true);
    }

    /** Підготувати коня після завантаження/рестарту: атрибути й моделі. */
    public void prepare(Horse h) {
        if (HorseData.hasGear(h) || HorseData.trait(h) != null || HorseData.hoof(h) < 100) stats.refresh(h);
        visuals.track(h);
    }

    // ═════════ ПКМ по коню ═════════

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !(e.getRightClicked() instanceof Horse h)) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        Material type = hand.getType();

        // Огляд
        Material inspect = Material.matchMaterial(cfg().getString("horses.traits.inspect-item", "STICK"));
        if (inspect != null && type == inspect && !ua.khutir.core.CustomItems.isCustom(hand)) {
            e.setCancelled(true);
            HorseInfo.show(p, h, on("horses.traits.enabled"));
            return;
        }

        // Підкови
        HorseshoeType shoeType = Horseshoes.typeOf(hand);
        if (shoeType != null) {
            e.setCancelled(true);
            if (!on("horses.horseshoes.enabled")) return;
            if (!h.isTamed()) { Msg.send(p, "not-tamed"); return; }
            ItemStack old = HorseData.shoe(h);
            ItemStack put = hand.clone();
            put.setAmount(1);
            HorseData.setShoe(h, put);
            Items.consumeOne(p);
            if (old != null) {
                Items.give(p, old);
                Msg.send(p, "shoe-swapped");
            } else {
                Msg.send(p, "shoe-attached", "shoe", shoeType.title);
            }
            h.getWorld().playSound(h.getLocation(), Sound.BLOCK_ANVIL_USE, 0.6f, 1.6f);
            stats.refresh(h);
            visuals.track(h);
            return;
        }

        // Віз
        if (ua.khutir.core.CustomItems.is(hand, CART_ID)) {
            e.setCancelled(true);
            if (!cfg().getBoolean("horses.cart.enabled", true) || !canEquip(p, h)) return;
            if (HorseData.hasCart(h)) { Msg.send(p, "cart-already"); return; }
            if (HorseData.bagCount(h) > 0 || HorseData.shulker(h) != null) { Msg.send(p, "cart-conflict"); return; }
            closeMenu(h);
            HorseData.setCart(h, true);
            Items.consumeOne(p);
            Msg.send(p, "cart-attached");
            h.getWorld().playSound(h.getLocation(), Sound.BLOCK_WOOD_PLACE, 1f, 0.8f);
            stats.refresh(h);
            visuals.track(h);
            return;
        }

        // Сумки
        if (type == Material.CHEST && on("horses.saddlebags.enabled")) {
            e.setCancelled(true);
            if (!canEquip(p, h)) return;
            if (HorseData.shulker(h) != null) { Msg.send(p, "bags-shulker-conflict"); return; }
            if (HorseData.hasCart(h)) { Msg.send(p, "cart-conflict"); return; }
            closeMenu(h);
            int max = Math.max(1, Math.min(3, cfg().getInt("horses.saddlebags.max-chests", 2)));
            int n = HorseData.bagCount(h);
            if (n >= max) { Msg.send(p, "bags-full"); return; }
            HorseData.setBagCount(h, n + 1);
            HorseData.setWeight(h, rescaleWeight(HorseData.weight(h), n * 9, (n + 1) * 9));
            Items.consumeOne(p);
            Msg.send(p, "bags-attached", "count", String.valueOf(n + 1), "max", String.valueOf(max));
            h.getWorld().playSound(h.getLocation(), Sound.ENTITY_DONKEY_CHEST, 1f, 1f);
            stats.refresh(h);
            visuals.track(h);
            return;
        }

        // Шалкер
        if (HorseMenu.isShulker(hand) && on("horses.shulker.enabled")) {
            e.setCancelled(true);
            if (!canEquip(p, h)) return;
            if (HorseData.bagCount(h) > 0) { Msg.send(p, "shulker-bags-conflict"); return; }
            if (HorseData.shulker(h) != null) { Msg.send(p, "shulker-already"); return; }
            if (HorseData.hasCart(h)) { Msg.send(p, "cart-conflict"); return; }
            ItemStack put = hand.clone();
            put.setAmount(1);
            HorseData.setShulker(h, put);
            HorseData.setWeight(h, countFilled(HorseMenu.shulkerContents(put)) / 27.0);
            Items.consumeOne(p);
            Msg.send(p, "shulker-attached");
            h.getWorld().playSound(h.getLocation(), Sound.BLOCK_SHULKER_BOX_CLOSE, 1f, 1f);
            stats.refresh(h);
            visuals.track(h);
            return;
        }

        // Ліхтар
        if (Tag.ITEMS_LANTERNS.isTagged(type) && on("horses.lantern.enabled")) {
            e.setCancelled(true);
            if (!canEquip(p, h)) return;
            if (HorseData.lantern(h) != null) { Msg.send(p, "lantern-already"); return; }
            HorseData.setLantern(h, type);
            Items.consumeOne(p);
            Msg.send(p, "lantern-attached");
            h.getWorld().playSound(h.getLocation(), Sound.BLOCK_LANTERN_PLACE, 1f, 1f);
            visuals.track(h);
            return;
        }

        // Ласун: їжа лікує сильніше
        if (on("horses.traits.enabled") && h.isTamed() && HorseData.trait(h) == Trait.SWEET_TOOTH) {
            double heal = switch (type) {
                case SUGAR -> 1;
                case WHEAT -> 2;
                case APPLE -> 3;
                case GOLDEN_CARROT -> 4;
                case GOLDEN_APPLE, ENCHANTED_GOLDEN_APPLE -> 10;
                case HAY_BLOCK -> 20;
                default -> 0;
            };
            if (heal > 0) {
                double before = h.getHealth();
                double extra = heal * (cfg().getDouble("horses.traits.sweet-tooth-heal-multiplier", 2.0) - 1);
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (!h.isValid() || h.getHealth() <= before) return; // ванільне годування не спрацювало
                    double max = h.getAttribute(Attribute.MAX_HEALTH).getValue();
                    h.setHealth(Math.min(max, h.getHealth() + extra));
                    h.getWorld().spawnParticle(org.bukkit.Particle.HEART, h.getLocation().add(0, 1.6, 0), 3, 0.3, 0.2, 0.3);
                });
            }
        }
    }

    private boolean canEquip(Player p, Horse h) {
        if (!h.isTamed()) { Msg.send(p, "not-tamed"); return false; }
        if (h.getInventory().getSaddle() == null) { Msg.send(p, "need-saddle"); return false; }
        return true;
    }

    private static double rescaleWeight(double w, int oldCap, int newCap) {
        return oldCap <= 0 || newCap <= 0 ? 0 : w * oldCap / newCap;
    }

    private static int countFilled(ItemStack[] items) {
        int n = 0;
        for (ItemStack it : items) if (!Items.isEmpty(it)) n++;
        return n;
    }

    /** Клік по возу (невидима зона позаду коня) — відкрити віз. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCartClick(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        UUID owner = HorseVisuals.cartOwner(e.getRightClicked());
        if (owner == null) return;
        e.setCancelled(true);
        if (plugin.getServer().getEntity(owner) instanceof Horse h && h.isValid() && HorseData.hasCart(h)) openCart(e.getPlayer(), h);
    }

    public void openCart(Player p, Horse h) {
        CartMenu existing = openCarts.get(h.getUniqueId());
        if (existing != null && !existing.getInventory().getViewers().isEmpty()) {
            Msg.send(p, "menu-busy");
            return;
        }
        CartMenu m = new CartMenu(h);
        openCarts.put(h.getUniqueId(), m);
        p.openInventory(m.getInventory());
        p.playSound(p.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.7f, 0.9f);
    }

    public void closeCart(Horse h) {
        CartMenu m = openCarts.get(h.getUniqueId());
        if (m == null) return;
        for (HumanEntity viewer : new ArrayList<>(m.getInventory().getViewers())) viewer.closeInventory();
        CartMenu still = openCarts.remove(h.getUniqueId());
        if (still != null) still.save();
    }

    @EventHandler
    public void onCartClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof CartMenu m)) return;
        if (openCarts.get(m.horse.getUniqueId()) == m) openCarts.remove(m.horse.getUniqueId());
        m.save();
    }

    /** У віз не можна класти шалкери (щоб не перетворити коня на склад). */
    @EventHandler(priority = EventPriority.HIGH)
    public void onCartClickItem(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof CartMenu m)) return;
        Player p = (Player) e.getWhoClicked();
        if (!m.horse.isValid() || !HorseData.hasCart(m.horse)) {
            e.setCancelled(true);
            plugin.getServer().getScheduler().runTask(plugin, () -> p.closeInventory());
            return;
        }
        int raw = e.getRawSlot();
        boolean top = raw >= 0 && raw < HorseData.CART_SIZE;
        ItemStack incoming = switch (e.getAction()) {
            case HOTBAR_SWAP -> top ? (e.getHotbarButton() >= 0 ? p.getInventory().getItem(e.getHotbarButton()) : p.getInventory().getItemInOffHand()) : null;
            case SWAP_WITH_CURSOR, PLACE_ALL, PLACE_ONE, PLACE_SOME -> top ? e.getCursor() : null;
            case MOVE_TO_OTHER_INVENTORY -> top ? null : e.getCurrentItem();
            default -> null;
        };
        if (HorseMenu.isShulker(incoming)) {
            e.setCancelled(true);
            Msg.send(p, "no-shulker-inside");
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onCartDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof CartMenu)) return;
        if (!HorseMenu.isShulker(e.getOldCursor())) return;
        for (int raw : e.getRawSlots()) if (raw < HorseData.CART_SIZE) { e.setCancelled(true); return; }
    }

    // ═════════ Меню ═════════

    /** Ванільний інвентар коня (Shift+ПКМ або E верхи) замінюємо нашим меню, якщо на коні є спорядження. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onOpen(InventoryOpenEvent e) {
        if (!(e.getInventory().getHolder() instanceof Horse h) || !(e.getPlayer() instanceof Player p)) return;
        if (vanillaBypass.remove(p.getUniqueId())) return;
        if (!HorseData.hasGear(h)) return;
        e.setCancelled(true);
        plugin.getServer().getScheduler().runTask(plugin, () -> openMenu(p, h));
    }

    private void openMenu(Player p, Horse h) {
        if (!h.isValid() || !p.isOnline()) return;
        HorseMenu existing = openMenus.get(h.getUniqueId());
        if (existing != null && !existing.getInventory().getViewers().isEmpty()) {
            Msg.send(p, "menu-busy");
            return;
        }
        HorseMenu m = new HorseMenu(h);
        openMenus.put(h.getUniqueId(), m);
        p.openInventory(m.getInventory());
    }

    /** Закрити меню коня (зберігши вміст), напр. перед смертю коня чи зміною сумок. */
    public void closeMenu(Horse h) {
        HorseMenu m = openMenus.get(h.getUniqueId());
        if (m == null) return;
        for (HumanEntity viewer : new ArrayList<>(m.getInventory().getViewers())) viewer.closeInventory();
        HorseMenu still = openMenus.remove(h.getUniqueId());
        if (still != null) still.save();
    }

    public void closeAllMenus() {
        for (HorseMenu m : new ArrayList<>(openMenus.values())) closeMenu(m.horse);
        for (CartMenu m : new ArrayList<>(openCarts.values())) closeCart(m.horse);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder() instanceof HorseMenu m)) return;
        if (openMenus.get(m.horse.getUniqueId()) == m) openMenus.remove(m.horse.getUniqueId());
        m.save();
        if (m.horse.isValid()) stats.refresh(m.horse);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof HorseMenu m)) return;
        Player p = (Player) e.getWhoClicked();
        if (!m.horse.isValid()) {
            e.setCancelled(true);
            plugin.getServer().getScheduler().runTask(plugin, () -> p.closeInventory());
            return;
        }
        InventoryAction a = e.getAction();
        if (a == InventoryAction.COLLECT_TO_CURSOR) {
            e.setCancelled(true);
            return;
        }
        int raw = e.getRawSlot();
        if (raw < 0) return;
        if (raw < HorseMenu.SIZE) {
            if (raw < HorseMenu.STORAGE_START) {
                e.setCancelled(true);
                button(p, m, raw, e.getClick());
                return;
            }
            if (!m.isStorageSlot(raw)) {
                e.setCancelled(true);
                return;
            }
            ItemStack incoming = switch (a) {
                case HOTBAR_SWAP -> e.getHotbarButton() >= 0
                        ? p.getInventory().getItem(e.getHotbarButton()) : p.getInventory().getItemInOffHand();
                case SWAP_WITH_CURSOR, PLACE_ALL, PLACE_ONE, PLACE_SOME -> e.getCursor();
                default -> null;
            };
            if (HorseMenu.isShulker(incoming)) {
                e.setCancelled(true);
                Msg.send(p, "no-shulker-inside");
            }
            return;
        }
        // Нижній інвентар: Shift+клік переносимо вручну, лише у вільні слоти сховища
        if (a == InventoryAction.MOVE_TO_OTHER_INVENTORY) {
            e.setCancelled(true);
            ItemStack cur = e.getCurrentItem();
            if (Items.isEmpty(cur)) return;
            if (HorseMenu.isShulker(cur)) {
                Msg.send(p, "no-shulker-inside");
                return;
            }
            int left = insert(m, cur.clone());
            if (left <= 0) e.setCurrentItem(null);
            else {
                cur.setAmount(left);
                e.setCurrentItem(cur);
            }
        }
    }

    private int insert(HorseMenu m, ItemStack item) {
        var inv = m.getInventory();
        int left = item.getAmount();
        for (int pass = 0; pass < 2 && left > 0; pass++) {
            for (int i = HorseMenu.STORAGE_START; i < HorseMenu.STORAGE_START + m.capacity && left > 0; i++) {
                ItemStack slot = inv.getItem(i);
                if (pass == 0 && !Items.isEmpty(slot) && slot.isSimilar(item)) {
                    int move = Math.min(left, slot.getMaxStackSize() - slot.getAmount());
                    if (move > 0) {
                        slot.setAmount(slot.getAmount() + move);
                        left -= move;
                    }
                } else if (pass == 1 && Items.isEmpty(slot)) {
                    int move = Math.min(left, item.getMaxStackSize());
                    ItemStack put = item.clone();
                    put.setAmount(move);
                    inv.setItem(i, put);
                    left -= move;
                }
            }
        }
        return left;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof HorseMenu m)) return;
        boolean shulker = HorseMenu.isShulker(e.getOldCursor());
        for (int raw : e.getRawSlots()) {
            if (raw < HorseMenu.SIZE && (!m.isStorageSlot(raw) || shulker)) {
                e.setCancelled(true);
                return;
            }
        }
    }

    private void button(Player p, HorseMenu m, int slot, ClickType click) {
        Horse h = m.horse;
        switch (slot) {
            case HorseMenu.SLOT_SADDLE -> {
                vanillaBypass.add(p.getUniqueId());
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (h.isValid()) p.openInventory(h.getInventory());
                    else vanillaBypass.remove(p.getUniqueId());
                });
            }
            case HorseMenu.SLOT_SHOE -> {
                ItemStack shoe = HorseData.shoe(h);
                if (shoe == null) return;
                HorseData.setShoe(h, null);
                Items.give(p, shoe);
                Msg.send(p, "shoe-removed");
                stats.refresh(h);
                visuals.track(h);
                m.drawButtons();
            }
            case HorseMenu.SLOT_LANTERN -> {
                Material l = HorseData.lantern(h);
                if (l == null) return;
                HorseData.setLantern(h, null);
                Items.give(p, ItemStack.of(l));
                Msg.send(p, "lantern-removed");
                visuals.track(h);
                m.drawButtons();
            }
            case HorseMenu.SLOT_STORAGE -> {
                if (HorseData.hasCart(h)) {
                    if (!click.isRightClick()) {
                        plugin.getServer().getScheduler().runTask(plugin, () -> { if (h.isValid()) openCart(p, h); });
                        return;
                    }
                    closeCart(h);
                    if (!new CartMenu(h).isEmpty()) {
                        Msg.send(p, "cart-not-empty");
                        return;
                    }
                    HorseData.setCart(h, false);
                    Items.give(p, ua.khutir.core.CustomItems.create(CART_ID));
                    Msg.send(p, "cart-removed");
                    stats.refresh(h);
                    visuals.track(h);
                    m.drawButtons();
                    return;
                }
                if (m.capacity <= 0) return;
                if (m.shulkerMode) {
                    m.save();
                    ItemStack sh = HorseData.shulker(h);
                    if (sh == null) return;
                    m.clearStorage();
                    HorseData.setShulker(h, null);
                    HorseData.setWeight(h, 0);
                    Items.give(p, sh);
                    Msg.send(p, "shulker-removed");
                } else {
                    if (!m.storageEmpty()) {
                        Msg.send(p, "bags-not-empty");
                        return;
                    }
                    int n = HorseData.bagCount(h);
                    HorseData.setBagCount(h, 0);
                    HorseData.setBagItems(h, new ItemStack[0]);
                    HorseData.setWeight(h, 0);
                    Items.give(p, ItemStack.of(Material.CHEST, n));
                    Msg.send(p, "bags-removed");
                }
                stats.refresh(h);
                visuals.track(h);
                plugin.getServer().getScheduler().runTask(plugin, () -> p.closeInventory());
            }
            default -> {}
        }
    }

    // ═════════ Смерть, шкода ═════════

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof Horse h)) return;
        closeMenu(h);
        closeCart(h);
        List<ItemStack> drops = e.getDrops();
        if (HorseData.hasCart(h)) {
            for (ItemStack it : HorseData.cartItems(h)) if (!Items.isEmpty(it)) drops.add(it);
            ItemStack cart = ua.khutir.core.CustomItems.create(CART_ID);
            if (cart != null) drops.add(cart);
            HorseData.setCart(h, false);
        }
        int bags = HorseData.bagCount(h);
        if (bags > 0) {
            for (ItemStack it : HorseData.bagItems(h, bags * 9)) if (!Items.isEmpty(it)) drops.add(it);
            drops.add(ItemStack.of(Material.CHEST, bags));
        }
        ItemStack sh = HorseData.shulker(h);
        if (sh != null) drops.add(sh);
        ItemStack shoe = HorseData.shoe(h);
        if (shoe != null) drops.add(shoe);
        Material l = HorseData.lantern(h);
        if (l != null) drops.add(ItemStack.of(l));
        HorseData.setBagCount(h, 0);
        HorseData.setBagItems(h, new ItemStack[0]);
        HorseData.setShulker(h, null);
        HorseData.setShoe(h, null);
        HorseData.setLantern(h, null);
        visuals.cleanup(h.getUniqueId());
        stats.forget(h);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Horse h) || !h.isTamed()) return;

        // Незеритові підкови: вогонь не шкодить, лава — менше
        if (on("horses.horseshoes.enabled") && Horseshoes.typeOf(HorseData.shoe(h)) == HorseshoeType.NETHERITE) {
            switch (e.getCause()) {
                case FIRE, FIRE_TICK, HOT_FLOOR, CAMPFIRE -> {
                    e.setCancelled(true);
                    h.setFireTicks(0);
                    return;
                }
                case LAVA -> e.setDamage(e.getDamage()
                        * (1 - cfg().getDouble("horses.horseshoes.netherite.lava-damage-reduction", 0.5)));
                default -> {}
            }
        }

        if (!on("horses.traits.enabled")) return;
        Trait t = HorseData.trait(h);
        if (t == Trait.BRAVE && e instanceof EntityDamageByEntityEvent be && fromMonster(be.getDamager())) {
            e.setDamage(e.getDamage() * (1 - cfg().getDouble("horses.traits.brave-damage-reduction", 0.2)));
        }
        if (t == Trait.STUBBORN && e.getDamage() > 0 && !h.getPassengers().isEmpty()
                && ThreadLocalRandom.current().nextDouble() < cfg().getDouble("horses.traits.stubborn-throw-chance", 0.25)) {
            List<Entity> riders = new ArrayList<>(h.getPassengers());
            h.eject();
            h.setRearing(true);
            h.getWorld().playSound(h.getLocation(), Sound.ENTITY_HORSE_ANGRY, 1f, 1f);
            for (Entity r : riders) if (r instanceof Player rp) Msg.send(rp, "thrown", "name", HorseInfo.name(h));
        }
    }

    private static boolean fromMonster(Entity damager) {
        if (damager instanceof Monster) return true;
        return damager instanceof Projectile pr && pr.getShooter() instanceof Monster;
    }

    // ═════════ Приручення, розведення ═════════

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTame(EntityTameEvent e) {
        if (!(e.getEntity() instanceof Horse h) || !on("horses.traits.enabled")) return;
        Trait t = HorseData.trait(h);
        if (t == null) {
            t = Trait.random();
            HorseData.setTrait(h, t);
        }
        if (h.customName() == null && on("horses.traits.auto-name")) {
            List<String> names = cfg().getStringList("horses.traits.names");
            if (!names.isEmpty()) h.customName(Component.text(names.get(ThreadLocalRandom.current().nextInt(names.size()))));
        }
        stats.refresh(h);
        if (e.getOwner() instanceof Player p) Msg.send(p, "tamed", "name", HorseInfo.name(h), "trait", t.title);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent e) {
        if (!(e.getEntity() instanceof Horse child) || !on("horses.traits.enabled")) return;
        Trait mother = e.getMother() instanceof Horse m ? HorseData.trait(m) : null;
        Trait father = e.getFather() instanceof Horse f ? HorseData.trait(f) : null;
        HorseData.setTrait(child, Trait.inherit(mother, father));
        stats.refresh(child);
    }

    // ═════════ Завантаження / вивантаження чанків ═════════

    @EventHandler
    public void onLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) {
            if (HorseVisuals.isOurDisplay(en)) en.remove();
            else if (en instanceof Horse h) prepare(h);
        }
    }

    @EventHandler
    public void onUnload(EntitiesUnloadEvent e) {
        for (Entity en : e.getEntities()) {
            if (en instanceof Horse h) {
                closeMenu(h);
                closeCart(h);
                visuals.cleanup(h.getUniqueId());
                stats.forget(h);
            } else if (HorseVisuals.isOurDisplay(en)) {
                en.remove();
            }
        }
    }

}
