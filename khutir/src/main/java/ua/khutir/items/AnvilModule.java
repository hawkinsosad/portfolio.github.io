package ua.khutir.items;

import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.view.AnvilView;
import ua.khutir.KhutirPlugin;
import ua.khutir.core.Module;

/** Ковадло без «Занадто дорого!»: вартість ремонту/зачарування обмежена (за замовчуванням 30 рівнів). */
public final class AnvilModule extends Module {
    public AnvilModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "anvil"; }
    @Override public String title() { return "Ковадло без обмеження"; }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onAnvil(PrepareAnvilEvent e) {
        if (e.getResult() == null || e.getResult().getType().isAir()) return;
        AnvilView v = e.getView();
        int cap = Math.max(1, Math.min(39, sec().getInt("max-cost", 30)));
        if (v.getRepairCost() > cap) v.setRepairCost(cap);
    }
}
