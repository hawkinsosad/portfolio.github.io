package ua.khutir.mail;

import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Parrot;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.ItemStack;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.Module;
import ua.khutir.util.Items;

import java.util.*;

/**
 * Папуга-поштар: /mail <нік> — твій приручений папуга поруч забирає предмет з руки,
 * летить до адресата (час залежить від відстані) і повертається назад.
 * Якщо адресат офлайн — папуга чекає, поки він зайде. Усе зберігається між рестартами.
 */
public final class MailModule extends Module {
    private static final class Delivery {
        String id;
        UUID from, to;
        String fromName, toName;
        String item;     // Base64 ItemStack
        String parrot;   // знімок сутності папуги
        long arriveAt;
        boolean returning;
    }

    private final List<Delivery> deliveries = new ArrayList<>();
    private final Map<UUID, Long> cooldown = new HashMap<>();
    private final Set<UUID> visiting = new HashSet<>();

    public MailModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "mail"; }
    @Override public String title() { return "Папуга-поштар"; }

    @Override
    protected void onEnable() {
        Msg.def("mail-usage", "<gray>Тримай предмет у руці і напиши <white>/mail <нік></white>. Твій приручений папуга має бути поруч (не на плечі).");
        Msg.def("mail-no-parrot", "<gray>Поруч немає твого приручного папуги. <dark_gray>(зніми його з плеча — присядь)");
        Msg.def("mail-no-item", "<gray>Візьми в руку те, що хочеш надіслати.");
        Msg.def("mail-unknown", "<gray>Гравця <white><name></white> не знайдено (він має хоч раз зайти на сервер).");
        Msg.def("mail-self", "<gray>Самому собі? Папуга дивиться на тебе з підозрою.");
        Msg.def("mail-cooldown", "<gray>Папуга ще відпочиває. Спробуй за кілька секунд.");
        Msg.def("mail-sent", "<green>🦜 Папуга полетів до <white><name></white>! <gray>Приблизно <time> с.");
        Msg.def("mail-received", "<green>📬 Папуга від <white><name></white> приніс: <white><item></white>");
        Msg.def("mail-delivered", "<green>📬 Папуга доставив посилку для <white><name></white>.");
        Msg.def("mail-back", "<green>🦜 Твій папуга повернувся додому.");
        command("mail", this::onCommand, (s, c, a, args) -> args.length == 1 ? null : List.of());
        load();
        every(40, this::tick);
    }

    @Override
    protected void onDisable() {
        // Папуги, що «гостюють» у адресата, ще в світі — повертаємо їх у чергу, щоб не загубились
        for (UUID id : new ArrayList<>(visiting)) {
            Entity e = plugin.getServer().getEntity(id);
            if (e != null) e.remove();
        }
        visiting.clear();
        save();
    }

    // ═════════ Команда ═════════

    private boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;
        if (args.length != 1) { Msg.send(p, "mail-usage"); return true; }
        long now = System.currentTimeMillis();
        if (cooldown.getOrDefault(p.getUniqueId(), 0L) > now) { Msg.send(p, "mail-cooldown"); return true; }

        OfflinePlayer target = plugin.getServer().getOfflinePlayerIfCached(args[0]);
        if (target == null || (!target.hasPlayedBefore() && !target.isOnline())) { Msg.send(p, "mail-unknown", "name", args[0]); return true; }
        if (target.getUniqueId().equals(p.getUniqueId())) { Msg.send(p, "mail-self"); return true; }

        ItemStack hand = p.getInventory().getItemInMainHand();
        if (Items.isEmpty(hand)) { Msg.send(p, "mail-no-item"); return true; }

        Parrot parrot = null;
        for (Entity e : p.getNearbyEntities(10, 6, 10)) {
            if (e instanceof Parrot pr && pr.isTamed() && pr.getOwner() != null
                    && pr.getOwner().getUniqueId().equals(p.getUniqueId()) && !visiting.contains(pr.getUniqueId())) {
                parrot = pr;
                break;
            }
        }
        if (parrot == null) { Msg.send(p, "mail-no-parrot"); return true; }

        Delivery d = new Delivery();
        d.id = UUID.randomUUID().toString();
        d.from = p.getUniqueId();
        d.fromName = p.getName();
        d.to = target.getUniqueId();
        d.toName = target.getName() != null ? target.getName() : args[0];
        d.item = Base64.getEncoder().encodeToString(hand.serializeAsBytes());
        d.parrot = parrot.createSnapshot().getAsString();
        int seconds = flightSeconds(p.getLocation(), target.getPlayer());
        d.arriveAt = now + seconds * 1000L;

        p.getInventory().setItemInMainHand(null);
        flyAway(parrot);
        deliveries.add(d);
        cooldown.put(p.getUniqueId(), now + 10_000);
        Msg.send(p, "mail-sent", "name", d.toName, "time", String.valueOf(seconds));
        save();
        return true;
    }

    private int flightSeconds(Location from, Player to) {
        int min = sec().getInt("min-seconds", 10), max = sec().getInt("max-seconds", 180);
        if (to == null || to.getWorld() != from.getWorld()) return Math.max(min, Math.min(max, 60));
        double dist = to.getLocation().distance(from);
        return (int) Math.max(min, Math.min(max, dist / sec().getDouble("blocks-per-second", 15)));
    }

    private static void flyAway(Parrot parrot) {
        Location l = parrot.getLocation();
        l.getWorld().spawnParticle(Particle.CLOUD, l.add(0, 0.5, 0), 12, 0.3, 0.3, 0.3, 0.02);
        l.getWorld().playSound(l, Sound.ENTITY_PARROT_FLY, 1f, 1.2f);
        parrot.remove();
    }

    // ═════════ Доставка ═════════

    private void tick() {
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Iterator<Delivery> it = deliveries.iterator(); it.hasNext(); ) {
            Delivery d = it.next();
            if (d.arriveAt > now) continue;
            Player who = plugin.getServer().getPlayer(d.returning ? d.from : d.to);
            if (who == null || !who.isOnline() || who.isDead()) continue; // чекаємо, поки зайде
            Parrot parrot = spawnParrot(d, who);
            if (!d.returning) {
                ItemStack item = ItemStack.deserializeBytes(Base64.getDecoder().decode(d.item));
                Items.give(who, item);
                who.playSound(who.getLocation(), Sound.ENTITY_PARROT_AMBIENT, 1f, 1f);
                Msg.send(who, "mail-received", "name", d.fromName, "item", itemName(item));
                Player sender = plugin.getServer().getPlayer(d.from);
                if (sender != null) Msg.send(sender, "mail-delivered", "name", d.toName);
                // Посидить 3 секунди — і назад
                if (parrot != null) {
                    visiting.add(parrot.getUniqueId());
                    Parrot pr = parrot;
                    later(60, () -> {
                        visiting.remove(pr.getUniqueId());
                        if (pr.isValid()) {
                            d.parrot = pr.createSnapshot().getAsString();
                            flyAway(pr);
                        }
                    });
                }
                d.returning = true;
                d.item = null;
                d.arriveAt = now + 3000 + flightSeconds(who.getLocation(), plugin.getServer().getPlayer(d.from)) * 1000L;
            } else {
                if (parrot != null) parrot.setSitting(false);
                Msg.send(who, "mail-back");
                it.remove();
            }
            changed = true;
        }
        if (changed) save();
    }

    private Parrot spawnParrot(Delivery d, Player near) {
        try {
            Location at = near.getLocation().add(near.getLocation().getDirection().setY(0).normalize().multiply(1.5)).add(0, 1.2, 0);
            Entity e = Bukkit.getEntityFactory().createEntitySnapshot(d.parrot).createEntity(at);
            at.getWorld().spawnParticle(Particle.CLOUD, at, 10, 0.3, 0.3, 0.3, 0.02);
            at.getWorld().playSound(at, Sound.ENTITY_PARROT_FLY, 1f, 1f);
            return e instanceof Parrot p ? p : null;
        } catch (Exception ex) {
            plugin.getLogger().warning("Не вдалося відновити папугу: " + ex.getMessage());
            return null;
        }
    }

    private static String itemName(ItemStack it) {
        String n = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(it.effectiveName());
        return it.getAmount() > 1 ? n + " ×" + it.getAmount() : n;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        later(60, this::tick);
    }

    // ═════════ Збереження ═════════

    private void load() {
        deliveries.clear();
        YamlConfiguration y = data("mail").get();
        ConfigurationSection s = y.getConfigurationSection("deliveries");
        if (s == null) return;
        for (String k : s.getKeys(false)) {
            ConfigurationSection c = s.getConfigurationSection(k);
            if (c == null) continue;
            try {
                Delivery d = new Delivery();
                d.id = k;
                d.from = UUID.fromString(c.getString("from"));
                d.to = UUID.fromString(c.getString("to"));
                d.fromName = c.getString("from-name", "?");
                d.toName = c.getString("to-name", "?");
                d.item = c.getString("item");
                d.parrot = c.getString("parrot");
                d.arriveAt = c.getLong("arrive-at");
                d.returning = c.getBoolean("returning");
                deliveries.add(d);
            } catch (Exception ex) {
                plugin.getLogger().warning("Пошкоджений запис пошти " + k);
            }
        }
    }

    @Override
    public void save() {
        YamlConfiguration y = data("mail").get();
        y.set("deliveries", null);
        for (Delivery d : deliveries) {
            String p = "deliveries." + d.id + ".";
            y.set(p + "from", d.from.toString());
            y.set(p + "to", d.to.toString());
            y.set(p + "from-name", d.fromName);
            y.set(p + "to-name", d.toName);
            y.set(p + "item", d.item);
            y.set(p + "parrot", d.parrot);
            y.set(p + "arrive-at", d.arriveAt);
            y.set(p + "returning", d.returning);
        }
        data("mail").save();
    }
}
