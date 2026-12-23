package ua.khutir.animals;

import com.destroystokyo.paper.entity.Pathfinder;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.EntityEffect;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryInteractEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.NotNull;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Furniture;
import ua.khutir.core.Module;
import ua.khutir.util.Items;

import java.util.*;

/**
 * Годівниця: низьке корито з кормом. Тварини поруч самі підходять, опускають голову і їдять — дорослі входять
 * у «режим любові» парами, малеча швидше росте. Корм — той самий, яким тварину годують руками.
 * Це меблі: модель + Interaction, а всередині невидимий BARRIER, щоб худоба не ходила крізь корито.
 * Вміст зберігається в самій сутності Interaction.
 */
public class TroughModule extends Module {
    public static final String ID = "farm:trough", KIND = "trough";
    private static final int SIZE = 27;
    private NamespacedKey itemsKey, recipeKey, oldKey, oldDisplayKey;
    /** Відкриті/використані сховища: id сутності → інвентар. */
    private final Map<UUID, Store> stores = new HashMap<>();
    /** Годівниця → тік, коли з неї знову можна їсти. */
    private final Map<UUID, Integer> nextMeal = new HashMap<>();
    private final Set<UUID> eating = new HashSet<>();

    private static final class Store implements InventoryHolder {
        final Interaction box;
        Inventory inv;

        Store(Interaction box) {
            this.box = box;
        }

        @Override
        public @NotNull Inventory getInventory() {
            return inv;
        }
    }

