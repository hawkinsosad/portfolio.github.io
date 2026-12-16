package ua.khutir.villagers;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.Module;
import ua.khutir.util.Hints;

/** Мандрівний торговець при першій розмові з гравцем розповідає плітку — куди варто сходити. */
public final class GossipModule extends Module {
    private NamespacedKey told;

    public GossipModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "gossip"; }
    @Override public String title() { return "Плітки торговця"; }

    @Override
    protected void onEnable() {
        told = key("gossip_told");
        Msg.def("gossip", "<dark_aqua>🗣 Торговець шепоче: <white>«Кажуть, <hint>…»");
        Msg.def("gossip-none", "<dark_aqua>🗣 Торговець: <white>«Нічого цікавого поблизу не чув.»");
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTalk(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !(e.getRightClicked() instanceof WanderingTrader t)) return;
        Player p = e.getPlayer();
        String list = t.getPersistentDataContainer().getOrDefault(told, PersistentDataType.STRING, "");
        String id = p.getUniqueId().toString();
        if (list.contains(id)) return;
        t.getPersistentDataContainer().set(told, PersistentDataType.STRING, list + id + ";");
        later(10, () -> {
            if (!p.isOnline()) return;
            String hint = Hints.randomHint(t.getLocation(), sec().getInt("radius-chunks", 40));
            if (hint == null) Msg.send(p, "gossip-none");
            else Msg.send(p, "gossip", "hint", hint);
        });
    }
}
