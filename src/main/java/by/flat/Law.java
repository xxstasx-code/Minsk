package by.flat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import java.util.*;

/** Милиция, СИЗО и больница. */
public class Law {
    private record Chase(CityNpc officer, long until) {}
    private final Map<UUID, Chase> chases = new HashMap<>();

    static boolean busy(CompoundTag d) { return d.getInt("jail") > 0 || d.getBoolean("hospital"); }

    @SubscribeEvent
    public void hit(AttackEntityEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !(e.getTarget() instanceof CityNpc npc)) return;
        e.setCanceled(true);
        if (p.isCreative() || busy(Game.data(p)) || chases.containsKey(p.getUUID())) return;
        if (npc.skin() == CityNpc.POLICE) { arrest(p, "Нападение на милиционера"); return; }
        double a = Math.toRadians(p.getYRot());
        CityNpc officer = City.spawn(p.serverLevel(), p.getX() + Math.sin(a) * 10, p.getY(), p.getZ() - Math.cos(a) * 10,
                CityNpc.POLICE, "Милиция");
        if (officer == null) return;
        chases.put(p.getUUID(), new Chase(officer, p.level().getGameTime() + 600));
        Game.say(p, "§cПрохожий вызвал милицию! Бегите!");
    }

    @SubscribeEvent
    public void damageMap(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer p) || p.isCreative()) return;
        if (busy(Game.data(p))) { e.setCanceled(true); return; }
        // свои блоки и траву ломать можно
        if (e.getState().canBeReplaced()
                || BuiltInRegistries.BLOCK.getKey(e.getState().getBlock()).getNamespace().equals("minskflat")) return;
        e.setCanceled(true);
        arrest(p, "Порча городского имущества");
    }

    private void arrest(ServerPlayer p, String reason) {
        CompoundTag d = Game.data(p);
        endChase(p);
        d.putInt("courierTime", 0);
        d.putInt("taxiStage", 0);
        d.putInt("jail", 120);
        room(p, "jx", "jy", "jz", 0, Blocks.IRON_BARS, false);
        Game.say(p, "§c" + reason + ". СИЗО на 2 минуты.");
    }

    @SubscribeEvent
    public void death(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        CompoundTag d = Game.data(p);
        e.setCanceled(true);
        p.setHealth(1);
        p.clearFire();
        p.removeAllEffects();
        p.fallDistance = 0;
        endChase(p);
        d.putInt("courierTime", 0);
        d.putInt("taxiStage", 0);
        d.putInt("jail", 0);
        d.putBoolean("hospital", true);
        d.putInt("thirst", Math.max(60, d.getInt("thirst")));
        room(p, "hx", "hy", "hz", 30, Blocks.WHITE_CONCRETE, true);
        Game.say(p, "§eВы в больнице. Лежите, здоровье восстановится.");
    }

    /** Палата или камера высоко над спавном: там всегда свободно. */
    private void room(ServerPlayer p, String kx, String ky, String kz, int offset, Block wall, boolean bed) {
        CompoundTag d = Game.data(p);
        var level = p.server.overworld();
        BlockPos spawn = level.getSharedSpawnPos();
        BlockPos c = new BlockPos(spawn.getX() + offset, Math.min(spawn.getY() + 100, 300), spawn.getZ());
        for (int x = -3; x <= 3; x++)
            for (int z = -3; z <= 3; z++)
                for (int y = -1; y <= 3; y++) {
                    Block b = y == -1 || y == 3 ? Blocks.SMOOTH_STONE
                            : Math.abs(x) == 3 || Math.abs(z) == 3 ? wall : Blocks.AIR;
                    level.setBlockAndUpdate(c.offset(x, y, z), b.defaultBlockState());
                }
        level.setBlockAndUpdate(c.offset(0, 3, 0), Blocks.GLOWSTONE.defaultBlockState());
        if (bed) level.setBlockAndUpdate(c.offset(2, 0, 2), Blocks.HAY_BLOCK.defaultBlockState());
        d.putInt(kx, c.getX());
        d.putInt(ky, c.getY());
        d.putInt(kz, c.getZ());
        p.teleportTo(level, c.getX() + 0.5, c.getY(), c.getZ() + 0.5, Set.of(), p.getYRot(), 0, true);
    }

    private void goHome(ServerPlayer p) {
        var level = p.server.overworld();
        BlockPos s = level.getSharedSpawnPos();
        p.teleportTo(level, s.getX() + 0.5, s.getY(), s.getZ() + 0.5, Set.of(), p.getYRot(), 0, true);
        p.fallDistance = 0;
    }

    private void keepInside(ServerPlayer p, int x, int y, int z) {
        if (p.level() != p.server.overworld() || p.distanceToSqr(x + 0.5, y, z + 0.5) > 25)
            p.teleportTo(p.server.overworld(), x + 0.5, y, z + 0.5, Set.of(), p.getYRot(), 0, true);
    }

    private void endChase(ServerPlayer p) {
        Chase c = chases.remove(p.getUUID());
        if (c != null) c.officer().discard();
    }

    @SubscribeEvent
    public void tick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer p)) return;
        CompoundTag d = Game.data(p);
        Chase c = chases.get(p.getUUID());
        if (c != null && p.tickCount % 5 == 0) {
            CityNpc officer = c.officer();
            officer.getNavigation().moveTo(p, 1.15);
            if (officer.isRemoved() || officer.distanceTo(p) > 35 || p.level().getGameTime() > c.until()) {
                endChase(p);
                Game.say(p, "§aВы оторвались от милиции.");
            } else if (officer.distanceTo(p) < 1.8) arrest(p, "Вас задержала милиция");
        }
        if (p.tickCount % 20 != 0 || !busy(d)) return;
        if (d.getInt("jail") > 0) {
            int left = d.getInt("jail") - 1;
            d.putInt("jail", left);
            if (left == 0) { goHome(p); Game.say(p, "§aВас выпустили из СИЗО."); return; }
            keepInside(p, d.getInt("jx"), d.getInt("jy"), d.getInt("jz"));
            p.displayClientMessage(Component.literal("СИЗО: осталось " + left + " с"), true);
        } else {
            if (p.tickCount % 60 == 0) p.heal(1);
            if (p.getHealth() >= p.getMaxHealth()) {
                d.putBoolean("hospital", false);
                int sum = 150 + p.getRandom().nextInt(101);
                ListTag bills = d.getList("bills", Tag.TAG_COMPOUND);
                CompoundTag bill = new CompoundTag();
                bill.putString("name", "Больница");
                bill.putLong("day", d.getLong("day"));
                bill.putDouble("sum", sum);
                bills.add(bill);
                d.put("bills", bills);
                goHome(p);
                Game.say(p, "§eВыписка. Счёт за лечение: " + sum + " руб., оплатите в телефоне за 3 дня.");
                return;
            }
            keepInside(p, d.getInt("hx"), d.getInt("hy"), d.getInt("hz"));
            p.displayClientMessage(Component.literal("Больница: " + (int) p.getHealth() + "/" + (int) p.getMaxHealth() + " HP"), true);
        }
    }

    @SubscribeEvent
    public void stop(ServerStoppedEvent e) { chases.clear(); }
}
