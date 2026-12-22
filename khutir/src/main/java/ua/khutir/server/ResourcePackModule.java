package ua.khutir.server;

import com.sun.net.httpserver.HttpServer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.inventory.ItemStack;
import ua.khutir.KhutirPlugin;
import ua.khutir.Msg;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Module;
import ua.khutir.core.ResourcePack;

import java.io.File;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.Executors;

/**
 * Роздає ресурспак «Хутір» гравцям.
 * • resource-pack.url порожній → плагін сам віддає пак через вбудований HTTP-сервер (порт resource-pack.port);
 *   адреса береться з того, через що гравець зайшов на сервер (або resource-pack.public-address).
 * • resource-pack.url заданий → гравцям дається це посилання (завантаж туди файл plugins/Khutir/Khutir-pack.zip).
 */
public final class ResourcePackModule extends Module {
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("khutir-pack".getBytes());
    private HttpServer http;

    public ResourcePackModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "resource-pack"; }
    @Override public String title() { return "Ресурспак (текстури й моделі)"; }

    @Override
    protected void onEnable() {
        Msg.def("pack-prompt", "<gold>Хутір</gold> <gray>— текстури підков, страв, риби, 3D-віз і сумки. Без них предмети виглядатимуть неправильно.");
        Msg.def("pack-declined", "<red>Ти відмовився від ресурспаку — нові предмети виглядатимуть як фіолетово-чорні кубики.");
        Msg.def("pack-failed", "<red>Не вдалося завантажити ресурспак. <gray>Напиши адміну (див. консоль сервера).");
        ResourcePack.setActive(true);
        try {
            File out = new File(plugin.getDataFolder(), "Khutir-pack.zip");
            plugin.getDataFolder().mkdirs();
            Files.write(out.toPath(), ResourcePack.bytes());
        } catch (Exception e) {
            plugin.getLogger().warning("Не вдалося зберегти Khutir-pack.zip: " + e);
        }
        if (sec().getString("url", "").isBlank()) startHttp();
        else plugin.getLogger().info("Ресурспак: зовнішнє посилання " + sec().getString("url"));
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            send(p);
            refreshInventory(p);
        }
    }

    @Override
    protected void onDisable() {
        ResourcePack.setActive(false);
        if (http != null) {
            http.stop(0);
            http = null;
        }
        for (Player p : plugin.getServer().getOnlinePlayers()) refreshInventory(p);
    }

    private void startHttp() {
        int port = sec().getInt("port", 8765);
        try {
            http = HttpServer.create(new InetSocketAddress(port), 0);
            byte[] data = ResourcePack.bytes();
            http.createContext("/", ex -> {
                try (ex) {
                    ex.getResponseHeaders().add("Content-Type", "application/zip");
                    ex.sendResponseHeaders(200, data.length);
                    try (OutputStream os = ex.getResponseBody()) {
                        os.write(data);
                    }
                }
            });
            http.setExecutor(Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "Khutir-pack-http");
                t.setDaemon(true);
                return t;
            }));
            http.start();
            plugin.getLogger().info("Ресурспак роздається на порту " + port + " (sha1 " + ResourcePack.sha1Hex() + ")");
        } catch (Exception e) {
            http = null;
            plugin.getLogger().warning("Не вдалося відкрити порт " + port + " для ресурспаку: " + e
                    + ". Вкажи resource-pack.url або інший порт у config.yml.");
        }
    }

    private String url(Player p) {
        String url = sec().getString("url", "");
        if (!url.isBlank()) return url;
        String host = sec().getString("public-address", "");
        if (host.isBlank()) {
            InetSocketAddress vh = p.getVirtualHost();
            host = vh == null ? null : cleanHost(vh.getHostString());
            if (host == null) host = cleanHost(plugin.getServer().getIp());
        }
        if (host == null || host.isBlank()) host = "localhost";
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "[" + host + "]"; // IPv6
        return "http://" + host + ":" + sec().getInt("port", 8765) + "/khutir-" + ResourcePack.sha1Hex().substring(0, 8) + ".zip";
    }

    /**
     * Адреса, яку назвав клієнт, без службових хвостів. Деякі клієнти й лаунчери шлють
     * "ім'я?_o=192.168.1.5%3A25565" (після _o — те, що гравець справді ввів; йому й віримо).
     * null — придатної адреси немає.
     */
    public static String cleanHost(String raw) {
        if (raw == null) return null;
        String h = raw;
        int cut = h.indexOf(0);
        if (cut >= 0) h = h.substring(0, cut);
        int q = h.indexOf('?');
        if (q >= 0) {
            for (String kv : h.substring(q + 1).split("&")) {
                if (!kv.startsWith("_o=")) continue;
                String typed;
                try {
                    typed = java.net.URLDecoder.decode(kv.substring(3), java.nio.charset.StandardCharsets.UTF_8);
                } catch (IllegalArgumentException e) {
                    continue;
                }
                String ok = cleanHost(typed.replaceFirst("^([^:]+):\\d+$", "$1"));
                if (ok != null) return ok;
            }
            h = h.substring(0, q);
        }
        while (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        return h.matches("[\\p{L}\\p{N}._-]+|\\[?[0-9a-fA-F:.]*:[0-9a-fA-F:.]*]?") ? h : null;
    }

    private void send(Player p) {
        if (sec().getString("url", "").isBlank() && http == null) return;
        p.setResourcePack(PACK_ID, url(p), ResourcePack.sha1(), Msg.get("pack-prompt"), sec().getBoolean("required", true));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        send(e.getPlayer());
        refreshInventory(e.getPlayer());
    }

    @EventHandler
    public void onStatus(PlayerResourcePackStatusEvent e) {
        switch (e.getStatus()) {
            case DECLINED -> Msg.send(e.getPlayer(), "pack-declined");
            case FAILED_DOWNLOAD, INVALID_URL, FAILED_RELOAD -> {
                Msg.send(e.getPlayer(), "pack-failed");
                plugin.getLogger().warning("Гравець " + e.getPlayer().getName() + " не зміг завантажити ресурспак з " + url(e.getPlayer())
                        + " (" + e.getStatus() + "). Перевір, що порт відкритий, або вкажи resource-pack.url.");
            }
            default -> {}
        }
    }

    /** Оновлює моделі власних предметів в інвентарі й ендер-скрині (після ввімкнення/вимкнення паку). */
    public static void refreshInventory(Player p) {
        for (var inv : new org.bukkit.inventory.Inventory[]{p.getInventory(), p.getEnderChest()}) {
            ItemStack[] c = inv.getContents();
            boolean changed = false;
            for (ItemStack it : c) if (it != null && CustomItems.refreshModel(it)) changed = true;
            if (changed) inv.setContents(c);
        }
    }
}
