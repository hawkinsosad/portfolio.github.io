package ua.khutir.travel;

import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Rail;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.vehicle.VehicleExitEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.util.Vector;
import ua.khutir.KhutirPlugin;
import ua.khutir.core.Module;

/**
 * Швидкі вагонетки: на довгих прямих коліях вагонетка з гравцем розганяється вдвічі швидше.
 * Перед поворотом, схилом чи кінцем колії швидкість автоматично повертається до звичайної.
 */
public final class MinecartsModule extends Module {
    private static final double VANILLA = 0.4;

    public MinecartsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "minecarts"; }
    @Override public String title() { return "Швидкі вагонетки"; }

    private static boolean straight(Block b, Rail.Shape want) {
        if (!(b.getBlockData() instanceof Rail r)) return false;
        return r.getShape() == want;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMove(VehicleMoveEvent e) {
        if (!(e.getVehicle() instanceof Minecart cart) || cart.getPassengers().isEmpty()
                || !(cart.getPassengers().getFirst() instanceof Player)) return;
        Block here = cart.getLocation().getBlock();
        if (!(here.getBlockData() instanceof Rail rail)) {
            cart.setMaxSpeed(VANILLA);
            return;
        }
        Rail.Shape shape = rail.getShape();
        Vector v = cart.getVelocity();
        BlockFace dir = null;
        if (shape == Rail.Shape.NORTH_SOUTH && Math.abs(v.getZ()) > 0.01) dir = v.getZ() > 0 ? BlockFace.SOUTH : BlockFace.NORTH;
        else if (shape == Rail.Shape.EAST_WEST && Math.abs(v.getX()) > 0.01) dir = v.getX() > 0 ? BlockFace.EAST : BlockFace.WEST;

        boolean fast = false;
        if (dir != null) {
            fast = true;
            int look = Math.max(2, sec().getInt("look-ahead", 6));
            Block b = here;
            for (int i = 0; i < look; i++) {
                b = b.getRelative(dir);
                if (!straight(b, shape)) {
                    fast = false;
                    break;
                }
            }
        }
        double max = fast ? sec().getDouble("max-speed", 0.8) : VANILLA;
        cart.setMaxSpeed(max);
        if (!fast && v.length() > VANILLA) cart.setVelocity(v.normalize().multiply(VANILLA));
    }

    @EventHandler
    public void onExit(VehicleExitEvent e) {
        if (e.getVehicle() instanceof Minecart cart) cart.setMaxSpeed(VANILLA);
    }

}
