package ua.khutir.horse;

import org.bukkit.Material;
import org.bukkit.entity.Horse;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.Keys;
import ua.khutir.util.Items;

import java.util.Arrays;

/** Читання/запис даних плагіна, збережених прямо на коні (переживають рестарт сервера). */
public final class HorseData {
    private HorseData() {}

    private static PersistentDataContainer pdc(Horse h) {
        return h.getPersistentDataContainer();
    }

    // ── Сумки ──
    public static int bagCount(Horse h) {
        return pdc(h).getOrDefault(Keys.BAG_COUNT, PersistentDataType.INTEGER, 0);
    }

    public static void setBagCount(Horse h, int n) {
        if (n <= 0) pdc(h).remove(Keys.BAG_COUNT);
        else pdc(h).set(Keys.BAG_COUNT, PersistentDataType.INTEGER, n);
    }

    public static ItemStack[] bagItems(Horse h, int size) {
        byte[] raw = pdc(h).get(Keys.BAG_ITEMS, PersistentDataType.BYTE_ARRAY);
        ItemStack[] out = new ItemStack[size];
        if (raw != null) {
            ItemStack[] stored = ItemStack.deserializeItemsFromBytes(raw);
            System.arraycopy(stored, 0, out, 0, Math.min(size, stored.length));
        }
        return out;
    }

    public static void setBagItems(Horse h, ItemStack[] items) {
        boolean empty = Arrays.stream(items).allMatch(Items::isEmpty);
        if (empty) {
            pdc(h).remove(Keys.BAG_ITEMS);
            return;
        }
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) copy[i] = Items.isEmpty(items[i]) ? ItemStack.empty() : items[i];
        pdc(h).set(Keys.BAG_ITEMS, PersistentDataType.BYTE_ARRAY, ItemStack.serializeItemsAsBytes(copy));
    }

    // ── Віз ──
    public static final int CART_SIZE = 54;

    public static boolean hasCart(Horse h) {
        return pdc(h).has(Keys.CART);
    }

    public static void setCart(Horse h, boolean on) {
        if (on) pdc(h).set(Keys.CART, PersistentDataType.BYTE, (byte) 1);
        else {
            pdc(h).remove(Keys.CART);
            pdc(h).remove(Keys.CART_ITEMS);
        }
    }

    public static ItemStack[] cartItems(Horse h) {
        byte[] raw = pdc(h).get(Keys.CART_ITEMS, PersistentDataType.BYTE_ARRAY);
        ItemStack[] out = new ItemStack[CART_SIZE];
        if (raw != null) {
            ItemStack[] stored = ItemStack.deserializeItemsFromBytes(raw);
            System.arraycopy(stored, 0, out, 0, Math.min(CART_SIZE, stored.length));
        }
        return out;
    }

    public static void setCartItems(Horse h, ItemStack[] items) {
        if (Arrays.stream(items).allMatch(Items::isEmpty)) {
            pdc(h).remove(Keys.CART_ITEMS);
            return;
        }
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) copy[i] = Items.isEmpty(items[i]) ? ItemStack.empty() : items[i];
        pdc(h).set(Keys.CART_ITEMS, PersistentDataType.BYTE_ARRAY, ItemStack.serializeItemsAsBytes(copy));
    }

    // ── Шалкер ──
    public static ItemStack shulker(Horse h) {
        byte[] raw = pdc(h).get(Keys.SHULKER, PersistentDataType.BYTE_ARRAY);
        return raw == null ? null : ItemStack.deserializeBytes(raw);
    }

    public static void setShulker(Horse h, ItemStack item) {
        if (Items.isEmpty(item)) pdc(h).remove(Keys.SHULKER);
        else pdc(h).set(Keys.SHULKER, PersistentDataType.BYTE_ARRAY, item.serializeAsBytes());
    }

    // ── Підкови ──
    public static ItemStack shoe(Horse h) {
        byte[] raw = pdc(h).get(Keys.SHOE, PersistentDataType.BYTE_ARRAY);
        return raw == null ? null : ItemStack.deserializeBytes(raw);
    }

    public static void setShoe(Horse h, ItemStack item) {
        if (Items.isEmpty(item)) pdc(h).remove(Keys.SHOE);
        else pdc(h).set(Keys.SHOE, PersistentDataType.BYTE_ARRAY, item.serializeAsBytes());
    }

    // ── Копита (0..100) ──
    public static int hoof(Horse h) {
        return pdc(h).getOrDefault(Keys.HOOF, PersistentDataType.INTEGER, 100);
    }

    public static void setHoof(Horse h, int v) {
        v = Math.max(0, Math.min(100, v));
        if (v >= 100) pdc(h).remove(Keys.HOOF);
        else pdc(h).set(Keys.HOOF, PersistentDataType.INTEGER, v);
    }

    // ── Ліхтар ──
    public static Material lantern(Horse h) {
        String s = pdc(h).get(Keys.LANTERN, PersistentDataType.STRING);
        return s == null ? null : Material.matchMaterial(s);
    }

    public static void setLantern(Horse h, Material m) {
        if (m == null) pdc(h).remove(Keys.LANTERN);
        else pdc(h).set(Keys.LANTERN, PersistentDataType.STRING, m.name());
    }

    // ── Характер ──
    public static Trait trait(Horse h) {
        return Trait.byName(pdc(h).get(Keys.TRAIT, PersistentDataType.STRING));
    }

    public static void setTrait(Horse h, Trait t) {
        pdc(h).set(Keys.TRAIT, PersistentDataType.STRING, t.name());
    }

    /** Для приручених коней без характеру (наприклад, приручених до встановлення плагіна). */
    public static Trait traitOrAssign(Horse h) {
        Trait t = trait(h);
        if (t == null && h.isTamed()) {
            t = Trait.random();
            setTrait(h, t);
        }
        return t;
    }

    // ── Заповненість вантажу (0..1), кешується при закритті сумок ──
    public static double weight(Horse h) {
        return pdc(h).getOrDefault(Keys.WEIGHT, PersistentDataType.DOUBLE, 0.0);
    }

    public static void setWeight(Horse h, double w) {
        if (w <= 0) pdc(h).remove(Keys.WEIGHT);
        else pdc(h).set(Keys.WEIGHT, PersistentDataType.DOUBLE, w);
    }

    /** Скільки слотів сховища зараз на коні (0, якщо нічого). */
    public static int capacity(Horse h) {
        if (shulker(h) != null) return 27;
        return bagCount(h) * 9;
    }

    public static boolean hasGear(Horse h) {
        return bagCount(h) > 0 || pdc(h).has(Keys.SHULKER) || pdc(h).has(Keys.SHOE) || pdc(h).has(Keys.LANTERN) || hasCart(h);
    }

    public static boolean hasVisibleGear(Horse h) {
        return bagCount(h) > 0 || pdc(h).has(Keys.SHULKER) || pdc(h).has(Keys.LANTERN) || hasCart(h) || shoe(h) != null;
    }
}
