package ua.khutir.horse;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Light;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Interaction;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import ua.khutir.Keys;
import ua.khutir.KhutirPlugin;

import java.util.*;

/**
 * Показує спорядження на коні 3D-моделями (ItemDisplay), які кожен тік рухаються за конем,
 * і дає світло від ліхтаря (невидимий блок LIGHT, що переміщується разом з конем).
 * Моделі не зберігаються у світі — після рестарту створюються заново.
 */
public final class HorseVisuals {
    /** Одна модель: що показати і де відносно коня (вправо, вгору, вперед), розмір. */
    private record Part(ItemStack item, double right, double up, double forward, float sx, float sy, float sz, boolean block, boolean sideways) {
        Part(ItemStack item, double right, double up, double forward, float scale) {
            this(item, right, up, forward, scale, scale, scale, false, false);
        }

        /** Колесо: колода, повернута торцем убік (видно кільця), тонка по ширині. */
        static Part wheel(Material m, double right, double up, double forward, float thick, float size) {
            return new Part(ItemStack.of(m), right, up, forward, thick, size, size, true, true);
        }

        /** Деталь воза: блок у натуральну величину, розтягнутий по осях (вправо, вгору, вздовж коня). */
        static Part box(Material m, double right, double up, double forward, float sx, float sy, float sz) {
            return new Part(ItemStack.of(m), right, up, forward, sx, sy, sz, true, false);
        }
    }

    private final KhutirPlugin plugin;
    private final Set<UUID> tracked = new HashSet<>();
    private final Map<UUID, List<ItemDisplay>> displays = new HashMap<>();
    private final Map<UUID, String> signatures = new HashMap<>();
    private final Map<UUID, Block> lights = new HashMap<>();
    private final Map<UUID, Interaction> cartHitboxes = new HashMap<>();
    private static final double CART_BACK = -2.4;
    private int tick;

    public HorseVisuals(KhutirPlugin plugin) {
        this.plugin = plugin;
    }

    public void track(Horse h) {
        if (HorseData.hasVisibleGear(h)) tracked.add(h.getUniqueId());
        else cleanup(h.getUniqueId());
    }

    public void tick() {
        tick++;
        for (Iterator<UUID> it = tracked.iterator(); it.hasNext(); ) {
            UUID id = it.next();
            Entity e = plugin.getServer().getEntity(id);
            if (!(e instanceof Horse h) || !h.isValid()) {
                removeParts(id);
                removeLight(id);
                removeHitbox(id);
                it.remove();
                continue;
            }
            List<Part> parts = parts(h);
            String sig = signature(h);
            if (!sig.equals(signatures.get(id))) {
                removeParts(id);
                spawnParts(h, parts);
                signatures.put(id, sig);
            }
            position(h, parts);
            updateCartHitbox(h);
            if (tick % 4 == 0) updateLight(h);
        }
    }

    private String signature(Horse h) {
        ItemStack sh = HorseData.shulker(h);
        return HorseData.bagCount(h) + "|" + (sh == null ? "" : sh.getType()) + "|" + HorseData.lantern(h) + "|" + HorseData.hasCart(h);
    }

    private List<Part> parts(Horse h) {
        List<Part> list = new ArrayList<>();
        int bags = HorseData.bagCount(h);
        if (bags >= 1) list.add(new Part(ItemStack.of(Material.CHEST), -0.5, 0.95, -0.25, 0.42f));
        if (bags >= 2) list.add(new Part(ItemStack.of(Material.CHEST), 0.5, 0.95, -0.25, 0.42f));
        ItemStack sh = HorseData.shulker(h);
        if (sh != null) list.add(new Part(ItemStack.of(sh.getType()), 0, 1.35, -0.6, 0.5f));
        Material lantern = HorseData.lantern(h);
        if (lantern != null) list.add(new Part(ItemStack.of(lantern), 0.42, 1.05, 0.35, 0.45f));
        if (HorseData.hasCart(h)) {
            double c = CART_BACK;
            Material wood = Material.SPRUCE_PLANKS, dark = Material.DARK_OAK_PLANKS, wheel = Material.STRIPPED_DARK_OAK_LOG;
            // днище
            list.add(Part.box(wood, 0, 0.62, c, 1.2f, 0.12f, 1.7f));
            // борти: лівий, правий, задній, передній
            list.add(Part.box(dark, -0.56, 0.86, c, 0.08f, 0.38f, 1.7f));
            list.add(Part.box(dark, 0.56, 0.86, c, 0.08f, 0.38f, 1.7f));
            list.add(Part.box(dark, 0, 0.86, c - 0.81, 1.2f, 0.38f, 0.08f));
            list.add(Part.box(dark, 0, 0.86, c + 0.81, 1.2f, 0.38f, 0.08f));
            // вісь і два колеса
            list.add(Part.box(dark, 0, 0.36, c - 0.2, 1.5f, 0.08f, 0.08f));
            list.add(Part.wheel(wheel, -0.7, 0.36, c - 0.2, 0.1f, 0.72f));
            list.add(Part.wheel(wheel, 0.7, 0.36, c - 0.2, 0.1f, 0.72f));
            // оглоблі до коня
            list.add(Part.box(dark, -0.42, 0.78, c + 1.35, 0.07f, 0.07f, 1.1f));
            list.add(Part.box(dark, 0.42, 0.78, c + 1.35, 0.07f, 0.07f, 1.1f));
            // вантаж: скриня в кузові
            list.add(Part.box(Material.CHEST, 0, 1.0, c - 0.3, 0.62f, 0.62f, 0.62f));
            list.add(Part.box(Material.BARREL, 0.2, 0.92, c + 0.45, 0.45f, 0.45f, 0.45f));
        }
        return list;
    }

