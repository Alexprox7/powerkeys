package dev.powerkeys.fabric.compat;

import com.bobmowzie.mowziesmobs.server.ability.AbilityHandler;
import com.bobmowzie.mowziesmobs.server.ability.AbilityType;
import com.bobmowzie.mowziesmobs.server.entity.MowzieEntity;
import com.bobmowzie.mowziesmobs.server.entity.MowzieGeckoEntity;
import com.bobmowzie.mowziesmobs.server.entity.MowzieLLibraryEntity;
import com.bobmowzie.mowziesmobs.server.entity.bluff.EntityBluff;
import com.bobmowzie.mowziesmobs.server.entity.elokosa.EntityElokosa;
import com.bobmowzie.mowziesmobs.server.entity.effects.geomancy.EntityFissure;
import com.bobmowzie.mowziesmobs.server.entity.foliaath.EntityFoliaath;
import com.bobmowzie.mowziesmobs.server.entity.frostmaw.EntityFrostmaw;
import com.bobmowzie.mowziesmobs.server.entity.lantern.EntityLantern;
import com.bobmowzie.mowziesmobs.server.entity.naga.EntityNaga;
import com.bobmowzie.mowziesmobs.server.entity.sculptor.EntitySculptor;
import com.bobmowzie.mowziesmobs.server.entity.umvuthana.EntityUmvuthana;
import com.bobmowzie.mowziesmobs.server.entity.umvuthana.EntityUmvuthi;
import com.bobmowzie.mowziesmobs.server.entity.wroughtnaut.EntityWroughtnaut;
import com.ilexiconn.llibrary.server.animation.Animation;
import com.ilexiconn.llibrary.server.animation.AnimationHandler;
import com.ilexiconn.llibrary.server.animation.IAnimatedEntity;
import dev.powerkeys.Companions;
import dev.powerkeys.DiscordStaff;
import dev.powerkeys.MountCompat;
import dev.powerkeys.Mounts;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Mowzie's Mobs as PowerKeys mounts, with their own movesets. Loaded only when Mowzie's Mobs is installed.
 * <p>
 * Mowzie mobs run their attacks inside their AI (animation goals, ability goals), which PowerKeys pauses on a
 * ridden mount. Here the rider points at a target: the mount gets it as its attack target, its AI keeps running
 * while it has one (or while a move is playing), and it fights with its whole moveset while the rider steers.
 * The special-move key cycles through the mount's signature moves. Every move starts through Mowzie's own
 * entry points (animation or ability messages, with its cooldown checks), so effects, sounds and sync are the
 * original ones.
 */
public final class MowzieMounts implements MountCompat {
    /** One move: name for the action bar, how to start it, and whether it is safe without a target. */
    private record Move(String id, Predicate<Mob> start, boolean needsTarget) {}

    private static final Map<Mob, Integer> NEXT_SPECIAL = new WeakHashMap<>();
    /** Frostmaw and Wroughtnaut fall asleep when idle and then cannot move: kept awake while ridden. */
    private static final Map<Mob, Boolean> KEPT_AWAKE = new WeakHashMap<>();
    /** Game tick in which a friendly Mowzie hit on this entity was blocked. */
    private static final Map<LivingEntity, Long> SHIELDED = new WeakHashMap<>();

    private MowzieMounts() {}

