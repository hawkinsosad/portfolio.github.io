package ua.khutir.animals;

import com.destroystokyo.paper.entity.Pathfinder;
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
import org.bukkit.entity.AbstractHorse;
import org.bukkit.entity.Animals;
import org.bukkit.entity.Axolotl;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.entity.Tameable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Module;
import ua.khutir.core.ResourcePack;
import ua.khutir.util.Items;

import java.util.*;

/**
 * Годівниця: бочка з кормом. Тварини поруч самі їдять із неї — дорослі входять у «режим любові» парами,
 * малеча швидше росте. Корм — той самий, яким тварину годують руками (пшениця, морква, насіння…).
 */
public class TroughModule extends Module {
    public static final String ID = "farm:trough";
    private NamespacedKey troughKey, displayKey, recipeKey;
    private final Set<String> troughs = new HashSet<>();
    /** Годівниця → тік, коли з неї знову можна їсти. */
    private final Map<String, Integer> nextMeal = new HashMap<>();
    private static final double REACH = 2.6;

    public TroughModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "trough"; }
    @Override public String title() { return "Годівниця"; }

    @Override
    protected void onEnable() {
        troughKey = key("trough");
        displayKey = key("trough_display");
        Msg.def("trough-placed", "<green>Годівницю поставлено. <gray>Поклади всередину корм — тварини поруч їстимуть самі.");

        CustomItems.register(ID, () -> CustomItems.build(Material.BARREL, ID, "<gold>Годівниця", null, 0, List.of(
                "<gray>Поклади всередину корм (пшеницю, моркву, насіння…).",
                "<gray>Тварини поруч їдять самі: дорослі розмножуються,",
                "<gray>малеча швидше росте.")));
        CustomItems.placeable(ID);

        recipeKey = key("trough_recipe");
        ShapedRecipe r = new ShapedRecipe(recipeKey, CustomItems.create(ID));
        r.shape("P P", "PHP", "PPP");
        r.setIngredient('P', new RecipeChoice.MaterialChoice(Tag.PLANKS));
        r.setIngredient('H', Material.HAY_BLOCK);
        r.setCategory(CraftingBookCategory.MISC);
        plugin.getServer().addRecipe(r);
        for (Player p : plugin.getServer().getOnlinePlayers()) p.discoverRecipe(recipeKey);

        troughs.clear();
        troughs.addAll(data("trough").get().getStringList("troughs"));
        later(40, () -> {
            for (String k : troughs) {
                Block b = blockOf(k);
                if (b != null && b.getState() instanceof Barrel barrel) updateDisplay(b, barrel.getInventory());
            }
        });
        every(40, this::tick);
    }

    @Override
    protected void onDisable() {
        if (recipeKey != null) plugin.getServer().removeRecipe(recipeKey);
    }

    @Override
    public void save() {
        data("trough").get().set("troughs", new ArrayList<>(troughs));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (recipeKey != null) e.getPlayer().discoverRecipe(recipeKey);
    }

    // ═════════ Ставимо / ламаємо ═════════

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!CustomItems.is(e.getItemInHand(), ID) || !(e.getBlockPlaced().getState() instanceof Barrel barrel)) return;
        barrel.getPersistentDataContainer().set(troughKey, PersistentDataType.BYTE, (byte) 1);
        barrel.customName(Msg.item("<gold>Годівниця"));
        barrel.update();
        troughs.add(locKey(e.getBlockPlaced()));
        updateDisplay(e.getBlockPlaced(), null);
        Msg.send(e.getPlayer(), "trough-placed");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrop(BlockDropItemEvent e) {
        if (!(e.getBlockState() instanceof Barrel barrel) || !barrel.getPersistentDataContainer().has(troughKey)) return;
        troughs.remove(locKey(e.getBlock()));
        removeDisplay(e.getBlock());
        for (Item it : e.getItems()) {
            if (it.getItemStack().getType() == Material.BARREL && !CustomItems.isCustom(it.getItemStack())) {
                ItemStack t = CustomItems.create(ID);
                t.setAmount(it.getItemStack().getAmount());
                it.setItemStack(t);
                break;
            }
        }
    }

    /** Після того як гравець поклав/забрав корм — оновити вигляд (повна/порожня). */
    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Barrel barrel) || !barrel.getPersistentDataContainer().has(troughKey)) return;
        Block b = barrel.getBlock();
        later(1, () -> updateDisplay(b, null));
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
        int now = plugin.getServer().getCurrentTick();
        int interval = 20 * Math.max(5, sec().getInt("interval-seconds", 15));
        for (Iterator<String> it = troughs.iterator(); it.hasNext(); ) {
            String k = it.next();
            Block b = blockOf(k);
            if (b == null) continue;
            if (!(b.getState(false) instanceof Barrel barrel) || !barrel.getPersistentDataContainer().has(troughKey)) {
                removeDisplay(b);
                nextMeal.remove(k);
                it.remove();
                continue;
            }
            Inventory inv = barrel.getInventory();
            if (feed(b, inv, now >= nextMeal.getOrDefault(k, 0))) nextMeal.put(k, now + interval);
            updateDisplay(b, inv);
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
                a.setLoveModeTicks(600);
                a.getWorld().spawnParticle(Particle.HEART, a.getLocation().add(0, a.getHeight() + 0.3, 0), 2, 0.3, 0.2, 0.3, 0);
                ate = true;
            }
        }
        if (!rested) babies.clear();
        babies.sort(near);
        for (Animals a : babies.subList(0, Math.min(maxBabies, babies.size()))) {
            if (foodSlot(inv, a) < 0 || !come(a, c)) continue;
            take(inv, a);
            // як годування рукою: −10% часу, що лишився до дорослості
            a.setAge(a.getAge() + (int) Math.max(1, -a.getAge() * 0.1));
            a.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, a.getLocation().add(0, a.getHeight(), 0), 3, 0.25, 0.2, 0.25, 0);
            ate = true;
        }
        if (ate) {
            Location top = b.getLocation().add(0.5, 1.2, 0.5);
            b.getWorld().playSound(top, Sound.ENTITY_GENERIC_EAT, 0.8f, 0.9f);
            b.getWorld().spawnParticle(Particle.ITEM, top, 6, 0.3, 0.05, 0.3, 0.02, ItemStack.of(Material.WHEAT));
        }
        return ate;
    }

    /** true — тварина вже біля годівниці. Інакше веде її туди, якщо є прохід (за чужим парканом не юрмляться). */
    private static boolean come(Animals a, Location trough) {
        if (a.getLocation().distanceSquared(trough) <= REACH * REACH) return true;
        Pathfinder.PathResult path = a.getPathfinder().findPath(trough);
        if (path == null || path.getFinalPoint() == null) return false;
        if (path.getFinalPoint().distanceSquared(trough) <= REACH * REACH) a.getPathfinder().moveTo(path, 1.1);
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

    // ═════════ Вигляд ═════════

    private static String locKey(Block b) {
        return b.getWorld().getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ();
    }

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
            if (e instanceof ItemDisplay d && k.equals(d.getPersistentDataContainer().get(displayKey, PersistentDataType.STRING)))
                return d;
        }
        return null;
    }

    private void updateDisplay(Block b, Inventory inv) {
        if (inv == null) {
            if (!(b.getState() instanceof Barrel barrel)) return;
            inv = barrel.getInventory();
        }
        ItemDisplay d = findDisplay(b);
        if (!ResourcePack.active()) {
            if (d != null) d.remove();
            return;
        }
        String model = inv.isEmpty() ? "trough_empty" : "trough_full";
        if (d == null) {
            String k = locKey(b);
            d = b.getWorld().spawn(b.getLocation().add(0.5, 0.5, 0.5), ItemDisplay.class, x -> {
                x.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                x.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(1, 1, 1), new AxisAngle4f()));
                x.setPersistent(true);
                x.getPersistentDataContainer().set(displayKey, PersistentDataType.STRING, k);
            });
        }
        d.setItemStack(ResourcePack.displayItem(model));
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
}
