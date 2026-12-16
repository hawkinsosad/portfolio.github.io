package ua.khutir.danger;

import com.destroystokyo.paper.event.entity.EnderDragonFireballHitEvent;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.projectiles.ProjectileSource;
import org.bukkit.util.Vector;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.History;
import ua.khutir.core.Module;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Дракон сильніший:
 *  • 50% здоров'я — кличе ендермітів-охоронців;
 *  • 25% — лютує: дихання ширше, полює частіше;
 *  • полює на гравця, що завдав найбільше шкоди: стріляє в нього вогняними кулями і відкидає сильніше.
 * Колони й кристали не чіпаються — дракона можна прикликати знову, як у ванілі.
 */
public final class DragonModule extends Module {
    private static final class Fight {
        final Map<UUID, Double> damage = new HashMap<>();
        boolean phase50, phase25;
        long lastHunt;
    }

    private final Map<UUID, Fight> fights = new HashMap<>();

    public DragonModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "dragon"; }
    @Override public String title() { return "Сильніший дракон"; }

    @Override
    protected void onEnable() {
        Msg.def("dragon-phase50", "<dark_purple>🐉 Дракон кличе охоронців!");
        Msg.def("dragon-phase25", "<dark_red>🐉 Дракон лютує! <gray>Його дихання стало ширшим.");
        Msg.def("dragon-hunt", "<red>🐉 Дракон полює на тебе!");
        Msg.def("dragon-killed", "<gold>🐉 Дракона переможено! <gray>Найбільше шкоди завдав <white><player></white>.");
        fights.clear();
        every(20, this::huntTick);
    }

    private static EnderDragon dragonOf(Entity e) {
        if (e instanceof EnderDragon d) return d;
        if (e instanceof EnderDragonPart part) return part.getParent();
        return null;
    }

    private static Player playerOf(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile pr) {
            ProjectileSource s = pr.getShooter();
            if (s instanceof Player p) return p;
        }
        return null;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDragonHit(EntityDamageByEntityEvent e) {
        EnderDragon dragon = dragonOf(e.getEntity());
        if (dragon != null) {
            Player p = playerOf(e.getDamager());
            if (p == null) return;
            Fight f = fights.computeIfAbsent(dragon.getUniqueId(), k -> new Fight());
            f.damage.merge(p.getUniqueId(), e.getFinalDamage(), Double::sum);
            double max = dragon.getAttribute(Attribute.MAX_HEALTH).getValue();
            double ratio = (dragon.getHealth() - e.getFinalDamage()) / max;
            if (!f.phase50 && ratio <= 0.5) {
                f.phase50 = true;
                announce(dragon, "dragon-phase50");
                summonGuards(dragon);
            }
            if (!f.phase25 && ratio <= 0.25) {
                f.phase25 = true;
                announce(dragon, "dragon-phase25");
            }
            return;
        }
        // Дракон б'є свого «улюбленця» — сильніше відкидання
        EnderDragon attacker = dragonOf(e.getDamager());
        if (attacker != null && e.getEntity() instanceof Player victim) {
            Fight f = fights.get(attacker.getUniqueId());
            if (f != null && victim.getUniqueId().equals(top(f))) {
                Vector push = victim.getLocation().toVector().subtract(attacker.getLocation().toVector()).setY(0);
                if (push.lengthSquared() > 0.01) {
                    Vector v = push.normalize().multiply(sec().getDouble("knockback", 1.6)).setY(0.9);
                    later(1, () -> victim.setVelocity(v));
                }
            }
        }
    }

    private void announce(EnderDragon d, String key) {
        for (Player p : d.getWorld().getPlayers()) Msg.send(p, key);
    }

    private void summonGuards(EnderDragon d) {
        World w = d.getWorld();
        Location center = d.getPodium() != null ? d.getPodium() : new Location(w, 0, 64, 0);
        int n = sec().getInt("guards", 6);
        ThreadLocalRandom r = ThreadLocalRandom.current();
        List<Player> near = new ArrayList<>();
        for (Player p : w.getPlayers()) if (p.getLocation().distanceSquared(center) < 120 * 120 && p.getGameMode() == GameMode.SURVIVAL) near.add(p);
        if (near.isEmpty()) return;
        for (int i = 0; i < n; i++) {
            Player target = near.get(r.nextInt(near.size()));
            Location l = target.getLocation().add(r.nextDouble(-5, 5), 0, r.nextDouble(-5, 5));
            l = w.getHighestBlockAt(l).getLocation().add(0.5, 1, 0.5);
            if (Math.abs(l.getY() - target.getLocation().getY()) > 6) l = target.getLocation();
            Endermite m = w.spawn(l, Endermite.class);
            m.setTarget(target);
            w.spawnParticle(Particle.PORTAL, l, 30, 0.3, 0.5, 0.3);
        }
    }

    private static UUID top(Fight f) {
        return f.damage.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
    }

    private void huntTick() {
        long now = System.currentTimeMillis();
        for (Iterator<Map.Entry<UUID, Fight>> it = fights.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            if (!(plugin.getServer().getEntity(en.getKey()) instanceof EnderDragon d) || !d.isValid() || d.isDead()) {
                it.remove();
                continue;
            }
            Fight f = en.getValue();
            long every = (f.phase25 ? sec().getInt("hunt-seconds-enraged", 10) : sec().getInt("hunt-seconds", 20)) * 1000L;
            if (now - f.lastHunt < every) continue;
            UUID topId = top(f);
            Player p = topId == null ? null : plugin.getServer().getPlayer(topId);
            if (p == null || p.getWorld() != d.getWorld() || p.getGameMode() != GameMode.SURVIVAL
                    || p.getLocation().distanceSquared(d.getLocation()) > 150 * 150) continue;
            f.lastHunt = now;
            Location from = d.getLocation().add(0, 2, 0);
            Vector dir = p.getEyeLocation().toVector().subtract(from.toVector()).normalize();
            from.add(dir.clone().multiply(6)); // за межами хітбокса дракона
            DragonFireball ball = d.getWorld().spawn(from, DragonFireball.class, b -> b.setShooter(d));
            ball.setDirection(dir.multiply(0.6));
            Msg.actionBar(p, "dragon-hunt");
            p.playSound(p.getLocation(), Sound.ENTITY_ENDER_DRAGON_GROWL, 0.8f, 1.2f);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreath(EnderDragonFireballHitEvent e) {
        if (!(e.getEntity().getShooter() instanceof EnderDragon d)) return;
        Fight f = fights.get(d.getUniqueId());
        if (f != null && f.phase25) {
            AreaEffectCloud c = e.getAreaEffectCloud();
            c.setRadius(c.getRadius() * (float) sec().getDouble("enraged-breath-scale", 1.5));
        }
    }

    @EventHandler
    public void onDeath(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof EnderDragon d)) return;
        Fight f = fights.remove(d.getUniqueId());
        UUID topId = f == null ? null : top(f);
        String name = topId == null ? "?" : Optional.ofNullable(plugin.getServer().getOfflinePlayer(topId).getName()).orElse("?");
        Msg.broadcast("dragon-killed", "player", name);
        int kills = data("history").get().getInt("dragon-kills", 0) + 1;
        data("history").get().set("dragon-kills", kills);
        if (!History.first("dragon", "🐉", "Перша перемога над драконом! Найбільше шкоди: " + name))
            History.add("🐉", "Дракона переможено вже " + kills + "-й раз. Найбільше шкоди: " + name);
    }
}
