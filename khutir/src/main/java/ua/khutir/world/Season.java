package ua.khutir.world;

public enum Season {
    SPRING("Весна", "🌱", "<green>", 1.25, "культури ростуть на 25% швидше"),
    SUMMER("Літо", "☀", "<yellow>", 1.0, "культури ростуть як завжди"),
    AUTUMN("Осінь", "🍂", "<gold>", 1.5, "культури ростуть на 50% швидше — час збирати врожай"),
    WINTER("Зима", "❄", "<aqua>", 0.5, "культури під відкритим небом ростуть удвічі повільніше; взимку клює рідкісна риба");

    public final String title, icon, color, effect;
    public final double growth;

    Season(String title, String icon, String color, double growth, String effect) {
        this.title = title;
        this.icon = icon;
        this.color = color;
        this.growth = growth;
        this.effect = effect;
    }
}
