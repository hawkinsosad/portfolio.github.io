package ua.khutir.decor;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Cod;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntitySnapshot;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.MagmaCube;
import org.bukkit.entity.Player;
import org.bukkit.entity.PufferFish;
import org.bukkit.entity.Salmon;
import org.bukkit.entity.Slime;
import org.bukkit.entity.TropicalFish;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import org.bukkit.Tag;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Furniture;
import ua.khutir.core.Module;
import ua.khutir.util.Items;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Скляні банки: ловиш у банку рибку, бджолу, малого слизня чи світлячків, наливаєш мед — і ставиш на полицю.
 * Банка стоїть як окрема 3D-модель (без блоку); ЛКМ — забрати, Shift+ПКМ банкою по блоку — випустити.
 */
public class JarsModule extends Module {
    public static final String KIND = "jar";
    private static final String P = "decor:";
    /** варіант → назва */
    private static final Map<String, String> NAMES = new LinkedHashMap<>();
    static {
        NAMES.put("jar", "<white>Скляна банка");
        NAMES.put("jar_cod", "<aqua>Банка з тріскою");
        NAMES.put("jar_salmon", "<aqua>Банка з лососем");
        NAMES.put("jar_tropical", "<aqua>Банка з тропічною рибкою");
        NAMES.put("jar_puffer", "<aqua>Банка з рибою-фугу");
        NAMES.put("jar_bee", "<yellow>Банка з бджолою");
        NAMES.put("jar_slime", "<green>Банка зі слизнем");
        NAMES.put("jar_magma", "<red>Банка з магмовим кубиком");
        NAMES.put("jar_firefly", "<yellow>Банка зі світлячками");
        for (int i = 1; i <= 4; i++) NAMES.put("jar_honey_" + i, "<gold>Банка меду <gray>(" + i + "/4)");
    }
    private NamespacedKey recipeKey, entityKey;

