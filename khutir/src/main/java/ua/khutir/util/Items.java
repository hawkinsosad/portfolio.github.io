package ua.khutir.util;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

public final class Items {
    private Items() {}

    public static boolean isEmpty(ItemStack it) {
        return it == null || it.getType().isAir() || it.getAmount() <= 0;
    }

    /** Віддає предмет гравцю, а якщо інвентар повний — кидає під ноги. */
    public static void give(Player p, ItemStack item) {
        if (isEmpty(item)) return;
        for (ItemStack left : p.getInventory().addItem(item).values()) {
            Location l = p.getLocation();
            l.getWorld().dropItemNaturally(l, left);
        }
    }

    /** Забирає 1 предмет з головної руки (у креативі не забирає). */
    public static void consumeOne(Player p) {
        if (p.getGameMode() == org.bukkit.GameMode.CREATIVE) return;
        ItemStack hand = p.getInventory().getItemInMainHand();
        hand.setAmount(hand.getAmount() - 1);
        p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
    }
}
