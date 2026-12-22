package ua.khutir.games;

import io.papermc.paper.event.player.PlayerItemFrameChangeEvent;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Rotation;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Item;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapelessRecipe;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.recipe.CraftingBookCategory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Furniture;
import ua.khutir.core.Module;
import ua.khutir.core.ResourcePack;
import ua.khutir.util.Items;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Колода карт: роздати, викласти на стіл, перевернути, зібрати. Правил, ходів і ставок немає навмисно —
 * гравці домовляються голосом. Масть карти в руці видно лише власнику (модель у паку залежить від ракурсу),
 * а карта, що лежить сорочкою догори, взагалі не надсилає клієнтам, що це за карта.
 */
public class CardsModule extends Module {
    public static final String DECK = "cards:deck";
    public static final String CARD = "card:";
    public static final String KIND = "card";
    /** Найбільша висота стосу карт на столі. */
    private static final double STACK = 0.2;
    private static final String[] SUITS = {"s", "h", "d", "c"};
    private static final String[] RANKS = {"2", "3", "4", "5", "6", "7", "8", "9", "10", "j", "q", "k", "a"};
    private static final Map<String, String> SUIT_NAMES = Map.of("s", "♠", "h", "♥", "d", "♦", "c", "♣");
    private static final Map<String, String> RANK_NAMES = Map.of("j", "Валет", "q", "Дама", "k", "Король", "a", "Туз");

    private final SecureRandom random = new SecureRandom();
    /** Колода → номер поточної роздачі: карти зі старих роздач недійсні. */
    private final Map<String, Integer> rounds = new HashMap<>();
    /** Один клік у клієнті може дати два пакети (по гравцю/блоку і «в повітря») — другий ігноруємо. */
    private final Map<UUID, Integer> lastUse = new HashMap<>();
    private NamespacedKey recipeKey, deckKey, roundKey, orderKey, frameKey;

    private record Card(String code, String deck, int round) {}