    public JarsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "jars"; }
    @Override public String title() { return "Банки"; }

    @Override
    protected void onEnable() {
        Msg.def("jar-caught", "<green>Спіймано в банку!");
        Msg.def("jar-fireflies-day", "<gray>Світлячки вилітають лише вночі.");
        Msg.def("jar-released", "<gray>Випущено на волю.");

        for (Map.Entry<String, String> en : NAMES.entrySet()) {
            String v = en.getKey(), id = P + v;
            List<String> lore = switch (v) {
                case "jar" -> List.of("<gray>ПКМ по рибці, бджолі, малому слизню —", "<gray>спіймати. ПКМ по кущику світлячків уночі.",
                        "<gray>Постав на блок — прикраса. Мед — пляшечками.");
                case "jar_cod", "jar_salmon", "jar_tropical", "jar_puffer", "jar_bee", "jar_slime", "jar_magma" ->
                        List.of("<gray>Постав на блок — прикраса.", "<gray>Shift+ПКМ по блоку — випустити.");
                case "jar_firefly" -> List.of("<gray>Постав на блок — світиться вночі.", "<gray>Shift+ПКМ по блоку — випустити.");
                default -> List.of("<gray>Постав на блок — прикраса.", "<gray>Порожня пляшечка по банці — набрати меду.");
            };
            CustomItems.register(id, () -> CustomItems.build(Material.IRON_NUGGET, id, en.getValue(),
                    v.startsWith("jar_honey") ? "honey_bottle" : "glass_bottle", 16, lore));
        }

        entityKey = key("jar_entity");
        recipeKey = key("jar_recipe");
        ItemStack out = CustomItems.create(P + "jar");
        out.setAmount(2);
        ShapedRecipe r = new ShapedRecipe(recipeKey, out);
        r.shape(" W ", "G G", "GGG");
        r.setIngredient('W', new RecipeChoice.MaterialChoice(Tag.PLANKS));
        r.setIngredient('G', Material.GLASS);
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

    private static String variant(ItemStack it) {
        String id = CustomItems.id(it);
        if (id == null || !id.startsWith(P + "jar")) return null;
        return id.substring(P.length());
    }

    private static boolean isCreature(String v) {
        return switch (v) {
            case "jar_cod", "jar_salmon", "jar_tropical", "jar_puffer", "jar_bee", "jar_slime", "jar_magma", "jar_firefly" -> true;
            default -> false;
        };
    }

    // ═════════ Ловимо ═════════

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Entity t = e.getRightClicked();
        if (KIND.equals(Furniture.kind(t))) {
            e.setCancelled(true);
            usePlaced(p, (Interaction) t);
            return;
        }
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (!"jar".equals(variant(hand))) return;
        String got = switch (t) {
            case Cod c -> "jar_cod";
            case Salmon s -> "jar_salmon";
            case TropicalFish f -> "jar_tropical";
            case PufferFish f -> "jar_puffer";
            case Bee b -> "jar_bee";
            case MagmaCube m when m.getSize() <= 1 -> "jar_magma";
            case Slime s when s.getSize() <= 1 && !(s instanceof MagmaCube) -> "jar_slime";
            default -> null;
        };
        if (got == null) return;
        e.setCancelled(true);
        ItemStack jar = jarItem(got, remember(t));
        t.remove();
        Items.consumeOne(p);
        Items.give(p, jar);
        p.playSound(p.getLocation(), Sound.ITEM_BOTTLE_FILL, 1f, 1.2f);
        Msg.actionBar(p, "jar-caught");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onBlock(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        String v = variant(e.getItem());
        if (v == null) return;
        Player p = e.getPlayer();
        Block b = e.getClickedBlock();
        if (b == null || Furniture.denied(e)) return;
        // світлячки з кущика
        if (v.equals("jar") && b.getType() == Material.FIREFLY_BUSH) {
            e.setCancelled(true);
            long time = b.getWorld().getTime();
            if (time < 12500 || time > 23500) {
                Msg.actionBar(p, "jar-fireflies-day");
                return;
            }
            Items.consumeOne(p);
            Items.give(p, CustomItems.create(P + "jar_firefly"));
            p.playSound(p.getLocation(), Sound.ITEM_BOTTLE_FILL, 1f, 1.5f);
            b.getWorld().spawnParticle(Particle.FIREFLY, b.getLocation().add(0.5, 0.8, 0.5), 6, 0.3, 0.3, 0.3, 0);
            Msg.actionBar(p, "jar-caught");
            return;
        }
        // випустити
        if (p.isSneaking() && isCreature(v)) {
            e.setCancelled(true);
            Location at = b.getRelative(e.getBlockFace()).getLocation().add(0.5, 0.1, 0.5);
            release(v, at, e.getItem().getPersistentDataContainer().get(entityKey, PersistentDataType.STRING));
            Items.consumeOne(p);
            Items.give(p, CustomItems.create(P + "jar"));
            p.playSound(at, Sound.ITEM_BOTTLE_EMPTY, 1f, 1.2f);
            Msg.actionBar(p, "jar-released");
            return;
        }
        // поставити
        Location at = Furniture.spot(e, 0.3, 1);
        if (at == null) return;
        e.setCancelled(true);
        Interaction box = Furniture.spawnBox(at, 0.55f, 0.8f, KIND, v);
        String who = e.getItem().getPersistentDataContainer().get(entityKey, PersistentDataType.STRING);
        if (who != null) box.getPersistentDataContainer().set(entityKey, PersistentDataType.STRING, who);
        Furniture.spawnModel(box, at, v, Furniture.facing(p), "jar");
        afterChange(box, v);
        Items.consumeOne(p);
        at.getWorld().playSound(at, Sound.BLOCK_GLASS_PLACE, 1f, 1.1f);
        p.swingMainHand();
    }

    /** Дані особливого звірятка: ім'я, забарвлення тропічної рибки, малеча. Звичайні не запам'ятовуємо — їхні банки складаються в стос. */
    private static String remember(Entity t) {
        boolean special = t instanceof TropicalFish || t.customName() != null || t instanceof Ageable a && !a.isAdult();
        EntitySnapshot s = special ? t.createSnapshot() : null;
        return s == null ? null : s.getAsString();
    }

    private ItemStack jarItem(String v, String who) {
        ItemStack it = CustomItems.create(P + v);
        if (it == null || who == null) return it;
        it.editPersistentDataContainer(c -> c.set(entityKey, PersistentDataType.STRING, who));
        return it;
    }

    private void release(String v, Location at, String who) {
        World w = at.getWorld();
        if (who != null) {
            try {
                Bukkit.getEntityFactory().createEntitySnapshot(who).createEntity(at);
                return;
            } catch (IllegalArgumentException ex) {
                plugin.getLogger().warning("Не вдалося відновити звірятко з банки: " + ex.getMessage()); // випускаємо звичайне
            }
        }
        switch (v) {
            case "jar_cod" -> w.spawnEntity(at, EntityType.COD);
            case "jar_salmon" -> w.spawnEntity(at, EntityType.SALMON);
            case "jar_tropical" -> w.spawnEntity(at, EntityType.TROPICAL_FISH);
            case "jar_puffer" -> w.spawnEntity(at, EntityType.PUFFERFISH);
            case "jar_bee" -> w.spawnEntity(at, EntityType.BEE);
            case "jar_slime" -> w.spawn(at, Slime.class, s -> s.setSize(1));
            case "jar_magma" -> w.spawn(at, MagmaCube.class, s -> s.setSize(1));
            case "jar_firefly" -> w.spawnParticle(Particle.FIREFLY, at, 10, 0.5, 0.5, 0.5, 0);
            default -> {}
        }
    }

    // ═════════ Поставлена банка ═════════

    private void usePlaced(Player p, Interaction box) {
        String v = Furniture.data(box);
        ItemStack hand = p.getInventory().getItemInMainHand();
        Location c = box.getLocation().add(0, 0.4, 0);
        int honey = v.startsWith("jar_honey_") ? Integer.parseInt(v.substring(10)) : (v.equals("jar") ? 0 : -1);
        if (hand.getType() == Material.HONEY_BOTTLE && !CustomItems.isCustom(hand) && honey >= 0 && honey < 4) {
            setVariant(box, "jar_honey_" + (honey + 1));
            if (p.getGameMode() != GameMode.CREATIVE) {
                Items.consumeOne(p);
                Items.give(p, ItemStack.of(Material.GLASS_BOTTLE));
            }
            p.playSound(c, Sound.ITEM_BOTTLE_EMPTY, 1f, 0.9f);
            return;
        }
        if (hand.getType() == Material.GLASS_BOTTLE && !CustomItems.isCustom(hand) && honey > 0) {
            setVariant(box, honey == 1 ? "jar" : "jar_honey_" + (honey - 1));
            if (p.getGameMode() != GameMode.CREATIVE) Items.consumeOne(p);
            Items.give(p, ItemStack.of(Material.HONEY_BOTTLE));
            p.playSound(c, Sound.ITEM_BOTTLE_FILL, 1f, 0.9f);
            return;
        }
        if (p.isSneaking() && Items.isEmpty(hand)) {
            pickUp(box, p);
            return;
        }
        World w = box.getWorld();
        switch (v) {
            case "jar_bee" -> w.playSound(c, Sound.ENTITY_BEE_POLLINATE, 0.8f, 1.2f);
            case "jar_slime" -> {
                w.playSound(c, Sound.ENTITY_SLIME_SQUISH_SMALL, 1f, 1f);
                w.spawnParticle(Particle.ITEM_SLIME, c, 4, 0.1, 0.1, 0.1, 0);
            }
            case "jar_magma" -> {
                w.playSound(c, Sound.ENTITY_MAGMA_CUBE_SQUISH_SMALL, 1f, 1f);
                w.spawnParticle(Particle.SMALL_FLAME, c, 3, 0.1, 0.1, 0.1, 0);
            }
            case "jar_cod", "jar_salmon", "jar_tropical", "jar_puffer" -> {
                w.playSound(c, Sound.ENTITY_FISH_SWIM, 0.8f, 1.2f);
                w.spawnParticle(Particle.SPLASH, c.clone().add(0, 0.2, 0), 5, 0.1, 0, 0.1, 0);
            }
            case "jar_firefly" -> w.spawnParticle(Particle.FIREFLY, c, 6, 0.4, 0.4, 0.4, 0);
            default -> w.playSound(c, Sound.BLOCK_GLASS_HIT, 1f, 1.4f);
        }
    }

    // подія приходить уже скасованою (Interaction не можна «вдарити») — тому без ignoreCancelled
    @EventHandler(priority = EventPriority.HIGH)
    public void onHit(PrePlayerAttackEntityEvent e) {
        if (!KIND.equals(Furniture.kind(e.getAttacked()))) return;
        e.setCancelled(true);
        pickUp((Interaction) e.getAttacked(), e.getPlayer());
    }

    private void pickUp(Interaction box, Player p) {
        String v = Furniture.data(box);
        String who = box.getPersistentDataContainer().get(entityKey, PersistentDataType.STRING);
        Location at = box.getLocation();
        clearLight(box);
        Furniture.remove(box);
        at.getWorld().playSound(at, Sound.BLOCK_GLASS_HIT, 1f, 1f);
        ItemStack drop = jarItem(v, who);
        if (drop == null) return;
        if (p == null) at.getWorld().dropItemNaturally(at.add(0, 0.3, 0), drop);
        else if (p.getGameMode() != GameMode.CREATIVE) Items.give(p, drop);
    }

    private void setVariant(Interaction box, String v) {
        Furniture.setData(box, v);
        Furniture.setModel(box, "jar", v);
        afterChange(box, v);
    }

    /** Світлячки світяться; решта — ні. */
    private void afterChange(Interaction box, String v) {
        boolean fly = v.equals("jar_firefly");
        Furniture.glow(box, "jar", fly);
        if (fly) setLight(box);
        else clearLight(box);
    }

    private void setLight(Interaction box) {
        Block b = box.getLocation().clone().add(0, 0.2, 0).getBlock();
        if (!b.getType().isAir() && b.getType() != Material.LIGHT) return;
        int level = Math.max(1, Math.min(15, sec().getInt("firefly-light", 10)));
        if (b.getType() == Material.LIGHT && b.getBlockData() instanceof Levelled l && l.getLevel() == level) return;
        b.setType(Material.LIGHT, false);
        if (b.getBlockData() instanceof Levelled l) {
            l.setLevel(level);
            b.setBlockData(l, false);
        }
    }

    private static void clearLight(Interaction box) {
        Block b = box.getLocation().clone().add(0, 0.2, 0).getBlock();
        if (b.getType() == Material.LIGHT) b.setType(Material.AIR, false);
    }

    /** Банки без опори падають; світлячки блимають, якщо поруч хтось є. */
    private void tick() {
        for (World w : plugin.getServer().getWorlds()) {
            for (Interaction box : w.getEntitiesByClass(Interaction.class)) {
                if (!KIND.equals(Furniture.kind(box))) continue;
                if (!Furniture.supported(box)) {
                    pickUp(box, null);
                    continue;
                }
                if ("jar_firefly".equals(Furniture.data(box))) {
                    setLight(box);
                    Location c = box.getLocation().add(0, 0.4, 0);
                    if (!c.getNearbyPlayers(24).isEmpty() && Math.random() < 0.6)
                        w.spawnParticle(Particle.FIREFLY, c, 1, 0.12, 0.15, 0.12, 0);
                }
            }
        }
    }
}
