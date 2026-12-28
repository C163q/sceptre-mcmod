package sceptre;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** One entity, one velocity and one landing grid for all occupied cells. */
public final class FallingBlockGroup extends Entity {
    record Profile(BlockState state, GroupShape shape, double launchSpeed, double launchDamage, double hitLoss, double breakLoss) {
        float damageAt(double speed) {
            return (float) (launchDamage * speed / launchSpeed);
        }
    }

    static final Profile OBSIDIAN = new Profile(Blocks.OBSIDIAN.defaultBlockState(), GroupShape.cube(3), 1.5, 16, 0.15, 0.05);
    static final Profile BEDROCK = new Profile(Blocks.BEDROCK.defaultBlockState(), GroupShape.BEDROCK, 1.15, 40, 0.05, 0.01);
    private static final double MIN_BREAK_HARDNESS = 0.05;

    private final Profile profile;
    private final Set<UUID> touching = new HashSet<>();
    private EntityReference<Player> owner;
    private int age;

    FallingBlockGroup(EntityType<? extends FallingBlockGroup> type, Level level, Profile profile) {
        super(type, level);
        this.profile = profile;
    }

    void setOwner(Player player) {
        owner = EntityReference.of(player);
    }

    double launchSpeed() {
        return profile.launchSpeed();
    }

    public BlockState block() {
        return profile.state();
    }

    public int side() {
        return profile.shape().side;
    }

    public List<BlockPos> cells() {
        return profile.shape().cells;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    protected InterpolationHandler createInterpolationHandler() {
        return LinearInterpolationHandler.create(this, 1);
    }

    @Override
    protected double getDefaultGravity() {
        return 0.04;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || isRemoved()) return;
        var caster = EntityReference.getPlayer(owner, level);
        if (++age > 600 || (owner != null && caster == null)) {
            drop(level, cells().size());
            discard();
            return;
        }
        if (!touching.isEmpty()) {
            var occupied = profile.shape().at(getBoundingBox());
            touching.removeIf(id -> {
                var target = level.getEntity(id);
                if (target == null) return true;
                var bounds = target.getBoundingBox().inflate(1.0E-7);
                return occupied.stream().noneMatch(box -> box.intersects(bounds));
            });
        }
        applyGravity();
        double remaining = 1;
        while (remaining > 1.0E-7) {
            var velocity = getDeltaMovement();
            var motion = velocity.scale(remaining);
            var boxes = profile.shape().at(getBoundingBox());
            var hit = GroupImpact.first(level, getBoundingBox(), boxes, motion, caster, touching);
            setPos(position().add(motion.scale(hit.fraction)));
            if (hit.blocks.isEmpty() && hit.targets.isEmpty()) break;

            double speed = velocity.length();
            double cost = breakCost(level, caster, hit);
            if (!hit.blocks.isEmpty() && cost >= speed - 1.0E-7) {
                settle(level, caster);
                return;
            }
            for (var pos : hit.blocks) {
                // An earlier neighbor update may already have removed this block.
                var state = level.getBlockState(pos);
                if (state.isAir() || state.liquid()) continue;
                if (state.getDestroySpeed(level, pos) < 0 || !level.destroyBlock(pos, true, caster)) {
                    settle(level, caster);
                    return;
                }
            }
            double retained = cost == 0 ? 1 : (speed - cost) / speed;
            if (!hit.targets.isEmpty()) {
                var damage = new DamageSource(damageSources().fallingBlock(this).typeHolder(), this, caster);
                for (var target : hit.targets) {
                    touching.add(target.getUUID());
                    target.hurtServer(level, damage, profile.damageAt(speed));
                    retained *= 1 - profile.hitLoss();
                }
            }
            setDeltaMovement(velocity.scale(retained));
            remaining *= 1 - hit.fraction;
        }
        setDeltaMovement(getDeltaMovement().scale(getAirDrag()));
    }

    private boolean mayEdit(ServerLevel level, Player caster, BlockPos pos) {
        return level.isInWorldBounds(pos) && level.hasChunkAt(pos) && level.getWorldBorder().isWithinBounds(pos)
                && (caster == null || (caster.mayBuild() && level.mayInteract(caster, pos)));
    }

    private double breakCost(ServerLevel level, Player caster, GroupImpact hit) {
        double total = 0;
        for (var pos : hit.blocks) {
            if (!mayEdit(level, caster, pos)) return Double.POSITIVE_INFINITY;
            float hardness = level.getBlockState(pos).getDestroySpeed(level, pos);
            if (hardness < 0) return Double.POSITIVE_INFINITY;
            total += profile.breakLoss() * Math.max(MIN_BREAK_HARDNESS, hardness);
        }
        return total;
    }

    private void settle(ServerLevel level, Player caster) {
        var min = BlockPos.containing(getBoundingBox().getMinPosition().add(0.5, 0.5, 0.5));
        int missing = 0;
        for (var offset : cells()) {
            var pos = min.offset(offset);
            if (!mayEdit(level, caster, pos) || !level.getBlockState(pos).isAir()
                    || !block().canSurvive(level, pos) || !level.setBlockAndUpdate(pos, block())) {
                missing++;
            }
        }
        drop(level, missing);
        discard();
    }

    private void drop(ServerLevel level, int count) {
        if (count <= 0 || !level.getGameRules().get(GameRules.ENTITY_DROPS)) return;
        var stack = new ItemStack(block().getBlock(), count);
        while (!stack.isEmpty()) {
            spawnAtLocation(level, stack.split(stack.getMaxStackSize()), side() * 0.5F);
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        EntityReference.store(owner, output, "Owner");
        output.putInt("Age", age);
        if (!touching.isEmpty()) output.store("Touching", UUIDUtil.CODEC_SET, touching);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        owner = EntityReference.read(input, "Owner");
        age = input.getIntOr("Age", 0);
        touching.clear();
        input.read("Touching", UUIDUtil.CODEC_SET).ifPresent(touching::addAll);
    }
}
