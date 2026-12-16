package ua.khutir.horse;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import ua.khutir.Keys;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Атрибути коня (вантаж, копита, підкови, характер) і знос під час їзди. */
public final class HorseStats {
    private static final Set<Material> SURFACE_SPIKED = EnumSet.of(
            Material.SNOW, Material.SNOW_BLOCK, Material.POWDER_SNOW,
            Material.ICE, Material.PACKED_ICE, Material.BLUE_ICE, Material.FROSTED_ICE,
            Material.SAND, Material.RED_SAND, Material.SUSPICIOUS_SAND,
            Material.MUD, Material.SOUL_SAND, Material.SOUL_SOIL);
    private static final Set<Material> SURFACE_SOFT = EnumSet.of(
            Material.GRASS_BLOCK, Material.DIRT, Material.COARSE_DIRT, Material.ROOTED_DIRT,
            Material.PODZOL, Material.MYCELIUM, Material.MOSS_BLOCK, Material.FARMLAND,
            Material.DIRT_PATH, Material.PALE_MOSS_BLOCK);

    private final KhutirPlugin plugin;
    private final Horseshoes shoes;
    private final Map<UUID, Location> lastPos = new HashMap<>();
    private final Map<UUID, Double> shoeDist = new HashMap<>();
    private final Map<UUID, Double> hoofDist = new HashMap<>();
    private final Set<UUID> onSpikedSurface = new HashSet<>();

    public HorseStats(KhutirPlugin plugin, Horseshoes shoes) {
        this.plugin = plugin;
        this.shoes = shoes;
    }

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    // ═════════ Атрибути ═════════

    /** Перераховує всі модифікатори плагіна на коні. Модифікатори тимчасові — не зберігаються у світі. */
    public void refresh(Horse h) {
        double weightPenalty = 0;
        if (HorseData.capacity(h) > 0) {
            weightPenalty = cfg().getDouble("horses.max-weight-slowdown", 0.15) * HorseData.weight(h);
        }
        Trait trait = cfg().getBoolean("horses.traits.enabled", true) ? HorseData.trait(h) : null;
        if (trait == Trait.HARDY) weightPenalty *= cfg().getDouble("horses.traits.hardy-wear-multiplier", 0.5);

        ItemStack shoe = cfg().getBoolean("horses.horseshoes.enabled", true) ? HorseData.shoe(h) : null;
        HorseshoeType type = Horseshoes.typeOf(shoe);

        double hoofPenalty = 0;
        if (type == null && cfg().getBoolean("horses.hoof-wear.enabled", true)) {
            int hoof = HorseData.hoof(h);
            if (hoof < 50) hoofPenalty = cfg().getDouble("horses.hoof-wear.max-slowdown", 0.15) * (50 - hoof) / 50.0;
        }

        double surfaceBonus = type == HorseshoeType.SPIKED && onSpikedSurface.contains(h.getUniqueId())
                ? shoes.cfg(type).getDouble("surface-speed-bonus", 0.2) : 0;
        double traitBonus = trait == Trait.STUBBORN ? cfg().getDouble("horses.traits.stubborn-speed-bonus", 0.06) : 0;

        set(h, Attribute.MOVEMENT_SPEED, Keys.MOD_WEIGHT, -weightPenalty);
        set(h, Attribute.MOVEMENT_SPEED, Keys.MOD_HOOF, -hoofPenalty);
        set(h, Attribute.MOVEMENT_SPEED, Keys.MOD_SURFACE, surfaceBonus);
        set(h, Attribute.MOVEMENT_SPEED, Keys.MOD_TRAIT, traitBonus);

        setAdd(h, Attribute.ARMOR, Keys.MOD_ARMOR, type == HorseshoeType.IRON ? shoes.cfg(type).getDouble("armor", 2) : 0);
        boolean cart = HorseData.hasCart(h);
        set(h, Attribute.MOVEMENT_SPEED, Keys.MOD_CART, cart ? -cfg().getDouble("horses.cart.slowdown", 0.3) : 0);
        // З возом кінь не стрибає; інакше — бонус золотих підков
        set(h, Attribute.JUMP_STRENGTH, Keys.MOD_JUMP, cart ? -1.0
                : type == HorseshoeType.GOLD ? shoes.cfg(type).getDouble("jump-bonus", 0.15) : 0);
        set(h, Attribute.FALL_DAMAGE_MULTIPLIER, Keys.MOD_FALL,
                type == HorseshoeType.DIAMOND ? -shoes.cfg(type).getDouble("fall-damage-reduction", 0.5) : 0);
    }

