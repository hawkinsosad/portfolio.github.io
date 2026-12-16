package ua.khutir.core;

import net.kyori.adventure.text.Component;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.Keys;
import ua.khutir.Msg;
import ua.khutir.util.Items;

import java.util.*;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Реєстр власних предметів плагіна (усі мають мітку item_type) і єдиний захист:
 * власні предмети не можна використати у ванільних рецептах, на ковадлі як матеріал
 * чи у взаємодіях, де їхній «базовий» предмет щось робить.
 */
public final class CustomItems implements Listener {
    private static final Map<String, Supplier<ItemStack>> DEFS = new LinkedHashMap<>();
    private static final Map<NamespacedKey, Predicate<ItemStack[]>> CRAFT_RULES = new HashMap<>();
    private static final Map<NamespacedKey, Predicate<SmithingInventory>> SMITH_RULES = new HashMap<>();
    /** Предмети, які взагалі не можна класти на ковадло (навіть перейменувати). */
    private static final Set<String> NO_ANVIL = new HashSet<>();
    /** Власні предмети-блоки, які можна ставити (напр. риболовна пастка). */
    private static final Set<String> PLACEABLE = new HashSet<>();

    public static void placeable(String id) {
        PLACEABLE.add(id);
    }

    public static void register(String id, Supplier<ItemStack> factory) {
        DEFS.put(id, factory);
    }

    public static void unregisterAll() {
        DEFS.clear();
        CRAFT_RULES.clear();
        SMITH_RULES.clear();
        NO_ANVIL.clear();
        PLACEABLE.clear();
    }

    public static Set<String> ids() {
        return DEFS.keySet();
    }

    public static ItemStack create(String id) {
        Supplier<ItemStack> s = DEFS.get(id);
        return s == null ? null : s.get();
    }

    /**
     * Оновлює модель власного предмета (напр. після ввімкнення ресурспаку): бере її з «еталонного» предмета.
     * Повертає true, якщо щось змінилося.
     */
    public static boolean refreshModel(ItemStack it) {
        String id = id(it);
        if (id == null) return false;
        NamespacedKey want;
        if (ResourcePack.active() && ResourcePack.has(id)) want = ResourcePack.key(id);
        else {
            ItemStack proto = create(id);
            if (proto == null || !proto.hasItemMeta()) {
                // предмети без фабрики (напр. риба) — повернути ванільну модель за матеріалом
                want = it.getType().getKey();
            } else want = proto.getItemMeta().hasItemModel() ? proto.getItemMeta().getItemModel() : it.getType().getKey();
        }
        ItemMeta meta = it.getItemMeta();
        boolean changed = false;
        if (!meta.hasCustomName() && meta.hasItemName()) {
            meta.customName(meta.itemName());
            changed = true;
        }
        NamespacedKey cur = meta.hasItemModel() ? meta.getItemModel() : it.getType().getKey();
        if (!want.equals(cur)) {
            meta.setItemModel(want);
            changed = true;
        }
        if (changed) it.setItemMeta(meta);
        return changed;
    }