    public CardsModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "cards"; }
    @Override public String title() { return "Колода карт"; }

    @Override
    protected void onEnable() {
        Msg.def("cards-shuffled", "<green>Колоду зібрано й перетасовано: 52 карти.");
        Msg.def("cards-empty", "<gray>Колода порожня. <white>Shift+ПКМ</white> — зібрати всі карти й перетасувати.");
        Msg.def("cards-dealt", "<gray>Карта → <white><player></white>. У колоді лишилось: <white><left>");
        Msg.def("cards-table", "<gray>Карта на стіл. У колоді лишилось: <white><left>");
        Msg.def("cards-got", "<gray>Твоя карта: <white><card>");
        Msg.def("cards-full", "<gray><player>: немає місця в інвентарі.");
        Msg.def("cards-old", "<gray>Ця карта зі старої роздачі — вона повернулась у колоду.");

        deckKey = key("cards_deck");
        roundKey = key("cards_round");
        orderKey = key("cards_order");
        frameKey = key("cards_frame");
        rounds.clear();
        for (String k : data("cards").get().getKeys(false)) rounds.put(k, data("cards").get().getInt(k));

        for (String c : fullDeck()) CustomItems.noAnvil(CARD + c);
        CustomItems.register(DECK, () -> CustomItems.build(Material.IRON_NUGGET, DECK, "<gold>Колода карт", "paper", 1, List.of(
                "<gray>ПКМ <white>по гравцю</white> — дати йому карту",
                "<gray>ПКМ <white>у повітря</white> — взяти карту собі",
                "<gray>ПКМ <white>по столу чи рамці</white> — викласти відкритою",
                "<gray>Shift+ПКМ — зібрати всі карти й перетасувати")));

        recipeKey = key("cards_recipe");
        ShapelessRecipe r = new ShapelessRecipe(recipeKey, CustomItems.create(DECK));
        r.addIngredient(3, Material.PAPER);
        r.addIngredient(Material.RED_DYE);
        r.addIngredient(Material.BLACK_DYE);
        r.setCategory(CraftingBookCategory.MISC);
        plugin.getServer().addRecipe(r);
        for (Player p : plugin.getServer().getOnlinePlayers()) p.discoverRecipe(recipeKey);

        every(40, this::tick);
    }

    @Override
    protected void onDisable() {
        if (recipeKey != null) plugin.getServer().removeRecipe(recipeKey);
        lastUse.clear();
    }

    @Override
    public void save() {
        rounds.forEach((k, v) -> data("cards").get().set(k, v));
        data("cards").save();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        if (recipeKey != null) e.getPlayer().discoverRecipe(recipeKey);
        purge(e.getPlayer().getInventory(), null);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        lastUse.remove(e.getPlayer().getUniqueId());
    }

    // ═════════ Карти й колода ═════════

    private static List<String> fullDeck() {
        List<String> out = new ArrayList<>();
        for (String s : SUITS) for (String r : RANKS) out.add(r + s);
        return out;
    }

    private static String name(String code) {
        String r = code.substring(0, code.length() - 1), s = code.substring(code.length() - 1);
        return RANK_NAMES.getOrDefault(r, r) + " " + SUIT_NAMES.get(s);
    }

    private ItemStack item(Card c) {
        boolean red = c.code().endsWith("h") || c.code().endsWith("d");
        ItemStack it = CustomItems.build(Material.IRON_NUGGET, CARD + c.code(), (red ? "<red>" : "<white>") + name(c.code()), "paper", 1, List.of(
                "<gray>Інші бачать лише сорочку.",
                "<gray>ПКМ по столу чи рамці — викласти відкритою",
                "<gray>Shift+ПКМ — сорочкою догори"));
        it.editMeta(m -> {
            m.getPersistentDataContainer().set(deckKey, PersistentDataType.STRING, c.deck());
            m.getPersistentDataContainer().set(roundKey, PersistentDataType.INTEGER, c.round());
        });
        return it;
    }

    private Card card(ItemStack it) {
        String id = CustomItems.id(it);
        if (id == null || !id.startsWith(CARD)) return null;
        PersistentDataContainer d = it.getItemMeta().getPersistentDataContainer();
        return new Card(id.substring(CARD.length()), d.getOrDefault(deckKey, PersistentDataType.STRING, ""),
                d.getOrDefault(roundKey, PersistentDataType.INTEGER, 0));
    }

    /** Карта на столі: "код|колода|роздача|відкрита". */
    private static Card card(Interaction box) {
        return decode(Furniture.data(box));
    }

    private static Card decode(String data) {
        String[] f = data.split("\\|");
        return new Card(f[0], f[1], Integer.parseInt(f[2]));
    }

    private static boolean faceUp(Interaction box) {
        return Furniture.data(box).endsWith("|1");
    }

    private boolean old(Card c) {
        return c.round() < rounds.getOrDefault(c.deck(), 0);
    }

    /** Знімає верхню карту колоди в руці. null — колода порожня. Нова колода тасується сама. */
    private Card draw(ItemStack deck) {
        ItemMeta m = deck.getItemMeta();
        PersistentDataContainer d = m.getPersistentDataContainer();
        if (!d.has(deckKey, PersistentDataType.STRING)) {
            shuffle(deck);
            m = deck.getItemMeta();
            d = m.getPersistentDataContainer();
        }
        String order = d.getOrDefault(orderKey, PersistentDataType.STRING, "");
        if (order.isEmpty()) return null;
        int cut = order.indexOf(',');
        d.set(orderKey, PersistentDataType.STRING, cut < 0 ? "" : order.substring(cut + 1));
        deck.setItemMeta(m);
        return new Card(cut < 0 ? order : order.substring(0, cut), d.get(deckKey, PersistentDataType.STRING),
                d.getOrDefault(roundKey, PersistentDataType.INTEGER, 0));
    }

    private int left(ItemStack deck) {
        String o = deck.getItemMeta().getPersistentDataContainer().getOrDefault(orderKey, PersistentDataType.STRING, "");
        return o.isEmpty() ? 0 : o.split(",").length;
    }

    /** Нова роздача: повний набір у випадковому порядку, а всі видані карти цієї колоди зникають. */
    private void shuffle(ItemStack deck) {
        List<String> all = fullDeck();
        Collections.shuffle(all, random);
        ItemMeta m = deck.getItemMeta();
        PersistentDataContainer d = m.getPersistentDataContainer();
        String id = d.get(deckKey, PersistentDataType.STRING);
        boolean fresh = id == null;
        if (fresh) id = UUID.randomUUID().toString();
        int round = Math.max(rounds.getOrDefault(id, 0), d.getOrDefault(roundKey, PersistentDataType.INTEGER, 0)) + 1;
        rounds.put(id, round);
        d.set(deckKey, PersistentDataType.STRING, id);
        d.set(roundKey, PersistentDataType.INTEGER, round);
        d.set(orderKey, PersistentDataType.STRING, String.join(",", all));
        deck.setItemMeta(m);
        if (fresh) return;
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            purge(p.getInventory(), id);
            purge(p.getOpenInventory().getTopInventory(), id);
            Card c = card(p.getItemOnCursor());
            if (c != null && c.deck().equals(id)) p.setItemOnCursor(null);
        }
        for (World w : plugin.getServer().getWorlds()) {
            for (Interaction box : w.getEntitiesByClass(Interaction.class))
                if (KIND.equals(Furniture.kind(box)) && card(box).deck().equals(id)) Furniture.remove(box);
            for (ItemFrame f : w.getEntitiesByClass(ItemFrame.class)) {
                Card c = card(f);
                if (c != null && c.deck().equals(id)) clear(f);
            }
            for (Item i : w.getEntitiesByClass(Item.class)) {
                Card c = card(i.getItemStack());
                if (c != null && c.deck().equals(id)) i.remove();
            }
        }
    }

    /** Прибирає карти зі старих роздач (deck = null — будь-якої колоди). */
    private void purge(Inventory inv, String deck) {
        for (int i = 0; i < inv.getSize(); i++) {
            Card c = card(inv.getItem(i));
            if (c != null && (deck == null || deck.equals(c.deck())) && old(c)) inv.setItem(i, null);
        }
    }

    // ═════════ Кліки ═════════

    private boolean repeated(Player p) {
        int now = plugin.getServer().getCurrentTick();
        Integer last = lastUse.get(p.getUniqueId());
        if (last != null && now - last < 3) return true;
        lastUse.put(p.getUniqueId(), now);
        return false;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onUse(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        boolean block = e.getAction() == Action.RIGHT_CLICK_BLOCK;
        if (!block && e.getAction() != Action.RIGHT_CLICK_AIR) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        boolean deck = CustomItems.is(hand, DECK);
        Card held = deck ? null : card(hand);
        if (!deck && held == null) return;
        // двері, скриня, важіль… — хай відкриваються, якщо не Shift
        if (block && e.getClickedBlock().getType().isInteractable() && !p.isSneaking()) {
            repeated(p);
            return;
        }
        boolean denied = block && Furniture.denied(e);
        e.setCancelled(true);
        if (repeated(p) || denied) return;

        if (deck) {
            if (p.isSneaking()) collect(p, hand);
            else if (block) {
                Location at = spot(e);
                if (at == null) return;
                Card c = draw(hand);
                if (c == null) {
                    Msg.actionBar(p, "cards-empty");
                    return;
                }
                lay(at, c, true, p);
                Msg.actionBar(p, "cards-table", "left", String.valueOf(left(hand)));
            } else deal(p, p, hand);
            return;
        }
        if (block) layHeld(p, held, spot(e));
    }

    private void collect(Player p, ItemStack deck) {
        shuffle(deck);
        p.getWorld().playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 0.7f);
        Msg.actionBar(p, "cards-shuffled");
    }

    /** ПКМ по гравцю з колодою — дати карту; ПКМ по карті на столі — перевернути або покласти свою зверху. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onUseEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        ItemStack hand = p.getInventory().getItemInMainHand();
        boolean deck = CustomItems.is(hand, DECK);
        if (e.getRightClicked() instanceof Player to) {
            if (!deck) return;
            e.setCancelled(true);
            if (repeated(p)) return;
            if (p.isSneaking()) collect(p, hand);
            else deal(p, to, hand);
            return;
        }
        if (e.getRightClicked() instanceof ItemFrame frame) {
            onFrame(e, p, frame, hand, deck);
            return;
        }
        if (!KIND.equals(Furniture.kind(e.getRightClicked()))) return;
        Interaction box = (Interaction) e.getRightClicked();
        e.setCancelled(true);
        if (repeated(p)) return;
        // клік по карті клієнт вважає обробленим і «в повітря» вже не шле, тож тасуємо тут
        if (deck && p.isSneaking()) {
            collect(p, hand);
            return;
        }
        if (vanished(box, p)) return;
        Card held = card(hand);
        if (deck || held != null) {
            // трохи ближче до гравця, щоб нижню карту було видно
            Location at = box.getLocation().add(p.getLocation().toVector().subtract(box.getLocation().toVector()).setY(0).normalize().multiply(0.1));
            if (!supported(at)) at = box.getLocation();
            if (held != null) {
                layHeld(p, held, at);
                return;
            }
            Card c = draw(hand);
            if (c == null) {
                Msg.actionBar(p, "cards-empty");
                return;
            }
            lay(at, c, true, p);
            Msg.actionBar(p, "cards-table", "left", String.valueOf(left(hand)));
            return;
        }
        Card c = card(box);
        boolean up = !faceUp(box);
        Furniture.setData(box, encode(c, up));
        Furniture.setModel(box, "card", model(c, up));
        box.getWorld().playSound(box.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.5f);
        p.swingMainHand();
    }

    // подія приходить уже скасованою (Interaction не можна «вдарити») — тому без ignoreCancelled
    @EventHandler(priority = EventPriority.HIGH)
    public void onHit(PrePlayerAttackEntityEvent e) {
        if (!KIND.equals(Furniture.kind(e.getAttacked()))) return;
        e.setCancelled(true);
        Interaction box = (Interaction) e.getAttacked();
        Player p = e.getPlayer();
        if (vanished(box, p)) return;
        if (!p.getInventory().addItem(item(card(box))).isEmpty()) {
            Msg.actionBar(p, "cards-full", "player", p.getName());
            return;
        }
        Furniture.remove(box);
        p.getWorld().playSound(box.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.2f);
    }

    private void deal(Player from, Player to, ItemStack deck) {
        if (to.getInventory().firstEmpty() < 0) {
            Msg.actionBar(from, "cards-full", "player", to.getName());
            return;
        }
        Card c = draw(deck);
        if (c == null) {
            Msg.actionBar(from, "cards-empty");
            return;
        }
        to.getInventory().addItem(item(c));
        to.getWorld().playSound(to.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.3f);
        // роздавач не дізнається, яку карту дав
        if (from != to) Msg.actionBar(from, "cards-dealt", "player", to.getName(), "left", String.valueOf(left(deck)));
        Msg.actionBar(to, "cards-got", "card", name(c.code()));
        from.swingMainHand();
    }

    // ═════════ Рамка ═════════

    /**
     * Карта в рамці. Що це за карта, записано в самій рамці (клієнтам це не надсилається), а коли вона
     * сорочкою догори, у рамці лежить безіменна «сорочка» — підглянути нічого.
     */
    private Card card(ItemFrame f) {
        if (Items.isEmpty(f.getItem())) return null;
        String d = f.getPersistentDataContainer().get(frameKey, PersistentDataType.STRING);
        return d != null ? decode(d) : card(f.getItem());
    }

    private void show(ItemFrame f, Card c, boolean up) {
        f.getPersistentDataContainer().set(frameKey, PersistentDataType.STRING, encode(c, up));
        f.setItem(up ? item(c) : ResourcePack.displayItem("card_frame_back"), false);
        f.getWorld().playSound(f.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.2f);
    }

    private void clear(ItemFrame f) {
        f.getPersistentDataContainer().remove(frameKey);
        f.setItem(null, false);
    }

    private void onFrame(PlayerInteractEntityEvent e, Player p, ItemFrame f, ItemStack hand, boolean deck) {
        if (f.isFixed()) return;
        Card in = card(f), held = deck ? null : card(hand);
        if (in == null && !deck && held == null) return; // звичайна рамка — без змін
        e.setCancelled(true);
        if (repeated(p)) return;
        if (deck && p.isSneaking()) {
            collect(p, hand);
            return;
        }
        if (in != null) {
            if (old(in)) {
                clear(f);
                Msg.actionBar(p, "cards-old");
            } else if (!deck && held == null) {
                String d = f.getPersistentDataContainer().get(frameKey, PersistentDataType.STRING);
                show(f, in, d != null && !d.endsWith("|1"));
                p.swingMainHand();
            }
            return; // з картою чи колодою в руці — рамка зайнята, нічого не відкриваємо випадково
        }
        if (!Items.isEmpty(f.getItem())) return;
        boolean up = deck || !p.isSneaking();
        Card c = held;
        if (deck) {
            c = draw(hand);
            if (c == null) {
                Msg.actionBar(p, "cards-empty");
                return;
            }
            Msg.actionBar(p, "cards-table", "left", String.valueOf(left(hand)));
        } else {
            p.getInventory().setItemInMainHand(null);
            if (old(c)) {
                Msg.actionBar(p, "cards-old");
                return;
            }
        }
        f.setRotation(upright(f, p));
        show(f, c, up);
        p.swingMainHand();
    }

    /** На горизонтальній рамці (на столі) карта лягає низом до гравця; на стіні — рівно. */
    private static Rotation upright(ItemFrame f, Player p) {
        if (f.getFacing() != BlockFace.UP) return Rotation.NONE;
        int quarter = Math.floorMod(Math.round((p.getLocation().getYaw() - 180f) / 90f), 4);
        return Rotation.values()[quarter * 2];
    }

    /** ЛКМ по карті в рамці — в інвентар (а не на підлогу). */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTake(PlayerItemFrameChangeEvent e) {
        if (e.getAction() != PlayerItemFrameChangeEvent.ItemFrameChangeAction.REMOVE) return;
        ItemFrame f = e.getItemFrame();
        Card c = card(f);
        if (c == null) return;
        e.setCancelled(true);
        Player p = e.getPlayer();
        if (old(c)) Msg.actionBar(p, "cards-old");
        else if (!p.getInventory().addItem(item(c)).isEmpty()) {
            Msg.actionBar(p, "cards-full", "player", p.getName());
            return;
        }
        clear(f);
        f.getWorld().playSound(f.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.2f);
    }

    /** Рамка зламалась або в неї влучила стріла — має випасти справжня карта, а не «сорочка». */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFrameBreak(HangingBreakEvent e) {
        if (e.getEntity() instanceof ItemFrame f) reveal(f);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFrameDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof ItemFrame f)) return;
        if (e instanceof EntityDamageByEntityEvent by && by.getDamager() instanceof Player) return; // це onTake
        reveal(f);
    }

    private void reveal(ItemFrame f) {
        Card c = card(f);
        if (c == null) return;
        f.getPersistentDataContainer().remove(frameKey);
        f.setItem(old(c) ? null : item(c), false);
    }

    // ═════════ Стіл ═════════

    private static String encode(Card c, boolean up) {
        return c.code() + "|" + c.deck() + "|" + c.round() + "|" + (up ? 1 : 0);
    }

    private static String model(Card c, boolean up) {
        return up ? "card_" + c.code() : "card_back";
    }

    /** Точка під курсором на верхній грані будь-якого твердого блоку чи килима. null — сюди не можна. */
    private static Location spot(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        Location at = e.getInteractionPoint();
        if (b == null || at == null || e.getBlockFace() != BlockFace.UP || b.isPassable()) return null;
        at.setYaw(0);
        at.setPitch(0);
        return supported(at) ? at : null;
    }

    private static boolean supported(Location at) {
        Block in = at.clone().add(0, 0.02, 0).getBlock();
        double y = at.getY() - in.getY();
        // стіл — плита чи килим у цьому ж блоці, або повний блок під ним
        if (!in.isPassable()) {
            double top = in.getBoundingBox().getMaxY() - in.getY();
            return y > top - 0.01 && top > 0;
        }
        return y < STACK && !in.isLiquid() && !in.getRelative(BlockFace.DOWN).isPassable();
    }

    private void layHeld(Player p, Card c, Location at) {
        if (at == null) return;
        p.getInventory().setItemInMainHand(null);
        if (old(c)) {
            Msg.actionBar(p, "cards-old");
            return;
        }
        lay(at, c, !p.isSneaking(), p);
    }

    /** Карти, що перекриваються, лягають стосом: кожна наступна трохи вище (до STACK над столом). */
    private void lay(Location at, Card c, boolean up, Player p) {
        double y = at.getY();
        for (Entity n : at.getWorld().getNearbyEntities(at, 0.18, STACK, 0.18))
            if (KIND.equals(Furniture.kind(n))) y = Math.max(y, n.getY() + 0.003);
        at.setY(Math.min(y, at.getY() + STACK - 0.01));
        Interaction box = Furniture.spawnBox(at, 0.26f, 0.03f, KIND, encode(c, up));
        Furniture.spawnModel(box, at, model(c, up), Furniture.facing(p), "card");
        at.getWorld().playSound(at, Sound.ITEM_BOOK_PAGE_TURN, 0.8f, 1.1f);
        p.swingMainHand();
    }

    /** Карта зі старої роздачі (напр. лежала в невантаженому чанку) — прибрати. */
    private boolean vanished(Interaction box, Player p) {
        if (!old(card(box))) return false;
        Furniture.remove(box);
        Msg.actionBar(p, "cards-old");
        return true;
    }

    /** Стіл зламали — карта падає предметом. */
    private void tick() {
        for (World w : plugin.getServer().getWorlds())
            for (Interaction box : w.getEntitiesByClass(Interaction.class)) {
                if (!KIND.equals(Furniture.kind(box)) || supported(box.getLocation())) continue;
                Card c = card(box);
                Location at = box.getLocation();
                Furniture.remove(box);
                if (!old(c)) w.dropItem(at, item(c));
            }
    }
}
