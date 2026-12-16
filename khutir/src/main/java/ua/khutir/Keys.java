package ua.khutir;

import org.bukkit.NamespacedKey;
import org.bukkit.plugin.Plugin;

/** Ключі для даних, що зберігаються на конях і предметах. */
public final class Keys {
    public static NamespacedKey CART, CART_ITEMS, CART_OF, MOD_CART, BAG_COUNT, BAG_ITEMS, SHULKER, SHOE, HOOF, LANTERN, TRAIT, WEIGHT, DISPLAY, ITEM_TYPE;
    public static NamespacedKey MOD_WEIGHT, MOD_HOOF, MOD_SURFACE, MOD_TRAIT, MOD_ARMOR, MOD_JUMP, MOD_FALL;

    private Keys() {}

    static void init(Plugin p) {
        CART = new NamespacedKey(p, "cart");
        CART_ITEMS = new NamespacedKey(p, "cart_items");
        CART_OF = new NamespacedKey(p, "cart_of");
        MOD_CART = new NamespacedKey(p, "cart_slowdown");
        BAG_COUNT = new NamespacedKey(p, "bag_count");
        BAG_ITEMS = new NamespacedKey(p, "bag_items");
        SHULKER = new NamespacedKey(p, "shulker");
        SHOE = new NamespacedKey(p, "horseshoe");
        HOOF = new NamespacedKey(p, "hoof");
        LANTERN = new NamespacedKey(p, "lantern");
        TRAIT = new NamespacedKey(p, "trait");
        WEIGHT = new NamespacedKey(p, "weight");
        DISPLAY = new NamespacedKey(p, "display");
        ITEM_TYPE = new NamespacedKey(p, "item_type");
        MOD_WEIGHT = new NamespacedKey(p, "weight_slowdown");
        MOD_HOOF = new NamespacedKey(p, "hoof_slowdown");
        MOD_SURFACE = new NamespacedKey(p, "surface_bonus");
        MOD_TRAIT = new NamespacedKey(p, "trait_bonus");
        MOD_ARMOR = new NamespacedKey(p, "shoe_armor");
        MOD_JUMP = new NamespacedKey(p, "shoe_jump");
        MOD_FALL = new NamespacedKey(p, "shoe_fall");
    }
}
