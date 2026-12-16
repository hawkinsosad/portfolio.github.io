package ua.khutir.server;

import net.kyori.adventure.inventory.Book;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import ua.khutir.KhutirPlugin;
import ua.khutir.core.History;
import ua.khutir.core.Module;

import java.util.ArrayList;
import java.util.List;

/** /history — книга-літопис: перші елітри, легендарні риби, орди, криваві місяці, дракони, цілі… */
public final class HistoryBookModule extends Module {
    public HistoryBookModule(KhutirPlugin plugin) {
        super(plugin);
    }

    @Override public String id() { return "history-book"; }
    @Override public String title() { return "Книга історії"; }

    @Override
    protected void onEnable() {
        command("history", this::onCommand, (s, c, a, args) -> List.of());
    }

    private boolean onCommand(CommandSender s, Command c, String label, String[] args) {
        if (!(s instanceof Player p)) return true;
        p.openBook(book());
        return true;
    }

    private Book book() {
        List<Component> pages = new ArrayList<>();
        pages.add(Component.text()
                .append(Component.text("Літопис\nсервера\n\n", NamedTextColor.DARK_RED, TextDecoration.BOLD))
                .append(Component.text("Тут записано все, що варто пам'ятати.\n\nНайсвіжіші події — на початку.", NamedTextColor.DARK_GRAY))
                .build());
        List<String[]> events = new ArrayList<>(History.events());
        java.util.Collections.reverse(events);
        int per = sec().getInt("events-per-page", 4);
        int maxPages = sec().getInt("max-pages", 50);
        for (int i = 0; i < events.size() && pages.size() < maxPages; i += per) {
            var page = Component.text();
            for (int j = i; j < Math.min(i + per, events.size()); j++) {
                String[] e = events.get(j);
                page.append(Component.text(e[0] + "\n", NamedTextColor.GRAY))
                        .append(Component.text(e[1] + " " + e[2] + "\n\n", NamedTextColor.BLACK));
            }
            pages.add(page.build());
        }
        if (events.isEmpty()) pages.add(Component.text("Поки що порожньо.\nТвори історію!", NamedTextColor.DARK_GRAY));
        return Book.book(Component.text("Літопис"), Component.text("Хутір"), pages);
    }
}
