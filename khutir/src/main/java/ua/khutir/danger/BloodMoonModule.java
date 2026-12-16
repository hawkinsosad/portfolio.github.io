package ua.khutir.danger;

import net.kyori.adventure.bossbar.BossBar;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.History;
import ua.khutir.core.Module;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Кривавий місяць: іноді вночі мобів стає більше і вони краще вдягнені, але й луту більше.
 * Моби, як і завжди, з'являються тільки в темряві — освітлена база в безпеці. Не буває в ніч орди.
 */
public final class BloodMoonModule extends Module {
    private long checkedNight = -1;
    private boolean active;
    private BossBar bar;

    public BloodMoonModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "blood-moon"; }
    @Override public String title() { return "Кривавий місяць"; }

    @Override
    protected void onEnable() {
        Msg.def("blood-start", "<dark_red>🌕 Сходить кривавий місяць… <gray>Мобів більше, але й здобич щедріша.");
        Msg.def("blood-end", "<gray>🌕 Кривавий місяць зайшов. Ви вижили!");
        bar = BossBar.bossBar(Msg.item("<dark_red>🌕 Кривавий місяць"), 1f, BossBar.Color.RED, BossBar.Overlay.PROGRESS);
        active = false;
        checkedNight = -1;
        every(200, this::tick);
    }

    @Override
    protected void onDisable() {
        for (var p : plugin.getServer().getOnlinePlayers()) p.hideBossBar(bar);
    }

    public boolean isActive() {
        return active;
    }

    private void tick() {
        World w = Night.overworld();
        if (w == null) return;
        long idx = Night.nightIndex(w);
        if (Night.isNight(w)) {
            if (checkedNight != idx) {
                checkedNight = idx;
                HordesModule hordes = plugin.modules().active(HordesModule.class);
                boolean hordeNight = hordes != null && hordes.isHordeNight(idx);
                if (!hordeNight && w.getDifficulty() != Difficulty.PEACEFUL
                        && ThreadLocalRandom.current().nextDouble() < sec().getDouble("chance", 0.1)) {
                    active = true;
                    Msg.broadcast("blood-start");
                    for (Player p : w.getPlayers()) p.playSound(p.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.4f, 0.6f);
                }
            }
            if (active) {
                bar.progress((float) Math.max(0, Math.min(1, (23000 - w.getTime()) / 10000.0)));
                for (Player p : w.getPlayers()) p.showBossBar(bar);
            }
        } else if (active) {
            active = false;
            Msg.broadcast("blood-end");
            History.add("🌕", "Сервер пережив кривавий місяць");
            for (var p : plugin.getServer().getOnlinePlayers()) p.hideBossBar(bar);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (!active || e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL || !(e.getEntity() instanceof Monster m)) return;
        if (m.getWorld().getEnvironment() != World.Environment.NORMAL) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        gear(m);
        // Додатковий моб на тому ж (темному) місці — reason CUSTOM, тож ланцюжка не буде
        if (r.nextDouble() < sec().getDouble("extra-spawn-chance", 0.5)) {
            Location l = e.getLocation();
            later(1, () -> {
                if (l.getBlock().getLightFromBlocks() > 0) return;
                Entity extra = l.getWorld().spawnEntity(l, m.getType(), CreatureSpawnEvent.SpawnReason.CUSTOM);
                if (extra instanceof Monster em) gear(em);
            });
        }
    }

    private static void gear(Monster m) {
        if (!(m instanceof Zombie || m instanceof AbstractSkeleton)) return;
        ThreadLocalRandom r = ThreadLocalRandom.current();
        EntityEquipment eq = m.getEquipment();
        if (r.nextDouble() < 0.35) {
            eq.setHelmet(ItemStack.of(r.nextBoolean() ? Material.CHAINMAIL_HELMET : Material.IRON_HELMET));
            eq.setHelmetDropChance(0.05f);
        }
        if (r.nextDouble() < 0.25) {
            eq.setChestplate(ItemStack.of(r.nextBoolean() ? Material.CHAINMAIL_CHESTPLATE : Material.IRON_CHESTPLATE));
            eq.setChestplateDropChance(0.05f);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(EntityDeathEvent e) {
        if (!active || !(e.getEntity() instanceof Monster) || e.getEntity().getKiller() == null) return;
        if (ThreadLocalRandom.current().nextDouble() < sec().getDouble("double-loot-chance", 0.5)) {
            List<ItemStack> extra = new ArrayList<>();
            for (ItemStack it : e.getDrops()) {
                // броню та зброю не подвоюємо
                if (it.getType().getMaxDurability() == 0) extra.add(it.clone());
            }
            e.getDrops().addAll(extra);
        }
        e.setDroppedExp((int) Math.round(e.getDroppedExp() * 1.5));
    }
}
