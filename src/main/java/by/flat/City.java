package by.flat;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.*;

/** Жители, машины и работа таксиста. */
public class City {
    static final String NPC = "minskflat_npc", CAR = "minskflat_car";
    static final String[] NAMES = {"Алеся", "Янка", "Вероника", "Тимофей", "Ольга", "Павел", "Дядя Коля", "Тётя Зина"};
    static final String[] PHRASES = {
            "Квартиры опять подорожали, видели?", "Я в Евроопт, там сырки по акции.", "Метро сегодня битком.",
            "Жировка пришла. Сижу, перечитываю.", "Бульба сама себя не почистит.", "Дождь обещали. Опять.",
            "Не берите кредит под такой процент!", "Гуляли в Троицком? Красиво там.",
            "Казино рекламируют на каждом шагу. Не ведитесь.", "Добрый день! Как работа?"};
    static final Set<Block> ROADS = Set.of(Blocks.BLACK_CONCRETE, Blocks.GRAY_CONCRETE, Blocks.BLACK_CONCRETE_POWDER,
            Blocks.GRAY_CONCRETE_POWDER, Blocks.CYAN_TERRACOTTA, Blocks.POLISHED_BLACKSTONE, Blocks.BLACKSTONE, Blocks.DIRT_PATH);
    static final String[] COLORS = {"red", "blue", "white", "black", "green", "light_blue"};

    private static class Car {
        Entity body; float yaw;
        Car(Entity body, float yaw) { this.body = body; this.yaw = yaw; }
    }
    private static final List<Car> CARS = new ArrayList<>();
    private static final Map<UUID, Entity> TAXIS = new HashMap<>();

    // ---------- Машины ----------
    private static String part(String block, double x, double y, double z, double sx, double sy, double sz) {
        return String.format(Locale.ROOT, "id:\"minecraft:block_display\",teleport_duration:2,Tags:[\"" + CAR + "\"],"
                + "block_state:{Name:\"minecraft:%s\"},transformation:{translation:[%.2ff,%.2ff,%.2ff],scale:[%.2ff,%.2ff,%.2ff],"
                + "left_rotation:[0f,0f,0f,1f],right_rotation:[0f,0f,0f,1f]}", block, x, y, z, sx, sy, sz);
    }