    public TroughModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "trough"; }
    @Override public String title() { return "Годівниця"; }

    @Override
    protected void onEnable() {
        itemsKey = key("trough_items");
        oldKey = key("trough");
        oldDisplayKey = key("trough_display");
        Msg.def("trough-placed", "<green>Годівницю поставлено. <gray>Поклади всередину корм — тварини поруч їстимуть самі.");

        CustomItems.register(ID, () -> CustomItems.build(Material.IRON_NUGGET, ID, "<gold>Годівниця", "barrel", 64, List.of(
                "<gray>Поклади всередину корм (пшеницю, моркву, насіння…).",
                "<gray>Тварини поруч їдять самі: дорослі розмножуються,",
                "<gray>малеча швидше росте.",
                "",
                "<dark_gray>ЛКМ — забрати")));
        CustomItems.placeable(ID); // годівниці зі старих версій — предмет-бочка, їх ставимо самі в onPlace

        recipeKey = key("trough_recipe");
        ShapedRecipe r = new ShapedRecipe(recipeKey, CustomItems.create(ID));
        r.shape("P P", "PHP", "PPP");
        r.setIngredient('P', new RecipeChoice.MaterialChoice(Tag.PLANKS));
        r.setIngredient('H', Material.HAY_BLOCK);
        r.setCategory(CraftingBookCategory.MISC);
        plugin.getServer().addRecipe(r);
        for (Player p : plugin.getServer().getOnlinePlayers()) p.discoverRecipe(recipeKey);
        every(40, this::tick);
    }

    @Override
    protected void onDisable() {
        if (recipeKey != null) plugin.getServer().removeRecipe(recipeKey);
        for (Store s : stores.values()) {
            store(s);
            for (HumanEntity h : List.copyOf(s.inv.getViewers())) h.closeInventory();
        }
        stores.clear();
        eating.clear();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (recipeKey != null) e.getPlayer().discoverRecipe(recipeKey);
    }

    // ═════════ Ставимо / забираємо ═════════

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || !CustomItems.is(e.getItem(), ID)) return;
        Location at = e.getHand() == EquipmentSlot.HAND ? Furniture.spot(e, 0.7, 1) : null;
        e.setUseItemInHand(Event.Result.DENY); // стара годівниця-бочка не повинна стати звичайним блоком
        if (at == null || !free(at)) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        place(at, Math.round(Furniture.facing(p) / 90f) * 90f % 360f);
        Items.consumeOne(p);
        p.swingMainHand();
        Msg.send(p, "trough-placed");
    }

    /** Корито займає цілий блок: рівна підлога, без води, і щоб нікого не замурувати всередині. */
    private static boolean free(Location at) {
        Block b = at.getBlock();
        return at.getY() == b.getY() && (b.getType().isAir() || b.isReplaceable()) && !b.isLiquid()
                && at.getWorld().getNearbyEntities(BoundingBox.of(b).expand(-0.02), x -> x instanceof LivingEntity).isEmpty();
    }

    private Interaction place(Location at, float yaw) {
        at.getBlock().setType(Material.BARRIER);
        Interaction box = Furniture.spawnBox(at, 1.01f, 1.005f, KIND, "");
        ItemDisplay d = Furniture.spawnModel(box, at, "trough_empty", yaw, "trough");
        light(at.getBlock(), d);
        at.getWorld().playSound(at, Sound.BLOCK_WOOD_PLACE, 1f, 0.8f);
        return box;
    }

    /** Модель стоїть у BARRIER, тож світло беремо з сусідніх блоків. */
    private static void light(Block b, ItemDisplay d) {
        int bl = 0, sl = 0;
        for (BlockFace f : new BlockFace[]{BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            Block n = b.getRelative(f);
            bl = Math.max(bl, n.getLightFromBlocks());
            sl = Math.max(sl, n.getLightFromSky());
        }
        d.setBrightness(new Display.Brightness(bl, sl));
    }

    private static Interaction at(Block b) {
        if (b == null || b.getType() != Material.BARRIER) return null;
        for (Entity e : b.getWorld().getNearbyEntities(b.getLocation().add(0.5, 0.2, 0.5), 0.2, 0.3, 0.2))
            if (KIND.equals(Furniture.kind(e))) return (Interaction) e;
        return null;
    }

    // подія приходить уже скасованою (Interaction не можна «вдарити») — тому без ignoreCancelled
    @EventHandler(priority = EventPriority.HIGH)
    public void onHit(PrePlayerAttackEntityEvent e) {
        if (!KIND.equals(Furniture.kind(e.getAttacked()))) return;
        e.setCancelled(true);
        breakTrough((Interaction) e.getAttacked(), e.getPlayer());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onUse(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !KIND.equals(Furniture.kind(e.getRightClicked()))) return;
        e.setCancelled(true);
        open(e.getPlayer(), (Interaction) e.getRightClicked());
    }

    /** Те саме, якщо клік влучив у невидимий блок, а не в сутність. */
    @EventHandler(priority = EventPriority.NORMAL)
    public void onBlock(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.useInteractedBlock() == Event.Result.DENY) return;
        Interaction box = at(e.getClickedBlock());
        if (box == null) return;
        if (e.getAction() == Action.LEFT_CLICK_BLOCK) {
            e.setCancelled(true);
            breakTrough(box, e.getPlayer());
        } else if (e.getAction() == Action.RIGHT_CLICK_BLOCK && !e.getPlayer().isSneaking()) {
            e.setCancelled(true);
            open(e.getPlayer(), box);
        }
    }

    private void breakTrough(Interaction box, Player p) {
        Location at = box.getLocation();
        Store s = store(box);
        stores.remove(box.getUniqueId());
        nextMeal.remove(box.getUniqueId());
        for (HumanEntity h : List.copyOf(s.inv.getViewers())) h.closeInventory();
        ItemStack[] items = s.inv.getContents();
        s.inv.clear();
        if (at.getBlock().getType() == Material.BARRIER) at.getBlock().setType(Material.AIR);
        Furniture.remove(box);
        at.getWorld().playSound(at, Sound.BLOCK_WOOD_BREAK, 1f, 0.8f);
        Location drop = at.clone().add(0, 0.4, 0);
        for (ItemStack it : items) if (!Items.isEmpty(it)) at.getWorld().dropItemNaturally(drop, it);
        if (p == null) at.getWorld().dropItemNaturally(drop, CustomItems.create(ID));
        else if (p.getGameMode() != GameMode.CREATIVE) Items.give(p, CustomItems.create(ID));
    }

    // ═════════ Вміст ═════════

    private Store store(Interaction box) {
        Store s = stores.get(box.getUniqueId());
        if (s != null && s.box.isValid()) return s;
        s = new Store(box);
        s.inv = Bukkit.createInventory(s, SIZE, Msg.item("<dark_gray>Годівниця"));
        byte[] raw = box.getPersistentDataContainer().get(itemsKey, PersistentDataType.BYTE_ARRAY);
        if (raw != null) s.inv.setContents(ItemStack.deserializeItemsFromBytes(raw));
        stores.put(box.getUniqueId(), s);
        return s;
    }

    private void store(Store s) {
        s.box.getPersistentDataContainer().set(itemsKey, PersistentDataType.BYTE_ARRAY, ItemStack.serializeItemsAsBytes(s.inv.getContents()));
    }

    private void open(Player p, Interaction box) {
        p.getWorld().playSound(box.getLocation(), Sound.BLOCK_BARREL_OPEN, 0.6f, 1.1f);
        p.openInventory(store(box).inv);
    }

    private void changed(InventoryInteractEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Store s)) return;
        if (!s.box.isValid() || stores.get(s.box.getUniqueId()) != s) { // годівниці вже немає або чанк вивантажено
            e.setCancelled(true);
            later(1, () -> e.getWhoClicked().closeInventory());
            return;
        }
        later(1, () -> {
            if (stores.get(s.box.getUniqueId()) != s) return;
            store(s);
            look(s);
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent e) {
        changed(e);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent e) {
        changed(e);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Store s) || stores.get(s.box.getUniqueId()) != s) return;
        store(s);
        look(s);
    }

    private static void look(Store s) {
        Furniture.setModel(s.box, "trough", s.inv.isEmpty() ? "trough_empty" : "trough_full");
    }

    /** Воронка зверху чи збоку, спрямована в корито, підсипає корм. */
    private static boolean hoppers(Block b, Inventory inv) {
        boolean moved = false;
        for (BlockFace f : new BlockFace[]{BlockFace.UP, BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST}) {
            Block n = b.getRelative(f);
            if (!(n.getBlockData() instanceof org.bukkit.block.data.type.Hopper data) || !data.isEnabled()
                    || data.getFacing() != f.getOppositeFace()) continue;
            Inventory from = ((org.bukkit.block.Hopper) n.getState(false)).getInventory();
            int left = 5; // стільки ж, скільки звичайна воронка за 2 с
            for (int i = 0; i < from.getSize() && left > 0; i++) {
                ItemStack it = from.getItem(i);
                if (Items.isEmpty(it)) continue;
                int n1 = Math.min(left, it.getAmount());
                ItemStack part = it.clone();
                part.setAmount(n1);
                int back = inv.addItem(part).values().stream().mapToInt(ItemStack::getAmount).sum();
                if (back == n1) continue;
                it.setAmount(it.getAmount() - (n1 - back));
                from.setItem(i, it.getAmount() <= 0 ? null : it);
                left -= n1 - back;
                moved = true;
            }
        }
        return moved;
    }

    // ═════════ Годівниці-бочки зі старих версій ═════════

    private void convertOld() {
        List<String> old = data("trough").get().getStringList("troughs");
        if (old.isEmpty()) return;
        List<String> left = new ArrayList<>();
        for (String k : old) {
            String[] f = k.split(";");
            World w = plugin.getServer().getWorld(f[0]);
            int x = Integer.parseInt(f[1]), y = Integer.parseInt(f[2]), z = Integer.parseInt(f[3]);
            if (w == null || !w.isChunkLoaded(x >> 4, z >> 4) || !w.getChunkAt(x >> 4, z >> 4).isEntitiesLoaded()) {
                left.add(k);
                continue;
            }
            Block b = w.getBlockAt(x, y, z);
            for (Entity e : w.getNearbyEntities(b.getLocation().add(0.5, 0.5, 0.5), 0.6, 0.6, 0.6))
                if (e instanceof ItemDisplay && k.equals(e.getPersistentDataContainer().get(oldDisplayKey, PersistentDataType.STRING))) e.remove();
            if (!(b.getState(false) instanceof Barrel barrel) || !barrel.getPersistentDataContainer().has(oldKey)) continue;
            for (HumanEntity h : List.copyOf(barrel.getInventory().getViewers())) h.closeInventory();
            ItemStack[] items = barrel.getInventory().getContents();
            barrel.getInventory().clear();
            Store s = store(place(b.getLocation().add(0.5, 0, 0.5), 0));
            s.inv.setContents(items);
            store(s);
            look(s);
        }
        data("trough").get().set("troughs", left);
        data("trough").save();
    }

    // ═════════ Годування ═════════

    private static boolean eligible(Entity e) {
        return e instanceof Animals a && !(a instanceof AbstractHorse) && !(a instanceof Tameable)
                && !(a instanceof Axolotl) && !(a instanceof Bee) && !a.isDead();
    }

    /**
     * Кожні 2 с: якщо годівниця «готова» (минув interval), голодні тварини йдуть до неї,
     * а хто дійшов — їсть. Після їжі годівниця відпочиває interval секунд.
     */
    private void tick() {
        convertOld();
        stores.values().removeIf(s -> !s.box.isValid()); // чанк вивантажено — вміст уже збережено в сутності
        int now = plugin.getServer().getCurrentTick();
        int interval = 20 * Math.max(5, sec().getInt("interval-seconds", 15));
        for (World w : plugin.getServer().getWorlds())
            for (Interaction box : w.getEntitiesByClass(Interaction.class)) {
                if (!KIND.equals(Furniture.kind(box))) continue;
                Block b = box.getLocation().getBlock();
                if (b.getType() != Material.BARRIER || !b.getRelative(BlockFace.DOWN).isSolid()) {
                    breakTrough(box, null);
                    continue;
                }
                Store s = store(box);
                boolean moved = hoppers(b, s.inv);
                boolean ate = feed(b, s.inv, now >= nextMeal.getOrDefault(box.getUniqueId(), 0));
                if (ate) nextMeal.put(box.getUniqueId(), now + interval);
                if (moved || ate) store(s);
                look(s);
                if (Furniture.part(box, "trough") instanceof ItemDisplay d) light(b, d);
            }
    }

    /**
     * Хто дійшов — той і їсть; напарник має 30 с режиму любові, щоб наздогнати.
     * rested = false: годівниця «відпочиває», догодовуємо лише того, на кого вже чекає пара.
     * Повертає true, якщо хтось поїв.
     */
    private boolean feed(Block b, Inventory inv, boolean rested) {
        if (inv.isEmpty()) return false;
        int radius = Math.max(3, sec().getInt("radius", 10));
        int cap = sec().getInt("max-animals", 24);
        int maxPairs = Math.max(1, sec().getInt("pairs-per-feeding", 2));
        int maxBabies = Math.max(0, sec().getInt("babies-per-feeding", 3));
        Location c = b.getLocation().add(0.5, 0.5, 0.5);
        Map<EntityType, List<Animals>> ready = new HashMap<>();
        Map<EntityType, Integer> population = new HashMap<>();
        Map<EntityType, Integer> inLove = new HashMap<>();
        List<Animals> babies = new ArrayList<>();
        for (Entity e : b.getWorld().getNearbyEntities(c, radius + 6, 5, radius + 6)) {
            if (!eligible(e)) continue;
            Animals a = (Animals) e;
            population.merge(a.getType(), 1, Integer::sum);
            if (eating.contains(a.getUniqueId())) continue;
            if (a.getLocation().distanceSquared(c) > radius * radius || foodSlot(inv, a) < 0) continue;
            if (!a.isAdult()) babies.add(a);
            else if (a.getLoveModeTicks() > 0) inLove.merge(a.getType(), 1, Integer::sum);
            else if (a.canBreed()) ready.computeIfAbsent(a.getType(), t -> new ArrayList<>()).add(a);
        }
        Comparator<Animals> near = Comparator.comparingDouble(a -> a.getLocation().distanceSquared(c));
        boolean ate = false;
        for (Map.Entry<EntityType, List<Animals>> en : ready.entrySet()) {
            List<Animals> list = en.getValue();
            int waiting = inLove.getOrDefault(en.getKey(), 0);
            if (population.get(en.getKey()) >= cap) continue;
            // скільки ще нагодувати, щоб вийшли цілі пари
            int want = waiting % 2 == 1 ? 1 : rested && waiting == 0 ? Math.min(maxPairs * 2, list.size() / 2 * 2) : 0;
            if (waiting == 0 && count(inv, list.getFirst()) < 2) continue;
            list.sort(near);
            for (Animals a : list.subList(0, Math.min(want, list.size()))) {
                if (foodSlot(inv, a) < 0 || !come(a, c)) continue;
                take(inv, a);
                eat(a, b, () -> {
                    a.setLoveModeTicks(600);
                    a.getWorld().spawnParticle(Particle.HEART, a.getLocation().add(0, a.getHeight() + 0.3, 0), 2, 0.3, 0.2, 0.3, 0);
                });
                ate = true;
            }
        }
        if (!rested) babies.clear();
        babies.sort(near);
        for (Animals a : babies.subList(0, Math.min(maxBabies, babies.size()))) {
            if (foodSlot(inv, a) < 0 || !come(a, c)) continue;
            take(inv, a);
            eat(a, b, () -> {
                if (a.isAdult()) return;
                // як годування рукою: −10% часу, що лишився до дорослості
                a.setAge(a.getAge() + (int) Math.max(1, -a.getAge() * 0.1));
                a.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, a.getLocation().add(0, a.getHeight(), 0), 3, 0.25, 0.2, 0.25, 0);
            });
            ate = true;
        }
        return ate;
    }

    /** ~1.5 с: тварина стоїть біля корита й опускає голову в корм, потім — результат. */
    private void eat(Animals a, Block b, Runnable done) {
        UUID id = a.getUniqueId();
        eating.add(id);
        if (a instanceof Sheep) a.playEffect(EntityEffect.SHEEP_EAT_GRASS); // ванільна анімація «їсть траву»
        for (int t = 0; t <= 32; t += 2) {
            int n = t;
            later(t + 1, () -> {
                if (!a.isValid() || n == 32) {
                    eating.remove(id);
                    if (a.isValid()) done.run();
                    return;
                }
                a.getPathfinder().stopPathfinding();
                a.lookAt(b.getX() + 0.5, b.getY() + 0.3, b.getZ() + 0.5, 40f, 60f);
                if (n % 8 != 0) return;
                Location top = b.getLocation().add(0.5, 0.55, 0.5);
                b.getWorld().playSound(top, Sound.ENTITY_GENERIC_EAT, 0.6f, 0.9f);
                b.getWorld().spawnParticle(Particle.ITEM, top, 4, 0.2, 0.03, 0.2, 0.02, ItemStack.of(Material.WHEAT));
            });
        }
    }

    /** Наскільки близько (по горизонталі, від центру корита) тварина має підійти, щоб дотягтися. */
    private static double reach(Animals a) {
        return a.getWidth() / 2 + 1.15;
    }

    private static boolean near(Animals a, Location p, Location trough) {
        double dx = p.getX() - trough.getX(), dz = p.getZ() - trough.getZ();
        return Math.hypot(dx, dz) <= reach(a) && Math.abs(p.getY() - trough.getY()) <= 1.6;
    }

    /** true — тварина вже біля годівниці. Інакше веде її туди, якщо є прохід (за чужим парканом не юрмляться). */
    private static boolean come(Animals a, Location trough) {
        if (near(a, a.getLocation(), trough)) return true;
        Pathfinder.PathResult path = a.getPathfinder().findPath(trough);
        if (path == null || path.getFinalPoint() == null) return false;
        if (path.getFinalPoint().distanceSquared(trough) <= 2.2 * 2.2) a.getPathfinder().moveTo(path, 1.1);
        return false;
    }

    private static int foodSlot(Inventory inv, Animals a) {
        ItemStack[] c = inv.getStorageContents();
        for (int i = 0; i < c.length; i++) {
            if (!Items.isEmpty(c[i]) && !CustomItems.isCustom(c[i]) && a.isBreedItem(c[i])) return i;
        }
        return -1;
    }

    private static int count(Inventory inv, Animals a) {
        int n = 0;
        for (ItemStack it : inv.getStorageContents())
            if (!Items.isEmpty(it) && !CustomItems.isCustom(it) && a.isBreedItem(it)) n += it.getAmount();
        return n;
    }

    private static void take(Inventory inv, Animals a) {
        int slot = foodSlot(inv, a);
        if (slot < 0) return;
        ItemStack it = inv.getItem(slot);
        if (it == null) return;
        it.setAmount(it.getAmount() - 1);
        inv.setItem(slot, it.getAmount() <= 0 ? null : it);
    }
}
