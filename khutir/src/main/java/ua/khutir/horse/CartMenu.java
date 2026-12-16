package ua.khutir.horse;

import org.bukkit.Bukkit;
import org.bukkit.entity.Horse;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import ua.khutir.Msg;
import ua.khutir.util.Items;

/** Вміст воза: 54 слоти (як велика скриня). */
public final class CartMenu implements InventoryHolder {
    public final Horse horse;
    private final Inventory inv;

    public CartMenu(Horse horse) {
        this.horse = horse;
        this.inv = Bukkit.createInventory(this, HorseData.CART_SIZE, Msg.item("<dark_gray>Віз: "
                + net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(HorseInfo.name(horse))));
        inv.setContents(HorseData.cartItems(horse));
    }

    @Override
    public @NotNull Inventory getInventory() {
        return inv;
    }

    public void save() {
        if (!HorseData.hasCart(horse)) return;
        HorseData.setCartItems(horse, inv.getContents());
    }

    public boolean isEmpty() {
        for (ItemStack it : inv.getContents()) if (!Items.isEmpty(it)) return false;
        return true;
    }
}
