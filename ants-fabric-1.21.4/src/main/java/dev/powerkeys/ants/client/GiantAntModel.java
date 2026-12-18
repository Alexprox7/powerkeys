package dev.powerkeys.ants.client;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/** Parts come from the generated GiantAntModelLayer; this class only animates them. */
public class GiantAntModel extends EntityModel<GiantAntRenderState> {
    private final ModelPart body, head, gaster, saddle, chestLeft, chestRight;
    private final ModelPart wingLeft, wingRight;
    private final ModelPart mandibleLeft, mandibleRight, steelLeft, steelRight, antennaLeft, antennaRight;
    private final ModelPart[] legs = new ModelPart[6]; // 0-2 left front to back, 3-5 right front to back

    /** The giant ant has every part; the wild kinds lack saddle, chests and steel mandibles: a blank part stands in. */
    private static ModelPart get(ModelPart parent, String name) {
        return parent.hasChild(name) ? parent.getChild(name) : new ModelPart(java.util.List.of(), java.util.Map.of());
    }

    public GiantAntModel(ModelPart root) {
        this(root, net.minecraft.client.renderer.RenderType::entityCutoutNoCull);
    }

    /** The winged ant draws translucent (clear wing membranes). */
    public GiantAntModel(ModelPart root, java.util.function.Function<net.minecraft.resources.ResourceLocation, net.minecraft.client.renderer.RenderType> type) {
        super(root, type);
        wingLeft = get(get(root, "body"), "wing_left");
        wingRight = get(get(root, "body"), "wing_right");
        body = get(root, "body");
        head = get(body, "head");
        gaster = get(body, "gaster");
        saddle = get(body, "saddle");
        chestLeft = get(gaster, "chest_left");
        chestRight = get(gaster, "chest_right");
        mandibleLeft = get(head, "mandible_left");
        mandibleRight = get(head, "mandible_right");
        steelLeft = get(head, "steel_left");
        steelRight = get(head, "steel_right");
        antennaLeft = get(head, "antenna_left");
        antennaRight = get(head, "antenna_right");
        for (int i = 0; i < 3; i++) {
            legs[i] = get(body, "leg" + i + "_left");
            legs[i + 3] = get(body, "leg" + i + "_right");
        }
    }

    @Override
    public void setupAnim(GiantAntRenderState s) {
        resetPose();
        float age = s.ageInTicks, pos = s.walkAnimationPos * 1.6F, speed = Math.min(1, s.walkAnimationSpeed);
        // alternating tripod gait: left front, right middle, left back move together
        for (int i = 0; i < 6; i++) {
            boolean left = i < 3;
            int pair = i % 3;
            float phase = (pair % 2 == 0) == left ? 0 : Mth.PI;
            float side = left ? -1 : 1;
            legs[i].yRot += Mth.cos(pos + phase) * 0.5F * speed * side;
            legs[i].zRot += Math.max(0, Mth.sin(pos + phase)) * 0.4F * speed * -side;
            if (s.sitting) legs[i].zRot += 0.45F * side; // legs splay out, body rests on the ground
            if (s.low) legs[i].zRot += 0.6F * side; // flattened: legs wide, belly almost on the ground
            if (s.flight != 0) legs[i].zRot -= 0.55F * side; // flying: legs folded under the body
        }
        if (s.sitting) body.y += 4;
        if (s.low) body.y += 5;
        head.yRot = s.yRot * Mth.DEG_TO_RAD;
        head.xRot = s.xRot * Mth.DEG_TO_RAD * 0.5F;
        float chew = Mth.sin(age * 0.12F) * 0.08F + 0.04F;
        mandibleLeft.yRot -= chew;
        mandibleRight.yRot += chew;
        steelLeft.yRot -= chew;
        steelRight.yRot += chew;
        mandibleLeft.visible = mandibleRight.visible = !s.steel;
        steelLeft.visible = steelRight.visible = s.steel;
        antennaLeft.xRot += Mth.sin(age * 0.08F) * 0.08F;
        antennaRight.xRot += Mth.sin(age * 0.08F + 1.3F) * 0.08F;
        gaster.xRot = Mth.sin(age * 0.05F) * 0.03F + Mth.cos(pos) * 0.03F * speed;
        saddle.visible = s.saddled;
        chestLeft.visible = chestRight.visible = s.chest;
        wingLeft.visible = wingRight.visible = s.winged;
        if (s.winged && s.flight != 0) { // spread; beating fast while hovering, held out and trembling while gliding
            float beat = s.flight == 1 ? Mth.sin(age * 1.9F) * 0.55F : Mth.sin(age * 0.9F) * 0.05F;
            wingLeft.yRot = -1.25F;
            wingRight.yRot = 1.25F;
            wingLeft.zRot = 0.15F + beat;
            wingRight.zRot = -0.15F - beat;
        }
    }
}
