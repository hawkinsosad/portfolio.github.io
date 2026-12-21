package ua.khutir.danger;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.*;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionType;
import org.bukkit.util.Vector;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.History;
import ua.khutir.core.Module;

import java.io.*;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Тактика мобів (ванільні моби, нова поведінка):
 * • шум (біг, бій, ламання блоків) приваблює монстрів поблизу, а присідання — ні;
 * • зомбі кличуть сусідів на допомогу;
 * • кріпер, якому заважає стіна, підриває її;
 * • зомбі прокопують мʼякі блоки (земля, пісок, гравій, листя), якщо до гравця не дійти;
 * • відьми підліковують монстрів поруч (нежиті — зіллям шкоди, решті — зіллям лікування);
 * • моб, що вбив гравця, отримує імʼя «Вбивця …», не зникає, збирає речі загиблого і віддає їх, коли його вбʼють.
 */
public final class MobTacticsModule extends Module {
    private NamespacedKey killerKey, lootKey, victimKey;
    private final Map<UUID, Long> heardUntil = new HashMap<>();
    private final Map<UUID, Long> witchCooldown = new HashMap<>();
    private final Map<UUID, Long> helpCooldown = new HashMap<>();
    private final Map<UUID, Location> lastPos = new HashMap<>();
    private final Map<UUID, Integer> stuck = new HashMap<>();
    private final Map<Block, int[]> digProgress = new HashMap<>(); // {прогрес, id сутності}
    private final Set<UUID> killers = new HashSet<>();

    private static final Set<Material> SOFT = EnumSet.of(
            Material.DIRT, Material.GRASS_BLOCK, Material.COARSE_DIRT, Material.ROOTED_DIRT, Material.PODZOL,
            Material.MYCELIUM, Material.DIRT_PATH, Material.FARMLAND, Material.MUD, Material.CLAY,
            Material.SAND, Material.RED_SAND, Material.GRAVEL, Material.SNOW_BLOCK,
            Material.OAK_LEAVES, Material.SPRUCE_LEAVES, Material.BIRCH_LEAVES, Material.JUNGLE_LEAVES,
            Material.ACACIA_LEAVES, Material.DARK_OAK_LEAVES, Material.MANGROVE_LEAVES, Material.CHERRY_LEAVES,
            Material.AZALEA_LEAVES, Material.FLOWERING_AZALEA_LEAVES, Material.HAY_BLOCK);