    private void spawnParts(Horse h, List<Part> parts) {
        List<ItemDisplay> out = new ArrayList<>();
        for (Part p : parts) {
            ItemDisplay d = h.getWorld().spawn(place(h, p), ItemDisplay.class, disp -> {
                disp.setItemStack(p.item());
                disp.setPersistent(false);
                disp.setTeleportDuration(2);
                disp.setItemDisplayTransform(p.block() ? ItemDisplay.ItemDisplayTransform.NONE : ItemDisplay.ItemDisplayTransform.FIXED);
                disp.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                        new Vector3f(p.sx(), p.sy(), p.sz()),
                        p.sideways() ? new AxisAngle4f((float) (Math.PI / 2), 0, 0, 1) : new AxisAngle4f()));
                disp.getPersistentDataContainer().set(Keys.DISPLAY, PersistentDataType.BYTE, (byte) 1);
            });
            out.add(d);
        }
        displays.put(h.getUniqueId(), out);
    }

    private void position(Horse h, List<Part> parts) {
        List<ItemDisplay> ds = displays.get(h.getUniqueId());
        if (ds == null) return;
        for (int i = 0; i < ds.size() && i < parts.size(); i++) {
            ItemDisplay d = ds.get(i);
            if (d.isValid()) d.teleport(place(h, parts.get(i)));
        }
    }

    private static Location place(Horse h, Part p) {
        Location base = h.getLocation();
        float yaw = h.getBodyYaw();
        double rad = Math.toRadians(yaw);
        // Вперед: (-sin, cos); вправо: (-cos, -sin)
        double fx = -Math.sin(rad), fz = Math.cos(rad);
        double rx = -Math.cos(rad), rz = -Math.sin(rad);
        double scale = h.isAdult() ? 1 : 0.5;
        Location l = base.clone().add(
                (fx * p.forward() + rx * p.right()) * scale,
                p.up() * scale,
                (fz * p.forward() + rz * p.right()) * scale);
        l.setYaw(yaw);
        l.setPitch(0);
        return l;
    }

    // ── Віз: невидима «зона кліку», щоб відкривати віз ──
    private void updateCartHitbox(Horse h) {
        UUID id = h.getUniqueId();
        if (!HorseData.hasCart(h)) {
            removeHitbox(id);
            return;
        }
        Location at = place(h, new Part(null, 0, 0.1, CART_BACK, 1f));
        Interaction box = cartHitboxes.get(id);
        if (box == null || !box.isValid()) {
            box = h.getWorld().spawn(at, Interaction.class, i -> {
                i.setInteractionWidth(1.5f);
                i.setInteractionHeight(1.3f);
                i.setResponsive(true);
                i.setPersistent(false);
                i.getPersistentDataContainer().set(Keys.DISPLAY, PersistentDataType.BYTE, (byte) 1);
                i.getPersistentDataContainer().set(Keys.CART_OF, PersistentDataType.STRING, id.toString());
            });
            cartHitboxes.put(id, box);
        } else {
            box.teleport(at);
        }
    }

    private void removeHitbox(UUID id) {
        Interaction box = cartHitboxes.remove(id);
        if (box != null) box.remove();
    }

    /** Кінь, до якого належить «зона кліку» воза, або null. */
    public static UUID cartOwner(Entity e) {
        if (!(e instanceof Interaction)) return null;
        String s = e.getPersistentDataContainer().get(Keys.CART_OF, PersistentDataType.STRING);
        try {
            return s == null ? null : UUID.fromString(s);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    // ── Світло ──
    private void updateLight(Horse h) {
        Material lantern = HorseData.lantern(h);
        if (lantern == null || !plugin.getConfig().getBoolean("horses.lantern.enabled", true)) {
            removeLight(h.getUniqueId());
            return;
        }
        Block target = h.getLocation().add(0, 1, 0).getBlock();
        Block prev = lights.get(h.getUniqueId());
        if (target.equals(prev)) return;
        removeLight(h.getUniqueId());
        if (target.getType() != Material.AIR && target.getType() != Material.CAVE_AIR) return;
        int level = lantern == Material.SOUL_LANTERN
                ? plugin.getConfig().getInt("horses.lantern.soul-light-level", 10)
                : plugin.getConfig().getInt("horses.lantern.light-level", 13);
        Light data = (Light) Material.LIGHT.createBlockData();
        data.setLevel(Math.max(1, Math.min(15, level)));
        target.setBlockData(data, false);
        lights.put(h.getUniqueId(), target);
    }

    private void removeLight(UUID id) {
        Block b = lights.remove(id);
        if (b != null && b.getType() == Material.LIGHT) b.setType(Material.AIR, false);
    }

    private void removeParts(UUID id) {
        List<ItemDisplay> ds = displays.remove(id);
        signatures.remove(id);
        if (ds != null) for (ItemDisplay d : ds) d.remove();
    }

    public void cleanup(UUID id) {
        tracked.remove(id);
        removeParts(id);
        removeLight(id);
        removeHitbox(id);
    }

    public void cleanupAll() {
        for (UUID id : new ArrayList<>(tracked)) cleanup(id);
        for (UUID id : new ArrayList<>(lights.keySet())) removeLight(id);
    }

    /** Прибирає «загублені» моделі (якщо сервер колись вимкнувся аварійно). */
    public static boolean isOurDisplay(Entity e) {
        return (e instanceof ItemDisplay || e instanceof Interaction) && e.getPersistentDataContainer().has(Keys.DISPLAY);
    }
}
