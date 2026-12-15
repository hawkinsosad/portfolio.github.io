package ua.khutir.horse;

import java.util.concurrent.ThreadLocalRandom;

/** Характер коня. Передається лошатам. */
public enum Trait {
    HARDY("Витривалий", "копита стираються повільніше, вантаж важить менше"),
    STUBBORN("Норовливий", "трохи швидший, але може скинути вершника, коли його б'ють"),
    BRAVE("Сміливий", "отримує менше шкоди від мобів"),
    SWEET_TOOTH("Ласун", "їжа лікує його вдвічі сильніше");

    public final String title;
    public final String description;

    Trait(String title, String description) {
        this.title = title;
        this.description = description;
    }

    public static Trait random() {
        Trait[] v = values();
        return v[ThreadLocalRandom.current().nextInt(v.length)];
    }

    /** 45% — як у матері, 45% — як у батька, 10% — випадковий. */
    public static Trait inherit(Trait mother, Trait father) {
        double r = ThreadLocalRandom.current().nextDouble();
        if (r < 0.45 && mother != null) return mother;
        if (r < 0.90 && father != null) return father;
        return random();
    }

    public static Trait byName(String s) {
        if (s == null) return null;
        try {
            return valueOf(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
