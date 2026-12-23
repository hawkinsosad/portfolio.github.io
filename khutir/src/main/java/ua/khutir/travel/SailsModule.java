package ua.khutir.travel;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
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
import ua.khutir.core.ResourcePack;
import ua.khutir.util.Items;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Вітрильні човни: прапор на човні — це вітрило на щоглі біля корми. Попутний вітер штовхає човен уперед,
 * зустрічний — трохи гальмує. Напрям вітру змінюється з часом, у дощ і грозу вітер сильніший.
 *
 * Човен із гравцем рухає сам клієнт, тож вітрило, яке телепортується слідом, завжди відстає. Тому, поки є кермувальник,
 * щогла «їде» верхи на ньому (пасажир гравця) — клієнт малює її точно разом із човном. Порожній човен — звичайні телепорти.
 */
public final class SailsModule extends Module {
    private NamespacedKey sailKey;
    private final Set<UUID> tracked = new HashSet<>();
    private final Map<UUID, Rig> sails = new HashMap<>();
    private double windAngle = ThreadLocalRandom.current().nextDouble(360);
    private int tick;
    /** Щогла за спинами пасажирів, на кормі. Висоти — від низу човна, у блоках. */
    private static final double MAST_BACK = -0.97, MAST_BOTTOM = 0.1, CLOTH_BOTTOM = 0.72;
    private static final float MAST_SCALE = 2f, CLOTH_SCALE = 1.25f;
    /** Гравець виконав команду (можливо, телепорт): на мить знімаємо щоглу, бо гравця з «пасажиром» не телепортує. */
    private final Map<UUID, Integer> pause = new HashMap<>();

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
        for (Rig g : sails.values()) g.remove();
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
        Rig g = sails.remove(id);
        if (g != null) g.remove();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        for (Rig g : sails.values()) if (e.getPlayer().getUniqueId().equals(g.driver)) {
            g.dismount();
            pause.put(e.getPlayer().getUniqueId(), tick + 60);
        }
    }

    private static Player driver(Boat b) {
        return !b.getPassengers().isEmpty() && b.getPassengers().getFirst() instanceof Player p ? p : null;
    }

    private final class Rig {
        ItemDisplay mast, cloth;
        UUID driver;
        double up = Double.NaN, forward;
        Location last;
        // хід човна
        double px, pz, pyaw, speed;
        int straight;

        void remove() {
            for (ItemDisplay d : new ItemDisplay[]{mast, cloth}) if (d != null) d.remove();
            mast = cloth = null;
        }

        boolean valid(Boat b) {
            return mast != null && mast.isValid() && mast.getWorld() == b.getWorld() && cloth.isValid() && cloth.getWorld() == b.getWorld();
        }

        void dismount() {
            driver = null;
            last = null;
            if (mast != null) mast.leaveVehicle();
            if (cloth != null) cloth.leaveVehicle();
        }

        private ItemDisplay make(Boat b, ItemStack item) {
            Location at = b.getLocation();
            at.setPitch(0);
            return b.getWorld().spawn(at, ItemDisplay.class, d -> {
                d.setItemStack(item);
                d.setPersistent(false);
                d.setTeleportDuration(2);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                d.getPersistentDataContainer().set(Keys.DISPLAY, PersistentDataType.BYTE, (byte) 1);
            });
        }

        /** up/forward — де низ човна відносно точки, до якої прив'язані моделі. */
        private void offset(double up, double forward) {
            if (Math.abs(up - this.up) < 0.03 && Math.abs(forward - this.forward) < 0.03) return;
            this.up = up;
            this.forward = forward;
            // простір трансформації: +Z — вперед; центр моделі на пів її висоти вище від низу
            shape(mast, up + MAST_BOTTOM + MAST_SCALE / 2, forward + MAST_BACK, MAST_SCALE);
            shape(cloth, up + CLOTH_BOTTOM + CLOTH_SCALE / 2, forward + MAST_BACK, CLOTH_SCALE);
        }

        private void shape(ItemDisplay d, double y, double z, float scale) {
            d.setTransformation(new Transformation(new Vector3f(0, (float) y, (float) z), new AxisAngle4f(),
                    new Vector3f(scale, scale, scale), new AxisAngle4f()));
        }

        void update(Boat b) {
            if (!valid(b)) {
                remove();
                ItemStack banner = sail(b);
                if (banner == null) return;
                driver = null;
                last = null;
                up = Double.NaN;
                mast = make(b, ResourcePack.active() ? ResourcePack.displayItem("sail_mast") : ItemStack.empty());
                cloth = make(b, banner);
            }
            float yaw = b.getLocation().getYaw();
            Player p = driver(b);
            if (p != null && pause.getOrDefault(p.getUniqueId(), 0) > tick) p = null;
            if (p != null) {
                if (!p.getUniqueId().equals(driver) || !p.equals(mast.getVehicle()) || !p.equals(cloth.getVehicle())) {
                    dismount();
                    driver = p.getUniqueId();
                    p.addPassenger(mast);
                    p.addPassenger(cloth);
                }
                mast.setRotation(yaw, 0);
                cloth.setRotation(yaw, 0);
                // де сидить кермувальник відносно човна (так само рахує клієнт)
                double seat = b.getPassengers().size() > 1 ? 0.2 : b instanceof ChestBoat ? 0.15 : 0;
                offset(b.getLocation().getY() - p.getLocation().getY() - p.getHeight(), -seat);
            } else {
                if (driver != null) dismount();
                offset(0, 0);
                Location at = b.getLocation();
                at.setPitch(0);
                if (at.equals(last)) return;
                last = at.clone();
                mast.teleport(at);
                cloth.teleport(at);
            }
        }
    }

    private void sailTick() {
        tick++;
        pause.values().removeIf(t -> t <= tick);
        for (Iterator<UUID> it = tracked.iterator(); it.hasNext(); ) {
            UUID id = it.next();
            if (!(plugin.getServer().getEntity(id) instanceof Boat boat) || !boat.isValid()) {
                removeDisplay(id);
                it.remove();
                continue;
            }
            Rig g = sails.computeIfAbsent(id, k -> new Rig());
            g.update(boat);
            wind(boat, g);
        }
    }

    /**
     * Вітер. Швидкість човна знає лише клієнт гравця, тож міряємо справжній рух і поправляємо його рідко й м'яко:
     * тільки коли гравець гребе вперед і пливе рівно. На поворотах не втручаємося — інакше човен смикається.
     */
    private void wind(Boat boat, Rig g) {
        Location l = boat.getLocation();
        double dx = l.getX() - g.px, dz = l.getZ() - g.pz, turn = Math.abs(((l.getYaw() - g.pyaw) % 360 + 540) % 360 - 180);
        g.px = l.getX();
        g.pz = l.getZ();
        g.pyaw = l.getYaw();
        double now = Math.hypot(dx, dz) / 2; // тік модуля — 2 ігрові тіки
        Player p = driver(boat);
        if (p == null || now > 2 || boat.getStatus() != Boat.Status.IN_WATER) {
            g.straight = 0;
            g.speed = 0;
            return;
        }
        g.speed += (now - g.speed) * 0.3; // пакети руху приходять нерівномірно
        double rad = Math.toRadians(l.getYaw());
        Vector fwd = new Vector(-Math.sin(rad), 0, Math.cos(rad));
        double wrad = Math.toRadians(windAngle);
        double dot = fwd.dot(new Vector(-Math.sin(wrad), 0, Math.cos(wrad)));
        double str = strength(boat.getWorld());
        if (tick % 10 == 0) {
            String w = dot > 0.5 ? "попутний" : dot > -0.3 ? "боковий" : "зустрічний";
            Msg.actionBar(p, "sail-wind", "wind", w, "strength", str >= 2 ? "буря" : str >= 1.5 ? "сильний" : "помірний");
        }
        boolean steady = turn < 1.5 && p.getCurrentInput().isForward() && g.speed > 0.2
                && dx * fwd.getX() + dz * fwd.getZ() > 0.95 * Math.hypot(dx, dz);
        g.straight = steady ? g.straight + 1 : 0;
        if (g.straight < 8 || g.straight % 2 != 0) return;
        double plain = 0.4, target;
        if (dot > 0.2) target = Math.min(sec().getDouble("max-speed", 0.55), plain + 0.1 * dot * str);
        else if (dot < -0.5) target = Math.max(sec().getDouble("min-speed", 0.33), plain + 0.05 * dot * str);
        else return;
        double v = Math.max(g.speed - 0.02, Math.min(g.speed + 0.02, target)); // розганяємось поступово
        boat.setVelocity(fwd.multiply(v).setY(boat.getVelocity().getY()));
    }
}