    public static String id(ItemStack it) {
        if (Items.isEmpty(it) || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(Keys.ITEM_TYPE, PersistentDataType.STRING);
    }

    public static boolean is(ItemStack it, String id) {
        return id.equals(id(it));
    }

    public static boolean isCustom(ItemStack it) {
        return id(it) != null;
    }

    /** Дозволити рецепт key з власними предметами, якщо матриця проходить перевірку. */
    public static void allowCraft(NamespacedKey key, Predicate<ItemStack[]> rule) {
        CRAFT_RULES.put(key, rule);
    }

    public static void allowSmithing(NamespacedKey key, Predicate<SmithingInventory> rule) {
        SMITH_RULES.put(key, rule);
    }

    public static void noAnvil(String id) {
        NO_ANVIL.add(id);
    }

    /** Будує власний предмет: назва, модель, опис, мітка. */
    public static ItemStack build(Material base, String id, String name, String model, int maxStack, List<String> lore) {
        ItemStack it = ItemStack.of(base);
        ItemMeta meta = it.getItemMeta();
        meta.itemName(Msg.item(name));
        // Власна назва (custom_name): книга рецептів не підставляє такі предмети замість ванільних
        // (інакше віз/підкова на основі самородка потрапляли б у рецепт як «залізний самородок»).
        meta.customName(Msg.item(name));
        if (ResourcePack.active() && ResourcePack.has(id)) meta.setItemModel(ResourcePack.key(id));
        else if (model != null) meta.setItemModel(NamespacedKey.minecraft(model));
        if (maxStack > 0) meta.setMaxStackSize(maxStack);
        if (lore != null && !lore.isEmpty()) {
            List<Component> l = new ArrayList<>();
            for (String s : lore) l.add(s.isEmpty() ? Component.empty() : Msg.item(s));
            meta.lore(l);
        }
        meta.getPersistentDataContainer().set(Keys.ITEM_TYPE, PersistentDataType.STRING, id);
        it.setItemMeta(meta);
        return it;
    }

    /** Предикат для правил: у матриці рівно ті власні предмети, що вказано (за id), решта — ванільні. */
    public static Predicate<ItemStack[]> requires(String... ids) {
        return matrix -> {
            List<String> need = new ArrayList<>(Arrays.asList(ids));
            for (ItemStack it : matrix) {
                String id = id(it);
                if (id == null) {
                    // базовий матеріал власного предмета без мітки на місці, де має бути власний — перевіряється нижче
                    continue;
                }
                if (!need.remove(id)) return false;
            }
            return need.isEmpty();
        };
    }

    // ═════════ Захист ═════════

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCraft(PrepareItemCraftEvent e) {
        Recipe r = e.getRecipe();
        NamespacedKey key = r instanceof Keyed k ? k.getKey() : null;
        ItemStack[] matrix = e.getInventory().getMatrix();
        Predicate<ItemStack[]> rule = key == null ? null : CRAFT_RULES.get(key);
        if (rule != null) {
            if (!rule.test(matrix)) e.getInventory().setResult(null);
            return;
        }
        for (ItemStack it : matrix) {
            if (isCustom(it)) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSmith(PrepareSmithingEvent e) {
        SmithingInventory inv = e.getInventory();
        Recipe r = inv.getRecipe();
        Predicate<SmithingInventory> rule = r instanceof Keyed k ? SMITH_RULES.get(k.getKey()) : null;
        if (rule != null) {
            if (!rule.test(inv)) e.setResult(null);
            return;
        }
        if (isCustom(inv.getInputEquipment()) || isCustom(inv.getInputMineral()) || isCustom(inv.getInputTemplate()))
            e.setResult(null);
    }

    /** Ранній фільтр ковадла; модулі (ремонт підков тощо) можуть потім виставити свій результат. */
    @EventHandler(priority = EventPriority.LOW)
    public void onAnvil(PrepareAnvilEvent e) {
        AnvilInventory inv = e.getInventory();
        String first = id(inv.getFirstItem());
        if (isCustom(inv.getSecondItem()) || (first != null && NO_ANVIL.contains(first))) e.setResult(null);
    }

    /** Власні предмети не можна переплавити, використати як паливо чи в зварювальній стійці. */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onSmelt(org.bukkit.event.inventory.FurnaceSmeltEvent e) {
        String id = id(e.getSource());
        if (id != null && !id.startsWith("fish:")) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBurn(org.bukkit.event.inventory.FurnaceBurnEvent e) {
        if (isCustom(e.getFuel())) e.setCancelled(true);
    }

    /** Блоки-основи не ставляться, а предмети-основи не «використовуються» по-ванільному (крім їжі й риби). */
    @EventHandler(priority = EventPriority.LOW)
    public void onUse(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack it = e.getItem();
        String id = id(it);
        if (id == null || id.startsWith("food:") || id.startsWith("fish:") || PLACEABLE.contains(id)) return;
        // напр. соти королеви бджіл не вощать мідь, а предмет-блок не ставиться
        if (it.getType().isBlock() || it.getType() == Material.HONEYCOMB) e.setUseItemInHand(org.bukkit.event.Event.Result.DENY);
    }

}
