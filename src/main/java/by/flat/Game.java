package by.flat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerWakeUpEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

public class Game {
    static CompoundTag data(Player p) {
        CompoundTag root = p.getPersistentData();
        CompoundTag d = root.getCompound(Player.PERSISTED_NBT_TAG);
        root.put(Player.PERSISTED_NBT_TAG, d);
        return d;
    }

    static void say(ServerPlayer p, String s) {
        p.sendSystemMessage(Component.literal(s));
        CompoundTag t = new CompoundTag();
        t.putString("type", "note");
        t.putString("text", s);
        PacketDistributor.sendToPlayer(p, new MinskFlat.ToClient(t));
    }

    static void add(CompoundTag d, String key, int delta) {
        d.putInt(key, Math.max(0, Math.min(100, d.getInt(key) + delta)));
    }

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getValue(ResourceLocation.parse(id.contains(":") ? id : "minskflat:" + id));
    }

    static void give(ServerPlayer p, String id, int count) {
        p.getInventory().placeItemBackInInventory(new ItemStack(item(id), count));
    }

    /** Отложенная выдача: доставка и готовка. */
    static void later(ServerPlayer p, String id, int seconds) {
        CompoundTag d = data(p), o = new CompoundTag();
        o.putString("id", id);
        o.putLong("at", p.level().getGameTime() + seconds * 20L);
        ListTag q = d.getList("queue", Tag.TAG_COMPOUND);
        q.add(o);
        d.put("queue", q);
    }

    @SubscribeEvent
    public void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        CompoundTag d = data(p);
        if (d.getBoolean("started2")) { rentRoom(p, d); return; }
        d.putBoolean("started2", true);
        // Точка спавна мира = Октябрьская площадь, от неё считаются все адреса
        BlockPos spawn = p.serverLevel().getSharedSpawnPos();
        d.putInt("ax", spawn.getX());
        d.putInt("az", spawn.getZ());
        d.putLong("day", p.level().getDayTime() / 24000);
        d.putInt("thirst", 100);
        d.putInt("money", 100);
        give(p, "phone", 1);
        give(p, "agency", 1);
        give(p, "stove", 1);
        say(p, "§6Цель: купить квартиру в Минске. Всё нужное есть в телефоне.");
        rentRoom(p, d);
    }

    /** Съёмная квартира появляется один раз, пока нет своей. */
    private void rentRoom(ServerPlayer p, CompoundTag d) {
        if (d.getBoolean("rented") || d.getBoolean("owner")) return;
        d.putBoolean("rented", true);
        BlockPos room = Apps.build(p);
        if (room != null) {
            d.putInt("rx", room.getX());
            d.putInt("rz", room.getZ());
            say(p, "§eРядом ваша съёмная квартира. Хозяйка берёт 20 руб. в день.");
        } else {
            give(p, "minecraft:red_bed", 1);
            say(p, "§eДля комнаты не нашлось места, вот кровать. Аренда 20 руб. в день.");
        }
    }

    @SubscribeEvent
    public void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        CompoundTag d = data(p);
        if (p.tickCount % 20 != 0) return;
        long now = p.level().getGameTime();

        ListTag q = d.getList("queue", Tag.TAG_COMPOUND);
        for (int i = q.size() - 1; i >= 0; i--) {
            CompoundTag o = q.getCompound(i);
            if (now >= o.getLong("at")) {
                give(p, o.getString("id"), 1);
                say(p, "§aГотово, заказ у вас в инвентаре.");
                q.remove(i);
            }
        }
        d.put("queue", q);

        if (d.getInt("credits") > 0) {
            d.putInt("credits", d.getInt("credits") - 1);
            if (d.getInt("credits") == 0) {
                CompoundTag t = new CompoundTag();
                t.putString("type", "credits");
                t.putString("name", p.getName().getString());
                PacketDistributor.sendToPlayer(p, new MinskFlat.ToClient(t));
            }
        }

        Apps.courierTick(p);

        if (!p.isCreative() && !p.isSpectator() && !Law.busy(d)) {
            if (p.tickCount % 160 == 0) add(d, "thirst", -1);
            if (p.tickCount % 240 == 0) add(d, "fatigue", 1);
            if (d.getInt("thirst") <= 0 && p.tickCount % 80 == 0) p.hurt(p.damageSources().starve(), 1f);
            if (d.getInt("fatigue") >= 80) {
                p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 0));
                p.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, 60, 0));
            }
        }

        long day = p.level().getDayTime() / 24000;
        while (d.getLong("day") < day) newDay(p, d);

        CompoundTag hud = new CompoundTag();
        hud.putString("type", "hud");
        for (String k : new String[]{"thirst", "fatigue", "money", "meals"}) hud.putInt(k, d.getInt(k));
        PacketDistributor.sendToPlayer(p, new MinskFlat.ToClient(hud));
    }

    private void newDay(ServerPlayer p, CompoundTag d) {
        long day = d.getLong("day") + 1;
        d.putLong("day", day);
        if (d.getInt("meals") < 3) {
            add(d, "fatigue", 20);
            p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 2400, 0));
            say(p, "§cВчера вы ели меньше трёх раз. Сил поубавилось.");
        }
        d.putInt("meals", 0);
        if (!d.getBoolean("owner")) {
            int rent = Math.min(20, d.getInt("money"));
            d.putInt("money", d.getInt("money") - rent);
            if (rent < 20) add(d, "fatigue", 15);
            say(p, rent == 20 ? "§cХозяйка забрала 20 руб. за квартиру."
                    : "§cХозяйка забрала " + rent + " руб. и долго ругалась. Вы устали.");
        }
        d.putDouble("debt", Math.min(1e9, d.getDouble("debt") * 1.153));
        d.putDouble("deposit", Math.min(1e9, d.getDouble("deposit") * 1.09));

        // ЖКХ: пеня 2% за каждый день после трёх дней
        ListTag bills = d.getList("bills", Tag.TAG_COMPOUND);
        for (int i = 0; i < bills.size(); i++) {
            CompoundTag b = bills.getCompound(i);
            if (day > b.getLong("day") + 3) b.putDouble("sum", b.getDouble("sum") * 1.02);
        }
        if (day % 4 == 0) {
            CompoundTag b = new CompoundTag();
            b.putString("name", "ЖКХ");
            b.putLong("day", day);
            b.putDouble("sum", 80 + p.getRandom().nextInt(61));
            bills.add(b);
            say(p, "§eПришла квитанция ЖКХ. Оплатите в телефоне за 3 дня.");
        }
        d.put("bills", bills);
        if (day % 4 == 2) Apps.menu(p, "Реклама",
                java.util.List.of("КАЗИНО «ЗОЛОТАЯ БУЛЬБА»", "Квартира за один вечер!*", "*Почти никогда. Казино всегда в плюсе."),
                Apps.buttons("Перейти в казино", "app:casino", "Не интересно", "app:phone"));
    }

    @SubscribeEvent
    public void consume(LivingEntityUseItemEvent.Finish e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        ItemStack s = e.getItem();
        CompoundTag d = data(p);
        String id = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        switch (id) {
            case "water" -> add(d, "thirst", 45);
            case "kvas", "cola", "milk_by" -> add(d, "thirst", 30);
            case "coffee" -> { add(d, "thirst", 15); add(d, "fatigue", -30); }
            case "energy" -> { add(d, "thirst", 20); add(d, "fatigue", -45); }
            default -> {
                if (s.is(Items.POTION)) add(d, "thirst", 30);
                else if (s.has(DataComponents.FOOD)) add(d, "meals", 1);
            }
        }
    }

    @SubscribeEvent
    public void wake(PlayerWakeUpEvent e) {
        // только настоящий сон, а не выход из кровати
        if (e.getEntity() instanceof ServerPlayer p && p.getSleepTimer() >= 100) data(p).putInt("fatigue", 0);
    }
}