    /** Множник: +0.1 = +10% від загального значення. */
    private static void set(Horse h, Attribute a, NamespacedKey key, double value) {
        apply(h, a, key, value, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
    }

    private static void setAdd(Horse h, Attribute a, NamespacedKey key, double value) {
        apply(h, a, key, value, AttributeModifier.Operation.ADD_NUMBER);
    }

    private static void apply(Horse h, Attribute a, NamespacedKey key, double value, AttributeModifier.Operation op) {
        AttributeInstance inst = h.getAttribute(a);
        if (inst == null) return;
        inst.removeModifier(key);
        if (Math.abs(value) > 1e-9) inst.addTransientModifier(new AttributeModifier(key, value, op));
    }

    /** Знімає всі модифікатори плагіна (при вимкненні). */
    public static void clear(Horse h) {
        for (Attribute a : new Attribute[]{Attribute.MOVEMENT_SPEED, Attribute.ARMOR, Attribute.JUMP_STRENGTH, Attribute.FALL_DAMAGE_MULTIPLIER}) {
            AttributeInstance inst = h.getAttribute(a);
            if (inst == null) continue;
            for (NamespacedKey k : new NamespacedKey[]{Keys.MOD_CART, Keys.MOD_WEIGHT, Keys.MOD_HOOF, Keys.MOD_SURFACE, Keys.MOD_TRAIT,
                    Keys.MOD_ARMOR, Keys.MOD_JUMP, Keys.MOD_FALL}) inst.removeModifier(k);
        }
    }

    // ═════════ Їзда: знос підков і копит (кожні 10 тіків) ═════════

    public void rideTick() {
        Set<UUID> seen = new HashSet<>();
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (!(p.getVehicle() instanceof Horse h) || !h.isTamed()) continue;
            UUID id = h.getUniqueId();
            seen.add(id);
            Location now = h.getLocation();
            Location prev = lastPos.put(id, now);
            if (prev == null || prev.getWorld() != now.getWorld()) continue;
            double dx = now.getX() - prev.getX(), dz = now.getZ() - prev.getZ();
            double moved = Math.sqrt(dx * dx + dz * dz);
            if (moved > 20) continue; // телепорт — не рахуємо

            Material ground = groundUnder(h);
            boolean changed = false;
            ua.khutir.travel.TrailsModule trails = plugin.modules().active(ua.khutir.travel.TrailsModule.class);
            if (trails != null && moved > 0.05) trails.step(h.getLocation().subtract(0, 0.2, 0).getBlock(), 2);

            ItemStack shoe = cfg().getBoolean("horses.horseshoes.enabled", true) ? HorseData.shoe(h) : null;
            HorseshoeType type = Horseshoes.typeOf(shoe);
            if (type != null && moved > 0.6 && isHard(ground)) clatter(h, type, moved);
            if (type != null) {
                // Шипи: бонус на сніг/лід/пісок/багнюку
                boolean spiked = type == HorseshoeType.SPIKED && SURFACE_SPIKED.contains(ground);
                if (spiked ? onSpikedSurface.add(id) : onSpikedSurface.remove(id)) changed = true;

                boolean noWear = type == HorseshoeType.NETHERITE && now.getWorld().getEnvironment() == World.Environment.NETHER;
                if (!noWear && moved > 0.05) {
                    double mult = type == HorseshoeType.GOLD ? shoes.cfg(type).getDouble("wear-multiplier", 2) : 1;
                    double d = shoeDist.merge(id, moved * mult, Double::sum);
                    int per = Math.max(1, cfg().getInt("horses.horseshoes.blocks-per-wear", 16));
                    if (d >= per) {
                        int wear = (int) (d / per);
                        shoeDist.put(id, d - wear * per);
                        if (Horseshoes.damage(shoe, wear)) {
                            HorseData.setShoe(h, null);
                            h.getWorld().playSound(h.getLocation(), Sound.ENTITY_ITEM_BREAK, 1f, 0.8f);
                            Msg.send(p, "shoe-broke", "name", HorseInfo.name(h));
                            changed = true;
                        } else {
                            HorseData.setShoe(h, shoe);
                        }
                    }
                }
            } else {
                if (onSpikedSurface.remove(id)) changed = true;
                if (cfg().getBoolean("horses.hoof-wear.enabled", true) && moved > 0.05 && isHard(ground)) {
                    double mult = HorseData.trait(h) == Trait.HARDY ? cfg().getDouble("horses.traits.hardy-wear-multiplier", 0.5) : 1;
                    double d = hoofDist.merge(id, moved * mult, Double::sum);
                    int per = Math.max(1, cfg().getInt("horses.hoof-wear.blocks-per-point", 8));
                    if (d >= per) {
                        int pts = (int) (d / per);
                        hoofDist.put(id, d - pts * per);
                        int before = HorseData.hoof(h);
                        HorseData.setHoof(h, before - pts);
                        if (before - pts < 50) changed = true;
                    }
                }
            }
            if (changed) refresh(h);
        }
        lastPos.keySet().retainAll(seen);
        onSpikedSurface.retainAll(seen);
    }

