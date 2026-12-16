package ua.khutir.horse;

import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.view.AnvilView;
import ua.khutir.core.CustomItems;
import ua.khutir.KhutirPlugin;
import ua.khutir.util.Items;

import java.util.ArrayList;
import java.util.List;

/** Предмети-підкови, рецепти та захист від використання підков у ванільних рецептах. */
public final class Horseshoes implements Listener {
    private static final String PREFIX = "horseshoe:";
    private final KhutirPlugin plugin;
    private final List<NamespacedKey> recipeKeys = new ArrayList<>();
    private NamespacedKey ironKey, goldKey, diamondKey, spikedKey, netheriteKey;

    public Horseshoes(KhutirPlugin plugin) {
        this.plugin = plugin;
    }

    // ═════════ Предмети ═════════

    public int durability(HorseshoeType t) {
        return Math.max(1, plugin.getConfig().getInt("horses.horseshoes." + t.id + ".durability", 300));
    }

    public ConfigurationSection cfg(HorseshoeType t) {
        ConfigurationSection s = plugin.getConfig().getConfigurationSection("horses.horseshoes." + t.id);
        return s != null ? s : plugin.getConfig().createSection("horses.horseshoes." + t.id);
    }

    public ItemStack create(HorseshoeType t) {
        List<String> lore = new ArrayList<>();
        lore.add("<dark_gray>Копита не стираються");
        lore.addAll(t.effects);
        lore.add("");
        lore.add("<dark_gray>ПКМ по приручному коню — підкувати");
        ItemStack it = CustomItems.build(Material.IRON_NUGGET, PREFIX + t.id, t.color + t.title, t.model, 1, lore);
        ItemMeta meta = it.getItemMeta();
        if (meta instanceof Damageable d) d.setMaxDamage(durability(t));
        it.setItemMeta(meta);
        return it;
    }

    public void registerItems() {
        for (HorseshoeType t : HorseshoeType.values()) CustomItems.register(PREFIX + t.id, () -> create(t));
    }

    /** Тип підкови або null, якщо це не підкова. */
    public static HorseshoeType typeOf(ItemStack it) {
        String s = CustomItems.id(it);
        if (s == null || !s.startsWith(PREFIX)) return null;
        return HorseshoeType.byId(s.substring(PREFIX.length()));
    }

    /** Знос на 1. Повертає true, якщо підкова зламалася. */
    public static boolean damage(ItemStack shoe, int amount) {
        ItemMeta meta = shoe.getItemMeta();
        if (!(meta instanceof Damageable d)) return false;
        int max = d.hasMaxDamage() ? d.getMaxDamage() : 300;
        d.setDamage(d.getDamage() + amount);
        shoe.setItemMeta(meta);
        return d.getDamage() >= max;
    }

    public static String durabilityText(ItemStack shoe) {
        if (!(shoe.getItemMeta() instanceof Damageable d) || !d.hasMaxDamage()) return "";
        return (d.getMaxDamage() - d.getDamage()) + "/" + d.getMaxDamage();
    }

    // ═════════ Рецепти ═════════

