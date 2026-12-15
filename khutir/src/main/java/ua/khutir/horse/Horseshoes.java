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
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.view.AnvilView;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.Keys;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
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
        ItemStack it = ItemStack.of(Material.IRON_NUGGET);
        ItemMeta meta = it.getItemMeta();
        meta.itemName(Msg.item(t.color + t.title));
        meta.setItemModel(NamespacedKey.minecraft(t.model));
        meta.setMaxStackSize(1);
        if (meta instanceof Damageable d) d.setMaxDamage(durability(t));
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        lore.add(Msg.item("<dark_gray>Копита не стираються"));
        for (String e : t.effects) lore.add(Msg.item(e));
        lore.add(net.kyori.adventure.text.Component.empty());
        lore.add(Msg.item("<dark_gray>ПКМ по приручному коню — підкувати"));
        meta.lore(lore);
        meta.getPersistentDataContainer().set(Keys.ITEM_TYPE, PersistentDataType.STRING, PREFIX + t.id);
        it.setItemMeta(meta);
        return it;
    }

    /** Тип підкови або null, якщо це не підкова. */
    public static HorseshoeType typeOf(ItemStack it) {
        if (Items.isEmpty(it) || !it.hasItemMeta()) return null;
        String s = it.getItemMeta().getPersistentDataContainer().get(Keys.ITEM_TYPE, PersistentDataType.STRING);
        if (s == null || !s.startsWith(PREFIX)) return null;
        return HorseshoeType.byId(s.substring(PREFIX.length()));
    }

    public static boolean isCustom(ItemStack it) {
        return !Items.isEmpty(it) && it.hasItemMeta()
                && it.getItemMeta().getPersistentDataContainer().has(Keys.ITEM_TYPE);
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
        diamond.addIngredient(Material.IRON_NUGGET);
        diamond.addIngredient(2, Material.DIAMOND);
        add(diamond);

        // Залізні підкови + 2 кременю
        ShapelessRecipe spiked = new ShapelessRecipe(spikedKey, create(HorseshoeType.SPIKED));
        spiked.addIngredient(Material.IRON_NUGGET);
        spiked.addIngredient(2, Material.FLINT);
        add(spiked);

        // Стіл ковальства: шаблон покращення + алмазні підкови + незеритовий злиток
        SmithingTransformRecipe netherite = new SmithingTransformRecipe(netheriteKey, create(HorseshoeType.NETHERITE),
                new RecipeChoice.MaterialChoice(Material.NETHERITE_UPGRADE_SMITHING_TEMPLATE),
                new RecipeChoice.MaterialChoice(Material.IRON_NUGGET),
                new RecipeChoice.MaterialChoice(Material.NETHERITE_INGOT));
        add(netherite);

        for (var p : Bukkit.getOnlinePlayers()) p.discoverRecipes(recipeKeys);
    }

    private void add(Recipe r) {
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

    // ═════════ Захист рецептів ═════════

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCraft(PrepareItemCraftEvent e) {
        Recipe r = e.getRecipe();
        NamespacedKey key = r instanceof Keyed k ? k.getKey() : null;
        ItemStack[] matrix = e.getInventory().getMatrix();
        boolean ours = key != null && recipeKeys.contains(key);

        if (ours && !plugin.getConfig().getBoolean("horses.horseshoes.enabled", true)) {
            e.getInventory().setResult(null);
            return;
        }
        if (ours && (key.equals(diamondKey) || key.equals(spikedKey))) {
            // Самородок у рецепті має бути саме залізними підковами
            for (ItemStack it : matrix) {
                if (it != null && it.getType() == Material.IRON_NUGGET && typeOf(it) != HorseshoeType.IRON) {
                    e.getInventory().setResult(null);
                    return;
                }
            }
            return;
        }
        // Будь-який інший рецепт (і наші залізні/золоті) — підкови як інгредієнт заборонені
        for (ItemStack it : matrix) {
            if (isCustom(it)) {
                e.getInventory().setResult(null);
                return;
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSmith(PrepareSmithingEvent e) {
        SmithingInventory inv = e.getInventory();
        Recipe r = inv.getRecipe();
        boolean ours = r instanceof Keyed k && k.getKey().equals(netheriteKey);
        ItemStack base = inv.getInputEquipment();
        if (ours) {
            if (typeOf(base) != HorseshoeType.DIAMOND || !plugin.getConfig().getBoolean("horses.horseshoes.enabled", true)) {
                e.setResult(null);
            } else {
                // Переносимо знос: незеритові підкови отримують таку ж частку міцності
                ItemStack out = create(HorseshoeType.NETHERITE);
                if (base.getItemMeta() instanceof Damageable in && in.hasMaxDamage()
                        && out.getItemMeta() instanceof Damageable od) {
                    double used = (double) in.getDamage() / in.getMaxDamage();
                    od.setDamage((int) Math.round(used * od.getMaxDamage()));
                    out.setItemMeta(od);
                }
                e.setResult(out);
            }
            return;
        }
        if (isCustom(base) || isCustom(inv.getInputMineral()) || isCustom(inv.getInputTemplate())) e.setResult(null);
    }

    /** Ремонт на ковадлі: підкови + матеріал (залізо/золото/алмаз/незерит). Кожен матеріал — +25% міцності. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(PrepareAnvilEvent e) {
        AnvilInventory inv = e.getInventory();
        ItemStack first = inv.getFirstItem();
        ItemStack second = inv.getSecondItem();
        HorseshoeType t = typeOf(first);
        if (t == null) {
            if (isCustom(second)) e.setResult(null);
            return;
        }
        if (Items.isEmpty(second)) return; // просте перейменування — як у ванілі
        Material need = switch (t) {
            case IRON, SPIKED -> Material.IRON_INGOT;
            case GOLD -> Material.GOLD_INGOT;
            case DIAMOND -> Material.DIAMOND;
            case NETHERITE -> Material.NETHERITE_INGOT;
        };
        if (second.getType() != need || isCustom(second)) {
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
