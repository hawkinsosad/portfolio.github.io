package ua.khutir.villagers;

import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.World;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.entity.EntityBreedEvent;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.core.Module;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Учень: дитина жителів, коли виростає, отримує професію одного з батьків і одразу рівень «Учень» (2).
 * Торги — випадкові, як у будь-якого жителя цієї професії (нічого не копіюється).
 */
public final class ApprenticeModule extends Module {
    private NamespacedKey key;

    public ApprenticeModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "apprentice"; }
    @Override public String title() { return "Учні жителів"; }

    @Override
    protected void onEnable() {
        key = key("apprentice_of");
        every(600, this::growUp);
    }

    private static boolean hasJob(Villager v) {
        return v.getProfession() != Villager.Profession.NONE && v.getProfession() != Villager.Profession.NITWIT;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreed(EntityBreedEvent e) {
        if (!(e.getEntity() instanceof Villager child)) return;
        List<Villager.Profession> options = new ArrayList<>();
        if (e.getMother() instanceof Villager m && hasJob(m)) options.add(m.getProfession());
        if (e.getFather() instanceof Villager f && hasJob(f)) options.add(f.getProfession());
        if (options.isEmpty()) return;
        Villager.Profession p = options.get(ThreadLocalRandom.current().nextInt(options.size()));
        NamespacedKey k = Registry.VILLAGER_PROFESSION.getKey(p);
        if (k != null) child.getPersistentDataContainer().set(key, PersistentDataType.STRING, k.toString());
    }

    private void growUp() {
        for (World w : plugin.getServer().getWorlds()) {
            for (Villager v : w.getEntitiesByClass(Villager.class)) {
                String s = v.getPersistentDataContainer().get(key, PersistentDataType.STRING);
                if (s == null || !v.isAdult()) continue;
                v.getPersistentDataContainer().remove(key);
                if (v.getProfession() != Villager.Profession.NONE) continue; // уже знайшов роботу сам
                NamespacedKey k = NamespacedKey.fromString(s);
                Villager.Profession p = k == null ? null : Registry.VILLAGER_PROFESSION.get(k);
                if (p == null) continue;
                v.setProfession(p);
                v.setVillagerLevel(1);
                v.addTrades(2);
                v.increaseLevel(1);
                v.setVillagerExperience(Math.max(v.getVillagerExperience(), 10));
                w.spawnParticle(Particle.HAPPY_VILLAGER, v.getLocation().add(0, 1.8, 0), 12, 0.4, 0.4, 0.4);
            }
        }
    }
}
