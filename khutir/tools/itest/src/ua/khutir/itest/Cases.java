package ua.khutir.itest;

import org.bukkit.*;
import org.bukkit.block.*;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.*;
import org.bukkit.entity.memory.MemoryKey;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.*;
import ua.khutir.core.CustomItems;
import ua.khutir.core.Furniture;

import java.util.*;

import static ua.khutir.itest.ITest.check;

/** Самі перевірки. */
final class Cases {
    static ua.khutir.KhutirPlugin plugin() { return (ua.khutir.KhutirPlugin) Bukkit.getPluginManager().getPlugin("Khutir"); }

    static void all(ITest t) {
        FakePlayer p = t.player();
        World w = t.world();
        Material O = Material.OAK_PLANKS, G = Material.GLASS, S = Material.STICK, N = null;

        t.test("крафт: банка, вказівник, дошка, годівниця", f -> t.run(() -> {
            check(CustomItems.is(t.craft(N, O, N, G, N, G, G, G, G), "decor:jar"), "банка");
            check(CustomItems.is(t.craft(N, Material.OAK_SIGN, N, N, S, N, N, S, N), "travel:signpost"), "вказівник");
            check(CustomItems.is(t.craft(O, O, O, O, Material.PAPER, O, S, N, S), "villagers:board"), "дошка");
            check(CustomItems.is(t.craft(O, N, O, O, Material.HAY_BLOCK, O, O, O, O), "farm:trough"), "годівниця");
            check(CustomItems.is(t.craft(N, N, N, N, Material.FISHING_ROD, N, Material.STRING, Material.BARREL, Material.STRING), "fishing:trap"), "пастка");
        }));

        t.test("банка: поставити ПКМ, забрати ЛКМ", f -> {
            t.run(() -> { t.hand("decor:jar"); p.useOn(f, BlockFace.UP); });
            t.ticks(3);
            t.run(() -> {
                Interaction b = t.box(f, "jar");
                check(b != null, "не поставилась");
                check(t.count("decor:jar") == 0, "банка не зникла з руки");
                check(Furniture.parts(b).size() == 1, "немає моделі");
                check(ITest.model((ItemDisplay) Furniture.parts(b).getFirst()).equals("khutir:display/jar"), "модель");
                p.attack(b);
                check(!b.isValid(), "ЛКМ не забирає");
                check(t.count("decor:jar") == 1, "банка не повернулась");
            });
        });

        t.test("банка: мед +1/−1 рівень, пляшечки повертаються", f -> {
            t.run(() -> { t.hand("decor:jar"); p.useOn(f, BlockFace.UP); t.hand(ItemStack.of(Material.HONEY_BOTTLE, 5)); });
            t.ticks(3);
            t.run(() -> {
                Interaction b = t.box(f, "jar");
                for (int i = 1; i <= 5; i++) { p.use(b); check(Furniture.data(b).equals("jar_honey_" + Math.min(4, i)), i + ": " + Furniture.data(b)); }
                check(t.count(Material.HONEY_BOTTLE) == 1 && t.count(Material.GLASS_BOTTLE) == 4, "пляшечки");
                t.hand(ItemStack.of(Material.GLASS_BOTTLE));
                p.use(b);
                check(Furniture.data(b).equals("jar_honey_3"), "не набирається");
            });
        });

        t.test("банка: іменована тропічна рибка лишається собою", f -> {
            TropicalFish fish = t.sync(() -> w.spawn(f.getLocation().add(.5, 1, .5), TropicalFish.class, x -> {
                x.setPattern(TropicalFish.Pattern.BETTY); x.setBodyColor(DyeColor.PINK); x.setPatternColor(DyeColor.LIME);
                x.customName(net.kyori.adventure.text.Component.text("Боря"));
            }));
            t.run(() -> { t.hand("decor:jar"); p.use(fish); });
            t.ticks(2);
            t.run(() -> {
                check(!fish.isValid(), "не зловилась");
                check(t.count("decor:jar_tropical") == 1, "немає банки з рибкою");
                t.hand(t.find("decor:jar_tropical").clone());
                p.useOn(f, BlockFace.UP);
                Interaction b = t.box(f, "jar");
                p.attack(b);
                p.bukkit().getInventory().setItemInMainHand(t.find("decor:jar_tropical").clone());
                p.sneak(true);
                p.useOn(f, BlockFace.UP);
                var l = w.getNearbyEntitiesByType(TropicalFish.class, f.getLocation(), 5);
                check(l.size() == 1, "випущено: " + l.size());
                TropicalFish o = l.iterator().next();
                check(o.getPattern() == TropicalFish.Pattern.BETTY && o.getBodyColor() == DyeColor.PINK, "інше забарвлення");
                check(o.customName() != null, "загубилось ім'я");
            });
        });

        t.test("банка: малий слизень, великий не влазить, бджола", f -> t.run(() -> {
            Slime big = w.spawn(f.getLocation().add(1.5, 1, .5), Slime.class, x -> x.setSize(2));
            Slime small = w.spawn(f.getLocation().add(.5, 1, .5), Slime.class, x -> x.setSize(1));
            Bee bee = w.spawn(f.getLocation().add(-.5, 1, .5), Bee.class);
            ItemStack j = CustomItems.create("decor:jar"); j.setAmount(3); t.hand(j);
            p.use(big); p.use(small); p.use(bee);
            check(big.isValid(), "великий зник"); check(!small.isValid() && !bee.isValid(), "не зловились");
            check(t.count("decor:jar_slime") == 1 && t.count("decor:jar_bee") == 1 && t.count("decor:jar") == 1, "лічба");
            big.remove();
        }));

        t.test("світлячки: вдень ні, вночі так, світло є й зникає", f -> {
            Block bush = t.sync(() -> { Block b = f.getRelative(1, 1, 0); f.getRelative(1, 0, 0).setType(Material.GRASS_BLOCK); b.setType(Material.FIREFLY_BUSH); t.hand("decor:jar"); p.useOn(b, BlockFace.UP); return b; });
            t.run(() -> { check(t.count("decor:jar_firefly") == 0, "спіймались удень"); w.setTime(15000); p.useOn(bush, BlockFace.UP); check(t.count("decor:jar_firefly") == 1, "вночі ні"); });
            t.ticks(2);
            t.run(() -> { t.hand(t.find("decor:jar_firefly").clone()); p.useOn(f, BlockFace.UP);
                Block l = f.getRelative(0, 1, 0);
                check(l.getBlockData() instanceof Levelled x && x.getLevel() == 10, "світла немає: " + l.getType()); });
            t.ticks(10);
            t.run(() -> { check(f.getRelative(0, 1, 0).getLightFromBlocks() == 10, "рівень світла " + f.getRelative(0, 1, 0).getLightFromBlocks());
                p.attack(t.box(f, "jar")); check(f.getRelative(0, 1, 0).getType().isAir(), "світло лишилось"); });
        });

        t.test("меблі: прибрали опору — випадає предмет", f -> {
            t.run(() -> { t.hand("decor:jar"); p.useOn(f, BlockFace.UP); f.setType(Material.AIR); });
            t.ticks(50);
            t.run(() -> check(t.box(f, "jar") == null && w.getNearbyEntitiesByType(Item.class, f.getLocation(), 5).size() == 1, "не випала"));
        });

        t.test("меблі: забудували блоком — не лишаються всередині", f -> {
            t.run(() -> { t.hand("decor:jar"); p.useOn(f, BlockFace.UP); f.getRelative(0, 1, 0).setType(Material.STONE); });
            t.ticks(50);
            t.run(() -> check(t.box(f, "jar") == null, "банка в камені"));
        });

        t.test("меблі: захист території поважається", f -> {
            t.run(() -> { t.denyInteract = true; try { for (String id : List.of("decor:jar", "travel:signpost", "villagers:board")) { t.hand(id); p.useOn(f, BlockFace.UP); } } finally { t.denyInteract = false; }
                for (String k : List.of("jar", "signpost", "board")) check(t.box(f, k) == null, k + " поставився в захищеному"); });
        });

        t.test("меблі: висока річ не влазить під стелю", f -> t.run(() -> {
            f.getRelative(0, 2, 0).setType(Material.STONE); t.hand("travel:signpost"); p.useOn(f, BlockFace.UP);
            check(t.box(f, "signpost") == null, "вказівник крізь стелю");
        }));

        t.test("вказівник: стрілка точно на магніт, назва й відстань", f -> {
            t.run(() -> { t.hand("travel:signpost"); p.useOn(f, BlockFace.UP); });
            t.ticks(2);
            t.run(() -> {
                Interaction b = t.box(f, "signpost"); check(b != null, "не поставився");
                Block lode = w.getBlockAt(f.getX() + 30, f.getY() + 1, f.getZ() - 40);
                lode.setType(Material.LODESTONE);
                ItemStack c = ITest.named(Material.COMPASS, "Шахта"); c.editMeta(CompassMeta.class, m -> { m.setLodestone(lode.getLocation()); m.setLodestoneTracked(true); });
                t.hand(c); p.use(b);
                ItemDisplay a = (ItemDisplay) Furniture.part(b, "arrow0"); check(a != null, "немає стрілки");
                org.bukkit.util.Vector d = a.getLocation().getDirection(), want = new org.bukkit.util.Vector(30, 0, -40).normalize();
                check(d.dot(want) > .999, "стрілка " + d + " замість " + want);
                TextDisplay l = (TextDisplay) Furniture.part(b, "label0a"), r = (TextDisplay) Furniture.part(b, "label0b");
                String s = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(l.text());
                check(s.equals("Шахта\n50 бл."), "напис: " + s);
                check(l.getLocation().getDirection().dot(r.getLocation().getDirection()) < -.99, "написи не з двох боків");
                org.bukkit.util.Vector out = l.getLocation().toVector().subtract(a.getLocation().toVector()).setY(0);
                check(out.dot(l.getLocation().getDirection()) > .04, "напис повернутий усередину");
                p.chat.clear(); t.hand(ItemStack.empty()); p.use(b);
                check(p.heard("Шахта") && p.heard("північному сході"), "список: " + p.chat);
                for (String n : List.of("A", "B", "C")) { t.hand(ITest.named(Material.COMPASS, n)); p.use(b); }
                check(Furniture.data(b).split(";").length == 3, "стрілок: " + Furniture.data(b));
                t.hand(ItemStack.empty()); p.sneak(true); p.use(b);
                check(Furniture.data(b).split(";").length == 2 && Furniture.part(b, "arrow2") == null, "не знялась");
                p.sneak(false); p.attack(b);
                check(Furniture.parts(b).isEmpty() && t.count("travel:signpost") == 1, "не забрався");
            });
        });

        t.test("дошка: здача, спільний прогрес, нагорода, назви предметів", f -> {
            Villager[] v = new Villager[1];
            t.run(() -> { Block bell = f.getRelative(3, 1, 0); bell.setType(Material.BELL);
                v[0] = w.spawn(f.getLocation().add(-2, 1, -2), Villager.class, x -> { x.setAI(false); x.setMemory(MemoryKey.MEETING_POINT, bell.getLocation()); });
                t.hand("villagers:board"); p.useOn(f, BlockFace.UP); });
            t.ticks(2);
            t.run(() -> {
                Interaction b = t.box(f, "board"); check(b != null, "не поставилась");
                p.use(b);
                Inventory top = p.bukkit().getOpenInventory().getTopInventory(); check(top.getSize() == 27, "меню не відкрилось");
                for (int slot : new int[]{10, 12, 14}) {
                    Material m = top.getItem(slot).getType();
                    p.bukkit().getInventory().clear();
                    for (int left = 64; left > 0; left -= m.getMaxStackSize()) p.bukkit().getInventory().addItem(ItemStack.of(m, Math.min(left, m.getMaxStackSize())));
                    p.chat.clear();
                    p.click(slot, false);
                    check(top.getItem(slot).getType() == Material.PAPER, "не виконано " + m);
                    int pay = 0; for (Material k : List.of(Material.EMERALD, Material.EXPERIENCE_BOTTLE, Material.LAPIS_LAZULI, Material.GOLDEN_CARROT)) pay += t.count(k);
                    check(pay > 0 && pay <= 26, "нагорода за " + m + ": " + pay);
                    check(p.heard("Тобі за оголошення"), "немає повідомлення: " + p.chat);
                }
                check(p.chat.stream().noneMatch(s -> s.contains("<lang") || s.contains("<green>")), "сирі теги в чаті: " + p.chat);
                check(p.heard("Усі оголошення села"), "немає бонусу");
                check(ITest.model((ItemDisplay) Furniture.part(b, "board")).endsWith("board_0"), "папірці лишились");
                int n = t.count(Material.EMERALD);
                p.click(10, true); p.click(0, false); p.click(30, true);
                check(t.count(Material.EMERALD) == n && top.getItem(0) != null, "предмети меню можна забрати");
                v[0].remove();
            });
        });

        t.test("дошка: місцева риба й іменовані речі", f -> t.run(() -> {
            try {
                var m = plugin().modules().active(ua.khutir.villagers.NoticeBoardModule.class);
                var fits = m.getClass().getDeclaredMethod("fits", ItemStack.class, Material.class); fits.setAccessible(true);
                var fm = plugin().modules().active(ua.khutir.fishing.FishingModule.class);
                check((boolean) fits.invoke(m, fm.fish(ua.khutir.fishing.Species.PERCH, null), Material.COD), "окунь не приймається");
                check(!(boolean) fits.invoke(m, fm.fish(ua.khutir.fishing.Species.FLOUNDER, 2.5), Material.COD), "трофей забрало б");
                check(!(boolean) fits.invoke(m, ITest.named(Material.BREAD, "Пам'ять"), Material.BREAD), "іменоване забрало б");
                check((boolean) fits.invoke(m, ItemStack.of(Material.BROWN_EGG), Material.EGG), "коричневе яйце");
            } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
        }));

        // справжні згенеровані села: у кожному, де є дзвін і жителі, має з'явитися дошка
        for (var kind : List.of(org.bukkit.generator.structure.Structure.VILLAGE_DESERT, org.bukkit.generator.structure.Structure.VILLAGE_PLAINS, org.bukkit.generator.structure.Structure.VILLAGE_SAVANNA,
                org.bukkit.generator.structure.Structure.VILLAGE_TAIGA, org.bukkit.generator.structure.Structure.VILLAGE_SNOWY)) t.test("село: дошка біля дзвону " + kind.getKey().getKey(), f -> {
            World o = t.sync(() -> { World x = Bukkit.getWorld("itest_villages"); return x != null ? x : Bukkit.createWorld(new WorldCreator("itest_villages").seed(12345)); }); StringBuilder bad = new StringBuilder(); int seen = 0;
            for (int n = 0; n < 2; n++) { int nn = n;
                var hit = t.sync(() -> o.locateNearestStructure(new Location(o, nn * 3000, 64, nn * 2000 - 2000), kind, 200, false)); if (hit == null) continue;
                Location at = hit.getLocation();
                t.run(() -> { o.setTime(1000); o.setSpawnFlags(false, true); p.bukkit().setGameMode(GameMode.CREATIVE); p.bukkit().setAllowFlight(true); p.bukkit().setFlying(true); at.setY(o.getHighestBlockYAt(at) + 12); p.bukkit().teleport(at); });
                t.ticks(10); t.run(() -> p.nms.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket()));
                // світ генерується на ходу: чекаємо на дошку, а потім дивимось, що не з'явилась друга
                for (int k = 0; k < 60 && t.sync(() -> p.bukkit().getLocation().getNearbyEntitiesByType(Interaction.class, 90).isEmpty()); k++) t.ticks(25);
                t.ticks(250);
                String r = t.sync(() -> { List<Block> bells = new ArrayList<>(); int cx = p.bukkit().getChunk().getX(), cz = p.bukkit().getChunk().getZ();
                    for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) if (o.isChunkLoaded(cx + x, cz + z)) for (var bs : o.getChunkAt(cx + x, cz + z).getTileEntities(b -> b.getType() == Material.BELL, false)) bells.add(bs.getBlock());
                    var vs = p.bukkit().getLocation().getNearbyEntitiesByType(Villager.class, 90); long know = vs.stream().filter(v -> v.getMemory(MemoryKey.MEETING_POINT) != null).count();
                    long boards = p.bukkit().getLocation().getNearbyEntitiesByType(Interaction.class, 90).stream().filter(b -> "board".equals(Furniture.kind(b))).count();
                    return "дзвонів " + bells.size() + " " + bells.stream().map(b -> b.getX() + "," + b.getY() + "," + b.getZ() + " жит48=" + b.getLocation().getNearbyEntitiesByType(Villager.class, 48).size()).toList() + " жителів " + vs.size() + " знають дзвін " + know + " дощок " + boards + " гравець " + p.bukkit().getLocation().toVector(); });
                Bukkit.getLogger().info("[itest] " + kind.getKey().getKey() + ": " + r);
                if (!r.contains("дзвонів 0") && !r.contains(" жителів 0 ")) { seen++; if (!r.contains("дощок 1 ")) bad.append(r).append("; "); }
            }
            // повертаємо гравця як був: виживання, тестовий світ, клієнт «завантажився»
            t.run(() -> { p.bukkit().setFlying(false); p.bukkit().setAllowFlight(false); p.bukkit().setGameMode(GameMode.SURVIVAL); p.bukkit().teleport(w.getSpawnLocation()); });
            t.ticks(5); t.run(() -> p.nms.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket()));
            check(seen > 0, "сіл із дзвоном не знайшлось"); check(bad.isEmpty(), "дощок не одна: " + bad);
        });

        t.test("дошка: сама з'являється біля дзвону (1 раз)", f -> {
            t.run(() -> { Block bell = f.getRelative(0, 1, -2); bell.setType(Material.BELL);
                w.spawn(f.getLocation().add(-2, 1, -2), Villager.class, x -> { x.setAI(false); x.setMemory(MemoryKey.MEETING_POINT, bell.getLocation()); }); });
            t.ticks(620);
            t.run(() -> { Interaction b = t.box(f, "board"); check(b != null, "не з'явилась"); p.bukkit().teleport(b.getLocation().add(1, 0, 0)); });
            t.ticks(5);
            t.run(() -> p.attack(t.box(f, "board")));
            t.ticks(620);
            t.run(() -> check(t.box(f, "board") == null, "з'явилась знову — безкінечні дошки"));
        });

        t.test("дошка: нові доручення раз на 2 дні, сусідній дзвін не дає ще одних", f -> t.run(() -> {
            long time = w.getFullTime();
            try {
                var m = plugin().modules().active(ua.khutir.villagers.NoticeBoardModule.class);
                var board = m.getClass().getDeclaredMethod("board", String.class, World.class); board.setAccessible(true);
                var shared = m.getClass().getDeclaredMethod("shared", Location.class); shared.setAccessible(true);
                Location bell = f.getLocation(), next = bell.clone().add(60, 0, 40), far = bell.clone().add(0, 0, 5000);
                String key = (String) shared.invoke(m, bell.clone().add(0, 0, 3000));
                w.setFullTime(24000L * 100 + 5);
                String first = ((org.bukkit.configuration.ConfigurationSection) board.invoke(m, key, w)).getValues(true).toString();
                w.setFullTime(24000L * 101 + 23000);
                check(first.equals(((org.bukkit.configuration.ConfigurationSection) board.invoke(m, key, w)).getValues(true).toString()), "доручення змінились наступного дня");
                w.setFullTime(24000L * 102 + 5);
                check(!first.equals(((org.bukkit.configuration.ConfigurationSection) board.invoke(m, key, w)).getValues(true).toString()), "через 2 дні нових немає");
                check(key.equals(shared.invoke(m, bell.clone().add(60, 0, 3040))), "сусідній дзвін — окреме село");
                check(!key.equals(shared.invoke(m, far)), "далекий дзвін — те саме село");
                int max = 0, hard = 0;
                for (int i = 0; i < 300; i++) {
                    w.setFullTime(24000L * (200 + i * 2));
                    var c = (org.bukkit.configuration.ConfigurationSection) board.invoke(m, key, w);
                    int sum = 0; for (int k = 0; k < 3; k++) sum += c.getInt("tasks." + k + ".reward");
                    max = Math.max(max, sum); check(c.getString("tasks.2.tier").equals("HARD"), "немає складного");
                }
                check(max <= 40, "забагато нагороди: " + max);
            } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
            finally { w.setFullTime(time); }
        }));

        // кілька разів: тварини блукають випадково
        for (int round = 1; round <= 5; round++) { Class<? extends Animals> kind = round % 2 == 0 ? Sheep.class : Cow.class;
        t.test("годівниця: розмножуються, корм витрачається, голова в кориті #" + round, f -> {
            t.run(() -> { t.hand("farm:trough"); p.useOn(f, BlockFace.UP); });
            t.ticks(2);
            Block b = f.getRelative(0, 1, 0);
            t.run(() -> { Interaction box = t.box(f, "trough"); check(box != null && b.getType() == Material.BARRIER, "не поставилась: " + b.getType());
                check(t.count("farm:trough") == 0, "предмет не зник");
                p.use(box); p.bukkit().getOpenInventory().getTopInventory().addItem(ItemStack.of(Material.WHEAT, 10)); p.bukkit().closeInventory();
                check(ITest.model((ItemDisplay) Furniture.part(box, "trough")).endsWith("trough_full"), "вигляд");
                for (int i = 0; i < 2; i++) w.spawn(b.getLocation().add(3.5, 0, i + .5), kind); });
            int[] babies = {0}; double[] pitch = {0}, dist = {9};
            for (int i = 0; i < 280; i++) { t.ticks(2); t.run(() -> { int n = 0;
                for (Animals c : w.getNearbyEntitiesByType(kind, b.getLocation(), 30)) { if (!c.isAdult()) n++;
                    double d = c.getLocation().distance(b.getLocation().add(.5, 0, .5));
                    check(!c.getLocation().getBlock().equals(b), "залізла в корито");
                    if (d < 2 && c.getPitch() > pitch[0]) { pitch[0] = c.getPitch(); dist[0] = d; } }
                babies[0] = Math.max(babies[0], n); }); }
            t.run(() -> {
                check(babies[0] == 1, "малят: " + babies[0]);
                check(pitch[0] > 20 && dist[0] < 1.7, "голову не опускає: " + pitch[0] + "° на " + dist[0]);
                Interaction box = t.box(f, "trough"); p.use(box);
                int left = 0; for (ItemStack i : p.bukkit().getOpenInventory().getTopInventory()) if (i != null) left += i.getAmount();
                check(left <= 8 && left >= 5, "корму лишилось " + left);
                w.getNearbyEntitiesByType(kind, b.getLocation(), 30).forEach(Entity::remove);
                p.bukkit().closeInventory(); p.bukkit().getInventory().clear(); p.attack(box);
                check(t.count("farm:trough") == 1 && b.getType().isAir(), "не забралась");
            });
            t.ticks(2);
            int[] w1 = {0};
            t.run(() -> { for (Item i : w.getNearbyEntitiesByType(Item.class, b.getLocation(), 4)) if (i.getItemStack().getType() == Material.WHEAT) w1[0] += i.getItemStack().getAmount();
                check(w1[0] + t.count(Material.WHEAT) >= 5, "корм зник: " + w1[0]);
                check(w.getNearbyEntitiesByType(ItemDisplay.class, b.getLocation(), 2).isEmpty(), "модель лишилась"); });
        }); }

        t.test("годівниця: стара бочка перетворюється з кормом, воронка підсипає, чанк зберігає вміст", f -> {
            Block b = f.getRelative(0, 1, 0);
            var mod = plugin().modules().active(ua.khutir.animals.TroughModule.class);
            t.run(() -> { b.setType(Material.BARREL); Barrel bar = (Barrel) b.getState();
                bar.getPersistentDataContainer().set(new NamespacedKey(plugin(), "trough"), org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1); bar.update();
                ((Barrel) b.getState(false)).getInventory().addItem(ItemStack.of(Material.CARROT, 40));
                try { var d = ua.khutir.core.Module.class.getDeclaredMethod("data", String.class); d.setAccessible(true);
                    ((ua.khutir.core.DataStore) d.invoke(mod, "trough")).get().set("troughs", new ArrayList<>(List.of(w.getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ())));
                } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } });
            t.ticks(45);
            t.run(() -> { Interaction box = t.box(f, "trough"); check(box != null && b.getType() == Material.BARRIER, "не перетворилась: " + b.getType());
                p.use(box); check(p.bukkit().getOpenInventory().getTopInventory().contains(Material.CARROT, 40), "морква зникла"); p.bukkit().closeInventory();
                Block h = b.getRelative(0, 1, 0); h.setType(Material.HOPPER); ((org.bukkit.block.Hopper) h.getState(false)).getInventory().addItem(ItemStack.of(Material.WHEAT, 7)); });
            t.ticks(125);
            t.run(() -> { f.getChunk().removePluginChunkTicket(t); p.bukkit().teleport(w.getSpawnLocation().add(-500, 60, 0)); p.bukkit().setGravity(false); });
            for (int i = 0; i < 40 && t.sync(() -> w.isChunkLoaded(f.getX() >> 4, f.getZ() >> 4)); i++) t.ticks(50);
            check(!t.sync(() -> w.isChunkLoaded(f.getX() >> 4, f.getZ() >> 4)), "чанк не вивантажився");
            t.run(() -> { p.bukkit().setGravity(true); p.bukkit().teleport(f.getLocation().add(.5, 1, 2.5)); });
            t.ticks(60);
            t.run(() -> { Interaction box = t.box(f, "trough"); check(box != null, "зникла"); p.use(box); Inventory i = p.bukkit().getOpenInventory().getTopInventory();
                check(i.contains(Material.CARROT, 40) && i.contains(Material.WHEAT, 7), "вміст: " + Arrays.toString(i.getContents())); p.bukkit().closeInventory();
                f.setType(Material.AIR); });
            t.ticks(45);
            t.run(() -> check(t.box(f, "trough") == null && b.getType().isAir(), "висить у повітрі"));
        });

        t.test("корабель Енду: капітан, ключ, елітри", f -> {
            World end = t.sync(() -> { World e = Bukkit.getWorld("world_the_end"); return e != null ? e : Bukkit.getWorlds().stream().filter(x -> x.getEnvironment() == World.Environment.THE_END).findFirst().orElseThrow(); });
            Location o = new Location(end, 5000, 120, 5000); ItemFrame[] fr = new ItemFrame[1]; WitherSkeleton[] cap = new WitherSkeleton[1];
            java.util.function.Supplier<WitherSkeleton> find = () -> end.getNearbyEntitiesByType(WitherSkeleton.class, o, 60).stream().findFirst().orElse(null);
            t.run(() -> { for (int x = -2; x <= 3; x++) for (int z = -2; z <= 3; z++) end.getChunkAt((o.getBlockX() >> 4) + x, (o.getBlockZ() >> 4) + z).addPluginChunkTicket(t); });
            t.ticks(20);
            t.run(() -> { Bukkit.getStructureManager().loadStructure(NamespacedKey.minecraft("end_city/ship")).place(o, true, org.bukkit.block.structure.StructureRotation.NONE, org.bukkit.block.structure.Mirror.NONE, 0, 1, new Random(1)); });
            t.ticks(20);
            t.run(() -> {
                // гра вішає елітри на місці позначки «Elytra» з шаблону — робимо так само
                for (int x = -1; x < 14; x++) for (int y = 0; y < 26; y++) for (int z = -1; z < 31; z++) {
                    Block b = o.clone().add(x, y, z).getBlock(); if (b.getType() != Material.STRUCTURE_BLOCK) continue;
                    String meta = ((org.bukkit.block.Structure) b.getState()).getMetadata(); b.setType(Material.AIR);
                    if (meta.startsWith("Elytra")) fr[0] = end.spawn(b.getLocation(), ItemFrame.class, i -> { i.setFacingDirection(BlockFace.SOUTH, true); i.setItem(ItemStack.of(Material.ELYTRA)); }); }
                check(fr[0] != null && fr[0].isValid(), "немає рамки");
                try { var m = plugin().modules().active(ua.khutir.danger.EndShipsModule.class); var l = m.getClass().getDeclaredMethod("lockIfShip", ItemFrame.class); l.setAccessible(true); l.invoke(m, fr[0]); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
                p.bukkit().setGameMode(GameMode.SURVIVAL); p.bukkit().setInvulnerable(true);
                Block stand = null; for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = -3; dy <= 0 && stand == null; dy++) { Block b = fr[0].getLocation().getBlock().getRelative(dx, dy, dz);
                    if (b.getType().isAir() && b.getRelative(0, 1, 0).getType().isAir() && b.getRelative(0, -1, 0).isSolid()) stand = b; }
                check(stand != null, "ніде стати"); p.bukkit().teleport(stand.getLocation().add(.5, 0, .5)); });
            t.ticks(20);
            t.run(() -> p.nms.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket()));
            t.ticks(5);
            t.run(() -> { p.attack(fr[0]); check(fr[0].isValid() && fr[0].getItem().getType() == Material.ELYTRA, "елітри віддались без ключа");
                cap[0] = find.get(); check(cap[0] != null, "капітан не прокинувся: " + p.chat); check(p.heard("капітана"), "немає підказки");
                check(cap[0].getHealth() >= 100, "здоров'я " + cap[0].getHealth());
                Bukkit.getLogger().info("[itest] капітан за " + cap[0].getLocation().distance(p.bukkit().getLocation()) + " від гравця"); });
            t.ticks(25);
            t.run(() -> { check(cap[0].isValid() && cap[0].getHealth() >= 90, "капітан задихається в стіні"); p.attack(fr[0]);
                check(end.getNearbyEntitiesByType(WitherSkeleton.class, o, 60).size() == 1, "другий капітан"); cap[0].teleport(cap[0].getLocation().add(0, -40, 0)); });
            t.ticks(25);
            t.run(() -> { check(cap[0].isValid() && cap[0].getLocation().distance(fr[0].getLocation()) < 12, "не повернувся з порожнечі"); cap[0].damage(10000, p.bukkit()); });
            t.ticks(25);
            t.run(() -> { check(t.count("end:key") == 1 && t.count("end:shard") == 1, "здобич: ключ " + t.count("end:key") + ", осколок " + t.count("end:shard"));
                ItemStack key = t.find("end:key").clone(); p.bukkit().getInventory().clear(); p.attack(fr[0]); check(find.get() == null && p.heard("пошукай його ключ"), "капітан одразу повернувся");
                t.hand(key); p.attack(fr[0]); check(fr[0].getItem().getType().isAir(), "ключ не відмикає"); check(t.count("end:key") == 0, "ключ не витратився");
                check(end.getNearbyEntitiesByType(Item.class, fr[0].getLocation(), 6).stream().anyMatch(i -> CustomItems.is(i.getItemStack(), "end:broken_elytra")), "немає елітр");
                p.bukkit().setInvulnerable(false); p.bukkit().teleport(w.getSpawnLocation()); });
            t.ticks(5);
            t.run(() -> p.nms.connection.handleAcceptPlayerLoad(new net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket()));
        });

        t.test("усе лишається після вивантаження чанка", f -> {
            t.run(() -> { t.hand("travel:signpost"); p.useOn(f, BlockFace.UP); t.hand(ITest.named(Material.COMPASS, "Дім")); p.use(t.box(f, "signpost"));
                f.getChunk().removePluginChunkTicket(t); p.bukkit().teleport(w.getSpawnLocation().add(-500, 60, 0)); p.bukkit().setGravity(false); });
            for (int i = 0; i < 40 && t.sync(() -> w.isChunkLoaded(f.getX() >> 4, f.getZ() >> 4)); i++) t.ticks(50);
            check(!t.sync(() -> f.getWorld().isChunkLoaded(f.getX() >> 4, f.getZ() >> 4)), "чанк не вивантажився");
            t.run(() -> { p.bukkit().setGravity(true); p.bukkit().teleport(f.getLocation().add(.5, 1, 2.5)); });
            t.ticks(60);
            t.run(() -> { Interaction b = t.box(f, "signpost"); check(b != null, "зник"); check(Furniture.parts(b).size() == 4, "частин " + Furniture.parts(b).size()); });
        });

        t.test("команди не падають", f -> t.run(() -> {
            p.bukkit().setOp(true);
            for (String c : List.of("khutir", "khutir modules", "khutir reload", "market", "history", "goal", "goal donate", "records", "mail")) {
                check(p.bukkit().performCommand(c), c);
                p.bukkit().closeInventory();
            }
            for (String id : CustomItems.ids()) check(p.bukkit().performCommand("khutir give Tester " + id), "give " + id);
        }));

        t.test("ресурспак: посилання завантажується за будь-якої адреси входу", f -> {
            String[][] c = {{"augusthawkins?_o=192.168.178.43%3A25565", "192.168.178.43"}, {"augusthawkins?_o=127.0.0.1%3A25565", "127.0.0.1"},
                    {"localhost", "localhost"}, {"play.example.com.", "play.example.com"}, {"127.0.0.1\0FML3\0", "127.0.0.1"}, {"pc?x=1", "pc"}, {"::1", "::1"}, {"a b/c", null}, {"", null}};
            for (String[] x : c) check(Objects.equals(ua.khutir.server.ResourcePackModule.cleanHost(x[0]), x[1]), x[0] + " -> " + ua.khutir.server.ResourcePackModule.cleanHost(x[0]));
            FakePlayer.joinedVia = "augusthawkins?_o=127.0.0.1%3A25565";
            FakePlayer[] q = new FakePlayer[1];
            try {
                t.run(() -> q[0] = new FakePlayer("Pack", f.getLocation().add(1.5, 1, 1.5)));
                t.ticks(5);
                check(q[0].packUrl != null && q[0].packUrl.startsWith("http://127.0.0.1:8765/"), "посилання: " + q[0].packUrl);
                byte[] got; try (var in = java.net.URI.create(q[0].packUrl).toURL().openConnection(java.net.Proxy.NO_PROXY).getInputStream()) { got = in.readAllBytes(); }
                check(Arrays.equals(got, ua.khutir.core.ResourcePack.bytes()), "скачалось не те: " + got.length);
            } finally { FakePlayer.joinedVia = null; if (q[0] != null) t.run(q[0]::quit); }
        });

        // ── карти ──
        t.test("карти: роздати всім 52 без повторів, клік рахується раз", f -> {
            FakePlayer q = t.sync(() -> new FakePlayer("Olia", f.getLocation().add(1.5, 1, 2.5)));
            try {
                t.ticks(25);
                t.run(() -> { q.bukkit().getInventory().clear(); q.chat.clear(); t.hand(t.craft(Material.PAPER, Material.PAPER, Material.PAPER, Material.RED_DYE, Material.BLACK_DYE, N, N, N, N)); check(CustomItems.is(t.inHand(), "cards:deck"), "крафт"); });
                for (int i = 0; i < 26; i++) {
                    t.run(() -> { p.use(q.bukkit()); p.useAir(); }); // клієнт шле обидва пакети
                    t.ticks(4);
                    t.run(p::useAir);
                    t.ticks(4);
                }
                t.run(() -> {
                    List<String> mine = cards(p), her = cards(q);
                    check(mine.size() == 26 && her.size() == 26, "карт: " + mine.size() + " / " + her.size());
                    Set<String> all = new HashSet<>(mine); all.addAll(her);
                    check(all.size() == 52, "є повтори: " + all.size());
                    check(q.heard("Твоя карта"), "Оля не знає карти: " + q.chat);
                    long told = p.chat.stream().filter(c -> c.contains("Твоя карта")).count();
                    check(told == 26, "роздавач бачить чужі карти: " + told);
                    p.useAir();
                });
                t.ticks(4);
                t.run(() -> { check(p.heard("Колода порожня"), "порожня: " + p.chat); check(cards(p).size() == 26, "зайва карта"); p.sneak(true); p.useAir(); p.sneak(false); });
                t.ticks(4);
                t.run(() -> { check(cards(p).isEmpty() && cards(q).isEmpty(), "не зібрались"); p.useAir(); check(cards(p).size() == 1, "після тасування"); });
            } finally { t.run(q::quit); }
        });

        t.test("карти: стіл — відкрита, сорочкою, перевернути, забрати, стос", f -> {
            t.run(() -> { t.hand("cards:deck"); p.useTop(f, .2, 1, .2); p.useAir(); });
            t.ticks(4);
            t.run(() -> { check(cards(p).isEmpty() && table(t, f).size() == 1, "зі столу: " + table(t, f).size() + " " + p.chat); p.useAir(); });
            t.ticks(4);
            t.run(() -> { p.bukkit().getInventory().setHeldItemSlot(slot(p)); p.sneak(true); p.useTop(f, .8, 1, .8); p.sneak(false); });
            t.ticks(4);
            t.run(() -> {
                check(cards(p).isEmpty(), "карта лишилась у руці");
                Interaction down = table(t, f).stream().filter(b -> face(b).endsWith("card_back")).findFirst().orElse(null);
                check(down != null, "немає карти сорочкою");
                check(Math.abs(down.getX() - f.getX() - .8) < .01 && Math.abs(down.getZ() - f.getZ() - .8) < .01, "не там, де клік");
                p.bukkit().getInventory().setHeldItemSlot(8); p.use(down);
                check(face(down).matches("khutir:display/card_(10|[2-9jqka])[shdc]"), "не перевернулась: " + face(down));
                String code = face(down).substring(20);
                p.attack(down);
                check(!down.isValid() && cards(p).equals(List.of("card:" + code)), "забрали: " + cards(p) + " було " + code);
                // своя карта поверх тієї, що лежить
                p.bukkit().getInventory().setHeldItemSlot(slot(p));
            });
            t.ticks(4);
            t.run(() -> { Interaction low = table(t, f).getFirst(); p.use(low);
                var l = table(t, f); check(l.size() == 2, "стос: " + l.size());
                check(l.stream().anyMatch(b -> b.getY() > low.getY()), "верхня не вище"); });
        });

        t.test("карти: на килимі й плиті, старі зникають, стіл зламали", f -> {
            Block c = f.getRelative(0, 1, 0), s = f.getRelative(2, 1, 0);
            t.run(() -> { c.setType(Material.GREEN_CARPET); s.setType(Material.OAK_SLAB); t.hand("cards:deck"); p.useTop(c, .5, .0625, .5); });
            t.ticks(4);
            t.run(() -> p.useTop(s, .5, .5, .5));
            t.ticks(60);
            t.run(() -> { check(table(t, f).size() == 2, "на столі " + table(t, f).size()); s.setType(Material.AIR); });
            t.ticks(50);
            t.run(() -> { check(table(t, f).size() == 1, "не впала"); check(w.getNearbyEntitiesByType(Item.class, s.getLocation(), 4).size() == 1, "немає предмета"); p.sneak(true); p.useAir(); p.sneak(false); });
            t.ticks(4);
            t.run(() -> { check(table(t, f).isEmpty() && w.getNearbyEntitiesByType(Item.class, s.getLocation(), 6).isEmpty(), "тасування не зібрало");
                check(w.getNearbyEntitiesByType(ItemDisplay.class, s.getLocation(), 6).isEmpty(), "моделі лишились");
                t.denyInteract = true; try { p.useTop(c, .5, .0625, .5); } finally { t.denyInteract = false; }
                check(table(t, f).isEmpty(), "ігнорує захист"); });
        });

        t.test("карти: з незавантаженого чанка й після reload", f -> {
            t.run(() -> { t.hand("cards:deck"); p.useTop(f, .5, 1, .5); });
            t.ticks(4);
            t.run(() -> { p.useAir(); p.bukkit().setOp(true); });
            t.ticks(4);
            t.run(() -> { ItemStack stash = null; for (ItemStack i : p.bukkit().getInventory().getContents()) if (i != null && CustomItems.id(i).startsWith("card:")) stash = i.clone();
                Block ch = f.getRelative(2, 1, 0); ch.setType(Material.CHEST); ((Chest) ch.getState(false)).getInventory().setItem(0, stash);
                p.sneak(true); p.useAir(); p.sneak(false); p.bukkit().performCommand("khutir reload");
                // карта зі скрині лишилась зі старої роздачі
                p.bukkit().getInventory().setItem(5, stash); p.bukkit().getInventory().setHeldItemSlot(5); });
            t.ticks(4);
            t.run(() -> { p.useTop(f, .3, 1, .3); check(table(t, f).isEmpty() && cards(p).isEmpty(), "стара карта грає"); check(p.heard("старої роздачі"), "без пояснення: " + p.chat); p.bukkit().getInventory().setHeldItemSlot(0); });
        });

        t.test("карти: рамка — лицем, сорочкою, перевернути, забрати, тасувати", f -> {
            ItemFrame[] r = new ItemFrame[3];
            t.run(() -> { for (int i = 0; i < 3; i++) r[i] = w.spawn(f.getLocation().add(i - .5, 1, .5), ItemFrame.class, x -> x.setFacingDirection(BlockFace.UP, true));
                p.bukkit().setRotation(-90, 60); // дивиться на схід
                t.hand("cards:deck"); p.use(r[0]); });
            t.ticks(4);
            t.run(() -> { check(CustomItems.is(t.inHand(), "cards:deck"), "колода потрапила в рамку");
                check(frame(r[0]).startsWith("khutir:card/"), "з колоди: " + frame(r[0]));
                check(r[0].getRotation() == Rotation.CLOCKWISE, "поворот " + r[0].getRotation()); p.useAir(); });
            t.ticks(4);
            t.run(() -> { p.bukkit().getInventory().setHeldItemSlot(slot(p)); p.sneak(true); p.use(r[1]); p.sneak(false); });
            t.ticks(4);
            t.run(() -> { ItemStack in = r[1].getItem();
                check(cards(p).isEmpty() && frame(r[1]).equals("khutir:display/card_frame_back"), "сорочкою: " + frame(r[1]));
                check(!in.getItemMeta().hasCustomName() && in.getItemMeta().getPersistentDataContainer().isEmpty(), "сорочка видає карту");
                p.bukkit().getInventory().setHeldItemSlot(8); p.use(r[1]); });
            t.ticks(4);
            String[] code = new String[1];
            t.run(() -> { code[0] = CustomItems.id(r[1].getItem()); check(code[0] != null && code[0].startsWith("card:"), "не перевернулась: " + frame(r[1])); p.use(r[1]); });
            t.ticks(4);
            t.run(() -> { check(frame(r[1]).endsWith("card_frame_back"), "назад не перевернулась"); p.attack(r[1]);
                check(cards(p).equals(List.of(code[0])) && r[1].isValid() && r[1].getItem().isEmpty(), "ЛКМ: " + cards(p));
                p.bukkit().getInventory().setHeldItemSlot(slot(p)); p.sneak(true); p.use(r[1]); p.sneak(false); });
            t.ticks(4);
            // стріла вибиває карту сорочкою — падає справжня
            t.run(() -> { check(cards(p).isEmpty(), "не поклалась удруге"); w.spawn(r[1].getLocation().add(0, 1.2, 0), Arrow.class, a -> a.setVelocity(new org.bukkit.util.Vector(0, -1.5, 0))); });
            t.ticks(20);
            t.run(() -> { check(r[1].getItem().isEmpty(), "стріла не вибила"); check(w.getNearbyEntitiesByType(Item.class, f.getLocation(), 5).stream().anyMatch(i -> CustomItems.is(i.getItemStack(), code[0])), "випала не карта");
                w.getNearbyEntitiesByType(Item.class, f.getLocation(), 5).forEach(Entity::remove);
                p.bukkit().getInventory().clear(1); p.bukkit().getInventory().setHeldItemSlot(0); p.sneak(true); p.use(r[0]); p.sneak(false); });
            t.ticks(4);
            t.run(() -> { check(r[0].getItem().isEmpty() && p.heard("перетасовано"), "тасування кліком по рамці: " + frame(r[0]) + p.chat); p.useAir(); });
            t.ticks(4);
            // опору рамки зламали
            t.run(() -> { p.bukkit().getInventory().setHeldItemSlot(slot(p)); code[0] = cards(p).getFirst(); p.sneak(true); p.use(r[2]); p.sneak(false); f.getRelative(1, 0, 0).setType(Material.AIR); });
            t.ticks(220);
            t.run(() -> { check(!r[2].isValid(), "рамка висить"); check(cards(p).contains(code[0]) || w.getNearbyEntitiesByType(Item.class, f.getLocation(), 8).stream().anyMatch(i -> CustomItems.is(i.getItemStack(), code[0])), "карта зникла з рамкою"); });
        });

        t.test("карти: звичайні рамки не зачеплені, Shift по карті на столі тасує", f -> {
            ItemFrame r = t.sync(() -> w.spawn(f.getLocation().add(.5, 1, .5), ItemFrame.class, x -> x.setFacingDirection(BlockFace.UP, true)));
            t.run(() -> { t.hand(ItemStack.of(Material.DIAMOND)); p.use(r); });
            t.ticks(4);
            t.run(() -> { check(r.getItem().getType() == Material.DIAMOND, "алмаз не поклався"); p.use(r); check(r.getRotation() != Rotation.NONE, "не крутиться"); p.attack(r); check(r.getItem().isEmpty(), "не знявся");
                t.hand("cards:deck"); p.useTop(f.getRelative(1, 0, 0), .5, 1, .5); });
            t.ticks(4);
            t.run(() -> { check(table(t, f).size() == 1, "на стіл"); p.sneak(true); p.use(table(t, f).getFirst()); p.sneak(false); check(table(t, f).isEmpty(), "не зібралась"); });
        });

        // ── старіші модулі ──

        t.test("усі рецепти плагіна справді крафтяться", f -> t.run(() -> {
            int n = 0;
            List<String> bad = new ArrayList<>();
            for (var it = Bukkit.recipeIterator(); it.hasNext(); ) {
                Recipe r = it.next();
                if (!(r instanceof Keyed k) || !k.getKey().getNamespace().equals("khutir")) continue;
                ItemStack[] g = new ItemStack[9]; Arrays.fill(g, ItemStack.empty());
                if (r instanceof ShapedRecipe sr) {
                    String[] sh = sr.getShape();
                    for (int y = 0; y < sh.length; y++) for (int x = 0; x < sh[y].length(); x++) {
                        RecipeChoice c = sr.getChoiceMap().get(sh[y].charAt(x));
                        if (c != null) g[y * 3 + x] = pick(c);
                    }
                } else if (r instanceof ShapelessRecipe sl) {
                    int i = 0; for (RecipeChoice c : sl.getChoiceList()) g[i++] = pick(c);
                } else continue;
                n++;
                ItemStack out = Bukkit.craftItem(g, w, p.bukkit());
                if (out.isEmpty() || !Objects.equals(CustomItems.id(out), CustomItems.id(r.getResult()))) bad.add(k.getKey().getKey() + " -> " + out);
            }
            System.out.println("рецептів перевірено: " + n);
            check(n > 10, "замало рецептів: " + n);
            check(bad.isEmpty(), bad.toString());
        }));

        t.test("книга рецептів: усе видно, клік по рецепту розкладає його", f -> { t.ticks(5); book(t, p, f); });
        t.test("книга рецептів: новий гравець бачить те саме", f -> {
            FakePlayer[] q = new FakePlayer[1];
            t.run(() -> q[0] = new FakePlayer("Novyi" + System.nanoTime() % 100000, f.getLocation().add(.5, 1, 2.5)));
            t.ticks(25);
            try { book(t, q[0], f); } finally { t.run(q[0]::quit); }
        });
        t.test("книга рецептів: після /khutir reload не ламається", f -> {
            t.run(() -> { p.bukkit().setOp(true); p.bukkit().performCommand("khutir reload"); });
            t.ticks(10);
            book(t, p, f);
        });

        t.test("віз: речі не губляться й не двояться, смерть коня", f -> {
            Horse h = t.sync(() -> w.spawn(f.getLocation().add(.5, 1, .5), Horse.class, x -> { x.setAdult(); x.setTamed(true); x.setOwner(p.bukkit()); x.setAI(false); x.getInventory().setSaddle(ItemStack.of(Material.SADDLE)); }));
            String cart = CustomItems.ids().stream().filter(i -> i.contains("cart")).findFirst().orElseThrow();
            t.run(() -> { t.hand(cart); p.use(h); check(ua.khutir.horse.HorseData.hasCart(h), "віз не причепився: " + p.chat); });
            t.ticks(15);
            t.run(() -> {
                Interaction hit = null;
                for (Entity e : h.getNearbyEntities(6, 4, 6)) if (e instanceof Interaction i && ua.khutir.horse.HorseVisuals.cartOwner(i) != null) hit = i;
                check(hit != null, "немає хітбокса воза");
                p.bukkit().teleport(hit.getLocation().add(1.5, 0, 0)); p.use(hit);
                Inventory top = p.bukkit().getOpenInventory().getTopInventory(); check(top.getSize() == 54, "віз не відкрився");
                p.bukkit().getInventory().setItem(9, ItemStack.of(Material.DIAMOND, 40));
                p.click(54, true);
                check(t.count(Material.DIAMOND) == 0 && top.contains(Material.DIAMOND, 40), "shift-клік у віз");
                p.bukkit().closeInventory(); p.use(hit);
                check(p.bukkit().getOpenInventory().getTopInventory().contains(Material.DIAMOND, 40), "не збереглось");
                // кінь гине, поки віз відкритий
                h.setHealth(0);
            });
            t.ticks(30);
            t.run(() -> { int d = t.count(Material.DIAMOND), carts = t.count(cart);
                for (Item i : w.getNearbyEntitiesByType(Item.class, h.getLocation(), 12)) { if (i.getItemStack().getType() == Material.DIAMOND) d += i.getItemStack().getAmount(); if (CustomItems.is(i.getItemStack(), cart)) carts += i.getItemStack().getAmount(); }
                check(d == 40, "діамантів стало " + d); check(carts == 1, "возів " + carts);
                check(w.getNearbyEntitiesByType(ItemDisplay.class, h.getLocation(), 12).isEmpty(), "модель воза лишилась"); });
        });

        t.test("ліхтар на сідлі: кріплення, хитається на бігу, заспокоюється", f -> {
            Horse h = t.sync(() -> w.spawn(f.getLocation().add(.5, 1, .5), Horse.class, x -> { x.setAdult(); x.setTamed(true); x.setOwner(p.bukkit()); x.setAI(false); x.setRotation(0, 0); x.getInventory().setSaddle(ItemStack.of(Material.SADDLE)); }));
            t.run(() -> { t.hand(ItemStack.of(Material.WAXED_COPPER_LANTERN)); p.use(h); });
            t.ticks(20);
            ItemDisplay[] l = new ItemDisplay[1];
            t.run(() -> { var ds = h.getWorld().getNearbyEntitiesByType(ItemDisplay.class, h.getLocation(), 4);
                check(ds.stream().filter(d -> ITest.model(d).endsWith("/lantern_bracket")).count() == 1, "немає кріплення");
                l[0] = ds.stream().filter(d -> ITest.model(d).endsWith("/horse_copper_lantern")).findFirst().orElseThrow(() -> new AssertionError("немає ліхтаря"));
                check(ds.size() == 2, "зайві моделі: " + ds.size()); check(l[0].getLocation().getX() < h.getLocation().getX() - .5, "не з правого боку"); });
            // біг: 0.45 бл./тік на південь, нерівними кроками, як від клієнта
            float[] m = {9, -9, 0, 0};
            for (int i = 0; i < 60; i++) { int k = i; t.run(() -> { if (k < 12) h.teleport(h.getLocation().add(0, 0, k % 3 == 0 ? .9 : k % 3 == 1 ? 0 : .45)); else h.teleport(h.getLocation().add(0, 0, .45));
                var e = l[0].getTransformation().getLeftRotation().getEulerAnglesXYZ(new org.joml.Vector3f()); m[0] = Math.min(m[0], e.x); m[1] = Math.max(m[1], e.x); m[2] = Math.max(m[2], Math.abs(e.z)); }); t.ticks(1); }
            t.run(() -> { System.out.println("ліхтар: " + Arrays.toString(m)); check(m[1] - m[0] > .15 && m[1] < .61 && m[0] > -.61, "розмах " + Arrays.toString(m));
                check(l[0].isValid() && Math.abs(l[0].getLocation().distance(h.getLocation()) - 1.51) < .6, "відстав від коня"); });
            t.ticks(130);
            t.run(() -> { var e = l[0].getTransformation().getLeftRotation().getEulerAnglesXYZ(new org.joml.Vector3f()); check(Math.abs(e.x) + Math.abs(e.z) < .001, "не заспокоївся " + e); h.remove(); });
            t.ticks(5);
            t.run(() -> check(!l[0].isValid() && w.getNearbyEntitiesByType(ItemDisplay.class, h.getLocation(), 6).isEmpty(), "модель лишилась"));
        });

        t.test("шалкер на коні: стоїть на крупі з ременями; віз сповільнює на 20%", f -> {
            Horse h = t.sync(() -> w.spawn(f.getLocation().add(.5, 1, .5), Horse.class, x -> { x.setAdult(); x.setTamed(true); x.setOwner(p.bukkit()); x.setAI(false); x.setRotation(0, 0); x.getInventory().setSaddle(ItemStack.of(Material.SADDLE)); }));
            t.run(() -> { t.hand(ItemStack.of(Material.PINK_SHULKER_BOX)); p.use(h); });
            t.ticks(20);
            t.run(() -> { var ds = w.getNearbyEntitiesByType(ItemDisplay.class, h.getLocation(), 4); check(ds.size() == 2, "моделей " + ds.size());
                for (ItemDisplay d : ds) check(Math.abs(d.getLocation().getY() - h.getLocation().getY() - 1.74) < .02 && d.getLocation().getZ() < h.getLocation().getZ() - .5, "не на крупі");
                check(ds.stream().anyMatch(d -> d.getItemStack().getType() == Material.PINK_SHULKER_BOX), "немає шалкера"); h.remove(); });
            Horse c = t.sync(() -> w.spawn(f.getLocation().add(.5, 1, .5), Horse.class, x -> { x.setAdult(); x.setTamed(true); x.setOwner(p.bukkit()); x.setAI(false); x.getInventory().setSaddle(ItemStack.of(Material.SADDLE)); ua.khutir.horse.HorseData.setTrait(x, ua.khutir.horse.Trait.BRAVE); }));
            t.run(() -> { var a = c.getAttribute(org.bukkit.attribute.Attribute.MOVEMENT_SPEED); double before = a.getValue(); t.hand(CustomItems.ids().stream().filter(i -> i.contains("cart")).findFirst().orElseThrow()); p.use(c);
                check(Math.abs(a.getValue() / before - .8) < .001, "швидкість ×" + a.getValue() / before); });
        });

        t.test("сумки: речі не губляться", f -> {
            Horse h = t.sync(() -> w.spawn(f.getLocation().add(.5, 1, .5), Horse.class, x -> { x.setAdult(); x.setTamed(true); x.setOwner(p.bukkit()); x.setAI(false); x.getInventory().setSaddle(ItemStack.of(Material.SADDLE)); }));
            t.run(() -> { t.hand(ItemStack.of(Material.CHEST)); p.use(h); check(ua.khutir.horse.HorseData.bagCount(h) == 1, "сумка: " + p.chat); });
            t.ticks(5);
            t.run(() -> { t.hand(ItemStack.empty()); p.sneak(true); p.use(h); p.sneak(false); });
            t.ticks(3);
            t.run(() -> {
                Inventory top = p.bukkit().getOpenInventory().getTopInventory(); check(top.getHolder(false) instanceof ua.khutir.horse.HorseMenu, "меню коня: " + top.getHolder(false));
                p.bukkit().getInventory().setItem(9, ItemStack.of(Material.DIAMOND, 7)); p.click(top.getSize(), true);
                p.bukkit().closeInventory(); check(t.count(Material.DIAMOND) == 0, "не поклалось");
                h.setHealth(0); });
            t.ticks(30);
            t.run(() -> { int d = 0; for (Item i : w.getNearbyEntitiesByType(Item.class, h.getLocation(), 12)) if (i.getItemStack().getType() == Material.DIAMOND) d += i.getItemStack().getAmount(); check(d == 7, "діамантів " + d); });
        });

        t.test("пастка: 15 предметів — і зламана, улов лишається, знос не обнуляється", f -> {
            Block b = f.getRelative(0, 1, 0); int[] n = {0}; Object old = plugin().getConfig().get("fishing.trap-catch-chance");
            Runnable tick = () -> { try { var fm = plugin().modules().active(ua.khutir.fishing.FishingModule.class); var m = fm.getClass().getDeclaredMethod("trapTick"); m.setAccessible(true); m.invoke(fm); } catch (ReflectiveOperationException e) { throw new RuntimeException(e); } };
            java.util.function.IntSupplier count = () -> { int c = 0; for (ItemStack i : ((Barrel) b.getState(false)).getInventory()) if (i != null) c += i.getAmount(); return c; };
            java.util.function.Supplier<String> look = () -> ITest.model(w.getNearbyEntitiesByType(ItemDisplay.class, b.getLocation().add(.5, .5, .5), .6).iterator().next());
            java.util.function.Supplier<List<ItemStack>> drops = () -> w.getNearbyEntitiesByType(Item.class, b.getLocation(), 5).stream().map(Item::getItemStack).toList();
            try {
                t.run(() -> { plugin().getConfig().set("fishing.trap-catch-chance", 1.0); t.hand("fishing:trap"); p.useOn(f, BlockFace.UP); check(b.getType() == Material.BARREL, "не поставилась");
                    b.getRelative(1, 0, 0).setType(Material.WATER, false); b.getRelative(-1, 0, 0).setType(Material.WATER, false);
                    for (int i = 0; i < 6; i++) tick.run(); check(count.getAsInt() == 6 && look.get().endsWith("/fish_trap"), "після 6: " + count.getAsInt() + " " + look.get());
                    p.bukkit().setGameMode(GameMode.SURVIVAL); p.bukkit().breakBlock(b); });
                t.ticks(2);
                t.run(() -> { ItemStack used = drops.get().stream().filter(i -> CustomItems.is(i, "fishing:trap")).findFirst().orElse(null); check(used != null, "випала не пастка");
                    w.getNearbyEntitiesByType(Item.class, b.getLocation(), 6).forEach(Entity::remove); p.bukkit().getInventory().clear(); t.hand(used); p.useOn(f, BlockFace.UP);
                    for (int i = 0; i < 40; i++) tick.run();
                    check(count.getAsInt() == 9, "знос обнулився або ловить далі: " + count.getAsInt()); check(look.get().endsWith("fish_trap_broken"), "вигляд " + look.get());
                    check(drops.get().isEmpty(), "улов випав"); p.bukkit().breakBlock(b); check(b.getType() == Material.BARREL && count.getAsInt() == 9 && p.heard("Спершу забери"), "ламається з уловом"); });
                // стан переживає вивантаження чанка
                t.run(() -> { f.getChunk().removePluginChunkTicket(t); p.bukkit().setGravity(false); p.bukkit().teleport(w.getSpawnLocation().add(-500, 60, 0)); });
                for (int i = 0; i < 40 && t.sync(() -> w.isChunkLoaded(f.getX() >> 4, f.getZ() >> 4)); i++) t.ticks(50); check(!t.sync(() -> w.isChunkLoaded(f.getX() >> 4, f.getZ() >> 4)), "чанк не вивантажився");
                t.run(() -> { p.bukkit().setGravity(true); p.bukkit().teleport(f.getLocation().add(.5, 1, 2.5)); }); t.ticks(60);
                t.run(() -> { tick.run(); check(count.getAsInt() == 9 && look.get().endsWith("fish_trap_broken"), "після чанка: " + count.getAsInt() + " " + look.get());
                    ((Barrel) b.getState(false)).getInventory().clear(); p.bukkit().breakBlock(b); check(b.getType() != Material.BARREL, "порожня не ламається"); });
                t.ticks(2);
                t.run(() -> { check(drops.get().stream().noneMatch(i -> i.getType() == Material.BARREL) && drops.get().stream().anyMatch(i -> i.getType() == Material.STICK), "випало: " + drops.get());
                    check(w.getNearbyEntitiesByType(ItemDisplay.class, b.getLocation(), 2).isEmpty(), "модель лишилась"); });
            } finally { t.run(() -> plugin().getConfig().set("fishing.trap-catch-chance", old)); }
        });

        t.test("зомбі кличуть підмогу", f -> t.run(() -> {
            p.bukkit().setGameMode(GameMode.SURVIVAL);
            Zombie a = w.spawn(f.getLocation().add(1.5, 1, 1.5), Zombie.class), b = w.spawn(f.getLocation().add(-5, 1, -5), Zombie.class);
            a.setTarget(null); b.setTarget(null); p.attack(a);
            check(p.bukkit().equals(b.getTarget()), "сусід не йде: " + b.getTarget());
            a.remove(); b.remove();
        }));

        t.test("карта скарбу: друг відкриває скриню", f -> {
            t.run(() -> { Block c = f.getRelative(0, 1, 0); c.setType(Material.CHEST); ((Chest) c.getState(false)).getInventory().addItem(ItemStack.of(Material.DIAMOND, 3));
                t.hand(ItemStack.of(Material.MAP)); p.sneak(true); p.useOn(c, BlockFace.UP); p.sneak(false);
                check(t.count(Material.FILLED_MAP) == 1, "карти немає: " + p.chat); });
            FakePlayer[] q = new FakePlayer[1];
            t.run(() -> q[0] = new FakePlayer("Druh", f.getLocation().add(.5, 1, 2.5)));
            t.ticks(25);
            t.run(() -> { q[0].bukkit().getInventory().clear(); q[0].useOn(f.getRelative(0, 1, 0), BlockFace.UP);
                check(p.heard("Druh") && p.heard("знайшов скарб"), "не оголошено: " + p.chat);
                check(q[0].bukkit().getOpenInventory().getTopInventory().contains(Material.DIAMOND, 3), "вміст зник"); q[0].quit(); });
        });

        t.test("орда: хвиля приходить, вранці кінець", f -> {
            World ow = Bukkit.getWorlds().getFirst();
            t.run(() -> { ow.setDifficulty(Difficulty.NORMAL); p.bukkit().setGameMode(GameMode.SURVIVAL); p.bukkit().setInvulnerable(true);
                Location l = ow.getHighestBlockAt(ow.getSpawnLocation()).getLocation().add(.5, 1, .5); p.bukkit().teleport(l); });
            t.ticks(100);
            t.run(() -> { p.chat.clear(); ow.setFullTime(24000L * 6 + 14000); });
            t.ticks(230);
            t.run(() -> { check(p.heard("рд"), "не оголошено: " + p.chat);
                var k = new NamespacedKey("khutir", "horde");
                long n = ow.getEntitiesByClass(Monster.class).stream().filter(m -> m.getPersistentDataContainer().getKeys().stream().anyMatch(x -> x.getKey().contains("horde"))).count();
                System.out.println("мобів орди: " + n); check(n > 0, "хвилі немає");
                p.chat.clear(); ow.setFullTime(24000L * 7 + 1000); });
            t.ticks(230);
            t.run(() -> check(!p.chat.isEmpty(), "кінець орди не оголошено"));
        });

        t.test("кривавий місяць", f -> {
            World ow = Bukkit.getWorlds().getFirst();
            t.run(() -> { plugin().getConfig().set("blood-moon.chance", 1.0); p.bukkit().teleport(ow.getHighestBlockAt(ow.getSpawnLocation()).getLocation().add(.5, 1, .5)); p.chat.clear(); ow.setFullTime(24000L * 8 + 14000); });
            t.ticks(600);
            t.run(() -> { check(p.heard("кривавий місяць"), "не почався: " + p.chat); ow.setFullTime(24000L * 9 + 1000); });
            t.ticks(230);
            t.run(() -> { check(p.heard("зайшов"), "не скінчився"); p.bukkit().setInvulnerable(false); });
        });
    }

    private static List<String> cards(FakePlayer p) {
        List<String> l = new ArrayList<>();
        for (ItemStack i : p.bukkit().getInventory().getContents()) { String id = CustomItems.id(i); if (id != null && id.startsWith("card:")) l.add(id); }
        return l;
    }
    private static int slot(FakePlayer p) {
        for (int i = 0; i < 9; i++) { String id = CustomItems.id(p.bukkit().getInventory().getItem(i)); if (id != null && id.startsWith("card:")) return i; }
        throw new AssertionError("немає карти в руках");
    }
    private static List<Interaction> table(ITest t, Block f) {
        List<Interaction> l = new ArrayList<>();
        for (Entity e : t.world().getNearbyEntities(f.getLocation(), 6, 6, 6)) if ("card".equals(Furniture.kind(e))) l.add((Interaction) e);
        return l;
    }
    private static String frame(ItemFrame f) { return f.getItem().isEmpty() ? "порожня" : f.getItem().getItemMeta().getItemModel().toString(); }
    private static String face(Interaction b) { return ITest.model((ItemDisplay) Furniture.part(b, "card")); }

    /** Кожен рецепт плагіна є в книзі окремою кнопкою, а клік по ньому дає на верстаку саме цей предмет. */
    private static void book(ITest t, FakePlayer p, Block floor) throws Exception {
        Player b = p.bukkit();
        Block table = floor.getRelative(0, 1, 0);
        List<String> bad = new ArrayList<>();
        List<CraftingRecipe> all = new ArrayList<>();
        t.run(() -> { table.setType(Material.CRAFTING_TABLE);
            Bukkit.recipeIterator().forEachRemaining(r -> { if (r instanceof CraftingRecipe k && k.getKey().getNamespace().equals("khutir")) all.add(k); }); });
        int n = all.size();
        for (CraftingRecipe r : all) { t.ticks(8); t.run(() -> {
            String id = CustomItems.id(r.getResult()), key = r.getKey().getKey();
            var hit = p.book.values().stream().filter(e -> e.display() instanceof net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay
                    || e.display() instanceof net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay)
                    .filter(e -> { ItemStack o = p.result(e); return o != null && (id != null ? id.equals(CustomItems.id(o)) : o.isSimilar(r.getResult())); }).toList();
            if (hit.size() != 1) { bad.add(key + ": у книзі " + hit.size() + " разів"); return; }
            if (hit.getFirst().group().isPresent()) bad.add(key + ": схований у групі");
            b.closeInventory(); b.getInventory().clear();
            Collection<RecipeChoice> need = new ArrayList<>();
            if (r instanceof ShapedRecipe s) { for (String row : s.getShape()) for (char c : row.toCharArray()) if (s.getChoiceMap().get(c) != null) need.add(s.getChoiceMap().get(c)); }
            else need.addAll(((ShapelessRecipe) r).getChoiceList());
            for (RecipeChoice c : need) b.getInventory().addItem(pick(c));
            p.useOn(table, BlockFace.UP);
            p.clickBook(hit.getFirst().id().index());
            ItemStack out = b.getOpenInventory().getTopInventory() instanceof CraftingInventory ci ? ci.getResult() : null;
            if (out == null || !Objects.equals(id, CustomItems.id(out))) bad.add(key + ": клік дав " + out);
        }); }
        t.run(() -> { b.closeInventory(); b.getInventory().clear(); table.setType(Material.AIR); });
        System.out.println("рецептів у книзі: " + n);
        check(n > 10 && bad.isEmpty(), n + " рецептів, проблеми: " + bad);
    }

    private static ItemStack pick(RecipeChoice c) {
        return c instanceof RecipeChoice.ExactChoice e ? e.getChoices().getFirst().clone() : ItemStack.of(((RecipeChoice.MaterialChoice) c).getChoices().getFirst());
    }
}
