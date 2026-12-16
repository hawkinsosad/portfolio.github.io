package ua.khutir.travel;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.vehicle.VehicleDestroyEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import ua.khutir.Keys;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.Module;
import ua.khutir.util.Items;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Вітрильні човни: прапор на човні — це вітрило. Попутний вітер штовхає човен уперед,
 * зустрічний — трохи гальмує. Напрям вітру змінюється з часом, у дощ і грозу вітер сильніший.
 */
public final class SailsModule extends Module {
    private NamespacedKey sailKey;
    private final Set<UUID> tracked = new HashSet<>();
    private final Map<UUID, ItemDisplay> sails = new HashMap<>();
    private double windAngle = ThreadLocalRandom.current().nextDouble(360);
    private int tick;

    public SailsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "sails"; }
    @Override public String title() { return "Вітрильні човни"; }

    @Override
    protected void onEnable() {
        sailKey = key("sail");
        Msg.def("sail-set", "<green>⛵ Вітрило піднято! <gray>Попутний вітер штовхатиме човен.");
        Msg.def("sail-removed", "<gray>Вітрило знято.");
        Msg.def("sail-wind", "<white>🌬 Вітер <wind> <dark_gray>| сила: <strength>");
        every(2, this::sailTick);
        every(20L * 60 * 15, () -> windAngle = (windAngle + ThreadLocalRandom.current().nextDouble(-60, 60) + 360) % 360);
        for (World w : plugin.getServer().getWorlds())
            for (Boat b : w.getEntitiesByClass(Boat.class)) if (hasSail(b)) tracked.add(b.getUniqueId());
    }

    @Override
    protected void onDisable() {
        for (ItemDisplay d : sails.values()) d.remove();
        sails.clear();
        tracked.clear();
    }

    private boolean hasSail(Boat b) {
        return b.getPersistentDataContainer().has(sailKey);
    }

    private ItemStack sail(Boat b) {
        byte[] raw = b.getPersistentDataContainer().get(sailKey, PersistentDataType.BYTE_ARRAY);
        return raw == null ? null : ItemStack.deserializeBytes(raw);
    }

    private double strength(World w) {
        return w.isThundering() ? 2.0 : w.hasStorm() ? 1.5 : 1.0;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !(e.getRightClicked() instanceof Boat boat)) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (Tag.ITEMS_BANNERS.isTagged(hand.getType()) && !hasSail(boat)) {
            e.setCancelled(true);
            ItemStack one = hand.clone();
            one.setAmount(1);
            boat.getPersistentDataContainer().set(sailKey, PersistentDataType.BYTE_ARRAY, one.serializeAsBytes());
            Items.consumeOne(p);
            tracked.add(boat.getUniqueId());
            Msg.send(p, "sail-set");
        } else if (hand.getType() == Material.SHEARS && hasSail(boat)) {
            e.setCancelled(true);
            Items.give(p, sail(boat));
            boat.getPersistentDataContainer().remove(sailKey);
            removeDisplay(boat.getUniqueId());
            tracked.remove(boat.getUniqueId());
            Msg.send(p, "sail-removed");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDestroy(VehicleDestroyEvent e) {
        if (!(e.getVehicle() instanceof Boat boat) || !hasSail(boat)) return;
        ItemStack s = sail(boat);
        if (s != null) boat.getWorld().dropItemNaturally(boat.getLocation(), s);
        boat.getPersistentDataContainer().remove(sailKey);
        removeDisplay(boat.getUniqueId());
        tracked.remove(boat.getUniqueId());
    }

    @EventHandler
    public void onLoad(EntitiesLoadEvent e) {
        for (Entity en : e.getEntities()) if (en instanceof Boat b && hasSail(b)) tracked.add(b.getUniqueId());
    }

    private void removeDisplay(UUID id) {
        ItemDisplay d = sails.remove(id);
        if (d != null) d.remove();
    }

    private void sailTick() {
        tick++;
        for (Iterator<UUID> it = tracked.iterator(); it.hasNext(); ) {
            UUID id = it.next();
            if (!(plugin.getServer().getEntity(id) instanceof Boat boat) || !boat.isValid()) {
                removeDisplay(id);
                it.remove();
                continue;
            }
            float yaw = boat.getLocation().getYaw();
            Location at = boat.getLocation().add(0, 1.55, 0);
            at.setYaw(yaw + 90);
            at.setPitch(0);
            ItemDisplay d = sails.get(id);
            if (d == null || !d.isValid()) {
                ItemStack banner = sail(boat);
                if (banner == null) continue;
                d = boat.getWorld().spawn(at, ItemDisplay.class, disp -> {
                    disp.setItemStack(banner);
                    disp.setPersistent(false);
                    disp.setTeleportDuration(2);
                    disp.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
                    disp.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                            new Vector3f(1.1f, 1.1f, 1.1f), new AxisAngle4f()));
                    disp.getPersistentDataContainer().set(Keys.DISPLAY, PersistentDataType.BYTE, (byte) 1);
                });
                sails.put(id, d);
            } else {
                d.teleport(at);
            }
            push(boat, yaw);
        }
    }

    private void push(Boat boat, float yaw) {
        if (boat.getPassengers().isEmpty() || !(boat.getPassengers().getFirst() instanceof Player p)) return;
        if (boat.getStatus() != Boat.Status.IN_WATER) return;
        double rad = Math.toRadians(yaw), wrad = Math.toRadians(windAngle);
        Vector fwd = new Vector(-Math.sin(rad), 0, Math.cos(rad));
        Vector wind = new Vector(-Math.sin(wrad), 0, Math.cos(wrad));
        double dot = fwd.dot(wind);
        double str = strength(boat.getWorld());
        Vector v = boat.getVelocity();
        double hs = Math.hypot(v.getX(), v.getZ());
        double max = sec().getDouble("max-speed", 0.55);
        if (dot > 0.2 && hs > 0.05 && hs < max) {
            v.add(fwd.multiply(sec().getDouble("push", 0.012) * dot * str));
            boat.setVelocity(v);
        } else if (dot < -0.5 && hs > 0.1) {
            double k = 1 - 0.015 * str * -dot;
            boat.setVelocity(new Vector(v.getX() * k, v.getY(), v.getZ() * k));
        }
        if (tick % 20 == 0) {
            String w = dot > 0.5 ? "<green>попутний" : dot > -0.3 ? "<yellow>боковий" : "<red>зустрічний";
            String s = str >= 2 ? "буря" : str >= 1.5 ? "сильний" : "помірний";
            Msg.actionBar(p, "sail-wind", "wind", w.replace("<green>", "").replace("<yellow>", "").replace("<red>", ""), "strength", s);
        }
    }
}
