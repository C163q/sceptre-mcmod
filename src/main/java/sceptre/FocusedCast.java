package sceptre;

import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

enum FocusedCast {
    LIGHTNING(FocusCharge.LIGHTNING, 60) {
        @Override
        boolean ready(Player caster, HumanoidArm arm) {
            return SceptreLaser.canStrike(caster, arm);
        }

        @Override
        boolean fire(ServerLevel level, ServerPlayer caster, HumanoidArm arm, int age, FocusCharge.Ring ring) {
            return SceptreLaser.strike(level, caster, arm, age, ring);
        }
    },
    OBSIDIAN(FocusCharge.OBSIDIAN, 240) {
        @Override
        boolean ready(Player caster, HumanoidArm arm) {
            return caster.mayBuild();
        }

        @Override
        boolean fire(ServerLevel level, ServerPlayer caster, HumanoidArm arm, int age, FocusCharge.Ring ring) {
            if (!ready(caster, arm) || !ObsidianLaunch.fire(level, caster, arm)) return false;
            syncPose(caster, arm, age, ring);
            return true;
        }
    },
    TNT(FocusCharge.TNT, 30) {
        @Override
        boolean ready(Player caster, HumanoidArm arm) {
            return TntLaunch.hasRoom(caster, arm);
        }

        @Override
        boolean fire(ServerLevel level, ServerPlayer caster, HumanoidArm arm, int age, FocusCharge.Ring ring) {
            if (!TntLaunch.fire(level, caster, arm)) return false;
            syncPose(caster, arm, age, ring);
            return true;
        }
    };

    private static final AttachmentType<FocusCharge.Ring> FOCUS =
            AttachmentRegistry.create(Identifier.fromNamespaceAndPath("sceptre", "focus"));

    final FocusCharge charge;
    private final int cooldown;

    FocusedCast(FocusCharge charge, int cooldown) {
        this.charge = charge;
        this.cooldown = cooldown;
    }

    abstract boolean ready(Player caster, HumanoidArm arm);

    abstract boolean fire(ServerLevel level, ServerPlayer caster, HumanoidArm arm, int age, FocusCharge.Ring ring);

    boolean begin(Player caster, InteractionHand hand) {
        if (!ready(caster, hand.asArm(caster.getMainArm()))) return false;
        if (!caster.level().isClientSide()) caster.setAttached(FOCUS, charge.begin(caster.getLookAngle()));
        return true;
    }

    void tick(ServerLevel level, ServerPlayer caster, int age) {
        var arm = caster.getUsedItemHand().asArm(caster.getMainArm());
        var previous = caster.getAttached(FOCUS);
        if (previous != null) {
            var ring = charge.tick(previous, caster.getLookAngle());
            if (charge.complete(ring)) {
                if (fire(level, caster, arm, age, ring)) caster.getCooldowns().addCooldown(caster.getUseItem(), cooldown);
            } else if (ready(caster, arm)) {
                caster.setAttached(FOCUS, ring);
                syncPose(caster, arm, age, ring);
                return;
            }
        }
        caster.removeAttached(FOCUS);
        caster.stopUsingItem();
    }

    static void syncPose(ServerPlayer caster, HumanoidArm arm, int age, FocusCharge.Ring ring) {
        var start = caster.getEyePosition().add(SceptreLaser.socket(caster, arm, age));
        SceptreMod.sendToViewers(caster, new LaserBeamPayload(caster.getId(), arm, age, start, start,
                0, 0, false, false, Optional.of(ring)));
    }
}
