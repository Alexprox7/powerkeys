package dev.powerkeys.ants.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;

/** Draws what the ant holds in its mandibles, in front of the head, scaled to fit. */
public class GiantAntCargoLayer extends RenderLayer<GiantAntRenderState, GiantAntModel> {
    public GiantAntCargoLayer(RenderLayerParent<GiantAntRenderState, GiantAntModel> parent) {
        super(parent);
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, GiantAntRenderState s, float yRot, float xRot) {
        if (s.cargoBlock == null && s.cargoMob == null) return;
        pose.pushPose();
        // model space: y down, ground at 1.5, head toward -z; the mandible tips are ~1.1 blocks ahead
        pose.translate(0, (s.low ? 15 : 10) / 16F, -1.15F);
        pose.scale(-1, -1, 1); // back to world-up
        if (s.cargoBlock != null) {
            pose.scale(0.7F, 0.7F, 0.7F);
            pose.translate(-0.5F, -0.5F, -0.5F);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(s.cargoBlock, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        } else {
            float size = Math.max(s.cargoMob.getBbWidth(), s.cargoMob.getBbHeight());
            float k = Math.min(1, 0.9F / size);
            pose.scale(k, k, k);
            pose.mulPose(Axis.YP.rotationDegrees(90)); // held crosswise
            pose.translate(0, -s.cargoMob.getBbHeight() / 2, 0);
            EntityRenderDispatcher d = Minecraft.getInstance().getEntityRenderDispatcher();
            boolean shadows = Minecraft.getInstance().options.entityShadows().get();
            d.setRenderShadow(false);
            d.render(s.cargoMob, 0, 0, 0, 0, pose, buffers, light);
            d.setRenderShadow(shadows);
        }
        pose.popPose();
    }
}
