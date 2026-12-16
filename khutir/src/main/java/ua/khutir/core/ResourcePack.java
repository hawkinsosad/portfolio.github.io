package ua.khutir.core;

import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import ua.khutir.KhutirPlugin;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Ресурспак «Хутір» (вшитий у jar): власні текстури предметів і 3D-моделі воза та сумок.
 * Якщо пак увімкнено — предмети отримують модель khutir:..., інакше лишаються ванільні запасні моделі.
 */
public final class ResourcePack {
    private static byte[] zip = new byte[0];
    private static byte[] sha1 = new byte[0];
    private static final Set<String> IDS = new HashSet<>();
    private static boolean active;

    private ResourcePack() {}

    public static void load(KhutirPlugin plugin) {
        IDS.clear();
        try (InputStream in = plugin.getResource("khutir-pack.zip")) {
            if (in == null) {
                plugin.getLogger().warning("Ресурспак не знайдено в jar — використовуються ванільні моделі.");
                return;
            }
            zip = in.readAllBytes();
            sha1 = MessageDigest.getInstance("SHA-1").digest(zip);
            try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
                ZipEntry e;
                String prefix = "assets/khutir/items/";
                while ((e = z.getNextEntry()) != null) {
                    String n = e.getName();
                    if (n.startsWith(prefix) && n.endsWith(".json")) {
                        String path = n.substring(prefix.length(), n.length() - 5);
                        int slash = path.indexOf('/');
                        if (slash > 0) IDS.add(path.substring(0, slash) + ":" + path.substring(slash + 1));
                    }
                }
            }
        } catch (IOException | java.security.NoSuchAlgorithmException ex) {
            plugin.getLogger().warning("Не вдалося прочитати ресурспак: " + ex);
        }
    }

    public static byte[] bytes() {
        return zip;
    }

    public static byte[] sha1() {
        return sha1;
    }

    public static String sha1Hex() {
        return HexFormat.of().formatHex(sha1);
    }

    public static boolean active() {
        return active && zip.length > 0;
    }

    public static void setActive(boolean on) {
        active = on;
    }

    /** Чи є в паку модель для цього предмета (id як "horseshoe:iron"). */
    public static boolean has(String id) {
        return IDS.contains(id);
    }

    /** Ключ моделі з паку: "horseshoe:iron" → khutir:horseshoe/iron. */
    public static NamespacedKey key(String id) {
        return new NamespacedKey("khutir", id.replace(':', '/'));
    }

    /** Предмет для 3D-моделі (віз, колесо, сумка). */
    public static ItemStack displayItem(String name) {
        ItemStack it = ItemStack.of(org.bukkit.Material.STICK);
        ItemMeta m = it.getItemMeta();
        m.setItemModel(key("display:" + name));
        it.setItemMeta(m);
        return it;
    }
}
