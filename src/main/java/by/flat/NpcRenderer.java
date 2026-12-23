package by.flat;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

public class NpcRenderer extends HumanoidMobRenderer<CityNpc, NpcRenderer.State, HumanoidModel<NpcRenderer.State>> {
    public static class State extends HumanoidRenderState { int skin; }

    /** Стандартные скины игроков из самой игры. */
    private static final String[] SKINS = {"steve", "alex", "ari", "efe", "kai", "makena", "noor", "sunny", "zuri"};

    NpcRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)), 0.5f);
    }

    static void register(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(MinskFlat.NPC.get(), NpcRenderer::new);
    }

    @Override
    public State createRenderState() { return new State(); }

    @Override
    public void extractRenderState(CityNpc npc, State state, float partial) {
        super.extractRenderState(npc, state, partial);
        state.skin = npc.skin();
    }

    @Override
    public ResourceLocation getTextureLocation(State state) {
        return state.skin == CityNpc.POLICE
                ? ResourceLocation.fromNamespaceAndPath("minskflat", "textures/entity/police.png")
                : ResourceLocation.withDefaultNamespace("textures/entity/player/wide/" + SKINS[state.skin % SKINS.length] + ".png");
    }
}
