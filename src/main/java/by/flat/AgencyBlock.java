package by.flat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import java.util.Map;

public class AgencyBlock extends Block {
    public AgencyBlock(Properties props) { super(props); }

    static int rate(Item item) {
        return Map.of(Items.POTATO, 1, Items.CARROT, 1, Items.WHEAT, 2, Items.COAL, 3,
                Items.IRON_INGOT, 8, Items.GOLD_INGOT, 12, Items.EMERALD, 20,
                Items.DIAMOND, 50).getOrDefault(item, 0);
    }

    static void say(Player p, String text) { p.sendSystemMessage(Component.literal(text)); }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player p,
                                 InteractionHand hand, BlockHitResult hit) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        var data = Data.of(p);
        ItemStack held = p.getItemInHand(hand);

        if (data.getBoolean("owner")) {
            say(p, "§aУ вас уже есть квартира. Можно выдохнуть.");
        } else if (rate(held.getItem()) > 0) {
            int sum = rate(held.getItem()) * held.getCount();
            held.setCount(0);
            data.putInt("money", data.getInt("money") + sum);
            say(p, "§eПродано на " + sum + " руб.");
            status(p, level);
        } else if (p.isShiftKeyDown()) {
            data.putInt("district", (data.getInt("district") + 1) % Data.DISTRICTS.length);
            status(p, level);
        } else if (held.isEmpty() && data.getInt("money") >= Data.price(p, level)) {
            buy(p, level, pos);
        } else {
            status(p, level);
            say(p, "§7Продажа: картошка, морковь, пшеница, уголь, железо, золото, изумруды, алмазы (ПКМ с предметом).");
            say(p, "§7Сменить район: Shift + ПКМ пустой рукой.");
        }
        return InteractionResult.CONSUME;
    }

    static void status(Player p, Level level) {
        var data = Data.of(p);
        say(p, "§b" + Data.DISTRICTS[data.getInt("district")] + ": накоплено "
                + data.getInt("money") + " из " + Data.price(p, level) + " руб.");
    }

    private void buy(Player p, Level level, BlockPos agency) {
        // Ищем свободное место 5x5x5 в стороне от агентства
        BlockPos base = null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos c = agency.relative(d, 5);
            if (BlockPos.betweenClosedStream(c.offset(-2, 0, -2), c.offset(2, 4, 2))
                    .allMatch(b -> level.getBlockState(b).canBeReplaced())) {
                base = c;
                break;
            }
        }
        if (base == null) {
            say(p, "§cДом негде сдать: расчистите площадку 5x5 в 3–7 блоках от агентства.");
            return;
        }
        var data = Data.of(p);
        data.putInt("money", data.getInt("money") - Data.price(p, level));
        data.putBoolean("owner", true);
        build(level, base);
        p.getInventory().placeItemBackInInventory(new ItemStack(MinskFlat.KEYS.get()));
        level.playSound(null, agency, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
        level.getServer().getPlayerList().broadcastSystemMessage(Component.literal(
                "§6§l" + p.getName().getString() + " купил квартиру в Минске! ("
                        + Data.DISTRICTS[data.getInt("district")] + ")"), false);
    }

    /** Панельная однушка 5x5. */
    private void build(Level level, BlockPos c) {
        for (int x = -2; x <= 2; x++)
            for (int z = -2; z <= 2; z++)
                for (int y = -1; y <= 4; y++) {
                    boolean wall = Math.abs(x) == 2 || Math.abs(z) == 2;
                    Block b = y == -1 ? Blocks.STONE_BRICKS
                            : y == 4 ? Blocks.SMOOTH_STONE
                            : !wall ? Blocks.AIR
                            : y == 1 && (x == 0 || z == 0) ? Blocks.GLASS
                            : Blocks.LIGHT_GRAY_CONCRETE;
                    level.setBlock(c.offset(x, y, z), b.defaultBlockState(), 3);
                }
        // дверь в южной стене
        BlockState door = Blocks.SPRUCE_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        level.setBlock(c.offset(0, 0, 2), door, 18);
        level.setBlock(c.offset(0, 1, 2), door.setValue(DoorBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 18);
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        level.setBlock(c.offset(-1, 0, 0), bed, 18);
        level.setBlock(c.offset(-1, 0, -1), bed.setValue(BedBlock.PART, BedPart.HEAD), 18);
        level.setBlockAndUpdate(c.offset(1, 0, -1), Blocks.CHEST.defaultBlockState());
        level.setBlockAndUpdate(c.offset(1, 0, 0), Blocks.FURNACE.defaultBlockState());
        level.setBlockAndUpdate(c.offset(0, 3, 0), Blocks.LANTERN.defaultBlockState()
                .setValue(LanternBlock.HANGING, true));
    }
}
