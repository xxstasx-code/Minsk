package by.flat;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.*;

@Mod("minskflat")
public class MinskFlat {
    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks("minskflat");
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems("minskflat");
    static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, "minskflat");

    static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, "minskflat");
    static final DeferredHolder<EntityType<?>, EntityType<CityNpc>> NPC = ENTITIES.register("npc",
            () -> EntityType.Builder.<CityNpc>of(CityNpc::new, MobCategory.MISC).sized(0.6f, 1.8f).noSave()
                    .build(ResourceKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("minskflat", "npc"))));

    static final DeferredBlock<AppBlock> AGENCY = block("agency", "agency");
    static final DeferredBlock<AppBlock> STOVE = block("stove", "stove");
    static final DeferredBlock<AppBlock> CASINO = block("casino", "casino");
    static final DeferredItem<Item> PHONE = ITEMS.registerItem("phone", PhoneItem::new, new Item.Properties().stacksTo(1));
    static final DeferredItem<Item> KEYS = ITEMS.registerSimpleItem("keys", new Item.Properties().stacksTo(1));

    static {
        food("bigmac", 9); food("fries", 4); food("nuggets", 6); food("draniki", 8);
        food("omelette", 6); food("bread_by", 4); food("syrok", 3); food("pelmeni", 8);
        drink("cola"); drink("kvas"); drink("water"); drink("milk_by"); drink("coffee"); drink("energy");
        ITEMS.registerSimpleItem("coffee_beans");
        ITEMS.registerSimpleItem("dough_pelmeni");
        TABS.register("main", () -> CreativeModeTab.builder()
                .title(Component.literal("Квартира в Минске"))
                .icon(() -> new ItemStack(PHONE.get()))
                .displayItems((params, out) -> ITEMS.getEntries().forEach(i -> out.accept(i.get())))
                .build());
    }

    static DeferredBlock<AppBlock> block(String name, String app) {
        DeferredBlock<AppBlock> b = BLOCKS.registerBlock(name, p -> new AppBlock(p, app), BlockBehaviour.Properties.of().strength(2f));
        ITEMS.registerSimpleBlockItem(b);
        return b;
    }

    static void food(String name, int n) {
        ITEMS.registerSimpleItem(name, new Item.Properties()
                .food(new FoodProperties.Builder().nutrition(n).saturationModifier(0.6f).alwaysEdible().build()));
    }

    static void drink(String name) {
        ITEMS.registerSimpleItem(name, new Item.Properties()
                .food(new FoodProperties.Builder().nutrition(0).saturationModifier(0).alwaysEdible().build(), Consumables.DEFAULT_DRINK));
    }

    static class PhoneItem extends Item {
        PhoneItem(Properties p) { super(p); }
        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer sp) Apps.open(sp, "phone");
            return InteractionResult.SUCCESS;
        }
    }

    /** Сервер -> клиент: меню, шкалы или титры. */
    record ToClient(CompoundTag tag) implements CustomPacketPayload {
        static final Type<ToClient> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("minskflat", "to_client"));
        static final StreamCodec<RegistryFriendlyByteBuf, ToClient> CODEC =
                StreamCodec.composite(ByteBufCodecs.COMPOUND_TAG, ToClient::tag, ToClient::new);
        public Type<ToClient> type() { return TYPE; }
    }

    /** Клиент -> сервер: нажатая кнопка. */
    record Click(String action) implements CustomPacketPayload {
        static final Type<Click> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("minskflat", "click"));
        static final StreamCodec<RegistryFriendlyByteBuf, Click> CODEC =
                StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Click::action, Click::new);
        public Type<Click> type() { return TYPE; }
    }

    public MinskFlat(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TABS.register(bus);
        ENTITIES.register(bus);
        bus.addListener((EntityAttributeCreationEvent e) -> e.put(NPC.get(), Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, 0.25).build()));
        bus.addListener((RegisterPayloadHandlersEvent e) -> {
            var r = e.registrar("1");
            r.playToClient(ToClient.TYPE, ToClient.CODEC, (msg, ctx) -> Client.handle(msg.tag()));
            r.playToServer(Click.TYPE, Click.CODEC, (msg, ctx) -> {
                if (ctx.player() instanceof ServerPlayer sp) Apps.click(sp, msg.action());
            });
        });
        if (FMLEnvironment.dist.isClient()) {
            bus.addListener(Client::layers);
            bus.addListener(NpcRenderer::register);
        }
        NeoForge.EVENT_BUS.register(new Game());
        NeoForge.EVENT_BUS.register(new City());
        NeoForge.EVENT_BUS.register(new Law());
    }
}
