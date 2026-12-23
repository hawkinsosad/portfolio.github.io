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
import ua.khutir.core.ResourcePack;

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
    /** Остання позиція коня і скільки тіків він стоїть (для показу підков). */
    private final Map<UUID, double[]> lastXZ = new HashMap<>();
    private final Map<UUID, Integer> stillTicks = new HashMap<>();
    /** Копита в моделі коня (з коду гри): ±3/16 вбік, передні 0.62 вперед, задні 0.5 назад. */
    private static final double[][] HOOVES = {{-0.1875, 0.62}, {0.1875, 0.62}, {-0.1875, -0.5}, {0.1875, -0.5}};

    private boolean standing(Horse h) {
        UUID id = h.getUniqueId();
        Location l = h.getLocation();
        double[] prev = lastXZ.put(id, new double[]{l.getX(), l.getZ(), l.getYaw()});
        boolean still = prev != null && Math.abs(prev[0] - l.getX()) < 0.005 && Math.abs(prev[1] - l.getZ()) < 0.005
                && h.isOnGround();
        int n = still ? stillTicks.merge(id, 1, Integer::sum) : 0;
        if (!still) stillTicks.put(id, 0);
        return n >= 6; // ~0.3 с без руху — ноги стоять рівно
    }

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
                removeRig(id);
                removeSwing(id);
                removeLight(id);
                removeHitbox(id);
                it.remove();
                continue;
            }
            boolean standing = standing(h);
            List<Part> parts = parts(h, standing);
            String sig = signature(h) + "|" + standing;
            if (!sig.equals(signatures.get(id))) {
                removeParts(id);
                spawnParts(h, parts);
                signatures.put(id, sig);
            }
            position(h, parts);
            if (ResourcePack.active() && HorseData.hasCart(h)) rig(h).update(h);
            else removeRig(id);
            Material lantern = HorseData.lantern(h);
            if (lantern != null && lanternModel(lantern) != null) swings.computeIfAbsent(id, k -> new LanternSwing()).update(h, lantern);
            else removeSwing(id);
            updateCartHitbox(h);
            if (tick % 4 == 0) updateLight(h);
        }
    }

    private String signature(Horse h) {
        ItemStack sh = HorseData.shulker(h);
        HorseshoeType st = Horseshoes.typeOf(HorseData.shoe(h));
        return HorseData.bagCount(h) + "|" + (st == null ? "" : st.id) + "|" + (sh == null ? "" : sh.getType()) + "|" + HorseData.lantern(h) + "|" + HorseData.hasCart(h)
                + "|" + ResourcePack.active();
    }

    private List<Part> parts(Horse h, boolean standing) {
        List<Part> list = new ArrayList<>();
        int bags = HorseData.bagCount(h);
        boolean pack = ResourcePack.active();
        // Підкови на копитах — видно, коли кінь стоїть (під час ходьби гра сама анімує ноги)
        HorseshoeType shoeType = Horseshoes.typeOf(HorseData.shoe(h));
        if (pack && standing && shoeType != null && !h.isInsideVehicle()) {
            for (double[] hoof : HOOVES)
                list.add(new Part(ResourcePack.displayItem("shoe_" + shoeType.id), hoof[0], 0, hoof[1], 1f, 1f, 1f, true, false));
        }
        if (pack) {
            // 3D-сумки з паку: по боках коня, трохи позаду сідла
            if (bags >= 1) list.add(new Part(ResourcePack.displayItem("saddlebag"), -0.47, 0.82, -0.3, 0.55f, 0.55f, 0.55f, true, false));
            if (bags >= 2) list.add(new Part(ResourcePack.displayItem("saddlebag"), 0.47, 0.82, -0.3, 0.55f, 0.55f, 0.55f, true, false));
        } else {
            if (bags >= 1) list.add(new Part(ItemStack.of(Material.CHEST), -0.5, 0.95, -0.25, 0.42f));
            if (bags >= 2) list.add(new Part(ItemStack.of(Material.CHEST), 0.5, 0.95, -0.25, 0.42f));
        }
        ItemStack sh = HorseData.shulker(h);
        if (sh != null) {
            // стоїть на крупі за сідлом (верх спини коня — 1.44), притягнутий ременями
            list.add(new Part(ItemStack.of(sh.getType()), 0, 1.74, -0.57, 0.5f, 0.5f, 0.5f, true, false));
            if (pack) list.add(new Part(ResourcePack.displayItem("shulker_rack"), 0, 1.74, -0.57, 1f, 1f, 1f, true, false));
        }
        Material lantern = HorseData.lantern(h);
        if (lantern != null) {
            if (lanternModel(lantern) != null) list.add(new Part(ResourcePack.displayItem("lantern_bracket"), LANTERN_RIGHT, LANTERN_UP, LANTERN_FORWARD, 1f, 1f, 1f, true, false));
            else list.add(new Part(ItemStack.of(lantern), 0.42, 1.05, 0.35, 0.6f));
        }
        if (HorseData.hasCart(h) && !pack) {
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

    // ── Віз (3D-модель з паку): кузов + 2 колеса, що крутяться; віз «тягнеться» за конем ──
    private final Map<UUID, CartRig> rigs = new HashMap<>();
    /** Від центру воза до кінців оглобель (вони біля середини коня), блоків. */
    private static final double SHAFT = 2.3;
    private static final double AXLE_BACK = 0.1875, AXLE_UP = 0.45, WHEEL_SIDE = 0.74;
    private static final float WHEEL_SIZE = 0.9f, BODY_SCALE = 2f;

    private CartRig rig(Horse h) {
        return rigs.computeIfAbsent(h.getUniqueId(), k -> new CartRig());
    }

    private void removeRig(UUID id) {
        CartRig r = rigs.remove(id);
        if (r != null) r.remove();
    }

    private final class CartRig {
        ItemDisplay body, left, right;
        double x, y, z, yaw;     // центр воза на землі, напрям (градуси, як у Minecraft)
        boolean placed;
        double spin;             // кут коліс, радіани
        int lastSpinTick;

        Location center() {
            Location l = new Location(body != null ? body.getWorld() : null, x, y + 0.1, z);
            l.setYaw((float) yaw);
            return l;
        }

        void update(Horse h) {
            double scale = h.isAdult() ? 1 : 0.5;
            Location hl = h.getLocation();
            double hx = hl.getX(), hz = hl.getZ();
            if (!placed || body == null || !body.isValid() || body.getWorld() != h.getWorld()
                    || (hx - x) * (hx - x) + (hz - z) * (hz - z) > 36) {
                // поставити воза рівно позаду коня
                double rad = Math.toRadians(h.getBodyYaw());
                x = hx + Math.sin(rad) * SHAFT * scale;
                z = hz - Math.cos(rad) * SHAFT * scale;
                yaw = h.getBodyYaw();
                y = hl.getY();
                remove();
                spawn(h);
                placed = true;
            }
            // причіп: віз повертається туди, звідки його тягнуть (точка зчеплення — центр коня)
            double dx = hx - x, dz = hz - z, len = Math.sqrt(dx * dx + dz * dz);
            double ox = x, oz = z;
            if (len > 1e-4) {
                x = hx - dx / len * SHAFT * scale;
                z = hz - dz / len * SHAFT * scale;
                yaw = Math.toDegrees(Math.atan2(-dx, dz));
            }
            y += (hl.getY() - y) * 0.5;
            // колеса: кут += пройдений шлях / радіус (вперед — додатний)
            double fx = -Math.sin(Math.toRadians(yaw)), fz = Math.cos(Math.toRadians(yaw));
            double moved = (x - ox) * fx + (z - oz) * fz;
            spin += moved / (WHEEL_SIZE * scale / 2);
            place(body, 0, 0, 0, scale);
            place(left, -WHEEL_SIDE, AXLE_UP, -AXLE_BACK, scale);
            place(right, WHEEL_SIDE, AXLE_UP, -AXLE_BACK, scale);
            if (Math.abs(moved) > 1e-4) {
                wheelTransform(left, scale);
                wheelTransform(right, scale);
            }
        }

        private void spawn(Horse h) {
            double scale = h.isAdult() ? 1 : 0.5;
            body = make(h, "cart_body", (float) (BODY_SCALE * scale));
            left = make(h, "cart_wheel", (float) (WHEEL_SIZE * scale));
            right = make(h, "cart_wheel", (float) (WHEEL_SIZE * scale));
        }

        private ItemDisplay make(Horse h, String model, float size) {
            return h.getWorld().spawn(new Location(h.getWorld(), x, y, z, (float) yaw, 0), ItemDisplay.class, d -> {
                d.setItemStack(ResourcePack.displayItem(model));
                d.setPersistent(false);
                d.setTeleportDuration(2);
                d.setInterpolationDuration(2);
                d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(size, size, size), new AxisAngle4f()));
                d.getPersistentDataContainer().set(Keys.DISPLAY, PersistentDataType.BYTE, (byte) 1);
            });
        }

        /** right — вправо від напрямку воза, forward — вперед. */
        private void place(ItemDisplay d, double right, double up, double forward, double scale) {
            if (d == null || !d.isValid()) return;
            double rad = Math.toRadians(yaw);
            double fx = -Math.sin(rad), fz = Math.cos(rad), rx = -Math.cos(rad), rz = -Math.sin(rad);
            Location l = new Location(d.getWorld(), x + (fx * forward + rx * right) * scale, y + up * scale,
                    z + (fz * forward + rz * right) * scale, (float) yaw, 0);
            d.teleport(l);
        }

        private void wheelTransform(ItemDisplay d, double scale) {
            if (d == null || !d.isValid()) return;
            float size = (float) (WHEEL_SIZE * scale);
            d.setInterpolationDelay(0);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f((float) (spin % (Math.PI * 2)), 1, 0, 0),
                    new Vector3f(size, size, size), new AxisAngle4f()));
        }

        void remove() {
            for (ItemDisplay d : new ItemDisplay[]{body, left, right}) if (d != null) d.remove();
            body = left = right = null;
        }
    }

    // ── Ліхтар: висить на кронштейні й хитається, як маятник ──
    private final Map<UUID, LanternSwing> swings = new HashMap<>();
    /** Вушко гака відносно коня. */
    private static final double LANTERN_RIGHT = 0.58, LANTERN_UP = 1.3, LANTERN_FORWARD = 0.5;
    private static final float LANTERN_SCALE = 0.75f;

    /** Модель ліхтаря з паку або null (пак вимкнено чи ліхтар незнайомий — тоді звичайний предмет). */
    private static String lanternModel(Material m) {
        String name = "horse_" + m.getKey().getKey().replace("waxed_", "");
        return ResourcePack.active() && ResourcePack.has("display:" + name) ? name : null;
    }

    private void removeSwing(UUID id) {
        LanternSwing s = swings.remove(id);
        if (s != null && s.model != null) s.model.remove();
    }

    /** Кути маятника (радіани): back — назад/вперед, out — від коня. */
    static final class Pendulum {
        private static final double STIFF = 0.12, DAMP = 0.1;
        double back, out;
        private double backV, outV, speedF, speedR, phase;

        /** forward/right — на скільки кінь зсунувся за тік уперед і вправо. */
        void step(double forward, double right) {
            // рух вершника приходить пакетами нерівномірно — згладжуємо
            double oldF = speedF, oldR = speedR;
            speedF += (forward - speedF) * 0.3;
            speedR += (right - speedR) * 0.3;
            double run = Math.min(1, Math.hypot(speedF, speedR) / 0.5);
            phase += 0.2 + 0.2 * run;
            double gait = run * 0.011;
            backV += -STIFF * back - DAMP * backV + (speedF - oldF) * 0.8 + STIFF * 0.12 * run + gait * Math.sin(phase);
            outV += -STIFF * out - DAMP * outV - (speedR - oldR) * 0.8 + STIFF * 0.08 * run + gait * 0.4 * Math.sin(phase * 0.5);
            back += backV;
            out += outV;
            if (Math.abs(back) > 0.6) {
                back = Math.copySign(0.6, back);
                backV = 0;
            }
            // до коня не пускаємо: ліхтар «торкається» боку й відскакує
            if (out < -0.05) {
                out = -0.05;
                outV = Math.abs(outV) * 0.3;
            } else if (out > 0.45) {
                out = 0.45;
                outV = 0;
            }
            if (run < 0.01 && Math.abs(back) + Math.abs(out) + Math.abs(backV) + Math.abs(outV) < 0.006) back = out = backV = outV = 0;
        }
    }

    private static final class LanternSwing {
        private final Pendulum p = new Pendulum();
        private ItemDisplay model;
        private Material type;
        private Location last;
        private double shownBack, shownOut;

        void update(Horse h, Material lantern) {
            Location at = place(h, new Part(null, LANTERN_RIGHT, LANTERN_UP, LANTERN_FORWARD, 1f)), now = h.getLocation();
            if (model == null || !model.isValid() || model.getWorld() != h.getWorld() || type != lantern) {
                if (model != null) model.remove();
                type = lantern;
                shownBack = shownOut = 0;
                last = null;
                model = h.getWorld().spawn(at, ItemDisplay.class, d -> {
                    d.setItemStack(ResourcePack.displayItem(lanternModel(lantern)));
                    d.setPersistent(false);
                    d.setTeleportDuration(2);
                    d.setInterpolationDuration(2);
                    d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                    d.setBrightness(new org.bukkit.entity.Display.Brightness(15, 15));
                    d.setTransformation(turn(h, 0, 0));
                    d.getPersistentDataContainer().set(Keys.DISPLAY, PersistentDataType.BYTE, (byte) 1);
                });
            } else model.teleport(at);
            double dx = last == null ? 0 : now.getX() - last.getX(), dz = last == null ? 0 : now.getZ() - last.getZ();
            last = now;
            if (dx * dx + dz * dz > 9) dx = dz = 0; // телепорт, а не біг
            double rad = Math.toRadians(h.getBodyYaw()), sin = Math.sin(rad), cos = Math.cos(rad);
            p.step(-sin * dx + cos * dz, -cos * dx - sin * dz);
            boolean rest = p.back == 0 && p.out == 0 && (shownBack != 0 || shownOut != 0);
            if (!rest && Math.abs(p.back - shownBack) + Math.abs(p.out - shownOut) < 0.004) return;
            shownBack = p.back;
            shownOut = p.out;
            model.setInterpolationDelay(0);
            model.setTransformation(turn(h, p.back, p.out));
        }

        private static Transformation turn(Horse h, double back, double out) {
            float s = LANTERN_SCALE * (h.isAdult() ? 1f : 0.5f);
            return new Transformation(new Vector3f(), new org.joml.Quaternionf().rotateZ((float) -out).rotateX((float) back),
                    new Vector3f(s, s, s), new org.joml.Quaternionf());
        }
    }

    // ── Віз: невидима «зона кліку», щоб відкривати віз ──
    private void updateCartHitbox(Horse h) {
        UUID id = h.getUniqueId();
        if (!HorseData.hasCart(h)) {
            removeHitbox(id);
            return;
        }
        CartRig r = rigs.get(id);
        Location at = r != null && r.body != null && r.body.isValid() ? r.center() : place(h, new Part(null, 0, 0.1, CART_BACK, 1f));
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
        lastXZ.remove(id);
        stillTicks.remove(id);
        removeParts(id);
        removeRig(id);
        removeSwing(id);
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
