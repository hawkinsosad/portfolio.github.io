package ua.khutir.horse;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Horse;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import ua.khutir.Msg;
import ua.khutir.util.Items;

import java.util.List;

/**
 * Меню «Спорядження коня» (4 ряди):
 *  ряд 1 — кнопки: інфо | сідло й броня | підкови | ліхтар | зняти сумки/шалкер
 *  ряди 2–4 — сховище (9 слотів на скриню, 27 для шалкера), решта — заблоковано.
 */
public final class HorseMenu implements InventoryHolder {
    public static final int SIZE = 36;
    public static final int SLOT_INFO = 0, SLOT_SADDLE = 2, SLOT_SHOE = 4, SLOT_LANTERN = 6, SLOT_STORAGE = 8;
    public static final int STORAGE_START = 9;

    public final Horse horse;
    public final int capacity;
    public final boolean shulkerMode;
    private final Inventory inv;

    public HorseMenu(Horse horse) {
        this.horse = horse;
        this.shulkerMode = HorseData.shulker(horse) != null;
        this.capacity = HorseData.capacity(horse);
        this.inv = Bukkit.createInventory(this, SIZE, Msg.item("<dark_gray>Спорядження: " + esc(HorseInfo.name(horse))));
        drawButtons();
        ItemStack[] stored = shulkerMode ? shulkerContents(HorseData.shulker(horse)) : HorseData.bagItems(horse, capacity);
        for (int i = 0; i < SIZE - STORAGE_START; i++) {
            if (i < capacity) inv.setItem(STORAGE_START + i, i < stored.length ? stored[i] : null);
            else inv.setItem(STORAGE_START + i, pane(Material.GRAY_STAINED_GLASS_PANE, "<dark_gray>Немає сумки"));
        }
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inv;
    }

    public boolean isStorageSlot(int raw) {
        return raw >= STORAGE_START && raw < STORAGE_START + capacity;
    }

    public void drawButtons() {
        for (int i = 0; i < STORAGE_START; i++) inv.setItem(i, pane(Material.BLACK_STAINED_GLASS_PANE, " "));
        inv.setItem(SLOT_INFO, button(Material.NAME_TAG, "<gold>" + esc(HorseInfo.name(horse)),
                "<gray>Огляд — клікни по коню палицею"));
        inv.setItem(SLOT_SADDLE, button(Material.SADDLE, "<yellow>Сідло й броня", "<gray>Клік — відкрити"));

        ItemStack shoe = HorseData.shoe(horse);
        HorseshoeType st = Horseshoes.typeOf(shoe);
        inv.setItem(SLOT_SHOE, st == null
                ? pane(Material.GRAY_STAINED_GLASS_PANE, "<dark_gray>Підков немає")
                : withLore(shoe.clone(), "<dark_gray>Міцність: " + Horseshoes.durabilityText(shoe), "<yellow>Клік — зняти підкови"));

        Material lantern = HorseData.lantern(horse);
        inv.setItem(SLOT_LANTERN, lantern == null
                ? pane(Material.GRAY_STAINED_GLASS_PANE, "<dark_gray>Ліхтаря немає")
                : button(lantern, "<yellow>Ліхтар", "<yellow>Клік — зняти ліхтар"));

        ItemStack sh = HorseData.shulker(horse);
        int bags = HorseData.bagCount(horse);
        if (HorseData.hasCart(horse)) inv.setItem(SLOT_STORAGE, button(Material.CHEST_MINECART, "<gold>Віз",
                "<yellow>ЛКМ — відкрити віз", "<yellow>ПКМ — від'єднати (лише порожній)"));
        else if (sh != null) inv.setItem(SLOT_STORAGE, button(sh.getType(), "<light_purple>Шалкер", "<yellow>Клік — зняти шалкер (з усім вмістом)"));
        else if (bags > 0) inv.setItem(SLOT_STORAGE, button(Material.CHEST, "<gold>Сумки ×" + bags, "<yellow>Клік — зняти (лише порожні)"));
        else inv.setItem(SLOT_STORAGE, pane(Material.GRAY_STAINED_GLASS_PANE, "<dark_gray>Сумок немає"));
    }

    /** Зберігає вміст сховища на коня та оновлює «вагу». */
    public void save() {
        if (capacity <= 0) return;
        ItemStack[] items = new ItemStack[capacity];
        int used = 0;
        for (int i = 0; i < capacity; i++) {
            items[i] = inv.getItem(STORAGE_START + i);
            if (!Items.isEmpty(items[i])) used++;
        }
        if (shulkerMode) {
            ItemStack sh = HorseData.shulker(horse);
            if (sh == null) return; // уже знято
            HorseData.setShulker(horse, withShulkerContents(sh, items));
        } else {
            HorseData.setBagItems(horse, items);
        }
        HorseData.setWeight(horse, (double) used / capacity);
    }

    public boolean storageEmpty() {
        for (int i = 0; i < capacity; i++) if (!Items.isEmpty(inv.getItem(STORAGE_START + i))) return false;
        return true;
    }

    public void clearStorage() {
        for (int i = 0; i < capacity; i++) inv.setItem(STORAGE_START + i, null);
    }

    public static boolean isShulker(ItemStack it) {
        return !Items.isEmpty(it) && Tag.SHULKER_BOXES.isTagged(it.getType());
    }

    // ── Вміст шалкера ──
    public static ItemStack[] shulkerContents(ItemStack shulker) {
        if (shulker.getItemMeta() instanceof BlockStateMeta bsm && bsm.getBlockState() instanceof ShulkerBox box) {
            return box.getInventory().getContents();
        }
        return new ItemStack[27];
    }

    public static ItemStack withShulkerContents(ItemStack shulker, ItemStack[] items) {
        ItemStack out = shulker.clone();
        if (out.getItemMeta() instanceof BlockStateMeta bsm && bsm.getBlockState() instanceof ShulkerBox box) {
            box.getInventory().clear();
            for (int i = 0; i < items.length && i < 27; i++) box.getInventory().setItem(i, items[i]);
            bsm.setBlockState(box);
            out.setItemMeta(bsm);
        }
        return out;
    }

    private static String esc(String s) {
        return net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(s);
    }

    // ── Кнопки ──
    private static ItemStack pane(Material m, String name) {
        return button(m, name);
    }

    private static ItemStack button(Material m, String name, String... lore) {
        ItemStack it = ItemStack.of(m);
        ItemMeta meta = it.getItemMeta();
        meta.itemName(Msg.item(name));
        if (lore.length > 0) meta.lore(java.util.Arrays.stream(lore).map(Msg::item).toList());
        meta.setMaxStackSize(1);
        it.setItemMeta(meta);
        return it;
    }

    private static ItemStack withLore(ItemStack it, String... extra) {
        ItemMeta meta = it.getItemMeta();
        List<net.kyori.adventure.text.Component> lore = new java.util.ArrayList<>();
        for (String s : extra) lore.add(Msg.item(s));
        meta.lore(lore);
        it.setItemMeta(meta);
        return it;
    }
}
