package sceptre.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import sceptre.FallingBlockGroup;

final class GroupRenderer extends EntityRenderer<FallingBlockGroup, GroupRenderer.State> {
    private static final BlockDisplayContext CONTEXT = BlockDisplayContext.create();
    private final BlockModelResolver resolver;

    static final class State extends EntityRenderState {
        final BlockModelRenderState model = new BlockModelRenderState();
        int side;
        List<BlockPos> cells;
        float launchScale;
    }

    GroupRenderer(EntityRendererProvider.Context context) {
        super(context);
        resolver = context.getBlockModelResolver();
        shadowRadius = 1.5F;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(FallingBlockGroup group, State state, float partialTick) {
        super.extractRenderState(group, state, partialTick);
        state.side = group.side();
        state.cells = group.cells();
        // Give taller groups more time to clear the camera before reaching full size.
        int growTicks = state.side + 1;
        state.launchScale = ProjectileCasting.isLocalProjectile(group.getId())
                ? 0.18F + 0.82F * Math.clamp((group.tickCount - 1 + partialTick) / growTicks, 0, 1) : 1;
        resolver.update(state.model, group.block(), CONTEXT);
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        int n = state.side;
        pose.pushPose();
        if (camera.isFirstPerson && state.launchScale < 1) {
            float scale = state.launchScale;
            // Keep the initial pivot near eye height even when the group extends above the screen.
            pose.translate(0, Math.min(n * 0.5F, 1.5F) * (1 - scale), 0);
            pose.scale(scale, scale, scale);
        }
        for (var cell : state.cells) {
            pose.pushPose();
            pose.translate(cell.getX() - n * 0.5F, cell.getY(), cell.getZ() - n * 0.5F);
            state.model.submit(pose, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
            pose.popPose();
        }
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }
}