    public static void register() {
        MountCompat.ALL.add(new MowzieMounts());
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            // companions must follow their owner, and Staff of Discord fighters must fight, so they are kept awake too
            if (server.getTickCount() % 20 == 0) for (var level : server.getAllLevels())
                for (Entity e : level.getAllEntities())
                    if ((e instanceof EntityFrostmaw || e instanceof EntityWroughtnaut) && (Companions.ownerOf(e) != null || DiscordStaff.isFeuding((Mob) e))) keepAwake((Mob) e);
            restoreSleepers();
        });
        // The Bluff's fissure stops on the first entity it touches; with a rider on top that is the rider, so start it past them.
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
            if (e instanceof EntityFissure f && f.getOwner() instanceof Mob m && m.getControllingPassenger() instanceof Player) {
                Vec3 dir = f.getDeltaMovement().multiply(1, 0, 1);
                if (dir.lengthSqr() > 1.0E-6) f.setPos(f.position().add(dir.normalize().scale(m.getBbWidth() / 2 + 0.8)));
            }
        });
        // A Mowzie mount or companion never hurts its rider, its owner or the owner's other companions
        // (area attacks: swipes, stomp, sunstrikes, supernova, ice breath).
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> {
            if (friendlyFire(victim, source.getEntity())) {
                SHIELDED.put(victim, victim.level().getGameTime());
                return false;
            }
            // sunstrike, solar beam and supernova add a fire hit with no attacker right after the main hit
            Long shieldedAt = SHIELDED.get(victim);
            return shieldedAt == null || shieldedAt != victim.level().getGameTime() || source.getEntity() != null
                    || !source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE);
        });
    }

    // ---- moves -------------------------------------------------------------------------------------

    private static Move anim(String id, Animation animation) {
        return new Move(id, m -> {
            MowzieLLibraryEntity e = (MowzieLLibraryEntity) m;
            if (e.getAnimation() != IAnimatedEntity.NO_ANIMATION) return false;
            AnimationHandler.INSTANCE.sendAnimationMessage(e, animation);
            return true;
        }, true);
    }

    private static Move ability(String id, AbilityType<?, ?> type, boolean needsTarget) {
        return new Move(id, m -> {
            if (((MowzieGeckoEntity) m).getActiveAbility() != null) return false;
            AbilityHandler.INSTANCE.sendAbilityMessage(m, type); // starts only if the ability's canUse() allows it
            return ((MowzieGeckoEntity) m).getActiveAbility() != null;
        }, needsTarget);
    }

    private static Move ability(String id, AbilityType<?, ?> type) {
        return ability(id, type, true);
    }

    /** Basic attack used when the rider orders an attack and the target is already in reach. */
    private static Move primary(Mob m) {
        if (m instanceof EntityWroughtnaut) return anim("axe_swing", EntityWroughtnaut.ATTACK_ANIMATION);
        if (m instanceof EntityFrostmaw) return anim("swipe", EntityFrostmaw.SWIPE_ANIMATION);
        if (m instanceof EntityFoliaath) return anim("bite", EntityFoliaath.ATTACK_ANIMATION);
        if (m instanceof EntityNaga) return anim("spit", EntityNaga.SPIT_ANIMATION);
        if (m instanceof EntityBluff) return ability("attack", EntityBluff.ATTACK_ABILITY);
        if (m instanceof EntityElokosa) return ability("attack", EntityElokosa.ATTACK_ABILITY);
        if (m instanceof EntityUmvuthana) return ability("attack", EntityUmvuthana.ATTACK_ABILITY);
        if (m instanceof EntityUmvuthi) return ability("sunstrike", EntityUmvuthi.SUNSTRIKE_ABILITY);
        if (m instanceof EntitySculptor) return ability("attack", EntitySculptor.ATTACK_ABILITY);
        return null;
    }

    private static List<Move> specials(Mob m) {
        List<Move> list = new ArrayList<>();
        if (m instanceof EntityWroughtnaut) {
            list.add(anim("vertical_attack", EntityWroughtnaut.VERTICAL_ATTACK_ANIMATION));
            list.add(anim("stomp", EntityWroughtnaut.STOMP_ATTACK_ANIMATION));
        } else if (m instanceof EntityFrostmaw f) {
            if (f.getHasCrystal()) {
                list.add(anim("ice_breath", EntityFrostmaw.ICE_BREATH_ANIMATION));
                list.add(anim("ice_ball", EntityFrostmaw.ICE_BALL_ANIMATION));
            }
            list.add(anim("slam", EntityFrostmaw.SLAM_ANIMATION));
            list.add(anim("swipe_twice", EntityFrostmaw.SWIPE_TWICE_ANIMATION));
            list.add(anim("roar", EntityFrostmaw.ROAR_ANIMATION));
        } else if (m instanceof EntityNaga) {
            list.add(anim("spit", EntityNaga.SPIT_ANIMATION));
            list.add(anim("swoop", EntityNaga.SWOOP_ANIMATION));
        } else if (m instanceof EntityLantern) {
            Move puff = anim("puff", EntityLantern.PUFF_ANIMATION);
            list.add(new Move(puff.id(), puff.start(), false));
        } else if (m instanceof EntityElokosa) {
            list.add(ability("combo", EntityElokosa.ATTACK_COMBO_ABILITY));
            list.add(ability("scythe", EntityElokosa.SCYTHE_ATTACK_ABILITY));
            list.add(ability("leap_attack", EntityElokosa.LEAP_ATTACK_ABILITY));
            list.add(ability("scream", EntityElokosa.SCREAM_ABILITY));
            list.add(ability("backflip", EntityElokosa.BACKFLIP_ABILITY, false));
        } else if (m instanceof EntityUmvuthana) {
            list.add(ability("attack", EntityUmvuthana.ATTACK_ABILITY));
            list.add(ability("teleport", EntityUmvuthana.TELEPORT_ABILITY));
        } else if (m instanceof EntityUmvuthi) {
            list.add(ability("sunstrike", EntityUmvuthi.SUNSTRIKE_ABILITY));
            list.add(ability("solar_flare", EntityUmvuthi.SOLAR_FLARE_ABILITY));
            list.add(ability("solar_beam", EntityUmvuthi.SOLAR_BEAM_ABILITY));
            list.add(ability("supernova", EntityUmvuthi.SUPERNOVA_ABILITY));
        } else if (m instanceof EntitySculptor) {
            list.add(ability("attack", EntitySculptor.ATTACK_ABILITY));
            list.add(ability("guard", EntitySculptor.GUARD_ABILITY));
        }
        return list;
    }

    private static boolean busy(Mob m) {
        if (m instanceof MowzieLLibraryEntity e) return e.getAnimation() != IAnimatedEntity.NO_ANIMATION;
        return m instanceof MowzieGeckoEntity g && g.getActiveAbility() != null;
    }

    private static Component moveName(Move move) {
        return Component.translatable("move.powerkeys.mowzie." + move.id());
    }

    // ---- MountCompat -------------------------------------------------------------------------------

    @Override
    public boolean attack(ServerPlayer rider, Mob mount, LivingEntity target) {
        Move move = mount instanceof MowzieEntity ? primary(mount) : null;
        if (move == null) return false; // Grottol, Lantern, baby Foliaath: PowerKeys' generic mounted attack
        if (target == null) {
            rider.displayClientMessage(Component.translatable("msg.powerkeys.mount_no_target"), true);
            return true;
        }
        mount.setTarget(target);
        rider.displayClientMessage(Component.translatable("msg.powerkeys.mount_target", target.getDisplayName()), true);
        double reach = mount.getBbWidth() + target.getBbWidth() + 2.5;
        if (mount.distanceToSqr(target) <= reach * reach) move.start().test(mount);
        return true;
    }

    @Override
    public boolean special(ServerPlayer rider, Mob mount, LivingEntity target) {
        if (!(mount instanceof MowzieEntity)) return false;
        List<Move> moves = specials(mount);
        if (moves.isEmpty()) {
            rider.displayClientMessage(Component.translatable("msg.powerkeys.mount_no_special"), true);
            return true;
        }
        int index = NEXT_SPECIAL.getOrDefault(mount, 0) % moves.size();
        Move move = moves.get(index);
        if (move.needsTarget()) {
            if (target == null) {
                rider.displayClientMessage(Component.translatable("msg.powerkeys.mount_no_target"), true);
                return true;
            }
            mount.setTarget(target);
        }
        if (move.start().test(mount)) {
            NEXT_SPECIAL.put(mount, index + 1);
            rider.displayClientMessage(Component.translatable("msg.powerkeys.mount_special", moveName(move)), true);
        }
        return true;
    }

    @Override
    public boolean runAiWhileRidden(Mob mount) {
        if (!(mount instanceof MowzieEntity)) return false;
        LivingEntity target = mount.getTarget();
        return (target != null && target.isAlive()) || busy(mount);
    }

    /** Foliaaths are plants rooted in the ground, as in Mowzie's Mobs: they turn and bite but never walk. */
    @Override
    public boolean canWalk(Mob mount) {
        return !(mount instanceof EntityFoliaath || mount instanceof com.bobmowzie.mowziesmobs.server.entity.foliaath.EntityBabyFoliaath);
    }

    @Override
    public void tickRidden(Mob mount, Player rider) {
        if (!(mount instanceof MowzieEntity)) return;
        // Elokosa climbs walls like a spider
        if (mount instanceof EntityElokosa && mount.horizontalCollision && rider.zza > 0) {
            Vec3 v = mount.getDeltaMovement();
            mount.setDeltaMovement(v.x, Math.max(v.y, 0.2), v.z);
        }
        if (mount.level().isClientSide) return;
        keepAwake(mount);
    }

    private static void keepAwake(Mob mount) {
        if (mount instanceof EntityFrostmaw f && !KEPT_AWAKE.containsKey(f)) {
            KEPT_AWAKE.put(f, f.isAlwaysActive());
            f.setAlwaysActive(true);
        } else if (mount instanceof EntityWroughtnaut w && !KEPT_AWAKE.containsKey(w)) {
            KEPT_AWAKE.put(w, w.isAlwaysActive());
            w.setAlwaysActive(true);
            w.setActive(true);
        }
    }

    private static void restoreSleepers() {
        for (Mob m : new ArrayList<>(KEPT_AWAKE.keySet())) {
            if (!m.isRemoved() && (Mounts.isUniversalMount(m) || Companions.ownerOf(m) != null || DiscordStaff.isFeuding(m))) continue;
            boolean original = KEPT_AWAKE.remove(m);
            if (m.isRemoved()) continue;
            if (m instanceof EntityFrostmaw f) f.setAlwaysActive(original);
            else if (m instanceof EntityWroughtnaut w) w.setAlwaysActive(original);
        }
    }

    private static boolean friendlyFire(LivingEntity victim, Entity attacker) {
        if (!(attacker instanceof MowzieEntity mob) || victim == attacker) return false;
        if (victim.getVehicle() == mob) return true;
        UUID owner = Companions.ownerOf(mob);
        return owner != null && (owner.equals(victim.getUUID()) || owner.equals(Companions.ownerOf(victim)));
    }
}