    public void registerRecipes() {
        ironKey = new NamespacedKey(plugin, "horseshoe_iron");
        goldKey = new NamespacedKey(plugin, "horseshoe_gold");
        diamondKey = new NamespacedKey(plugin, "horseshoe_diamond");
        spikedKey = new NamespacedKey(plugin, "horseshoe_spiked");
        netheriteKey = new NamespacedKey(plugin, "horseshoe_netherite");

        // I N I
        // I   I    (4 злитки + 1 самородок)
        ShapedRecipe iron = new ShapedRecipe(ironKey, create(HorseshoeType.IRON));
        iron.shape("INI", "I I");
        iron.setIngredient('I', Material.IRON_INGOT);
        iron.setIngredient('N', Material.IRON_NUGGET);
        add(iron);

        ShapedRecipe gold = new ShapedRecipe(goldKey, create(HorseshoeType.GOLD));
        gold.shape("INI", "I I");
        gold.setIngredient('I', Material.GOLD_INGOT);
        gold.setIngredient('N', Material.GOLD_NUGGET);
        add(gold);

        // Залізні підкови + 2 алмази
        ShapelessRecipe diamond = new ShapelessRecipe(diamondKey, create(HorseshoeType.DIAMOND));
        diamond.addIngredient(new RecipeChoice.ExactChoice(create(HorseshoeType.IRON))); // лише нові залізні підкови
        diamond.addIngredient(2, Material.DIAMOND);
        add(diamond);

        // Залізні підкови + 2 кременю
        ShapelessRecipe spiked = new ShapelessRecipe(spikedKey, create(HorseshoeType.SPIKED));
        spiked.addIngredient(new RecipeChoice.ExactChoice(create(HorseshoeType.IRON)));
        spiked.addIngredient(2, Material.FLINT);
        add(spiked);

        // Стіл ковальства: шаблон покращення + алмазні підкови + незеритовий злиток
        SmithingTransformRecipe netherite = new SmithingTransformRecipe(netheriteKey, create(HorseshoeType.NETHERITE),
                new RecipeChoice.MaterialChoice(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE),
                new RecipeChoice.MaterialChoice(Material.IRON_NUGGET),
                new RecipeChoice.MaterialChoice(Material.NETHERITE_INGOT));
        add(netherite);

        CustomItems.allowCraft(diamondKey, CustomItems.requires(PREFIX + "iron"));
        CustomItems.allowCraft(spikedKey, CustomItems.requires(PREFIX + "iron"));
        CustomItems.allowSmithing(netheriteKey, inv -> typeOf(inv.getInputEquipment()) == HorseshoeType.DIAMOND
                && !CustomItems.isCustom(inv.getInputMineral()) && !CustomItems.isCustom(inv.getInputTemplate()));

        for (var p : Bukkit.getOnlinePlayers()) p.discoverRecipes(recipeKeys);
    }

    private void add(Recipe r) {
        if (r instanceof org.bukkit.inventory.CraftingRecipe cr) {
            cr.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.EQUIPMENT);
            cr.setGroup("khutir_horseshoes");
        }
        Bukkit.addRecipe(r);
        recipeKeys.add(((Keyed) r).getKey());
    }

    public void unregisterRecipes() {
        for (NamespacedKey k : recipeKeys) Bukkit.removeRecipe(k);
        recipeKeys.clear();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (plugin.getConfig().getBoolean("horses.horseshoes.enabled", true)) e.getPlayer().discoverRecipes(recipeKeys);
    }

    /** Незеритові підкови отримують таку ж частку зносу, як алмазні. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onSmith(PrepareSmithingEvent e) {
        SmithingInventory inv = e.getInventory();
        if (!(inv.getRecipe() instanceof Keyed k) || !k.getKey().equals(netheriteKey)) return;
        ItemStack base = inv.getInputEquipment();
        if (typeOf(base) != HorseshoeType.DIAMOND) return;
        ItemStack out = create(HorseshoeType.NETHERITE);
        if (base.getItemMeta() instanceof Damageable in && in.hasMaxDamage() && out.getItemMeta() instanceof Damageable od) {
            double used = (double) in.getDamage() / in.getMaxDamage();
            od.setDamage((int) Math.round(used * od.getMaxDamage()));
            out.setItemMeta(od);
        }
        e.setResult(out);
    }

    /** Ремонт на ковадлі: підкови + матеріал (залізо/золото/алмаз/незерит). Кожен матеріал — +25% міцності. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(PrepareAnvilEvent e) {
        AnvilInventory inv = e.getInventory();
        ItemStack first = inv.getFirstItem();
        ItemStack second = inv.getSecondItem();
        HorseshoeType t = typeOf(first);
        if (t == null) return;
        if (Items.isEmpty(second)) return; // просте перейменування — як у ванілі
        Material need = switch (t) {
            case IRON, SPIKED -> Material.IRON_INGOT;
            case GOLD -> Material.GOLD_INGOT;
            case DIAMOND -> Material.DIAMOND;
            case NETHERITE -> Material.NETHERITE_INGOT;
        };
        if (second.getType() != need || CustomItems.isCustom(second)) {
            e.setResult(null);
            return;
        }
        ItemStack out = first.clone();
        if (!(out.getItemMeta() instanceof Damageable d) || !d.hasMaxDamage() || d.getDamage() <= 0) {
            e.setResult(null);
            return;
        }
        int per = Math.max(1, d.getMaxDamage() / 4);
        int count = Math.min(second.getAmount(), (d.getDamage() + per - 1) / per);
        d.setDamage(Math.max(0, d.getDamage() - per * count));
        out.setItemMeta(d);
        e.setResult(out);
        AnvilView view = e.getView();
        view.setRepairItemCountCost(count);
        view.setRepairCost(Math.max(1, count));
    }
}
