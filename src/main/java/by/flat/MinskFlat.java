package by.flat;

import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.*;

@Mod("minskflat")
public class MinskFlat {
    static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, "minskflat");
    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, "minskflat");

    public static final RegistryObject<Block> AGENCY = BLOCKS.register("agency",
            () -> new AgencyBlock(BlockBehaviour.Properties.of().strength(2f).sound(SoundType.WOOD)));
    public static final RegistryObject<Item> AGENCY_ITEM = ITEMS.register("agency",
            () -> new BlockItem(AGENCY.get(), new Item.Properties()));
    public static final RegistryObject<Item> KEYS = ITEMS.register("keys",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    public MinskFlat() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) {
                e.accept(AGENCY_ITEM);
                e.accept(KEYS);
            }
        });
        MinecraftForge.EVENT_BUS.register(new Life());
    }
}
