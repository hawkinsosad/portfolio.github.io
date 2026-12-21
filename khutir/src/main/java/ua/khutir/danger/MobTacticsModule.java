package ua.khutir.danger;

import org.bukkit.Sound;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.Module;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Тактика мобів: вдарив зомбі — сусідні зомбі йдуть йому на допомогу. */
public final class MobTacticsModule extends Module {
    private final Map<UUID, Long> helpCooldown = new HashMap<>();

    public MobTacticsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "mob-tactics"; }
    @Override public String title() { return "Тактика мобів"; }

    @Override
    protected void onEnable() {
        Msg.def("tactics-help", "<gray>Зомбі покликав підмогу…");
    }

    @Override
    protected void onDisable() {
        helpCooldown.clear();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Zombie victim) || victim instanceof PigZombie) return;
        if (!sec().getBoolean("zombie-call-help.enabled", true)) return;
        Player p = e.getDamager() instanceof Player pl ? pl
                : e.getDamager() instanceof Projectile pr && pr.getShooter() instanceof Player pl2 ? pl2 : null;
        if (p == null) return;
        long now = System.currentTimeMillis();
        Long cd = helpCooldown.get(victim.getUniqueId());
        if (cd != null && cd > now) return;
        helpCooldown.put(victim.getUniqueId(), now + 5000);
        double r = sec().getDouble("zombie-call-help.radius", 14);
        int called = 0;
        for (Zombie z : victim.getWorld().getNearbyEntitiesByType(Zombie.class, victim.getLocation(), r)) {
            if (z == victim || z instanceof PigZombie || z.getTarget() != null) continue;
            z.setTarget(p);
            called++;
        }
        if (called > 0) {
            victim.getWorld().playSound(victim, Sound.ENTITY_ZOMBIE_AMBIENT, 1.2f, 0.6f);
            Msg.actionBar(p, "tactics-help");
        }
        if (helpCooldown.size() > 2000) helpCooldown.values().removeIf(t -> t < now);
    }
}
