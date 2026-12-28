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
    LIGHTNING(FocusCharge.LIGHTNING, 60),
    OBSIDIAN(FocusCharge.OBSIDIAN, 240),
    BEDROCK(FocusCharge.BEDROCK, 320),
    TNT(FocusCharge.TNT, 30);

    private static final AttachmentType<FocusCharge.Ring> FOCUS =
            AttachmentRegistry.create(Identifier.fromNamespaceAndPath("sceptre", "focus"));

    final FocusCharge charge;
    private final int cooldown;

    FocusedCast(FocusCharge charge, int cooldown) {
        this.charge = charge;
        this.cooldown = cooldown;
    }

    private boolean ready(Player caster, HumanoidArm arm) {
        return switch (this) {
            case LIGHTNING -> SceptreLaser.canStrike(caster, arm);
            case TNT -> TntLaunch.hasRoom(caster, arm);
            case OBSIDIAN, BEDROCK -> caster.mayBuild();
        };
    }

    private boolean fire(ServerLevel level, ServerPlayer caster, HumanoidArm arm, int age, FocusCharge.Ring ring) {
        boolean launched = switch (this) {
            case OBSIDIAN -> GroupLaunch.fire(level, caster, arm, SceptreMod.OBSIDIAN_GROUP);
            case BEDROCK -> GroupLaunch.fire(level, caster, arm, SceptreMod.BEDROCK_GROUP);
            case TNT -> TntLaunch.fire(level, caster, arm);
            case LIGHTNING -> SceptreLaser.strike(level, caster, arm, age, ring);
        };
        if (launched && this != LIGHTNING) syncPose(caster, arm, age, ring);
        return launched;
    }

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
