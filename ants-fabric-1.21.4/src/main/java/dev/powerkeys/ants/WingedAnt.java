package dev.powerkeys.ants;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.particles.ParticleTypes;

/**
 * Winged ant: a giant ant that flies instead of digging. Double-tap jump while riding switches flight:
 * on the ground or gliding -> hovering flight (nimble, like a happy ghast: goes where you look, jump rises, sprint sinks);
 * hovering -> glide (elytra physics: dive to gain speed, pull up to climb and slow down). Sugar while airborne is
 * a rocket burst. Landing ends the flight.
 */
public class WingedAnt extends GiantAnt {
    public static final int WALK = 0, FLY = 1, GLIDE = 2;
    private static final EntityDataAccessor<Integer> FLIGHT = SynchedEntityData.defineId(WingedAnt.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BOOST = SynchedEntityData.defineId(WingedAnt.class, EntityDataSerializers.INT);
    private static final double FLY_SPEED = 0.35;
    private int flightTicks;
    /** Client only, smoothed for drawing: nose-up tilt and banking roll, in degrees (with last tick's values). */
    public float tilt, tiltO, roll, rollO;

    public WingedAnt(EntityType<? extends WingedAnt> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(FLIGHT, WALK);
        builder.define(BOOST, 0);
    }

    public int flight() {
        return entityData.get(FLIGHT);
    }

    @Override
    protected boolean inFlight() {
        return flight() != WALK;
    }

    @Override
    protected boolean canDig() {
        return false;
    }

    /** Rider's client, on a double tap of jump: walking or gliding -> fly, flying -> glide. */
    public void toggleFlight() {
        setFlight(flight() == FLY ? GLIDE : FLY);
    }

    private void setFlight(int mode) {
        if (mode == flight()) return;
        if (mode == GLIDE && flight() == FLY && getControllingPassenger() instanceof Player rider) // a wingbeat to start the glide
            setDeltaMovement(getDeltaMovement().add(Vec3.directionFromRotation(Math.max(0, rider.getXRot()), rider.getYRot()).scale(0.4)));
        entityData.set(FLIGHT, mode); // locally at once, the server copy follows
        flightTicks = 0;
        sendAction.accept("flight_" + mode);
    }

    @Override
    public void onRiderAction(ServerPlayer rider, String action) {
        if (getControllingPassenger() != rider) return;
        if (action.startsWith("flight_")) {
            int mode = Mth.clamp(Integer.parseInt(action.substring(7)), WALK, GLIDE);
            entityData.set(FLIGHT, mode);
            if (mode != WALK && isLow()) setLow(false);
            if (mode == FLY) playSound(SoundEvents.BEE_LOOP_AGGRESSIVE, 1, 0.6F);
        } else if (action.equals("sugar") && inFlight()) { // a rocket burst instead of the sugar rush
            if (!takeSugar(rider)) {
                rider.displayClientMessage(net.minecraft.network.chat.Component.translatable("msg.powerkeys_ants.no_sugar"), true);
                return;
            }
            entityData.set(BOOST, 30);
            playSound(SoundEvents.FIREWORK_ROCKET_LAUNCH, 1, 1.4F);
            ((ServerLevel) level()).sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 0.5, getZ(), 8, 0.4, 0.3, 0.4, 0);
        } else if (!action.equals("low") || !inFlight()) {
            super.onRiderAction(rider, action);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) { // ease into each pose instead of snapping: hovering three-quarters upright, gliding nose on the look, banking in turns
            tiltO = tilt;
            rollO = roll;
            int mode = flight();
            float wantTilt = mode == FLY ? 60 : mode == GLIDE ? -getXRot() : 0;
            float wantRoll = mode == GLIDE ? Mth.clamp(Mth.wrapDegrees(getYRot() - yRotO) * 3, -40, 40) : 0;
            tilt += (wantTilt - tilt) * 0.25F;
            roll += (wantRoll - roll) * 0.2F;
        } else {
            int b = entityData.get(BOOST);
            if (b > 0) entityData.set(BOOST, b - 1);
            if (inFlight() && getControllingPassenger() == null) entityData.set(FLIGHT, WALK); // nobody steering: it lands
            if (inFlight() && tickCount % 8 == 0) playSound(SoundEvents.BEE_LOOP, 0.6F, 0.7F);
        }
    }

    @Override
    public void travel(Vec3 input) {
        int mode = flight();
        if (mode == WALK || !(getControllingPassenger() instanceof Player rider) || !isControlledByLocalInstance()) {
            super.travel(input);
            return;
        }
        flightTicks++;
        Vec3 look = Vec3.directionFromRotation(rider.getXRot(), rider.getYRot());
        Vec3 v = getDeltaMovement();
        boolean boost = entityData.get(BOOST) > 0;
        if (mode == FLY) { // nimble hovering: goes where you look, strafes, jump rises; stops when you let go
            Vec3 left = Vec3.directionFromRotation(0, rider.getYRot() - 90);
            double speed = FLY_SPEED * (isSugarRushing() || boost ? 1.8 : 1);
            Vec3 want = look.scale(input.z).add(left.scale(input.x)).add(0, localJumpHeld ? 0.8 : localSprintHeld ? -0.8 : 0, 0);
            if (want.lengthSqr() > 1) want = want.normalize();
            v = v.lerp(want.scale(speed), 0.35);
            setXRot(0);
        } else { // glide: the elytra's own physics
            double pitch = rider.getXRot() * Mth.DEG_TO_RAD, horiz = Math.sqrt(look.x * look.x + look.z * look.z), hv = v.horizontalDistance();
            double lift = Math.cos(pitch);
            lift = lift * lift * Math.min(1, look.length() / 0.4);
            v = v.add(0, 0.08 * (-1 + lift * 0.75), 0);
            if (v.y < 0 && horiz > 0) {
                double d = v.y * -0.1 * lift;
                v = v.add(look.x * d / horiz, d, look.z * d / horiz);
            }
            if (pitch < 0 && horiz > 0) {
                double d = hv * -Math.sin(pitch) * 0.04;
                v = v.add(-look.x * d / horiz, d * 3.2, -look.z * d / horiz);
            }
            if (horiz > 0) v = v.add((look.x / horiz * hv - v.x) * 0.1, 0, (look.z / horiz * hv - v.z) * 0.1);
            if (boost) v = v.add(look.x * 0.1 + (look.x * 1.5 - v.x) * 0.5, look.y * 0.1 + (look.y * 1.5 - v.y) * 0.5, look.z * 0.1 + (look.z * 1.5 - v.z) * 0.5);
            v = v.multiply(0.99, 0.98, 0.99);
            setXRot(rider.getXRot());
        }
        setDeltaMovement(v);
        move(MoverType.SELF, v);
        resetFallDistance();
        calculateEntityAnimation(false);
        boolean landed = onGround() || isInWater();
        if (mode == GLIDE && landed && flightTicks > 5 || mode == FLY && landed && !localJumpHeld && flightTicks > 10) setFlight(WALK);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, net.minecraft.world.damagesource.DamageSource source) {
        return false; // wings
    }
}
