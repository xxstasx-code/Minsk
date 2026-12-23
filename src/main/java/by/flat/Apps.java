package by.flat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Все приложения, работы и покупки. Считает только сервер. */
public class Apps {
    record Place(String name, double lat, double lon) {}
    // Координаты приблизительные
    static final Place[] PLACES = {
            new Place("Октябрьская площадь", 53.9023, 27.5615),
            new Place("Площадь Независимости", 53.8944, 27.5476),
            new Place("Площадь Победы", 53.9086, 27.5750),
            new Place("Ж/д вокзал", 53.8907, 27.5510),
            new Place("Троицкое предместье", 53.9086, 27.5560),
            new Place("Комаровский рынок", 53.9176, 27.5812),
            new Place("Национальная библиотека", 53.9314, 27.6461)};

    static final String[] FLATS = {"Шабаны", "Уручье", "Проспект Независимости"};
    static final int[] PRICES = {15000, 25000, 40000};
    static final String[] PARTS = {"Булка", "Котлета", "Сыр", "Салат", "Соус"};

    static final Map<String, Integer> SHOP = new LinkedHashMap<>();
    static final Map<String, String> NAMES = new HashMap<>();
    static void sell(String id, String name, int price) { SHOP.put(id, price); NAMES.put(id, name); }
    static {
        sell("bigmac", "Биг Мак", 14); sell("fries", "Картошка фри", 6); sell("nuggets", "Наггетсы", 9);
        sell("cola", "Кола", 4); sell("coffee", "Кофе", 5); sell("bread_by", "Хлеб", 2);
        sell("syrok", "Сырок", 2); sell("water", "Вода", 2); sell("kvas", "Квас", 3);
        sell("milk_by", "Молоко", 3); sell("energy", "Энергетик", 5);
        sell("coffee_beans", "Кофейные зёрна", 3); sell("dough_pelmeni", "Заготовки пельменей", 7);
        sell("minecraft:potato", "Картофель", 1); sell("minecraft:egg", "Яйцо", 1);
    }

    static void menu(ServerPlayer p, String title, List<String> lines, List<String[]> buttons) {
        CompoundTag t = new CompoundTag();
        t.putString("type", "menu");
        t.putString("title", title);
        long time = (p.level().getDayTime() + 6000) % 24000;
        t.putString("time", String.format("%02d:%02d", time / 1000, time % 1000 * 60 / 1000));
        t.putLong("day", p.level().getDayTime() / 24000 + 1);
        ListTag l = new ListTag();
        for (String s : lines) l.add(StringTag.valueOf(s));
        t.put("lines", l);
        ListTag b = new ListTag();
        for (String[] s : buttons) {
            CompoundTag o = new CompoundTag();
            o.putString("l", s[0]);
            o.putString("a", s[1]);
            b.add(o);
        }
        t.put("buttons", b);
        PacketDistributor.sendToPlayer(p, new MinskFlat.ToClient(t));
    }

