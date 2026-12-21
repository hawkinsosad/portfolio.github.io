package ua.khutir.travel;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.CompassMeta;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Furniture;
import ua.khutir.core.Module;
import ua.khutir.util.Hints;
import ua.khutir.util.Items;

import java.util.ArrayList;
import java.util.List;

/**
 * Дорожній вказівник: стовп зі стрілками. ПКМ компасом — стрілка повертається туди, куди веде компас
 * (магніт або спавн), і на ній пишеться назва (ім'я компаса) та відстань.
 */
public class SignpostsModule extends Module {
    public static final String ID = "travel:signpost";
    public static final String KIND = "signpost";
    private static final double[] HEIGHTS = {1.45, 1.12, 0.79};
    private NamespacedKey recipeKey;

    /** Стрілка: назва, ціль (x, z) і світ. */
    private record Arrow(String label, int x, int z, String world) {
        String encode() {
            return label.replace("|", "/").replace(";", ",") + "|" + x + "|" + z + "|" + world;
        }

        static Arrow decode(String s) {
            String[] f = s.split("\\|");
            if (f.length < 4) return null;
            try {
                return new Arrow(f[0], Integer.parseInt(f[1]), Integer.parseInt(f[2]), f[3]);
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    public SignpostsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "signposts"; }
    @Override public String title() { return "Вказівники"; }

    @Override
    protected void onEnable() {
        Msg.def("signpost-full", "<gray>Більше трьох стрілок не влізе. <white>Shift+ПКМ</white> порожньою рукою — зняти верхню.");
        Msg.def("signpost-other-world", "<gray>Цей компас веде в інший світ — стрілка туди не покаже.");
        Msg.def("signpost-here", "<gray>Ціль компаса — просто тут.");
        Msg.def("signpost-added", "<green>Стрілка «<white><name></white>» — <dist> блоків.");
        Msg.def("signpost-removed", "<gray>Стрілку «<name>» знято.");
        Msg.def("signpost-empty", "<gray>На вказівнику ще немає стрілок. ПКМ <white>компасом</white> — додати.");
        Msg.def("signpost-line", "<gold>➤ <white><name></white> <gray>— <dist> блоків, <dir>");

        CustomItems.register(ID, () -> CustomItems.build(Material.IRON_NUGGET, ID, "<gold>Вказівник", "oak_sign", 16, List.of(
                "<gray>Постав на землю. ПКМ <white>компасом</white> по вказівнику —",
                "<gray>нова стрілка туди, куди веде компас (до 3).",
                "<gray>Компас із магнітом → на магніт, звичайний → на спавн.",
                "<gray>Назва стрілки = ім'я компаса (перейменуй на ковадлі).",
                "",
                "<dark_gray>Shift+ПКМ порожньою рукою — зняти стрілку, ЛКМ — забрати")));

        recipeKey = key("signpost_recipe");
        List<Material> signs = new ArrayList<>();
        for (Material m : Material.values()) {
            String n = m.name();
            if (m.isItem() && !m.isLegacy() && n.endsWith("_SIGN") && !n.contains("HANGING") && !n.contains("WALL")) signs.add(m);
        }
        ShapedRecipe r = new ShapedRecipe(recipeKey, CustomItems.create(ID));
        r.shape("N", "S", "S");
        r.setIngredient('N', new RecipeChoice.MaterialChoice(signs));
        r.setIngredient('S', Material.STICK);
        r.setCategory(CraftingBookCategory.MISC);
        plugin.getServer().addRecipe(r);
        for (Player p : plugin.getServer().getOnlinePlayers()) p.discoverRecipe(recipeKey);

        every(40, this::tick);
    }

    @Override
    protected void onDisable() {
        if (recipeKey != null) plugin.getServer().removeRecipe(recipeKey);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (recipeKey != null) e.getPlayer().discoverRecipe(recipeKey);
    }

    // ═════════ Ставимо / забираємо ═════════

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlace(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK || !CustomItems.is(e.getItem(), ID)) return;
        Location at = Furniture.spot(e, 0.4);
        if (at == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Interaction box = Furniture.spawnBox(at, 0.45f, 1.85f, KIND, "");
        Furniture.spawnModel(box, at, "signpost_post", Furniture.facing(p), "post");
        Items.consumeOne(p);
        at.getWorld().playSound(at, Sound.BLOCK_WOOD_PLACE, 1f, 1f);
        p.swingMainHand();
    }

    // подія приходить уже скасованою (Interaction не можна «вдарити») — тому без ignoreCancelled
    @EventHandler(priority = EventPriority.HIGH)
    public void onHit(PrePlayerAttackEntityEvent e) {
        if (!KIND.equals(Furniture.kind(e.getAttacked()))) return;
        e.setCancelled(true);
        breakPost((Interaction) e.getAttacked(), e.getPlayer());
    }

    private void breakPost(Interaction box, Player p) {
        Location at = box.getLocation();
        Furniture.remove(box);
        at.getWorld().playSound(at, Sound.BLOCK_WOOD_BREAK, 1f, 1f);
        if (p == null) at.getWorld().dropItemNaturally(at.add(0, 0.5, 0), CustomItems.create(ID));
        else if (p.getGameMode() != GameMode.CREATIVE) Items.give(p, CustomItems.create(ID));
    }

    private void tick() {
        for (World w : plugin.getServer().getWorlds())
            for (Interaction box : w.getEntitiesByClass(Interaction.class))
                if (KIND.equals(Furniture.kind(box)) && !Furniture.supported(box)) breakPost(box, null);
    }

    // ═════════ Стрілки ═════════

    private static List<Arrow> arrows(Interaction box) {
        List<Arrow> out = new ArrayList<>();
        for (String s : Furniture.data(box).split(";")) {
            if (s.isEmpty()) continue;
            Arrow a = Arrow.decode(s);
            if (a != null) out.add(a);
        }
        return out;
    }

    private static void save(Interaction box, List<Arrow> list) {
        StringBuilder sb = new StringBuilder();
        for (Arrow a : list) {
            if (!sb.isEmpty()) sb.append(';');
            sb.append(a.encode());
        }
        Furniture.setData(box, sb.toString());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onUse(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || !KIND.equals(Furniture.kind(e.getRightClicked()))) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        Interaction box = (Interaction) e.getRightClicked();
        ItemStack hand = p.getInventory().getItemInMainHand();
        List<Arrow> list = arrows(box);
        Location post = box.getLocation();

        if (hand.getType() == Material.COMPASS && !CustomItems.isCustom(hand)) {
            Location target;
            String label;
            CompassMeta m = (CompassMeta) hand.getItemMeta();
            if (m.hasLodestone() && m.getLodestone() != null) {
                target = m.getLodestone();
                label = "Мітка";
            } else {
                target = post.getWorld().getSpawnLocation();
                label = "Спавн";
            }
            if (m.hasCustomName()) label = PlainTextComponentSerializer.plainText().serialize(m.customName()).trim();
            if (label.length() > 16) label = label.substring(0, 16);
            if (label.isEmpty()) label = "?";
            if (target.getWorld() == null || !target.getWorld().equals(post.getWorld())) {
                Msg.actionBar(p, "signpost-other-world");
                return;
            }
            int dist = (int) Math.round(Math.hypot(target.getX() - post.getX(), target.getZ() - post.getZ()));
            if (dist < 3) {
                Msg.actionBar(p, "signpost-here");
                return;
            }
            String finalLabel = label;
            list.removeIf(a -> a.label().equalsIgnoreCase(finalLabel));
            if (list.size() >= HEIGHTS.length) {
                Msg.send(p, "signpost-full");
                return;
            }
            list.add(new Arrow(label, target.getBlockX(), target.getBlockZ(), post.getWorld().getName()));
            save(box, list);
            rebuild(box, list);
            post.getWorld().playSound(post, Sound.BLOCK_WOOD_PLACE, 1f, 1.3f);
            Msg.send(p, "signpost-added", "name", label, "dist", String.valueOf(dist));
            return;
        }
        if (p.isSneaking() && Items.isEmpty(hand)) {
            if (list.isEmpty()) return;
            Arrow a = list.removeLast();
            save(box, list);
            rebuild(box, list);
            post.getWorld().playSound(post, Sound.BLOCK_WOOD_BREAK, 1f, 1.3f);
            Msg.send(p, "signpost-removed", "name", a.label());
            return;
        }
        if (list.isEmpty()) {
            Msg.send(p, "signpost-empty");
            return;
        }
        for (Arrow a : list) {
            double dx = a.x() + 0.5 - post.getX(), dz = a.z() + 0.5 - post.getZ();
            Msg.send(p, "signpost-line", "name", a.label(), "dist", String.valueOf(Math.round(Math.hypot(dx, dz))),
                    "dir", Hints.direction(dx, dz));
        }
    }

    /** Прибрати всі стрілки й написи та поставити заново. */
    private void rebuild(Interaction box, List<Arrow> list) {
        for (Entity e : Furniture.parts(box)) {
            String n = Furniture.partName(e);
            if (n != null && !n.equals("post")) e.remove();
        }
        Location post = box.getLocation();
        for (int i = 0; i < list.size() && i < HEIGHTS.length; i++) {
            Arrow a = list.get(i);
            double dx = a.x() + 0.5 - post.getX(), dz = a.z() + 0.5 - post.getZ();
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            double h = HEIGHTS[i];
            // модель стрілки: центр дошки на y=9 моделі
            Furniture.spawnModel(box, post.clone().add(0, h - 0.5 - 1.0 / 16, 0), "signpost_arrow", yaw, "arrow" + i);
            int dist = (int) Math.round(Math.hypot(dx, dz));
            String text = a.label() + "\n" + dist + " бл.";
            int chars = Math.max(a.label().length(), String.valueOf(dist).length() + 4);
            float scale = (float) Math.min(0.55, 0.62 / (chars * 6 * 0.025));
            double textH = 19 * 0.025 * scale;
            double rad = Math.toRadians(yaw);
            double fx = -Math.sin(rad), fz = Math.cos(rad);       // уздовж стрілки
            for (int side = -1; side <= 1; side += 2) {
                float ty = yaw + 90f * side;
                double tr = Math.toRadians(ty);
                double sx = -Math.sin(tr), sz = Math.cos(tr);      // назовні від дошки
                Location l = post.clone().add(fx * 0.42 + sx * 0.056, h - textH / 2, fz * 0.42 + sz * 0.056);
                l.setYaw(ty);
                l.setPitch(0);
                int idx = i;
                TextDisplay t = post.getWorld().spawn(l, TextDisplay.class, d -> {
                    d.text(Msg.item("<#2b1d0e>" + net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(text)));
                    d.setBillboard(Display.Billboard.FIXED);
                    d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
                    d.setDefaultBackground(false);
                    d.setShadowed(false);
                    d.setLineWidth(200);
                    d.setAlignment(TextDisplay.TextAlignment.CENTER);
                    d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(),
                            new Vector3f(scale, scale, scale), new AxisAngle4f()));
                    d.setPersistent(true);
                });
                Furniture.tag(t, box, "label" + idx + (side < 0 ? "a" : "b"));
            }
        }
    }
}
