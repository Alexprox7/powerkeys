package dev.powerkeys.ants.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;

/** Horse armor drawn as chitin plates on head, thorax and abdomen, tinted by material (leather keeps its dye). */
public class GiantAntArmorLayer extends RenderLayer<GiantAntRenderState, GiantAntModel> {
    private final ResourceLocation texture;
    private final GiantAntModel model;

    public GiantAntArmorLayer(RenderLayerParent<GiantAntRenderState, GiantAntModel> parent, GiantAntModel model, ResourceLocation texture) {
        super(parent);
        this.model = model;
        this.texture = texture;
    }

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, GiantAntRenderState state, float yRot, float xRot) {
        ItemStack armor = state.bodyArmor;
        int color;
        if (armor.is(Items.LEATHER_HORSE_ARMOR)) color = DyedItemColor.getOrDefault(armor, 0xFFA06540);
        else if (armor.is(Items.IRON_HORSE_ARMOR)) color = 0xFFD6D6D6;
        else if (armor.is(Items.GOLDEN_HORSE_ARMOR)) color = 0xFFF5CF4A;
        else if (armor.is(Items.DIAMOND_HORSE_ARMOR)) color = 0xFF4FE3D6;
        else return;
        coloredCutoutModelCopyLayerRender(model, texture, pose, buffers, light, state, color | 0xFF000000);
    }
}
