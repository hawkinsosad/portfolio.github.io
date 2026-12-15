package ua.khutir.horse;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.OfflinePlayer;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.AnimalTamer;
import org.bukkit.entity.Horse;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import ua.khutir.Msg;

import java.util.Locale;

/** Огляд коня палицею: характеристики «від природи», характер, спорядження. */
public final class HorseInfo {
    private HorseInfo() {}

    public static String name(Horse h) {
        Component c = h.customName();
        return c != null ? PlainTextComponentSerializer.plainText().serialize(c) : "Кінь";
    }

    private static double base(Horse h, Attribute a, double def) {
        AttributeInstance i = h.getAttribute(a);
        return i == null ? def : i.getBaseValue();
    }

    private static String stars(double v, double min, double max) {
        int n = (int) Math.round(1 + 4 * Math.max(0, Math.min(1, (v - min) / (max - min))));
        return "<gold>" + "★".repeat(n) + "<dark_gray>" + "★".repeat(5 - n);
    }

    private static String f(double v) {
        return String.format(Locale.US, "%.1f", v);
    }

    public static void show(Player p, Horse h, boolean traitsEnabled) {
        double speed = base(h, Attribute.MOVEMENT_SPEED, 0.225);
        double speedBps = speed * 42.16;
        double jump = base(h, Attribute.JUMP_STRENGTH, 0.7);
        double jumpHeight = -0.1817584952 * Math.pow(jump, 3) + 3.689713992 * jump * jump + 2.128599134 * jump - 0.343930367;
        double maxHp = base(h, Attribute.MAX_HEALTH, 20);

        p.sendMessage(Msg.item("<dark_gray>━━━━━━━━ <gold>🐴 " + esc(name(h)) + " <dark_gray>━━━━━━━━"));
        if (traitsEnabled) {
            Trait t = HorseData.traitOrAssign(h);
            p.sendMessage(Msg.item(t == null
                    ? "<gray>Характер: <dark_gray>невідомий (приручи, щоб дізнатися)"
                    : "<gray>Характер: <gold>" + t.title + " <dark_gray>— " + t.description));
        }
        AnimalTamer owner = h.getOwner();
        if (owner != null) {
            String on = owner.getName() != null ? owner.getName()
                    : (owner instanceof OfflinePlayer op && op.getName() != null ? op.getName() : "?");
            p.sendMessage(Msg.item("<gray>Власник: <white>" + esc(on)));
        }
        p.sendMessage(Msg.item("<gray>Швидкість: <white>" + f(speedBps) + " бл/с " + stars(speed, 0.1125, 0.3375)));
        p.sendMessage(Msg.item("<gray>Стрибок: <white>" + f(jumpHeight) + " бл " + stars(jump, 0.4, 1.0)));
        p.sendMessage(Msg.item("<gray>Здоров'я: <white>" + f(h.getHealth() / 2) + "/" + f(maxHp / 2) + " ❤ " + stars(maxHp, 15, 30)));

        if (h.isTamed()) {
            ItemStack shoe = HorseData.shoe(h);
            HorseshoeType st = Horseshoes.typeOf(shoe);
            String shoeText = st == null
                    ? "<gray>Підкови: <dark_gray>немає <gray>| Копита: " + hoofColor(HorseData.hoof(h)) + HorseData.hoof(h) + "%"
                    : "<gray>Підкови: " + st.color + st.title + " <dark_gray>(" + Horseshoes.durabilityText(shoe) + ")";
            p.sendMessage(Msg.item(shoeText));
            int cap = HorseData.capacity(h);
            if (cap > 0) {
                String what = HorseData.shulker(h) != null ? "Шалкер" : "Сумки ×" + HorseData.bagCount(h);
                int pct = (int) Math.round(HorseData.weight(h) * 100);
                p.sendMessage(Msg.item("<gray>Вантаж: <white>" + what + " <dark_gray>(заповнено " + pct + "%)"));
            }
            if (HorseData.lantern(h) != null) p.sendMessage(Msg.item("<gray>Ліхтар: <yellow>так"));
        }
    }

    private static String hoofColor(int v) {
        return v >= 70 ? "<green>" : v >= 40 ? "<yellow>" : "<red>";
    }

    private static String esc(String s) {
        return net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().escapeTags(s);
    }
}
