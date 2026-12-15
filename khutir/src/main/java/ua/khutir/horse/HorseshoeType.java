package ua.khutir.horse;

import java.util.List;

/** Види підков. Усі прибирають стирання копит, кожен дає свій невеликий бонус. */
public enum HorseshoeType {
    IRON("iron", "Залізні підкови", "<white>", "iron_nugget",
            List.of("<gray>+2 до броні коня")),
    GOLD("gold", "Золоті підкови", "<yellow>", "gold_nugget",
            List.of("<gray>+15% до сили стрибка", "<red>Зношуються вдвічі швидше")),
    DIAMOND("diamond", "Алмазні підкови", "<aqua>", "diamond",
            List.of("<gray>Кінь отримує вдвічі менше шкоди від падіння", "<gray>Дуже міцні")),
    SPIKED("spiked", "Підкови з шипами", "<gray>", "flint",
            List.of("<gray>+20% швидкості на снігу, льоду,", "<gray>піску, багнюці та піску душ")),
    NETHERITE("netherite", "Незеритові підкови", "<dark_purple>", "netherite_scrap",
            List.of("<gray>Кінь не горить у вогні,", "<gray>лава шкодить йому вдвічі менше", "<gray>У Незері не зношуються"));

    public final String id;
    public final String title;
    public final String color;
    public final String model;
    public final List<String> effects;

    HorseshoeType(String id, String title, String color, String model, List<String> effects) {
        this.id = id;
        this.title = title;
        this.color = color;
        this.model = model;
        this.effects = effects;
    }

    public static HorseshoeType byId(String id) {
        for (HorseshoeType t : values()) if (t.id.equalsIgnoreCase(id)) return t;
        return null;
    }
}