    static Entity makeCar(ServerLevel level, double x, double y, double z, String color, boolean roof) {
        List<String> parts = new ArrayList<>();
        for (double wx : new double[]{-0.95, 0.65})
            for (double wz : new double[]{-1.2, 0.7}) parts.add("{" + part("black_concrete", wx, 0, wz, 0.3, 0.5, 0.5) + "}");
        if (roof) {
            parts.add("{" + part("light_blue_stained_glass", -0.7, 0.85, -0.8, 1.4, 0.6, 1.4) + "}");
            parts.add("{" + part(color + "_concrete", -0.72, 1.45, -0.82, 1.44, 0.1, 1.44) + "}");
        } else {
            parts.add("{" + part("black_wool", -0.3, 0.85, -1.4, 0.6, 0.25, 0.2) + "}");
        }
        String nbt = "{" + part(color + "_concrete", -0.8, 0.25, -1.5, 1.6, 0.6, 3.0) + ",Passengers:[" + String.join(",", parts) + "]}";
        try {
            CompoundTag tag = TagParser.parseTag(nbt);
            Entity car = EntityType.loadEntityRecursive(tag, level, EntitySpawnReason.EVENT, e -> {
                e.moveTo(x, y, z, 0, 0);
                return e;
            });
            return car != null && level.tryAddFreshEntityWithPassengers(car) ? car : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static void place(Entity car, double x, double y, double z, float yaw) {
        car.moveTo(x, y, z, yaw, 0);
        for (Entity part : car.getPassengers()) part.setYRot(yaw);
    }

    private static void remove(Entity car) {
        for (Entity part : new ArrayList<>(car.getPassengers())) part.discard();
        car.discard();
    }

    /** Высота дороги в точке или null, если дороги нет. */
    private static Integer road(ServerLevel level, double x, double z, int y) {
        for (int dy = 1; dy >= -2; dy--) {
            BlockPos pos = BlockPos.containing(x, y + dy - 1, z);
            if (level.isLoaded(pos) && ROADS.contains(level.getBlockState(pos).getBlock())
                    && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) return y + dy;
        }
        return null;
    }

    private static double[] ahead(Entity e, float yaw, double dist) {
        double a = Math.toRadians(yaw);
        return new double[]{e.getX() - Math.sin(a) * dist, e.getZ() + Math.cos(a) * dist};
    }

    private void spawnCar(ServerPlayer p) {
        var level = p.serverLevel();
        var r = p.getRandom();
        for (int attempt = 0; attempt < 30; attempt++) {
            double a = r.nextDouble() * Math.PI * 2, dist = 20 + r.nextInt(25);
            double x = p.getX() + Math.cos(a) * dist, z = p.getZ() + Math.sin(a) * dist;
            Integer y = road(level, x, z, p.getBlockY());
            if (y == null) continue;
            for (int yaw = 0; yaw < 360; yaw += 45) {
                double rad = Math.toRadians(yaw);
                if (road(level, x - Math.sin(rad) * 5, z + Math.cos(rad) * 5, y) == null) continue;
                Entity car = makeCar(level, x, y, z, COLORS[r.nextInt(COLORS.length)], true);
                if (car != null) CARS.add(new Car(car, yaw));
                return;
            }
        }
    }

    @SubscribeEvent
    public void drive(ServerTickEvent.Post e) {
        for (Iterator<Car> it = CARS.iterator(); it.hasNext(); ) {
            Car car = it.next();
            Entity body = car.body;
            if (body.isRemoved() || !(body.level() instanceof ServerLevel level)) { it.remove(); continue; }
            if (level.getNearestPlayer(body.getX(), body.getY(), body.getZ(), 80, false) == null) {
                remove(body);
                it.remove();
                continue;
            }
            boolean moved = false;
            // прямо, потом всё более крутые повороты
            for (float turn : new float[]{0, 15, -15, 30, -30, 45, -45, 90, -90}) {
                float yaw = car.yaw + turn;
                double[] far = ahead(body, yaw, 2.5);
                if (road(level, far[0], far[1], body.getBlockY()) == null) continue;
                double[] next = ahead(body, yaw, 0.3);
                Integer y = road(level, next[0], next[1], body.getBlockY());
                if (y == null) continue;
                car.yaw = yaw;
                place(body, next[0], y, next[1], yaw);
                moved = true;
                break;
            }
            if (!moved) car.yaw += 180;
        }
    }

    // ---------- Жители ----------
    private void spawnNpc(ServerPlayer p) {
        var level = p.serverLevel();
        var r = p.getRandom();
        int x = p.getBlockX() + r.nextInt(33) - 16, z = p.getBlockZ() + r.nextInt(33) - 16;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (Math.abs(y - p.getBlockY()) > 4) return; // не на крышах
        Villager v = EntityType.VILLAGER.create(level, EntitySpawnReason.EVENT);
        if (v == null) return;
        v.moveTo(x + 0.5, y, z + 0.5, r.nextFloat() * 360, 0);
        v.setCustomName(Component.literal(NAMES[r.nextInt(NAMES.length)]));
        v.setCustomNameVisible(true);
        v.addTag(NPC);
        level.addFreshEntity(v);
    }

    static void speak(ServerPlayer p, Entity npc) {
        p.sendSystemMessage(Component.literal("§a" + npc.getName().getString() + ": §f"
                + PHRASES[p.getRandom().nextInt(PHRASES.length)]));
    }

    @SubscribeEvent
    public void talk(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !e.getTarget().getTags().contains(NPC)) return;
        if (e.getHand() == InteractionHand.MAIN_HAND) speak(p, e.getTarget());
        e.setCancellationResult(InteractionResult.SUCCESS);
        e.setCanceled(true);
    }

    /** Жители и машины не сохраняются между запусками. */
    @SubscribeEvent
    public void join(EntityJoinLevelEvent e) {
        var tags = e.getEntity().getTags();
        if (e.loadedFromDisk() && (tags.contains(NPC) || tags.contains(CAR))) e.setCanceled(true);
    }

    @SubscribeEvent
    public void stop(ServerStoppedEvent e) { CARS.clear(); TAXIS.clear(); }

    @SubscribeEvent
    public void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        CompoundTag d = Game.data(p);

        // своя машина такси едет вместе с игроком
        Entity cab = TAXIS.get(p.getUUID());
        if (d.getInt("taxiStage") > 0) {
            if (cab == null || cab.isRemoved() || cab.level() != p.level()) {
                if (cab != null) remove(cab);
                cab = makeCar(p.serverLevel(), p.getX(), p.getY(), p.getZ(), "yellow", false);
                if (cab != null) TAXIS.put(p.getUUID(), cab);
            }
            if (cab != null) place(cab, p.getX(), p.getY(), p.getZ(), p.getYRot());
        } else if (cab != null) {
            remove(cab);
            TAXIS.remove(p.getUUID());
        }

        if (p.tickCount % 20 != 0) return;
        if (d.getInt("taxiStage") > 0) taxi(p, d);
        var npcs = p.serverLevel().getEntitiesOfClass(Villager.class, p.getBoundingBox().inflate(48), v -> v.getTags().contains(NPC));
        if (npcs.size() < 6 && p.tickCount % 60 == 0) spawnNpc(p);
        if (p.tickCount % 200 == 0)
            npcs.stream().filter(v -> v.distanceTo(p) < 6).findAny().ifPresent(v -> speak(p, v));
        if (p.tickCount % 100 == 0 && CARS.stream().filter(c -> c.body.distanceTo(p) < 64).count() < 5) spawnCar(p);
    }

