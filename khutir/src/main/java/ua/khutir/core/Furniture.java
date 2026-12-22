package ua.khutir.core;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * «Меблі» без блоку: невидима сутність Interaction (по ній клацають і б'ють) + 3D-моделі з паку (ItemDisplay).
 * Усі частини мають мітку з однаковим id, тож їх легко знайти й прибрати разом.
 * Так зроблені банки, вказівники й дошки оголошень.
 */
public final class Furniture {
    public static NamespacedKey KIND, ID, DATA, PART;

    private Furniture() {}

    public static void init(Plugin p) {
        KIND = new NamespacedKey(p, "furniture");
        ID = new NamespacedKey(p, "furniture_id");
        DATA = new NamespacedKey(p, "furniture_data");
        PART = new NamespacedKey(p, "furniture_part");
    }

    /** Вид меблів ("jar", "signpost", "board") або null, якщо це не наші меблі. */
    public static String kind(Entity e) {
        if (!(e instanceof Interaction)) return null;
        return e.getPersistentDataContainer().get(KIND, PersistentDataType.STRING);
    }

    public static String id(Entity e) {
        return e.getPersistentDataContainer().get(ID, PersistentDataType.STRING);
    }

    public static String data(Entity box) {
        String s = box.getPersistentDataContainer().get(DATA, PersistentDataType.STRING);
        return s == null ? "" : s;
    }

    public static void setData(Entity box, String value) {
        box.getPersistentDataContainer().set(DATA, PersistentDataType.STRING, value);
    }

    /**
     * Куди ставити меблі, якщо гравець клацнув ПКМ по верху блоку. null — сюди не можна
     * (не верхня грань, місце зайняте, захищена територія, низька стеля, або гравець відкриває скриню/двері без Shift).
     */
    public static Location spot(PlayerInteractEvent e, double radius, int height) {
        if (denied(e)) return null;
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.getBlockFace() != BlockFace.UP) return null;
        Block b = e.getClickedBlock();
        if (b == null) return null;
        if (b.getType().isInteractable() && !e.getPlayer().isSneaking()) return null;
        BoundingBox bb = b.getBoundingBox();
        if (bb.getHeight() <= 0 || !b.isSolid()) return null;
        double top = bb.getMaxY();
        Location at = new Location(b.getWorld(), b.getX() + 0.5, top, b.getZ() + 0.5);
        Block space = at.clone().add(0, 0.01, 0).getBlock();
        if (!space.equals(b) && !space.getType().isAir() && !space.isReplaceable()) return null;
        if (!space.equals(b) && space.getType() == Material.LIGHT) return null;
        for (int i = 1; i < height; i++) if (!space.getRelative(0, i, 0).isPassable()) return null;
        for (Entity n : at.getWorld().getNearbyEntities(at.clone().add(0, 0.3, 0), radius, 0.4, radius)) {
            if (kind(n) != null) return null;
        }
        return at;
    }

    /** Інший плагін (захист території) заборонив цей клік. */
    public static boolean denied(PlayerInteractEvent e) {
        return e.useInteractedBlock() == org.bukkit.event.Event.Result.DENY || e.useItemInHand() == org.bukkit.event.Event.Result.DENY;
    }

    /** Чи стоять меблі досі на чомусь твердому і чи їх не забудували блоком. */
    public static boolean supported(Entity box) {
        Block below = box.getLocation().clone().subtract(0, 0.05, 0).getBlock();
        if (!below.isSolid()) return false;
        Block in = box.getLocation().add(0, 0.2, 0).getBlock();
        return in.equals(below) || in.isPassable();
    }

    public static Interaction spawnBox(Location at, float width, float height, String kind, String data) {
        String id = UUID.randomUUID().toString();
        return at.getWorld().spawn(at, Interaction.class, i -> {
            i.setInteractionWidth(width);
            i.setInteractionHeight(height);
            i.setResponsive(true);
            i.setPersistent(true);
            i.getPersistentDataContainer().set(KIND, PersistentDataType.STRING, kind);
            i.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id);
            if (data != null) i.getPersistentDataContainer().set(DATA, PersistentDataType.STRING, data);
        });
    }

    /**
     * 3D-модель меблів. at — точка на землі; модель стоїть низом (y=0 моделі) на ній.
     * yaw — куди дивиться «перед» моделі (−Z у моделі).
     */
    public static ItemDisplay spawnModel(Interaction box, Location at, String model, float yaw, String part) {
        Location l = at.clone().add(0, 0.5, 0);
        l.setYaw(yaw);
        l.setPitch(0);
        String id = id(box);
        return at.getWorld().spawn(l, ItemDisplay.class, d -> {
            d.setItemStack(ResourcePack.displayItem(model));
            d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(1, 1, 1), new AxisAngle4f()));
            d.setPersistent(true);
            d.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id);
            d.getPersistentDataContainer().set(PART, PersistentDataType.STRING, part);
        });
    }

    /** Мітити довільну сутність (напр. напис) як частину меблів. */
    public static void tag(Entity part, Interaction box, String name) {
        part.getPersistentDataContainer().set(ID, PersistentDataType.STRING, id(box));
        part.getPersistentDataContainer().set(PART, PersistentDataType.STRING, name);
    }

    public static String partName(Entity e) {
        return e.getPersistentDataContainer().get(PART, PersistentDataType.STRING);
    }

    /** Усі частини (моделі, написи) цих меблів, без самої коробки. */
    public static List<Entity> parts(Interaction box) {
        String id = id(box);
        List<Entity> out = new ArrayList<>();
        if (id == null) return out;
        for (Entity e : box.getWorld().getNearbyEntities(box.getLocation().clone().add(0, 1, 0), 2, 2.5, 2)) {
            if (e == box || e instanceof Interaction) continue;
            if (id.equals(e.getPersistentDataContainer().get(ID, PersistentDataType.STRING))) out.add(e);
        }
        return out;
    }

    public static Entity part(Interaction box, String name) {
        for (Entity e : parts(box)) if (name.equals(partName(e))) return e;
        return null;
    }

    public static void setModel(Interaction box, String part, String model) {
        if (part(box, part) instanceof ItemDisplay d) d.setItemStack(ResourcePack.displayItem(model));
    }

    public static void remove(Interaction box) {
        for (Entity e : parts(box)) e.remove();
        box.remove();
    }

    /** Модель світиться сама (для банки зі світлячками). */
    public static void glow(Interaction box, String part, boolean on) {
        if (part(box, part) instanceof Display d) d.setBrightness(on ? new Display.Brightness(15, 15) : null);
    }

    /** Напрям «обличчям до гравця». */
    public static float facing(Player p) {
        float y = p.getLocation().getYaw() + 180f;
        return Math.round(y / 45f) * 45f % 360f;
    }
}
