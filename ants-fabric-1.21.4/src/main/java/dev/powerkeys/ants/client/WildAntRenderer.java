package dev.powerkeys.ants.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.powerkeys.ants.AntsMod;
import dev.powerkeys.ants.WildAnt;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

/** Every wild kind: its own generated shape and texture, drawn at the kind's size; GiantAntModel animates them all. */
public class WildAntRenderer extends MobRenderer<WildAnt, WildAntRenderer.State, GiantAntModel> {
    public static class State extends GiantAntRenderState {
        ResourceLocation texture;
        float size = 1;
    }

    public WildAntRenderer(EntityRendererProvider.Context context, ModelLayerLocation layer, float shadow) {
        super(context, new GiantAntModel(context.bakeLayer(layer)), shadow);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(WildAnt ant, State state, float partialTick) {
        super.extractRenderState(ant, state, partialTick);
        state.texture = AntsMod.id("textures/entity/" + ant.kind.id + ".png");
        state.size = ant.kind.renderScale;
        state.steel = false;
    }

    @Override
    protected void scale(State state, PoseStack pose) {
        pose.scale(state.size, state.size, state.size);
    }

    @Override
    public ResourceLocation getTextureLocation(State state) {
        return state.texture;
    }
}
