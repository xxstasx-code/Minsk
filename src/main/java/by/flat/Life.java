package by.flat;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Приветствие и ежедневная плата за съёмную комнату. */
public class Life {
    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        var p = e.getEntity();
        var data = Data.of(p);
        if (data.getBoolean("started")) return;
        data.putBoolean("started", true);
        data.putLong("day", p.level().getDayTime() / 24000);
        p.getInventory().add(new ItemStack(MinskFlat.AGENCY_ITEM.get()));
        AgencyBlock.say(p, "§6Цель: купить квартиру в Минске. Поставь агентство и нажми ПКМ.");
    }

    @SubscribeEvent
    public void onTick(TickEvent.PlayerTickEvent e) {
        var p = e.player;
        if (e.phase != TickEvent.Phase.END || p.level().isClientSide || p.tickCount % 100 != 0) return;
        var data = Data.of(p);
        long day = p.level().getDayTime() / 24000;
        if (day <= data.getLong("day")) return;
        data.putLong("day", day);
        if (data.getBoolean("owner")) return;
        int rent = Math.min(20, data.getInt("money"));
        data.putInt("money", data.getInt("money") - rent);
        AgencyBlock.say(p, rent > 0 ? "§cХозяйка съёмной комнаты забрала " + rent + " руб."
                : "§cХозяйка: «А деньги когда?»");
    }
}
