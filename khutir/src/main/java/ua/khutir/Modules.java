package ua.khutir;

import ua.khutir.core.ModuleManager;
import ua.khutir.horse.HorseModule;

/** Список усіх модулів. Порядок важливий: від базових до тих, що від них залежать. */
final class Modules {
    private Modules() {}

    static void registerAll(KhutirPlugin p, ModuleManager m) {
        m.add(new ua.khutir.server.ResourcePackModule(p)); // першим: інші модулі створюють предмети вже з моделями паку
        m.add(new HorseModule(p));
        m.add(new ua.khutir.mail.MailModule(p));
        m.add(new ua.khutir.world.SeasonsModule(p));
        m.add(new ua.khutir.villagers.MarketModule(p));
        m.add(new ua.khutir.villagers.ApprenticeModule(p));
        m.add(new ua.khutir.food.KitchenModule(p));
        m.add(new ua.khutir.fishing.FishingModule(p));
        m.add(new ua.khutir.animals.BeesModule(p));
        m.add(new ua.khutir.animals.PandaModule(p));
        m.add(new ua.khutir.animals.TroughModule(p));
        m.add(new ua.khutir.decor.JarsModule(p));
        m.add(new ua.khutir.games.CardsModule(p));
        m.add(new ua.khutir.travel.TrailsModule(p));
        m.add(new ua.khutir.travel.MinecartsModule(p));
        m.add(new ua.khutir.travel.SailsModule(p));
        m.add(new ua.khutir.travel.SignpostsModule(p));
        m.add(new ua.khutir.items.AnvilModule(p));
        m.add(new ua.khutir.items.ItemHistoryModule(p));
        m.add(new ua.khutir.danger.SmartMobsModule(p));
        m.add(new ua.khutir.danger.MobTacticsModule(p));
        m.add(new ua.khutir.danger.HordesModule(p));
        m.add(new ua.khutir.danger.BloodMoonModule(p));
        m.add(new ua.khutir.danger.DragonModule(p));
        m.add(new ua.khutir.danger.EndShipsModule(p));
        m.add(new ua.khutir.server.HistoryBookModule(p));
        m.add(new ua.khutir.server.GoalsModule(p));
        m.add(new ua.khutir.villagers.GossipModule(p));
        m.add(new ua.khutir.world.TreasureMapsModule(p));
        m.add(new ua.khutir.villagers.GrowingVillagesModule(p));
        m.add(new ua.khutir.villagers.CaravansModule(p));
        m.add(new ua.khutir.villagers.NoticeBoardModule(p));
    }
}
