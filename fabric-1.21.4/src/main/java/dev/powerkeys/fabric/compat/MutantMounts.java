package dev.powerkeys.fabric.compat;

import dev.powerkeys.Companions;
import dev.powerkeys.MountCompat;
import dev.powerkeys.mixin.MobAccessor;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/**
 * Mutant Monsters as PowerKeys mounts, fighting with their own moves. Every move is one of the mutant's own AI goals
 * (found by class name, so nothing of Mutant Monsters is compiled against): starting it plays the original
 * animation, damage, projectiles and sounds, and the mutant's AI runs only while that move is under way.
 * Right-click on a looked-at target: a close-range move when it is in reach, otherwise a ranged one; each use moves
 * on to the next move of that kind. The special-move key cycles through all of them.
 * Loaded only when Mutant Monsters is installed.
 */
public final class MutantMounts implements MountCompat {
    private static final String MOD = "mutantmonsters";

    /**
     * One move: the mutant's goal class (simple name), its name for the action bar, whether it reaches afar, and
     * whether it is started through the mob's own ranged attack (which arms the goal) instead of directly.
     */
    private record Move(String goal, String id, boolean ranged, boolean viaRangedAttack) {
        Move(String goal, String id, boolean ranged) { this(goal, id, ranged, false); }
    }

    private static final Map<String, List<Move>> MOVES = Map.of(
            "mutant_zombie", List.of(new Move("SlamGroundGoal", "slam", false), new Move("ThrowAttackGoal", "throw", false),
                    new Move("RoarGoal", "roar", true)),
            "mutant_skeleton", List.of(new Move("MeleeGoal", "melee", false), new Move("ConstrictRibsGoal", "ribs", false),
                    new Move("ShootGoal", "shoot", true), new Move("MultiShotGoal", "multi_shot", true)),
            "mutant_enderman", List.of(new Move("MeleeGoal", "melee", false), new Move("TeleSmashGoal", "telesmash", false),
                    new Move("ThrowBlockGoal", "throw_block", true), new Move("ScreamGoal", "scream", true)),
            "mutant_creeper", List.of(new Move("JumpAttackGoal", "jump_attack", true), new Move("ChargeAttackGoal", "charge", true),
                    new Move("SpawnMinionsGoal", "minions", true)),
            "mutant_snow_golem", List.of(new Move("ThrowIceGoal", "ice_chunk", true, true)),
            "spider_pig", List.of(new Move("LeapAttackGoal", "leap", true)));

    /** Next move per mount, per kind (0 close, 1 ranged, 2 special key). */
    private static final Map<Mob, int[]> NEXT = new WeakHashMap<>();

    private MutantMounts() {}

    public static void register() {
        MountCompat.ALL.add(new MutantMounts());
        // a ridden or owned mutant's area moves (slam, roar, scream, explosions) never hurt its rider, owner or their companions
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> !friendlyFire(victim, source.getEntity()));
        // a projectile born where the rider sits (the snow golem's ice is held overhead) would stop on the rider: start it past them
        ServerEntityEvents.ENTITY_LOAD.register((e, level) -> {
            if (!(e instanceof Projectile p) || !(p.getOwner() instanceof Mob m) || moves(m) == null
                    || !(m.getFirstPassenger() instanceof Player rider)) return;
            Vec3 dir = p.getDeltaMovement();
            if (dir.lengthSqr() < 1.0E-6) return;
            dir = dir.normalize();
            for (int i = 0; i < 12 && p.getBoundingBox().inflate(0.3).intersects(rider.getBoundingBox()); i++)
                p.setPos(p.position().add(dir.scale(0.25)));
        });
    }

    private static List<Move> moves(Mob m) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(m.getType());
        return MOD.equals(id.getNamespace()) ? MOVES.get(id.getPath()) : null;
    }

    private static WrappedGoal goal(Mob m, String name) {
        for (WrappedGoal g : ((MobAccessor) m).pk$goalSelector().getAvailableGoals())
            if (g.getGoal().getClass().getSimpleName().equals(name)) return g;
        return null;
    }

    private static boolean busy(Mob m, List<Move> moves) {
        for (Move move : moves) {
            WrappedGoal g = goal(m, move.goal());
            if (g != null && (g.isRunning() || move.viaRangedAttack() && g.getGoal().canUse())) return true;
        }
        return false;
    }

    /** Starts the next startable move of {@code pool}, from the one after the last used. */
    private static boolean startNext(ServerPlayer rider, Mob mount, List<Move> pool, int kind) {
        int[] next = NEXT.computeIfAbsent(mount, k -> new int[3]);
        for (int k = 0; k < pool.size(); k++) {
            int index = (next[kind] + k) % pool.size();
            Move move = pool.get(index);
            WrappedGoal g = goal(mount, move.goal());
            if (g == null) continue;
            if (move.viaRangedAttack()) {
                if (!(mount instanceof RangedAttackMob r) || mount.getTarget() == null) continue;
                r.performRangedAttack(mount.getTarget(), 1F); // arms the goal, which then throws while the AI runs
            } else {
                g.start(); // the goal's own start: animation packet, sounds, and its tick does the rest while the AI runs
            }
            next[kind] = index + 1;
            rider.displayClientMessage(Component.translatable("msg.powerkeys.mount_special",
                    Component.translatable("move.powerkeys.mutant." + move.id())), true);
            return true;
        }
        return false;
    }

    @Override
    public boolean attack(ServerPlayer rider, Mob mount, LivingEntity target) {
        List<Move> moves = moves(mount);
        if (moves == null || target == null) return false; // no target: PowerKeys' generic shot where the rider looks
        if (busy(mount, moves)) return true;
        mount.setTarget(target);
        double reach = mount.getBbWidth() + target.getBbWidth() + 2;
        boolean near = mount.distanceToSqr(target) <= reach * reach;
        List<Move> pool = moves.stream().filter(m -> m.ranged() != near).toList();
        // nothing of that kind (e.g. a creeper up close): PowerKeys' generic melee hit, or its generic projectile
        return !pool.isEmpty() && startNext(rider, mount, pool, near ? 0 : 1);
    }

    @Override
    public boolean special(ServerPlayer rider, Mob mount, LivingEntity target) {
        List<Move> moves = moves(mount);
        if (moves == null) return false;
        if (target == null) {
            rider.displayClientMessage(Component.translatable("msg.powerkeys.mount_no_target"), true);
            return true;
        }
        if (busy(mount, moves)) return true;
        mount.setTarget(target);
        startNext(rider, mount, moves, 2);
        return true;
    }

    @Override
    public boolean runAiWhileRidden(Mob mount) {
        List<Move> moves = moves(mount);
        return moves != null && busy(mount, moves);
    }

    @Override
    public void tickRidden(Mob mount, Player rider) {
        if (mount.level().isClientSide || moves(mount) == null) return;
        // while its AI runs for a move, a hostile mutant must not pick its own rider (or a friend) as the new target
        LivingEntity t = mount.getTarget();
        if (t != null && (t == rider || Companions.isFriendly(t, rider.getUUID()))) mount.setTarget(null);
    }

    private static boolean friendlyFire(LivingEntity victim, Entity attacker) {
        if (!(attacker instanceof Mob mob) || victim == attacker || moves(mob) == null) return false;
        if (victim.getVehicle() == mob) return true;
        if (mob.getFirstPassenger() instanceof Player rider && Companions.isFriendly(victim, rider.getUUID())) return true;
        UUID owner = Companions.ownerOf(mob);
        return owner != null && Companions.isFriendly(victim, owner);
    }
}
