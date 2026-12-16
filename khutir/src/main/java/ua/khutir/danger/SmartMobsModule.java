package ua.khutir.danger;

import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Vector;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.Module;
import ua.khutir.core.Time;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Моби розумнішають з часом: щотижня трохи більше здоров'я й шкоди (до межі); зомбі ламають двері;
 * павуки плетуть павутину; скелети тримають дистанцію, а деякі стріляють вогняними стрілами.
 */
public final class SmartMobsModule extends Module {
    private NamespacedKey scaledKey, fireKey, hpMod, dmgMod;
    private final Set<UUID> archers = new HashSet<>();
    private final Map<Block, Long> webs = new HashMap<>();

    public SmartMobsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "smart-mobs"; }
    @Override public String title() { return "Розумніші моби"; }

    @Override
    protected void onEnable() {
        scaledKey = key("mob_scaled");
        fireKey = key("fire_archer");
        hpMod = key("weekly_health");
        dmgMod = key("weekly_damage");
        Msg.def("mobs-web", "<gray>🕸 Павук обплутав тебе павутиною!");
        every(15, this::skeletonTick);
        every(20, this::webTick);
    }

    @Override
    protected void onDisable() {
        for (Block b : webs.keySet()) if (b.getType() == Material.COBWEB) b.setType(Material.AIR);
        webs.clear();
        archers.clear();
    }

    /** Поточний бонус (0.05 = +5%). */
    public double bonus() {
        double per = sec().getDouble("per-week", 0.05), cap = sec().getDouble("max-bonus", 0.5);
        return Math.min(cap, per * Time.weeksSinceStart());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!(e.getEntity() instanceof Monster m) || m instanceof Wither || m instanceof Warden) return;
        if (m.getPersistentDataContainer().has(scaledKey)) return;
        m.getPersistentDataContainer().set(scaledKey, PersistentDataType.BYTE, (byte) 1);
        double b = bonus();
        if (b > 0) {
            add(m, Attribute.MAX_HEALTH, hpMod, b);
            add(m, Attribute.ATTACK_DAMAGE, dmgMod, b);
            AttributeInstance hp = m.getAttribute(Attribute.MAX_HEALTH);
            if (hp != null) m.setHealth(hp.getValue());
        }
        if (m instanceof Zombie z && sec().getBoolean("zombies-break-doors", true) && z.supportsBreakingDoors()) z.setCanBreakDoors(true);
        if (m instanceof AbstractSkeleton && ThreadLocalRandom.current().nextDouble() < sec().getDouble("fire-archer-chance", 0.2)) {
            m.getPersistentDataContainer().set(fireKey, PersistentDataType.BYTE, (byte) 1);
        }
    }

    private static void add(LivingEntity e, Attribute a, NamespacedKey k, double v) {
        AttributeInstance inst = e.getAttribute(a);
        if (inst == null) return;
        inst.removeModifier(k);
        inst.addModifier(new AttributeModifier(k, v, AttributeModifier.Operation.MULTIPLY_SCALAR_1));
    }

    // ── Вогняні стріли ──
    @EventHandler(ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (e.getEntity() instanceof AbstractSkeleton s && s.getPersistentDataContainer().has(fireKey)) {
            e.getProjectile().setFireTicks(200);
        }
    }

    // ── Скелети тримають дистанцію ──
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent e) {
        if (e.getEntity() instanceof AbstractSkeleton s && e.getTarget() instanceof Player) archers.add(s.getUniqueId());
    }

    private void skeletonTick() {
        if (!sec().getBoolean("skeletons-keep-distance", true)) return;
        for (Iterator<UUID> it = archers.iterator(); it.hasNext(); ) {
            if (!(plugin.getServer().getEntity(it.next()) instanceof AbstractSkeleton s) || !s.isValid()
                    || !(s.getTarget() instanceof Player p) || !p.isValid() || p.getWorld() != s.getWorld()) {
                it.remove();
                continue;
            }
            double d = s.getLocation().distance(p.getLocation());
            if (d > 5 || !s.hasLineOfSight(p)) continue;
            Vector away = s.getLocation().toVector().subtract(p.getLocation().toVector()).setY(0);
            if (away.lengthSquared() < 0.01) continue;
            Location dest = s.getLocation().add(away.normalize().multiply(6));
            s.getPathfinder().moveTo(dest, 1.25);
        }
    }

    // ── Павутина ──
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpiderHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof Spider) || !(e.getEntity() instanceof Player p)) return;
        if (ThreadLocalRandom.current().nextDouble() > sec().getDouble("spider-web-chance", 0.1)) return;
        Block b = p.getLocation().getBlock();
        if (!b.getType().isAir()) return;
        b.setType(Material.COBWEB);
        webs.put(b, System.currentTimeMillis() + 8000);
        Msg.actionBar(p, "mobs-web");
    }

    private void webTick() {
        long now = System.currentTimeMillis();
        webs.entrySet().removeIf(en -> {
            if (en.getValue() > now) return false;
            if (en.getKey().getType() == Material.COBWEB) en.getKey().setType(Material.AIR);
            return true;
        });
    }
}
