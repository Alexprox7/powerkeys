package dev.powerkeys.ants.client;

import dev.powerkeys.ants.AntsMod;
import dev.powerkeys.ants.GiantAnt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;

public class GiantAntRenderer extends MobRenderer<GiantAnt, GiantAntRenderState, GiantAntModel> {
    private final ResourceLocation texture;
    private final float size;

    public GiantAntRenderer(EntityRendererProvider.Context context) {
        this(context, AntsClient.GIANT_ANT_LAYER, AntsClient.GIANT_ANT_ARMOR_LAYER, "giant_ant", "giant_ant_armor", 1, 0.9F);
    }

    @Override
    protected void setupRotations(GiantAntRenderState s, com.mojang.blaze3d.vertex.PoseStack pose, float bodyRot, float scale) {
        super.setupRotations(s, pose, bodyRot, scale);
        if (!s.winged || Math.abs(s.flightTilt) < 0.1F && Math.abs(s.flightRoll) < 0.1F) return;
        // hovering: three-quarters upright, like a flying insect; gliding: nose follows the look, banks into turns
        pose.translate(0, 0.5F, 0);
        pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(s.flightTilt));
        pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(s.flightRoll));
        pose.translate(0, -0.5F, 0);
    }

    /** Also the queen: her own shape and texture, drawn bigger, with every giant ant layer. */
    public GiantAntRenderer(EntityRendererProvider.Context context, ModelLayerLocation layer, ModelLayerLocation armor, String name, String armorName, float size, float shadow) {
        super(context, name.equals("winged_ant") ? new GiantAntModel(context.bakeLayer(layer), net.minecraft.client.renderer.RenderType::entityTranslucent)
                : new GiantAntModel(context.bakeLayer(layer)), shadow);
        texture = AntsMod.id("textures/entity/" + name + ".png");
        this.size = size;
        addLayer(new GiantAntCargoLayer(this));
        addLayer(new GiantAntArmorLayer(this, new GiantAntModel(context.bakeLayer(armor)), AntsMod.id("textures/entity/" + armorName + ".png")));
    }

    @Override
    protected void scale(GiantAntRenderState state, com.mojang.blaze3d.vertex.PoseStack pose) {
        if (size != 1) pose.scale(size, size, size);
    }

    @Override
    public GiantAntRenderState createRenderState() {
        return new GiantAntRenderState();
    }

    @Override
    public void extractRenderState(GiantAnt ant, GiantAntRenderState state, float partialTick) {
        super.extractRenderState(ant, state, partialTick);
        state.saddled = ant.isSaddled();
        state.chest = ant.hasChest();
        state.sitting = ant.isSitting();
        state.low = ant.isLow();
        state.steel = ant.hasSteel();
        state.bodyArmor = ant.getBodyArmorItem().copy();
        state.cargoBlock = ant.cargoBlock().orElse(null);
        if (ant instanceof dev.powerkeys.ants.WingedAnt w) {
            state.winged = true;
            state.flight = w.flight();
            state.flightTilt = net.minecraft.util.Mth.lerp(partialTick, w.tiltO, w.tilt);
            state.flightRoll = net.minecraft.util.Mth.lerp(partialTick, w.rollO, w.roll);
            if (w.flight() != 0) state.walkAnimationSpeed = 0; // no walking in the air: legs tucked
        }
        net.minecraft.nbt.CompoundTag mob = ant.cargoMob();
        if (mob.isEmpty()) ant.clientCargo = null;
        else if (!mob.equals(ant.clientCargoTag)) { // rebuild the drawn copy only when the carried mob changes
            ant.clientCargoTag = mob;
            ant.clientCargo = net.minecraft.world.entity.EntityType.create(mob, ant.level(), net.minecraft.world.entity.EntitySpawnReason.LOAD).orElse(null);
        }
        state.cargoMob = ant.clientCargo;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && ant.hasPassenger(mc.player) && mc.options.getCameraType().isFirstPerson()) {
            state.isInvisible = true; // drawn see-through for its own rider (vanilla "invisible but visible" path)
            state.isInvisibleToPlayer = false;
        }
    }

    @Override
    public ResourceLocation getTextureLocation(GiantAntRenderState state) {
        return texture;
    }
}