    /** Відновлення копит на м'якій землі (кожні 10 секунд). */
    public void regenTick() {
        if (!cfg().getBoolean("horses.hoof-wear.enabled", true)) return;
        int regen = cfg().getInt("horses.hoof-wear.regen-per-check", 2);
        for (World w : plugin.getServer().getWorlds()) {
            for (Horse h : w.getEntitiesByClass(Horse.class)) {
                if (!h.getPersistentDataContainer().has(Keys.HOOF)) continue;
                if (!SURFACE_SOFT.contains(groundUnder(h))) continue;
                int before = HorseData.hoof(h);
                HorseData.setHoof(h, before + regen);
                if (before < 50) refresh(h);
            }
        }
    }

    public void forget(Entity e) {
        UUID id = e.getUniqueId();
        lastPos.remove(id);
        shoeDist.remove(id);
        hoofDist.remove(id);
        onSpikedSurface.remove(id);
    }

    /** Цокіт підков по каменю: металевий звук і зрідка іскри з-під копит. */
    private void clatter(Horse h, HorseshoeType type, double moved) {
        Location at = h.getLocation();
        float pitch = switch (type) {
            case GOLD -> 1.5f;
            case DIAMOND -> 1.3f;
            case NETHERITE -> 0.8f;
            default -> 1.1f;
        };
        h.getWorld().playSound(at, org.bukkit.Sound.BLOCK_CHAIN_STEP, org.bukkit.SoundCategory.NEUTRAL, 0.6f, pitch);
        if (moved > 2.5 && java.util.concurrent.ThreadLocalRandom.current().nextDouble() < 0.5) {
            double rad = Math.toRadians(h.getBodyYaw());
            double fx = -Math.sin(rad), fz = Math.cos(rad);
            Location hoof = at.clone().add(-fx * 0.5, 0.05, -fz * 0.5);
            org.bukkit.Particle p = type == HorseshoeType.NETHERITE ? org.bukkit.Particle.SMALL_FLAME
                    : type == HorseshoeType.GOLD ? org.bukkit.Particle.WAX_ON : org.bukkit.Particle.ELECTRIC_SPARK;
            h.getWorld().spawnParticle(p, hoof, 3, 0.15, 0.02, 0.15, 0.02);
        }
    }

    private static Material groundUnder(Horse h) {
        Block feet = h.getLocation().getBlock();
        // Шар снігу чи порошковий сніг — у тому ж блоці, що й ноги
        if (feet.getType() == Material.SNOW || feet.getType() == Material.POWDER_SNOW) return feet.getType();
        return h.getLocation().subtract(0, 0.2, 0).getBlock().getType();
    }

    private static boolean isHard(Material m) {
        if (!m.isSolid()) return false;
        String n = m.name();
        if (n.contains("POWDER") || n.contains("SAND")) return n.contains("SANDSTONE");
        return n.contains("STONE") || n.contains("COBBLE") || n.contains("BRICK") || n.contains("DEEPSLATE")
                || n.contains("ANDESITE") || n.contains("DIORITE") || n.contains("GRANITE") || n.contains("TUFF")
                || n.contains("BASALT") || n.contains("CONCRETE") || n.contains("TERRACOTTA") || n.contains("OBSIDIAN")
                || n.contains("_ORE") || n.contains("CALCITE") || n.contains("NETHERRACK") || n.endsWith("_TILES")
                || n.contains("PURPUR") || n.contains("QUARTZ") || n.contains("COPPER");
    }
}
