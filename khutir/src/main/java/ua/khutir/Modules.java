package ua.khutir;

import ua.khutir.core.ModuleManager;
import ua.khutir.horse.HorseModule;

/** Список усіх модулів. Порядок важливий: від базових до тих, що від них залежать. */
final class Modules {
    private Modules() {}

    static void registerAll(KhutirPlugin p, ModuleManager m) {
        m.add(new HorseModule(p));
        m.add(new ua.khutir.mail.MailModule(p));
        m.add(new ua.khutir.world.SeasonsModule(p));
        m.add(new ua.khutir.villagers.MarketModule(p));
        m.add(new ua.khutir.villagers.ApprenticeModule(p));
        m.add(new ua.khutir.food.KitchenModule(p));
    }
}
