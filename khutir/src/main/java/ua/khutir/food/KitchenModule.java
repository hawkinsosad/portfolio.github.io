package ua.khutir.food;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.FoodComponent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import ua.khutir.KhutirPlugin;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Module;

import java.util.ArrayList;
import java.util.List;

/** Кухня: нові страви з ванільних продуктів — ситніші за звичайну їжу, деякі з невеликим ефектом. */
public final class KitchenModule extends Module {
    private record Dish(String id, String name, Material base, String model, int nutrition, float saturation,
                        int amount, PotionEffect effect, String effectText, Material[] ingredients) {}

    private final List<Dish> dishes = new ArrayList<>();
    private final List<NamespacedKey> recipes = new ArrayList<>();

    public KitchenModule(KhutirPlugin plugin) {
        super(plugin);
        dishes.add(new Dish("borshch", "<red>Борщ", Material.MUSHROOM_STEW, "beetroot_soup", 10, 12f, 1,
                new PotionEffect(PotionEffectType.REGENERATION, 8 * 20, 0), "Регенерація I (8 с)",
                new Material[]{Material.BEETROOT, Material.BEETROOT, Material.BEETROOT, Material.POTATO, Material.CARROT, Material.BOWL}));
        dishes.add(new Dish("yushka", "<aqua>Юшка", Material.MUSHROOM_STEW, "rabbit_stew", 10, 12f, 1,
                new PotionEffect(PotionEffectType.WATER_BREATHING, 30 * 20, 0), "Підводне дихання (30 с)",
                new Material[]{Material.COOKED_COD, Material.COOKED_SALMON, Material.POTATO, Material.BOWL}));
        dishes.add(new Dish("hunter_stew", "<gold>Мисливське рагу", Material.MUSHROOM_STEW, "rabbit_stew", 12, 15f, 1,
                new PotionEffect(PotionEffectType.SPEED, 30 * 20, 0), "Швидкість I (30 с)",
                new Material[]{Material.COOKED_RABBIT, Material.COOKED_MUTTON, Material.BAKED_POTATO, Material.BROWN_MUSHROOM, Material.BOWL}));
        dishes.add(new Dish("varenyky", "<white>Вареники з ягодами", Material.BREAD, "cookie", 7, 9f, 2, null, null,
                new Material[]{Material.WHEAT, Material.WHEAT, Material.SWEET_BERRIES, Material.SWEET_BERRIES, Material.EGG}));
        dishes.add(new Dish("salo", "<white>Сало з хлібом", Material.BREAD, "cooked_porkchop", 11, 13f, 1, null, null,
                new Material[]{Material.COOKED_PORKCHOP, Material.BREAD}));
        dishes.add(new Dish("berry_pie", "<light_purple>Ягідний пиріг", Material.BREAD, "pumpkin_pie", 9, 10f, 1, null, null,
                new Material[]{Material.SWEET_BERRIES, Material.SWEET_BERRIES, Material.SWEET_BERRIES, Material.SUGAR, Material.EGG, Material.WHEAT}));
        dishes.add(new Dish("pancakes", "<yellow>Медові млинці", Material.BREAD, "cookie", 6, 10f, 3, null, null,
                new Material[]{Material.HONEY_BOTTLE, Material.WHEAT, Material.WHEAT, Material.EGG, Material.MILK_BUCKET}));
    }

    @Override public String id() { return "kitchen"; }
    @Override public String title() { return "Кухня"; }

    private ItemStack make(Dish d) {
        List<String> lore = new ArrayList<>();
        lore.add("<gray>Ситність: <white>" + d.nutrition() + " <gray>| Насичення: <white>" + (int) d.saturation());
        if (d.effectText() != null) lore.add("<gray>Ефект: <green>" + d.effectText());
        lore.add("<dark_gray>Страва з кухні Хутора");
        ItemStack it = CustomItems.build(d.base(), "food:" + d.id(), d.name(), d.model(), 0, lore);
        ItemMeta meta = it.getItemMeta();
        FoodComponent f = meta.getFood();
        f.setNutrition(d.nutrition());
        f.setSaturation(d.saturation());
        meta.setFood(f);
        it.setItemMeta(meta);
        it.setAmount(d.amount());
        return it;
    }

    @Override
    protected void onEnable() {
        for (Dish d : dishes) {
            CustomItems.register("food:" + d.id(), () -> {
                ItemStack it = make(d);
                it.setAmount(1);
                return it;
            });
            NamespacedKey k = key("dish_" + d.id());
            ShapelessRecipe r = new ShapelessRecipe(k, make(d));
            for (Material m : d.ingredients()) r.addIngredient(m);
            r.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.MISC);
            r.setGroup("khutir_food");
            plugin.getServer().addRecipe(r);
            recipes.add(k);
        }
        for (var p : plugin.getServer().getOnlinePlayers()) p.discoverRecipes(recipes);
    }

    @Override
    protected void onDisable() {
        for (NamespacedKey k : recipes) plugin.getServer().removeRecipe(k);
        recipes.clear();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        e.getPlayer().discoverRecipes(recipes);
    }

    @EventHandler(ignoreCancelled = true)
    public void onEat(PlayerItemConsumeEvent e) {
        String id = CustomItems.id(e.getItem());
        if (id == null || !id.startsWith("food:")) return;
        for (Dish d : dishes) {
            if (id.equals("food:" + d.id()) && d.effect() != null) {
                PotionEffect eff = d.effect();
                later(1, () -> e.getPlayer().addPotionEffect(eff));
            }
        }
    }
}
