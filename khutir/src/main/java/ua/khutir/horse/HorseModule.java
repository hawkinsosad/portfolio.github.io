package ua.khutir.horse;

import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Horse;
import org.bukkit.event.Listener;
import ua.khutir.KhutirPlugin;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Module;
import ua.khutir.Msg;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;

import java.util.List;

/** Модуль «Конюшня»: сумки, шалкер, віз, підкови, ліхтар, характер коней. */
public final class HorseModule extends Module {
    private final Horseshoes horseshoes;
    private final HorseStats stats;
    private final HorseVisuals visuals;
    private final HorseListener listener;

    public HorseModule(KhutirPlugin plugin) {
        super(plugin);
        horseshoes = new Horseshoes(plugin);
        stats = new HorseStats(plugin, horseshoes);
        visuals = new HorseVisuals(plugin);
        listener = new HorseListener(plugin, stats, visuals);
    }

    @Override public String id() { return "horses"; }
    @Override public String title() { return "Конюшня"; }

    @Override
    public List<Listener> listeners() {
        return List.of(this, horseshoes, listener);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (cartRecipe != null) e.getPlayer().discoverRecipe(cartRecipe);
    }

    private static void messages() {
        Msg.def("cart-attached", "<green>Віз запряжено! <gray>Клікни по возу, щоб відкрити.");
        Msg.def("cart-already", "<gray>Цей кінь уже тягне віз.");
        Msg.def("cart-conflict", "<gray>На коні може бути щось одне: сумки, шалкер або віз.");
        Msg.def("cart-not-empty", "<gray>Спочатку спорожни віз.");
        Msg.def("cart-removed", "<gray>Віз від'єднано.");
    }

    public Horseshoes horseshoes() { return horseshoes; }
    public HorseStats stats() { return stats; }

    private org.bukkit.NamespacedKey cartRecipe;

    @Override
    protected void onEnable() {
        horseshoes.registerItems();
        CustomItems.register(HorseListener.CART_ID, () -> CustomItems.build(Material.IRON_NUGGET, HorseListener.CART_ID,
                "<gold>Віз", "chest_minecart", 1, List.of(
                        "<gray>54 слоти для вантажу",
                        "<red>Кінь повільніший на 20% і не стрибає",
                        "",
                        "<dark_gray>ПКМ по осідланому коню — запрягти",
                        "<dark_gray>Клік по возу — відкрити")));
        if (cfg().getBoolean("horses.cart.enabled", true)) {
            cartRecipe = key("horse_cart");
            ShapedRecipe r = new ShapedRecipe(cartRecipe, CustomItems.create(HorseListener.CART_ID));
            r.shape(" C ", "PPP", "L L");
            r.setIngredient('C', Material.CHEST);
            r.setIngredient('P', new RecipeChoice.MaterialChoice(Tag.PLANKS));
            r.setIngredient('L', new RecipeChoice.MaterialChoice(Tag.LOGS));
            r.setCategory(org.bukkit.inventory.recipe.CraftingBookCategory.MISC);
            plugin.getServer().addRecipe(r);
            for (var p : plugin.getServer().getOnlinePlayers()) p.discoverRecipe(cartRecipe);
        }
        messages();
        if (cfg().getBoolean("horses.horseshoes.enabled", true)) horseshoes.registerRecipes();
        every(1, visuals::tick);
        every(10, stats::rideTick);
        every(200, stats::regenTick);
        for (World w : plugin.getServer().getWorlds()) {
            for (Entity e : w.getEntities()) {
                if (HorseVisuals.isOurDisplay(e)) e.remove();
                else if (e instanceof Horse h) listener.prepare(h);
            }
        }
    }

    @Override
    protected void onDisable() {
        listener.closeAllMenus();
        visuals.cleanupAll();
        horseshoes.unregisterRecipes();
        if (cartRecipe != null) plugin.getServer().removeRecipe(cartRecipe);
        for (World w : plugin.getServer().getWorlds())
            for (Horse h : w.getEntitiesByClass(Horse.class)) HorseStats.clear(h);
    }
}
