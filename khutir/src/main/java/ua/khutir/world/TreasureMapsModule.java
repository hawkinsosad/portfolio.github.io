package ua.khutir.world;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.MapDecorations;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.block.Container;
import org.bukkit.block.DoubleChest;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCursor;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.History;
import ua.khutir.core.Module;
import ua.khutir.util.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Карти скарбів від гравців: Shift+ПКМ порожньою картою по скрині/бочці → карта з червоним хрестиком.
 * Хто першим відкриє цю скриню (крім автора) — знайшов скарб, сервер про це дізнається.
 */
public final class TreasureMapsModule extends Module {
    private NamespacedKey ownerKey;

    public TreasureMapsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "treasure-maps"; }
    @Override public String title() { return "Карти скарбів"; }

    @Override
    protected void onEnable() {
        ownerKey = key("treasure_by");
        Msg.def("treasure-made", "<gold>🗺 Карту скарбу створено! <gray>Віддай її другу — хто першим відкриє цю скриню, той знайшов скарб.");
        Msg.def("treasure-found", "<gold>🗺 <white><finder></white> знайшов скарб, який сховав <white><owner></white>!");
        Msg.def("treasure-already", "<gray>Ця скриня вже позначена як скарб.");
    }

    private boolean isTreasureBlock(Block b) {
        return b.getState() instanceof Container && (b.getType() == Material.CHEST || b.getType() == Material.TRAPPED_CHEST
                || b.getType() == Material.BARREL);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getHand() != EquipmentSlot.HAND) return;
        Block b = e.getClickedBlock();
        if (b == null || !isTreasureBlock(b)) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (p.isSneaking() && hand.getType() == Material.MAP) {
            e.setCancelled(true);
            Container c = (Container) b.getState();
            if (c.getPersistentDataContainer().has(ownerKey)) {
                Msg.send(p, "treasure-already");
                return;
            }
            c.getPersistentDataContainer().set(ownerKey, PersistentDataType.STRING, p.getUniqueId() + ";" + p.getName());
            c.update();
            Items.consumeOne(p);
            Items.give(p, map(p, b.getLocation()));
            p.playSound(p.getLocation(), Sound.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, 1f, 1f);
            Msg.send(p, "treasure-made");
            return;
        }
        if (e.useInteractedBlock() == org.bukkit.event.Event.Result.DENY) return;
        for (Container c : parts(b)) {
            String v = c.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
            if (v == null) continue;
            String[] f = v.split(";", 2);
            if (f[0].equals(p.getUniqueId().toString())) return;
            c.getPersistentDataContainer().remove(ownerKey);
            c.update();
            String owner = f.length > 1 ? f[1] : "?";
            Msg.broadcast("treasure-found", "finder", p.getName(), "owner", owner);
            History.add("🗺", p.getName() + " знайшов скарб гравця " + owner);
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.8f, 1.2f);
            return;
        }
    }

    /** Блок + друга половина подвійної скрині. */
    private List<Container> parts(Block b) {
        List<Container> out = new ArrayList<>();
        if (!(b.getState() instanceof Container c)) return out;
        out.add(c);
        if (c instanceof Chest ch) {
            InventoryHolder h = ch.getInventory().getHolder();
            if (h instanceof DoubleChest dc) {
                for (InventoryHolder side : new InventoryHolder[]{dc.getLeftSide(), dc.getRightSide()})
                    if (side instanceof Chest s && !s.getLocation().equals(b.getLocation())) out.add(s);
            }
        }
        return out;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        // Розбита скриня — скарб «знайдено» тим, хто її розбив (якщо це не автор).
        Block b = e.getBlock();
        if (!isTreasureBlock(b)) return;
        Container c = (Container) b.getState();
        String v = c.getPersistentDataContainer().get(ownerKey, PersistentDataType.STRING);
        if (v == null) return;
        String[] f = v.split(";", 2);
        if (f[0].equals(e.getPlayer().getUniqueId().toString())) return;
        String owner = f.length > 1 ? f[1] : "?";
        Msg.broadcast("treasure-found", "finder", e.getPlayer().getName(), "owner", owner);
        History.add("🗺", e.getPlayer().getName() + " знайшов скарб гравця " + owner);
    }

    private ItemStack map(Player author, Location at) {
        MapView view = plugin.getServer().createMap(at.getWorld());
        view.setScale(MapView.Scale.NORMAL);
        // центр трохи зміщено, щоб хрестик не був рівно посередині
        view.setCenterX(at.getBlockX() + (int) ((Math.random() - 0.5) * 160));
        view.setCenterZ(at.getBlockZ() + (int) ((Math.random() - 0.5) * 160));
        view.setTrackingPosition(true);
        ItemStack it = ItemStack.of(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) it.getItemMeta();
        meta.setMapView(view);
        meta.itemName(Msg.item("<gold>Карта скарбу"));
        meta.lore(List.of(Msg.item("<gray>Сховав: <white>" + author.getName())));
        it.setItemMeta(meta);
        it.setData(DataComponentTypes.MAP_DECORATIONS, MapDecorations.mapDecorations(Map.of("treasure",
                MapDecorations.decorationEntry(MapCursor.Type.RED_X, at.getBlockX() + 0.5, at.getBlockZ() + 0.5, 180f))));
        return it;
    }
}
