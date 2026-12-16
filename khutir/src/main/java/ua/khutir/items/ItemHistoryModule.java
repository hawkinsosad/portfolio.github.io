package ua.khutir.items;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.History;
import ua.khutir.core.Module;
import ua.khutir.util.Items;

import java.util.*;

/**
 * Історія предмета: інструменти й зброя «пам'ятають», скільки мобів убили, блоків видобули, риби впіймали.
 * Лічильники накопичуються в пам'яті й записуються на предмет раз на 20 с або при зміні предмета в руці —
 * щоб предмет не «смикався» в руці на кожен удар.
 */
public final class ItemHistoryModule extends Module {
    private static final class Buffer {
        int slot;
        Material type;
        int kills, mined, fish;
    }

    private final Map<UUID, Buffer> buffers = new HashMap<>();
    private NamespacedKey killsKey, minedKey, fishKey, linesKey, legendKey;

    public ItemHistoryModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "item-history"; }
    @Override public String title() { return "Історія предметів"; }

    @Override
    protected void onEnable() {
        killsKey = key("hist_kills");
        minedKey = key("hist_mined");
        fishKey = key("hist_fish");
        linesKey = key("hist_lines");
        legendKey = key("hist_legend");
        Msg.def("item-legend", "<gold>✦ <white><player></white>: предмет «<item>» став легендарним!");
        every(400, () -> {
            for (Player p : plugin.getServer().getOnlinePlayers()) flush(p);
        });
    }

    @Override
    protected void onDisable() {
        for (Player p : plugin.getServer().getOnlinePlayers()) flush(p);
        buffers.clear();
    }

    private static boolean trackable(ItemStack it) {
        if (Items.isEmpty(it) || CustomItems.isCustom(it)) return false;
        return it.getType().getMaxDurability() > 0;
    }

    private Buffer buffer(Player p) {
        int slot = p.getInventory().getHeldItemSlot();
        ItemStack hand = p.getInventory().getItemInMainHand();
        Buffer b = buffers.get(p.getUniqueId());
        if (b != null && (b.slot != slot || b.type != hand.getType())) {
            flush(p);
            b = null;
        }
        if (b == null) {
            b = new Buffer();
            b.slot = slot;
            b.type = hand.getType();
            buffers.put(p.getUniqueId(), b);
        }
        return b;
    }

    private void flush(Player p) {
        Buffer b = buffers.remove(p.getUniqueId());
        if (b == null || (b.kills == 0 && b.mined == 0 && b.fish == 0)) return;
        ItemStack it = p.getInventory().getItem(b.slot);
        if (it == null || it.getType() != b.type || !trackable(it)) return;
        ItemMeta meta = it.getItemMeta();
        PersistentDataContainer pdc = meta.getPersistentDataContainer();
        int kills = pdc.getOrDefault(killsKey, PersistentDataType.INTEGER, 0) + b.kills;
        int mined = pdc.getOrDefault(minedKey, PersistentDataType.INTEGER, 0) + b.mined;
        int fish = pdc.getOrDefault(fishKey, PersistentDataType.INTEGER, 0) + b.fish;
        pdc.set(killsKey, PersistentDataType.INTEGER, kills);
        pdc.set(minedKey, PersistentDataType.INTEGER, mined);
        pdc.set(fishKey, PersistentDataType.INTEGER, fish);

        boolean legend = kills >= sec().getInt("legend-kills", 1000) || mined >= sec().getInt("legend-mined", 10000)
                || fish >= sec().getInt("legend-fish", 500);
        boolean newLegend = legend && !pdc.has(legendKey);
        if (newLegend) pdc.set(legendKey, PersistentDataType.BYTE, (byte) 1);

        // Наші рядки — завжди в кінці опису; решту опису не чіпаємо
        List<Component> lore = meta.hasLore() ? new ArrayList<>(meta.lore()) : new ArrayList<>();
        int old = pdc.getOrDefault(linesKey, PersistentDataType.INTEGER, 0);
        for (int i = 0; i < old && !lore.isEmpty(); i++) lore.removeLast();
        List<Component> ours = new ArrayList<>();
        if (pdc.has(legendKey)) ours.add(Msg.item("<gold>✦ Легендарний предмет"));
        if (kills > 0) ours.add(Msg.item("<gray>⚔ Убито мобів: <white>" + kills));
        if (mined > 0) ours.add(Msg.item("<gray>⛏ Видобуто блоків: <white>" + mined));
        if (fish > 0) ours.add(Msg.item("<gray>🎣 Виловлено: <white>" + fish));
        lore.addAll(ours);
        pdc.set(linesKey, PersistentDataType.INTEGER, ours.size());
        meta.lore(lore);
        it.setItemMeta(meta);

        if (newLegend) {
            String name = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(it.effectiveName());
            Msg.broadcast("item-legend", "player", p.getName(), "item", name);
            History.add("✦", p.getName() + ": «" + name + "» став легендарним предметом");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onKill(EntityDeathEvent e) {
        Player p = e.getEntity().getKiller();
        if (p == null || e.getEntity() instanceof Player || !trackable(p.getInventory().getItemInMainHand())) return;
        buffer(p).kills++;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        ItemStack hand = e.getPlayer().getInventory().getItemInMainHand();
        if (!trackable(hand) || !(hand.getItemMeta() instanceof Damageable)) return;
        if (e.getBlock().getType().getHardness() <= 0) return; // трава, квіти тощо не рахуються
        buffer(e.getPlayer()).mined++;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent e) {
        if (e.getState() != PlayerFishEvent.State.CAUGHT_FISH) return;
        if (e.getHand() == null || e.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        if (!trackable(e.getPlayer().getInventory().getItemInMainHand())) return;
        buffer(e.getPlayer()).fish++;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHeld(PlayerItemHeldEvent e) {
        flush(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        flush(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent e) {
        buffers.remove(e.getEntity().getUniqueId());
    }
}
