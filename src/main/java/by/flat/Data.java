package by.flat;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Данные игрока. Сохраняются после смерти. */
public class Data {
    static final String[] DISTRICTS = {"Шабаны", "Уручье", "Проспект Независимости"};
    static final int[] PRICES = {1500, 2500, 4000};

    static CompoundTag of(Player p) {
        CompoundTag root = p.getPersistentData();
        CompoundTag saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        root.put(Player.PERSISTED_NBT_TAG, saved);
        return saved;
    }

    /** Жильё дорожает на 3% каждые 3 игровых дня, максимум в 1,6 раза. */
    static int price(Player p, Level level) {
        long periods = Math.min(level.getDayTime() / 24000 / 3, 20);
        return (int) (PRICES[of(p).getInt("district")] * (1 + 0.03 * periods));
    }
}