    public MobTacticsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "mob-tactics"; }
    @Override public String title() { return "Тактика мобів"; }

    @Override
    protected void onEnable() {
        killerKey = key("mob_killer");
        lootKey = key("mob_killer_loot");
        victimKey = key("mob_killer_victim");
        Msg.def("tactics-killer", "<red>☠ Тебе вбив <white><mob></white>. Він підбере твої речі й лишиться бродити поблизу — знайди його і забери все назад.");
        Msg.def("tactics-killer-slain", "<gold>⚔ <player> помстився за <victim>!");
        Msg.def("tactics-help", "<gray>Зомбі покликав підмогу…");
        every(10, this::noiseTick);
        every(20, this::creeperTick);
        every(20, this::digTick);
        every(40, this::witchTick);
        every(10, this::killerTick);
        // підхопити вбивць, які вже є у світі (після перезапуску)
        later(40, () -> {
            for (World w : plugin.getServer().getWorlds())
                for (Mob m : w.getEntitiesByClass(Mob.class))
                    if (m.getPersistentDataContainer().has(killerKey)) killers.add(m.getUniqueId());
        });
    }

    @Override
    protected void onDisable() {
        heardUntil.clear(); witchCooldown.clear(); helpCooldown.clear();
        lastPos.clear(); stuck.clear(); digProgress.clear(); killers.clear();
    }

    private static boolean hostile(Entity e) {
        return e instanceof Monster && !(e instanceof Enderman) && !(e instanceof PigZombie)
                && !(e instanceof Warden) && !(e instanceof Wither) && !(e instanceof Witch);
    }

    private boolean griefing(World w) {
        Boolean b = w.getGameRuleValue(GameRule.MOB_GRIEFING);
        return b == null || b;
    }

    private static Player shooterOrPlayer(Entity damager) {
        if (damager instanceof Player p) return p;
        if (damager instanceof Projectile pr && pr.getShooter() instanceof Player p) return p;
        return null;
    }

    // ───────────────────── ШУМ ─────────────────────
    private void noise(Location at, double radius) {
        if (!sec().getBoolean("noise.enabled", true) || at.getWorld() == null) return;
        long now = System.currentTimeMillis();
        for (Monster m : at.getWorld().getNearbyEntitiesByType(Monster.class, at, radius)) {
            if (!hostile(m) || m.getTarget() != null) continue;
            Long until = heardUntil.get(m.getUniqueId());
            if (until != null && until > now) continue;
            heardUntil.put(m.getUniqueId(), now + 3000);
            m.getPathfinder().moveTo(at, 1.0);
            if (ThreadLocalRandom.current().nextInt(4) == 0) m.getWorld().playSound(m, Sound.ENTITY_ZOMBIE_AMBIENT, 0.6f, 0.8f);
        }
    }

    private boolean audible(Player p) {
        if (p.getGameMode() != GameMode.SURVIVAL && p.getGameMode() != GameMode.ADVENTURE) return false;
        if (p.isSneaking()) return false;
        World w = p.getWorld();
        return w.getEnvironment() != World.Environment.NORMAL || Night.isNight(w) || p.getLocation().getBlock().getLightFromSky() < 8;
    }

    private void noiseTick() {
        double r = sec().getDouble("noise.sprint-radius", 20);
        for (Player p : plugin.getServer().getOnlinePlayers())
            if (p.isSprinting() && audible(p)) noise(p.getLocation(), r);
        if (heardUntil.size() > 2000) heardUntil.values().removeIf(t -> t < System.currentTimeMillis());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (audible(e.getPlayer())) noise(e.getBlock().getLocation().add(0.5, 0.5, 0.5), sec().getDouble("noise.break-radius", 12));
    }

    // ───────────── БІЙ: шум + зомбі кличуть підмогу ─────────────
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        Player p = shooterOrPlayer(e.getDamager());
        if (p == null || !(e.getEntity() instanceof Monster victim)) return;
        if (audible(p)) noise(p.getLocation(), sec().getDouble("noise.fight-radius", 16));
        if (!(victim instanceof Zombie) || !sec().getBoolean("zombie-call-help.enabled", true)) return;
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

    // ───────────── КРІПЕРИ ПІДРИВАЮТЬ СТІНИ ─────────────
    private void creeperTick() {
        if (!sec().getBoolean("creeper-breach.enabled", true)) return;
        double chance = sec().getDouble("creeper-breach.chance", 0.35);
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (p.getGameMode() != GameMode.SURVIVAL || !griefing(p.getWorld())) continue;
            for (Creeper c : p.getWorld().getNearbyEntitiesByType(Creeper.class, p.getLocation(), 4)) {
                if (c.getTarget() != p || c.isIgnited() || c.hasLineOfSight(p)) continue;
                if (ThreadLocalRandom.current().nextDouble() < chance) c.ignite();
            }
        }
    }

    // ───────────── ЗОМБІ-КОПАЧІ ─────────────
    private void digTick() {
        if (!sec().getBoolean("zombie-dig.enabled", true)) {
            digProgress.clear();
            return;
        }
        int seconds = Math.max(1, sec().getInt("zombie-dig.seconds", 4));
        Set<Block> touched = new HashSet<>();
        Set<UUID> seen = new HashSet<>();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (p.getGameMode() != GameMode.SURVIVAL || !griefing(p.getWorld())) continue;
            for (Zombie z : p.getWorld().getNearbyEntitiesByType(Zombie.class, p.getLocation(), 12)) {
                if (z instanceof PigZombie || z.getTarget() != p || z.isInWater()) continue;
                UUID id = z.getUniqueId();
                seen.add(id);
                Location now = z.getLocation(), prev = lastPos.put(id, now);
                boolean still = prev != null && prev.getWorld() == now.getWorld() && prev.distanceSquared(now) < 0.09;
                int s = still ? stuck.merge(id, 1, Integer::sum) : 0;
                if (!still) stuck.remove(id);
                if (s < 2) continue;
                var path = z.getPathfinder().findPath(p);
                if (path != null && path.canReachFinalPoint()) continue;
                Block b = digTarget(z, p);
                if (b == null) continue;
                touched.add(b);
                int[] st = digProgress.computeIfAbsent(b, k -> new int[]{0, z.getEntityId()});
                int prog = ++st[0];
                float f = Math.min(0.99f, prog / (float) seconds);
                for (Player viewer : b.getWorld().getNearbyPlayers(b.getLocation(), 32)) viewer.sendBlockDamage(b.getLocation(), f, st[1]);
                z.swingMainHand();
                b.getWorld().playSound(b.getLocation(), b.getBlockData().getSoundGroup().getHitSound(), 0.8f, 0.8f);
                if (prog >= seconds) {
                    for (Player viewer : b.getWorld().getNearbyPlayers(b.getLocation(), 32)) viewer.sendBlockDamage(b.getLocation(), 0f, st[1]);
                    b.breakNaturally();
                    digProgress.remove(b);
                    stuck.remove(id);
                }
            }
        }
        // блоки, які ніхто більше не копає, «загоюються»
        digProgress.entrySet().removeIf(en -> {
            Block b = en.getKey();
            if (touched.contains(b)) return false;
            for (Player viewer : b.getWorld().getNearbyPlayers(b.getLocation(), 32)) viewer.sendBlockDamage(b.getLocation(), 0f, en.getValue()[1]);
            return true;
        });
        lastPos.keySet().retainAll(seen);
        stuck.keySet().retainAll(seen);
    }

    /** Мʼякий блок на шляху від зомбі до гравця: спочатку на рівні голови/ніг, потім над головою чи під ногами. */
    private Block digTarget(Zombie z, Player p) {
        Location zl = z.getLocation();
        Vector dir = p.getLocation().toVector().subtract(zl.toVector());
        double dy = dir.getY();
        dir.setY(0);
        Block feet = zl.getBlock();
        List<Block> cand = new ArrayList<>();
        if (dir.lengthSquared() > 0.25) {
            BlockFace f = Math.abs(dir.getX()) > Math.abs(dir.getZ())
                    ? (dir.getX() > 0 ? BlockFace.EAST : BlockFace.WEST)
                    : (dir.getZ() > 0 ? BlockFace.SOUTH : BlockFace.NORTH);
            Block front = feet.getRelative(f);
            cand.add(front.getRelative(BlockFace.UP));
            cand.add(front);
        }
        if (dy > 1.5) cand.add(feet.getRelative(BlockFace.UP, 2));
        if (dy < -1.5) cand.add(feet.getRelative(BlockFace.DOWN));
        for (Block b : cand) if (SOFT.contains(b.getType())) return b;
        return null;
    }

    // ───────────── ВІДЬМИ-ЦІЛИТЕЛЬКИ ─────────────
    private void witchTick() {
        if (!sec().getBoolean("witch-healers.enabled", true)) return;
        long now = System.currentTimeMillis();
        double threshold = sec().getDouble("witch-healers.below-health", 0.6);
        Set<UUID> seenWitches = new HashSet<>();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            for (Witch w : p.getWorld().getNearbyEntitiesByType(Witch.class, p.getLocation(), 32)) {
                if (!seenWitches.add(w.getUniqueId()) || w.isDrinkingPotion()) continue;
                Long cd = witchCooldown.get(w.getUniqueId());
                if (cd != null && cd > now) continue;
                Monster patient = null;
                double worst = threshold;
                for (Monster m : w.getWorld().getNearbyEntitiesByType(Monster.class, w.getLocation(), 8)) {
                    if (m == w || m instanceof Witch || !hostile(m) || !w.hasLineOfSight(m)) continue;
                    AttributeInstance max = m.getAttribute(Attribute.MAX_HEALTH);
                    if (max == null) continue;
                    double frac = m.getHealth() / max.getValue();
                    if (frac < worst) { worst = frac; patient = m; }
                }
                if (patient == null) continue;
                witchCooldown.put(w.getUniqueId(), now + 4000);
                throwHeal(w, patient);
            }
        }
        if (witchCooldown.size() > 500) witchCooldown.values().removeIf(t -> t < now);
    }

    private void throwHeal(Witch w, Monster target) {
        boolean undead = target instanceof Zombie || target instanceof AbstractSkeleton || target instanceof Phantom
                || target instanceof Zoglin || target instanceof Wither;
        ItemStack potion = new ItemStack(Material.SPLASH_POTION);
        PotionMeta meta = (PotionMeta) potion.getItemMeta();
        meta.setBasePotionType(undead ? PotionType.HARMING : PotionType.HEALING);
        potion.setItemMeta(meta);
        Vector to = target.getLocation().add(0, 0.5, 0).toVector().subtract(w.getEyeLocation().toVector());
        double dist = to.length();
        Vector vel = to.normalize().multiply(Math.min(1.1, 0.35 + dist * 0.09)).add(new Vector(0, 0.12 + dist * 0.025, 0));
        ThrownPotion tp = w.launchProjectile(ThrownPotion.class, vel);
        tp.setItem(potion);
        w.getWorld().playSound(w, Sound.ENTITY_WITCH_THROW, 1f, 1f);
    }

    // ───────────── ВБИВЦЯ ГРАВЦЯ ─────────────
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent e) {
        if (!sec().getBoolean("player-killers.enabled", true) || e.getKeepInventory()) return;
        Player p = e.getEntity();
        if (!(p.getLastDamageCause() instanceof EntityDamageByEntityEvent last)) return;
        Entity d = last.getDamager();
        if (d instanceof Projectile pr && pr.getShooter() instanceof Entity shooter) d = shooter;
        if (!(d instanceof Mob m) || !(m instanceof Monster) || m instanceof Creeper || m instanceof Wither
                || m instanceof EnderDragon || !m.isValid()) return;
        PersistentDataContainer pdc = m.getPersistentDataContainer();
        String victims = pdc.getOrDefault(victimKey, PersistentDataType.STRING, "");
        victims = victims.isEmpty() ? p.getName() : victims + ", " + p.getName();
        pdc.set(victimKey, PersistentDataType.STRING, victims);
        pdc.set(killerKey, PersistentDataType.BYTE, (byte) 1);
        m.setRemoveWhenFarAway(false);
        m.setPersistent(true);
        m.setCanPickupItems(true);
        EntityEquipment eq = m.getEquipment();
        if (eq != null) for (EquipmentSlot s : EquipmentSlot.values()) {
            try { eq.setDropChance(s, 1.0f); } catch (IllegalArgumentException ignored) {}
        }
        AttributeInstance max = m.getAttribute(Attribute.MAX_HEALTH);
        if (max != null) m.setHealth(max.getValue());
        killers.add(m.getUniqueId());
        rename(m);
        String mobName = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(m.name());
        p.sendMessage(Msg.get("tactics-killer", "mob", mobName));
        History.add("☠", p.getName() + " загинув від моба. Тепер десь бродить «Вбивця " + p.getName() + "»");
    }

    private void rename(Mob m) {
        PersistentDataContainer pdc = m.getPersistentDataContainer();
        String victims = pdc.getOrDefault(victimKey, PersistentDataType.STRING, "?");
        int n = loot(m).size();
        Component name = Component.text("☠ Вбивця " + victims, NamedTextColor.RED);
        if (n > 0) name = name.append(Component.text(" [" + n + "]", NamedTextColor.GOLD));
        m.customName(name);
        m.setCustomNameVisible(true);
    }

    private void killerTick() {
        if (killers.isEmpty()) return;
        for (Iterator<UUID> it = killers.iterator(); it.hasNext(); ) {
            if (!(plugin.getServer().getEntity(it.next()) instanceof Mob m) || !m.isValid()) { it.remove(); continue; }
            List<ItemStack> bag = null;
            for (Item item : m.getWorld().getNearbyEntitiesByType(Item.class, m.getLocation(), 1.6)) {
                if (!item.isValid() || item.getPickupDelay() > 30 || item.getItemStack().getType().isAir()) continue;
                if (bag == null) bag = loot(m);
                if (bag.size() >= 54) break;
                bag.add(item.getItemStack().clone());
                item.remove();
            }
            if (bag != null) {
                saveLoot(m, bag);
                rename(m);
                m.getWorld().playSound(m, Sound.ENTITY_ITEM_PICKUP, 0.6f, 0.7f);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onKillerDeath(EntityDeathEvent e) {
        PersistentDataContainer pdc = e.getEntity().getPersistentDataContainer();
        if (!pdc.has(killerKey)) return;
        killers.remove(e.getEntity().getUniqueId());
        e.getDrops().addAll(loot(e.getEntity()));
        pdc.remove(lootKey);
        Player slayer = e.getEntity().getKiller();
        if (slayer != null) {
            String victims = pdc.getOrDefault(victimKey, PersistentDataType.STRING, "?");
            Msg.broadcast("tactics-killer-slain", "player", slayer.getName(), "victim", victims);
            History.add("⚔", slayer.getName() + " помстився за " + victims);
        }
    }

    // Вбивця не горить на сонці, поки несе здобич (щоб не зникнути з речами).
    @EventHandler(ignoreCancelled = true)
    public void onBurn(EntityDamageEvent e) {
        if ((e.getCause() == EntityDamageEvent.DamageCause.FIRE_TICK || e.getCause() == EntityDamageEvent.DamageCause.FIRE)
                && e.getEntity().getPersistentDataContainer().has(killerKey)
                && e.getEntity().getLocation().getBlock().getLightFromSky() > 13) {
            e.getEntity().setFireTicks(0);
            e.setCancelled(true);
        }
    }

    private List<ItemStack> loot(LivingEntity m) {
        byte[] raw = m.getPersistentDataContainer().get(lootKey, PersistentDataType.BYTE_ARRAY);
        List<ItemStack> out = new ArrayList<>();
        if (raw == null) return out;
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(raw))) {
            int n = in.readInt();
            for (int i = 0; i < n; i++) {
                byte[] b = new byte[in.readInt()];
                in.readFully(b);
                out.add(ItemStack.deserializeBytes(b));
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("[mob-tactics] не вдалося прочитати здобич моба: " + ex);
        }
        return out;
    }

    private void saveLoot(LivingEntity m, List<ItemStack> items) {
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bo);
            out.writeInt(items.size());
            for (ItemStack it : items) {
                byte[] b = it.serializeAsBytes();
                out.writeInt(b.length);
                out.write(b);
            }
            out.flush();
            m.getPersistentDataContainer().set(lootKey, PersistentDataType.BYTE_ARRAY, bo.toByteArray());
        } catch (IOException ex) {
            plugin.getLogger().warning("[mob-tactics] не вдалося зберегти здобич моба: " + ex);
        }
    }
}