    // ---------- Работа таксиста ----------
    private static void target(ServerPlayer p, CompoundTag d, int min, int max) {
        double a = p.getRandom().nextDouble() * Math.PI * 2;
        int dist = min + p.getRandom().nextInt(max - min);
        d.putInt("tx", p.getBlockX() + (int) (Math.cos(a) * dist));
        d.putInt("tz", p.getBlockZ() + (int) (Math.sin(a) * dist));
    }

    static void startTaxi(ServerPlayer p) {
        CompoundTag d = Game.data(p);
        d.putInt("taxiStage", 1);
        d.putInt("taxiTime", 60);
        target(p, d, 40, 80);
        Game.say(p, "§eЗаберите пассажира по стрелке.");
    }

    private void taxi(ServerPlayer p, CompoundTag d) {
        p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 40, 3, false, false));
        int x = d.getInt("tx"), z = d.getInt("tz"), time = d.getInt("taxiTime") - 1;
        d.putInt("taxiTime", time);
        boolean arrived = Math.hypot(x - p.getX(), z - p.getZ()) < 8;
        if (arrived && d.getInt("taxiStage") == 1) {
            target(p, d, 150, 300);
            double dist = Math.hypot(d.getInt("tx") - p.getX(), d.getInt("tz") - p.getZ());
            d.putInt("taxiStage", 2);
            d.putInt("taxiTime", (int) dist / 6 + 25);
            d.putInt("taxiPay", 40 + (int) dist / 4);
            Game.say(p, "§eПассажир сел: «Поехали, только побыстрее!»");
        } else if (arrived) {
            int tip = time > 15 ? 20 : 0;
            d.putInt("taxiStage", 0);
            Apps.earn(p, d.getInt("taxiPay") + tip, 10);
            if (tip > 0) Game.say(p, "§aБыстро довезли: чаевые 20 руб.");
        } else if (time <= 0) {
            d.putInt("taxiStage", 0);
            Game.say(p, "§cПассажир не дождался и отменил заказ.");
        } else {
            p.displayClientMessage(Component.literal((d.getInt("taxiStage") == 1 ? "К пассажиру " : "Везём ")
                    + Apps.arrow(p, x, z) + " | " + time + " с"), true);
        }
    }
}