    static List<String[]> buttons(String... pairs) {
        List<String[]> r = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) r.add(new String[]{pairs[i], pairs[i + 1]});
        return r;
    }

    static int money(CompoundTag d) { return d.getInt("money"); }

    static boolean pay(ServerPlayer p, int sum) {
        CompoundTag d = Game.data(p);
        if (money(d) < sum) { Game.say(p, "§cНе хватает денег."); return false; }
        d.putInt("money", money(d) - sum);
        return true;
    }

    static void open(ServerPlayer p, String app) {
        CompoundTag d = Game.data(p);
        if (Law.busy(d)) { Game.say(p, "§cЗдесь телефоном пользоваться нельзя."); return; }
        String wallet = "Наличные: " + money(d) + " руб.";
        List<String> lines = new ArrayList<>(List.of(wallet));
        List<String[]> b = new ArrayList<>();
        switch (app) {
            case "phone" -> {
                long t = (p.level().getDayTime() + 6000) % 24000;
                lines.add(String.format("Время %02d:%02d, день %d", t / 1000, t % 1000 * 60 / 1000, p.level().getDayTime() / 24000 + 1));
                b = buttons("Банк", "app:bank", "Доставка еды", "app:food", "Работа бай", "app:work",
                        "Навигатор", "app:nav", "Такси", "app:taxi", "Квитанции ЖКХ", "app:bills", "Казино", "app:casino");
                menu(p, "Телефон", lines, b);
                return;
            }
            case "bank" -> {
                lines.add("Накопительный счёт: " + (long) d.getDouble("deposit") + " (+9% в день)");
                lines.add("Долг по кредиту: " + (long) Math.ceil(d.getDouble("debt")) + " (+15,3% в день)");
                b = buttons("Вложить 100", "dep:100", "Вложить всё", "dep:all", "Снять всё", "withdraw",
                        "Кредит 1000", "loan:1000", "Кредит 5000", "loan:5000", "Погасить долг", "repay");
            }
            case "food" -> {
                for (var item : SHOP.entrySet())
                    b.add(new String[]{NAMES.get(item.getKey()) + " — " + item.getValue() + " руб.", "buy:" + item.getKey()});
            }
            case "work" -> {
                lines.add("Усталость: " + d.getInt("fatigue") + "/100");
                b = buttons("Курьер", "job:courier", "Макдональдс", "job:mcd", "Продавец в Евроопте", "job:shop", "Таксист", "job:taxi");
            }
            case "nav", "taxi" -> {
                for (int i = 0; i < PLACES.length; i++) {
                    BlockPos to = pos(d, i);
                    int dist = (int) Math.hypot(to.getX() - p.getX(), to.getZ() - p.getZ());
                    String cost = app.equals("taxi") ? fare(dist) + " руб." : dist + " м";
                    b.add(new String[]{PLACES[i].name() + " — " + cost, app + ":" + i});
                }
                if (app.equals("nav")) {
                    if (d.contains("rx") && !d.getBoolean("owner")) b.add(new String[]{"Съёмная квартира", "nav:home"});
                    b.add(new String[]{"Выключить навигатор", "nav:off"});
                }
            }
            case "bills" -> {
                ListTag bills = d.getList("bills", Tag.TAG_COMPOUND);
                long today = d.getLong("day"), total = 0;
                for (int i = 0; i < bills.size(); i++) {
                    CompoundTag c = bills.getCompound(i);
                    long sum = (long) Math.ceil(c.getDouble("sum")), left = c.getLong("day") + 3 - today;
                    total += sum;
                    if (i < 4) lines.add((c.contains("name") ? c.getString("name") : "ЖКХ") + ": " + sum + " руб., " + (left >= 0 ? "осталось дней: " + left : "ПРОСРОЧЕНО"));
                }
                lines.add("Всего к оплате: " + total);
                if (total > 0) b = buttons("Оплатить всё", "paybills");
            }
            case "stove" -> {
                lines = new ArrayList<>(List.of("Выберите блюдо. Ингредиенты берутся из инвентаря."));
                b = buttons("Драники (3 картофеля)", "cook:draniki", "Омлет (2 яйца)", "cook:omelette",
                        "Пельмени (заготовки)", "cook:pelmeni", "Кофе (зёрна + вода)", "cook:coffee");
            }
            case "agency" -> {
                if (d.getBoolean("owner")) lines.add("Квартира уже ваша.");
                else {
                    lines.add("Нужна вся сумма и никакого активного кредита.");
                    for (int i = 0; i < FLATS.length; i++) b.add(new String[]{FLATS[i] + " — " + PRICES[i], "flat:" + i});
                }
            }
            case "casino" -> {
                lines.add("Выигрыши случайны. В среднем казино забирает больше, чем отдаёт.");
                b = buttons("Слоты — ставка 10", "slot:10", "Слоты — ставка 100", "slot:100",
                        "Чёт — ставка 50", "bet:even", "Нечет — ставка 50", "bet:odd", "Зеро — ставка 10", "bet:zero");
            }
            default -> { return; }
        }
        if (!app.equals("stove") && !app.equals("agency")) b.add(new String[]{"‹ Назад", "app:phone"});
        String title = Map.of("bank", "Банк", "food", "Доставка еды", "work", "Работа бай", "nav", "Навигатор",
                "taxi", "Такси", "bills", "ЖКХ", "stove", "Кухонная плита", "agency", "Агентство недвижимости", "casino", "Казино").get(app);
        menu(p, title, lines, b);
    }

    /** 1 блок = 1 метр: x на восток, z на юг. */
    static BlockPos pos(CompoundTag d, int i) {
        Place a = PLACES[0], b = PLACES[i];
        return new BlockPos(d.getInt("ax") + (int) ((b.lon() - a.lon()) * 65590), 0,
                d.getInt("az") - (int) ((b.lat() - a.lat()) * 111320));
    }

    static int fare(int meters) { return 5 + meters / 200; }

    static void click(ServerPlayer p, String action) {
        CompoundTag d = Game.data(p);
        if (Law.busy(d)) return;
        String[] a = action.split(":", 2);
        String arg = a.length > 1 ? a[1] : "";
        switch (a[0]) {
            case "app" -> open(p, arg);
            case "dep" -> {
                int sum = arg.equals("all") ? money(d) : Math.min(100, money(d));
                d.putInt("money", money(d) - sum);
                d.putDouble("deposit", d.getDouble("deposit") + sum);
                open(p, "bank");
            }
            case "withdraw" -> {
                int sum = (int) Math.min(d.getDouble("deposit"), 1e9);
                d.putInt("money", money(d) + sum);
                d.putDouble("deposit", d.getDouble("deposit") - sum);
                open(p, "bank");
            }
            case "loan" -> {
                int sum = arg.equals("5000") ? 5000 : 1000;
                if (d.getDouble("debt") > 0) Game.say(p, "§cСначала погасите старый кредит.");
                else { d.putDouble("debt", sum); d.putInt("money", money(d) + sum); }
                open(p, "bank");
            }
            case "repay" -> {
                int sum = (int) Math.min(money(d), Math.ceil(d.getDouble("debt")));
                d.putInt("money", money(d) - sum);
                d.putDouble("debt", Math.max(0, d.getDouble("debt") - sum));
                open(p, "bank");
            }
            case "buy" -> {
                if (SHOP.containsKey(arg) && pay(p, SHOP.get(arg))) {
                    Game.later(p, arg, 20);
                    Game.say(p, "§eКурьер будет через 20 секунд.");
                }
                open(p, "food");
            }
            case "paybills" -> {
                ListTag bills = d.getList("bills", Tag.TAG_COMPOUND);
                int total = 0;
                for (int i = 0; i < bills.size(); i++) total += (int) Math.ceil(bills.getCompound(i).getDouble("sum"));
                if (pay(p, total)) d.put("bills", new ListTag());
                open(p, "bills");
            }
            case "nav" -> {
                d.putInt("nav", arg.equals("off") ? 0 : arg.equals("home") ? 100 : index(arg) + 1);
                if (arg.equals("off")) p.displayClientMessage(Component.literal("Навигатор выключен"), true);
                open(p, "phone");
            }
            case "taxi" -> {
                BlockPos to = pos(d, index(arg));
                if (pay(p, fare((int) Math.hypot(to.getX() - p.getX(), to.getZ() - p.getZ())))) {
                    var level = p.serverLevel();
                    level.getChunk(to.getX() >> 4, to.getZ() >> 4);
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, to.getX(), to.getZ());
                    p.teleportTo(to.getX() + 0.5, y + 1, to.getZ() + 0.5);
                    Game.say(p, "§eПриехали: " + PLACES[index(arg)].name());
                }
            }
            case "cook" -> cook(p, arg);
            case "job" -> startJob(p, arg);
            case "mcd" -> burger(p, arg);
            case "sum" -> cashier(p, arg);
            case "flat" -> buyFlat(p, index(arg));
            case "slot" -> slots(p, arg.equals("100") ? 100 : 10);
            case "bet" -> roulette(p, arg);
            default -> {}
        }
    }

    // ---------- Казино ----------
    static void slots(ServerPlayer p, int bet) {
        if (!pay(p, bet)) return;
        String[] icons = {"ВИШНЯ", "БУЛЬБА", "СЫРОК", "КЛЮЧ"};
        var r = p.getRandom();
        int a = r.nextInt(4), b = r.nextInt(4), c = r.nextInt(4);
        int win = a == b && b == c ? bet * 10 : a == b || b == c || a == c ? bet / 2 : 0;
        casinoResult(p, icons[a] + " | " + icons[b] + " | " + icons[c], bet, win);
    }

    static void roulette(ServerPlayer p, String choice) {
        int bet = choice.equals("zero") ? 10 : 50;
        if (!pay(p, bet)) return;
        int n = p.getRandom().nextInt(37);
        boolean hit = switch (choice) {
            case "zero" -> n == 0;
            case "even" -> n != 0 && n % 2 == 0;
            default -> n % 2 == 1;
        };
        casinoResult(p, "Выпало " + n, bet, hit ? bet * (choice.equals("zero") ? 30 : 2) : 0);
    }

    static void casinoResult(ServerPlayer p, String roll, int bet, int win) {
        CompoundTag d = Game.data(p);
        d.putInt("money", money(d) + win);
        open(p, "casino");
        Game.say(p, roll + (win > 0 ? " — вернулось " + win + " руб." : " — проигрыш " + bet + " руб."));
    }

    static int index(String s) {
        for (int i = 0; i < PLACES.length; i++) if (s.equals(String.valueOf(i))) return i;
        return 0;
    }

    static boolean take(Inventory inv, Item item, int n) {
        if (inv.countItem(item) < n) return false;
        for (int i = 0; i < inv.getContainerSize() && n > 0; i++) {
            ItemStack s = inv.getItem(i);
            if (s.is(item)) { int k = Math.min(n, s.getCount()); s.shrink(k); n -= k; }
        }
        return true;
    }

    static void cook(ServerPlayer p, String dish) {
        Inventory inv = p.getInventory();
        boolean ok = switch (dish) {
            case "draniki" -> take(inv, Game.item("minecraft:potato"), 3);
            case "omelette" -> take(inv, Game.item("minecraft:egg"), 2);
            case "pelmeni" -> take(inv, Game.item("dough_pelmeni"), 1);
            case "coffee" -> inv.countItem(Game.item("water")) > 0 && take(inv, Game.item("coffee_beans"), 1)
                    && take(inv, Game.item("water"), 1);
            default -> false;
        };
        if (ok) Game.later(p, dish, 8);
        Game.say(p, ok ? "§eГотовится, 8 секунд." : "§cНе хватает ингредиентов.");
    }

    // ---------- Работы ----------
    static void startJob(ServerPlayer p, String job) {
        CompoundTag d = Game.data(p);
        if (d.getInt("fatigue") >= 90) { Game.say(p, "§cВы слишком устали. Поспите или выпейте кофе."); return; }
        if (d.getInt("courierTime") > 0 || d.getInt("taxiStage") > 0) { Game.say(p, "§cСначала закончите текущий заказ."); return; }
        var r = p.getRandom();
        switch (job) {
            case "taxi" -> {
                City.startTaxi(p);
                menu(p, "Таксист", List.of("Пассажир ждёт. Закройте телефон и езжайте по стрелке."), buttons("‹ Назад", "app:work"));
            }
            case "courier" -> {
                double angle = r.nextDouble() * Math.PI * 2;
                int dist = 80 + r.nextInt(121);
                d.putInt("cx", p.getBlockX() + (int) (Math.cos(angle) * dist));
                d.putInt("cz", p.getBlockZ() + (int) (Math.sin(angle) * dist));
                d.putInt("courierPay", 30 + dist / 4);
                d.putInt("courierTime", dist / 3 + 20);
                menu(p, "Курьер", List.of("Отнесите заказ по стрелке до конца таймера."), buttons());
            }
            case "mcd" -> {
                StringBuilder order = new StringBuilder("0");
                for (int i = 0; i < 4; i++) order.append(1 + r.nextInt(4));
                d.putString("order", order.toString());
                d.putInt("step", 0);
                showBurger(p);
            }
            case "shop" -> {
                int x = 2 + r.nextInt(8), qx = 2 + r.nextInt(4), y = 3 + r.nextInt(12), qy = 1 + r.nextInt(4);
                int answer = x * qx + y * qy;
                d.putInt("answer", answer);
                List<Integer> opts = new ArrayList<>(List.of(answer, answer + 1 + r.nextInt(4), answer - 1 - r.nextInt(3)));
                Collections.rotate(opts, r.nextInt(3));
                List<String[]> b = new ArrayList<>();
                for (int o : opts) b.add(new String[]{o + " руб.", "sum:" + o});
                menu(p, "Касса Евроопта", List.of("Молоко " + x + " руб. × " + qx, "Колбаса " + y + " руб. × " + qy, "Сколько взять с покупателя?"), b);
            }
            default -> {}
        }
    }

    static void earn(ServerPlayer p, int sum, int tired) {
        CompoundTag d = Game.data(p);
        d.putInt("money", money(d) + sum);
        Game.add(d, "fatigue", tired);
        Game.say(p, "§aЗарплата: " + sum + " руб.");
    }

    static void showBurger(ServerPlayer p) {
        CompoundTag d = Game.data(p);
        String order = d.getString("order");
        List<String> names = new ArrayList<>();
        for (char c : order.toCharArray()) names.add(PARTS[c - '0']);
        List<String[]> b = new ArrayList<>();
        for (int i = 0; i < PARTS.length; i++) b.add(new String[]{PARTS[i], "mcd:" + i});
        menu(p, "Макдональдс", List.of("Соберите по порядку:", String.join(", ", names), "Добавлено: " + d.getInt("step") + " из 5"), b);
    }

    static void burger(ServerPlayer p, String part) {
        CompoundTag d = Game.data(p);
        String order = d.getString("order");
        int step = d.getInt("step");
        if (step >= order.length()) return;
        if (!part.equals(order.substring(step, step + 1))) {
            d.putString("order", "");
            Game.add(d, "fatigue", 5);
            menu(p, "Макдональдс", List.of("Заказ испорчен!"), buttons("Ещё раз", "job:mcd", "‹ Назад", "app:work"));
            return;
        }
        d.putInt("step", step + 1);
        if (step + 1 < order.length()) { showBurger(p); return; }
        d.putString("order", "");
        earn(p, 40, 8);
        menu(p, "Макдональдс", List.of("Заказ готов!"), buttons("Следующий", "job:mcd", "‹ Назад", "app:work"));
    }

    static void cashier(ServerPlayer p, String value) {
        CompoundTag d = Game.data(p);
        if (!d.contains("answer")) return;
        boolean right = value.equals(String.valueOf(d.getInt("answer")));
        d.remove("answer");
        if (right) earn(p, 25, 5);
        else Game.add(d, "fatigue", 5);
        menu(p, "Касса Евроопта", List.of(right ? "Верно!" : "Ошибка в кассе, без оплаты."), buttons("Следующий", "job:shop", "‹ Назад", "app:work"));
    }

    static String arrow(ServerPlayer p, int x, int z) {
        double dx = x - p.getX(), dz = z - p.getZ();
        double angle = Math.toDegrees(Math.atan2(-dx, dz)) - p.getYRot();
        int i = Math.floorMod((int) Math.round(angle / 45), 8);
        return new String[]{"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"}[i] + " " + (int) Math.hypot(dx, dz) + " м";
    }

    /** Раз в секунду: таймер курьера и стрелка навигатора. */
    static void courierTick(ServerPlayer p) {
        CompoundTag d = Game.data(p);
        int time = d.getInt("courierTime");
        if (time > 0) {
            int x = d.getInt("cx"), z = d.getInt("cz");
            if (Math.hypot(x - p.getX(), z - p.getZ()) < 6) {
                d.putInt("courierTime", 0);
                earn(p, d.getInt("courierPay"), 10);
                return;
            }
            d.putInt("courierTime", time - 1);
            if (time == 1) Game.say(p, "§cЗаказ остыл, клиент отказался.");
            p.displayClientMessage(Component.literal("Доставка " + arrow(p, x, z) + " | " + time + " с"), true);
        } else if (d.getInt("taxiStage") > 0) {
            return;
        } else if (d.getInt("nav") == 100) {
            p.displayClientMessage(Component.literal("Домой " + arrow(p, d.getInt("rx"), d.getInt("rz"))), true);
        } else if (d.getInt("nav") > 0) {
            int i = d.getInt("nav") - 1;
            BlockPos to = pos(d, i);
            p.displayClientMessage(Component.literal(PLACES[i].name() + " " + arrow(p, to.getX(), to.getZ())), true);
        }
    }

    // ---------- Квартира ----------
    static void buyFlat(ServerPlayer p, int i) {
        CompoundTag d = Game.data(p);
        if (d.getBoolean("owner") || i >= FLATS.length) return;
        if (d.getDouble("debt") > 0) { Game.say(p, "§cОтказ: у вас активный кредит."); return; }
        if (!pay(p, PRICES[i])) return;
        d.putBoolean("owner", true);
        d.putInt("credits", 6);
        if (build(p) == null) Game.say(p, "§7Рядом нет места для постройки, но ключи ваши.");
        Game.give(p, "keys", 1);
        p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 90, 20));
        p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("вы сделали невозможное")));
        p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("§6Поздравляем!")));
    }

    /** Однушка с дверью и кроватью на свободном месте рядом. null, если места нет. */
    static BlockPos build(ServerPlayer p) {
        var level = p.serverLevel();
        for (int dist = 5; dist <= 20; dist += 3)
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos c = p.blockPosition().relative(dir, dist);
                if (!BlockPos.betweenClosedStream(c.offset(-2, 0, -2), c.offset(2, 3, 3))
                        .allMatch(q -> level.getBlockState(q).canBeReplaced())) continue;
                for (int x = -2; x <= 2; x++)
                    for (int z = -2; z <= 2; z++)
                        for (int y = -1; y <= 3; y++) {
                            boolean wall = Math.abs(x) == 2 || Math.abs(z) == 2;
                            Block b = y == -1 || y == 3 ? Blocks.SMOOTH_STONE : !wall ? Blocks.AIR
                                    : y == 1 && (x == 0 || z == 0) ? Blocks.GLASS : Blocks.LIGHT_GRAY_CONCRETE;
                            level.setBlock(c.offset(x, y, z), b.defaultBlockState(), 3);
                        }
                var door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
                level.setBlock(c.offset(0, 0, 2), door, 18);
                level.setBlock(c.offset(0, 1, 2), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), 18);
                var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
                level.setBlock(c.offset(-1, 0, 0), bed, 18);
                level.setBlock(c.offset(-1, 0, -1), bed.setValue(BedBlock.PART, BedPart.HEAD), 18);
                level.setBlockAndUpdate(c.offset(1, 0, -1), Blocks.CHEST.defaultBlockState());
                level.setBlockAndUpdate(c.offset(0, 3, 0), Blocks.GLOWSTONE.defaultBlockState());
                return c;
            }
        return null;
    }
}
