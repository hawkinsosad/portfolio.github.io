package ua.khutir.fishing;

import org.bukkit.Material;

/** Види риби. Вага — в кг. rarity: 0 звичайна, 1 рідкісна, 2 легендарна. */
public enum Species {
    // Звичайні водойми
    ROACH("Плітка", Material.COD, "cod", 0.1, 0.5, 0, Water.ANY),
    PERCH("Окунь", Material.COD, "cod", 0.2, 1.5, 0, Water.ANY),
    CARP("Короп", Material.COD, "cod", 1, 10, 0, Water.RIVER),
    PIKE("Щука", Material.SALMON, "salmon", 1, 8, 1, Water.RIVER),
    CATFISH("Сом", Material.SALMON, "salmon", 10, 60, 2, Water.RIVER),
    // Море
    HERRING("Оселедець", Material.COD, "cod", 0.2, 0.6, 0, Water.OCEAN),
    MACKEREL("Скумбрія", Material.COD, "cod", 0.3, 1.2, 0, Water.OCEAN),
    FLOUNDER("Камбала", Material.COD, "cod", 0.5, 3, 1, Water.OCEAN),
    TUNA("Тунець", Material.SALMON, "salmon", 20, 120, 2, Water.OCEAN),
    // Болото
    CRUCIAN("Карась", Material.COD, "cod", 0.2, 1.5, 0, Water.SWAMP),
    TENCH("Лин", Material.COD, "cod", 0.5, 3, 0, Water.SWAMP),
    EEL("Вугор", Material.SALMON, "salmon", 1, 5, 1, Water.SWAMP),
    // Холодні води
    TROUT("Форель", Material.SALMON, "salmon", 0.5, 4, 0, Water.COLD),
    GRAYLING("Харіус", Material.SALMON, "salmon", 0.3, 1.5, 1, Water.COLD),
    BELUGA("Білуга", Material.SALMON, "salmon", 100, 500, 2, Water.COLD),
    // Теплі води
    TILAPIA("Тиляпія", Material.COD, "cod", 0.5, 2, 0, Water.WARM),
    PIRANHA("Піранья", Material.TROPICAL_FISH, "tropical_fish", 0.2, 1, 1, Water.WARM),
    GOLDFISH("Золота рибка", Material.TROPICAL_FISH, "tropical_fish", 0.05, 0.2, 2, Water.WARM);

    public enum Water { ANY, RIVER, OCEAN, SWAMP, COLD, WARM }

    public final String title;
    public final Material base;
    public final String model;
    public final double min, max;
    public final int rarity;
    public final Water water;

    Species(String title, Material base, String model, double min, double max, int rarity, Water water) {
        this.title = title;
        this.base = base;
        this.model = model;
        this.min = min;
        this.max = max;
        this.rarity = rarity;
        this.water = water;
    }

    public String color() {
        return switch (rarity) {
            case 2 -> "<gold>";
            case 1 -> "<aqua>";
            default -> "<white>";
        };
    }

    public String rarityText() {
        return switch (rarity) {
            case 2 -> "<gold>★ Легендарна";
            case 1 -> "<aqua>Рідкісна";
            default -> "<gray>Звичайна";
        };
    }
}
