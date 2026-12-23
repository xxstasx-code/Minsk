package by.flat;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import java.util.*;

/** Жители, машины и работа таксиста. */
public class City {
    static final String CAR = "minskflat_car";
    static final String[] NAMES = {"Алеся", "Янка", "Вероника", "Тимофей", "Ольга", "Павел", "Дядя Коля", "Тётя Зина"};
    static final String[] PHRASES = {
            "Квартиры опять подорожали, видели?", "Я в Евроопт, там сырки по акции.", "Метро сегодня битком.",
            "Жировка пришла. Сижу, перечитываю.", "Бульба сама себя не почистит.", "Дождь обещали. Опять.",
            "Не берите кредит под такой процент!", "Гуляли в Троицком? Красиво там.",
            "Казино рекламируют на каждом шагу. Не ведитесь.", "Добрый день! Как работа?"};
    static final Set<Block> ROADS = Set.of(Blocks.BLACK_CONCRETE, Blocks.GRAY_CONCRETE, Blocks.BLACK_CONCRETE_POWDER,
            Blocks.GRAY_CONCRETE_POWDER, Blocks.CYAN_TERRACOTTA, Blocks.POLISHED_BLACKSTONE, Blocks.BLACKSTONE, Blocks.DIRT_PATH, Blocks.WHITE_CONCRETE);
    static final String[] COLORS = {"red", "blue", "white", "black", "green", "light_blue"};

    private static class Car {
        Entity body; float yaw; double speed; int stopped;
        final double limit = 0.25 + Math.random() * 0.15;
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
            final double x = p.getX() + Math.cos(a) * dist, z = p.getZ() + Math.sin(a) * dist;
            final Integer y = road(level, x, z, p.getBlockY());
            if (y == null || CARS.stream().anyMatch(c -> c.body.distanceToSqr(x, y, z) < 64)) continue;
            for (int yaw = 0; yaw < 360; yaw += 45) {
                double rad = Math.toRadians(yaw);
                if (road(level, x - Math.sin(rad) * 5, z + Math.cos(rad) * 5, y) == null) continue;
                Entity car = makeCar(level, x, y, z, COLORS[r.nextInt(COLORS.length)], true);
                if (car != null) CARS.add(new Car(car, yaw));
                return;
            }
        }
    }

    /** Расстояние до точки впереди по ходу машины, если она на её полосе. Иначе -1. */
    private static double inFront(Car car, Entity other) {
        double a = Math.toRadians(car.yaw), dx = other.getX() - car.body.getX(), dz = other.getZ() - car.body.getZ();
        double forward = -dx * Math.sin(a) + dz * Math.cos(a), side = Math.abs(dx * Math.cos(a) + dz * Math.sin(a));
        return forward > 0 && side < 1.3 && Math.abs(other.getY() - car.body.getY()) < 2 ? forward : -1;
    }

    /** ПДД: дистанция до машин и пропуск пешеходов (на зебре водитель видит их издалека). */
    private boolean mustStop(ServerLevel level, Car car) {
        for (Car other : CARS) {
            if (other == car) continue;
            double d = inFront(car, other.body);
            if (d >= 0 && d < 6) return true;
        }
        for (LivingEntity walker : level.getEntitiesOfClass(LivingEntity.class, car.body.getBoundingBox().inflate(10))) {
            double d = inFront(car, walker);
            if (d < 0) continue;
            boolean zebra = level.getBlockState(walker.blockPosition().below()).is(Blocks.WHITE_CONCRETE);
            if (d < (zebra ? 9 : 4)) return true;
        }
        return false;
    }

    /** Наезд: урон зависит от скорости. */
    private void runOver(ServerLevel level, Car car) {
        if (car.speed < 0.08) return;
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, car.body.getBoundingBox().inflate(2.5))) {
            double d = inFront(car, victim);
            if (d < 0 || d > 2) continue;
            if (victim.hurtServer(level, level.damageSources().generic(), (float) (car.speed * 30))) {
                double a = Math.toRadians(car.yaw);
                victim.knockback(car.speed * 2, Math.sin(a), -Math.cos(a));
                victim.hurtMarked = true;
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
            // плавный разгон и торможение
            boolean stop = mustStop(level, car);
            car.speed = stop ? Math.max(0, car.speed - 0.025) : Math.min(car.limit, car.speed + 0.006);
            runOver(level, car);
            if (car.speed <= 0.001) {
                if (++car.stopped > 200) { car.yaw += 180; car.stopped = 0; }
                continue;
            }
            car.stopped = 0;
            boolean moved = false;
            // прямо, потом всё более крутые повороты
            for (float turn : new float[]{0, 15, -15, 30, -30, 45, -45, 90, -90}) {
                float yaw = car.yaw + turn;
                double[] far = ahead(body, yaw, 2.5);
                if (road(level, far[0], far[1], body.getBlockY()) == null) continue;
                double[] next = ahead(body, yaw, car.speed);
                Integer y = road(level, next[0], next[1], body.getBlockY());
                if (y == null) continue;
                car.yaw = yaw;
                // правостороннее движение: держимся ближе к правому краю
                double a = Math.toRadians(yaw), rx = -Math.cos(a), rz = -Math.sin(a);
                if (road(level, next[0] + rx * 2.2, next[1] + rz * 2.2, y) != null) {
                    next[0] += rx * 0.05;
                    next[1] += rz * 0.05;
                }
                place(body, next[0], y, next[1], yaw);
                moved = true;
                break;
            }
            if (!moved) { car.yaw += 180; car.speed = 0.05; }
        }
    }

    // ---------- Жители ----------
    static CityNpc spawn(ServerLevel level, double x, double y, double z, int skin, String name) {
        CityNpc npc = MinskFlat.NPC.get().create(level, EntitySpawnReason.EVENT);
        if (npc == null) return null;
        npc.moveTo(x, y, z, level.random.nextFloat() * 360, 0);
        npc.skin(skin);
        npc.setCustomName(Component.literal(name));
        npc.setCustomNameVisible(true);
        level.addFreshEntity(npc);
        return npc;
    }

    private void spawnNpc(ServerPlayer p) {
        var level = p.serverLevel();
        var r = p.getRandom();
        int x = p.getBlockX() + r.nextInt(33) - 16, z = p.getBlockZ() + r.nextInt(33) - 16;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (Math.abs(y - p.getBlockY()) > 4) return; // не на крышах
        spawn(level, x + 0.5, y, z + 0.5, r.nextInt(CityNpc.POLICE), NAMES[r.nextInt(NAMES.length)]);
    }

    static void speak(ServerPlayer p, Entity npc) {
        p.sendSystemMessage(Component.literal("§a" + npc.getName().getString() + ": §f"
                + PHRASES[p.getRandom().nextInt(PHRASES.length)]));
    }

    /** Машины не сохраняются между запусками. */
    @SubscribeEvent
    public void join(EntityJoinLevelEvent e) {
        var tags = e.getEntity().getTags();
        if (e.loadedFromDisk() && tags.contains(CAR)) e.setCanceled(true);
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
        if (Law.busy(d)) return;
        var npcs = p.serverLevel().getEntitiesOfClass(CityNpc.class, p.getBoundingBox().inflate(48), v -> v.skin() != CityNpc.POLICE);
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
