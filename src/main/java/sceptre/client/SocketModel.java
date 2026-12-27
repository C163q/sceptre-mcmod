package sceptre.client;

import com.mojang.serialization.MapCodec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemStackRenderState.LayerRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState.FoilType;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import sceptre.SceptreMod;

record SocketModel() implements ItemModel.Unbaked {
    static final MapCodec<SocketModel> CODEC = MapCodec.unit(new SocketModel());
    static final RenderStateDataKey<SocketLayer> SOCKET_LAYER = RenderStateDataKey.create();

    record SocketLayer(ItemTransform display, LayerRenderState layer, Mesh mesh) {
        Material.Baked particle() {
            return mesh.particle();
        }

        void setBrightness(float brightness) {
            layer.setQuads(brightness > 1 ? mesh.lit() : mesh.quads());
            var colors = mesh.tints();
            var tints = layer.tintLayers();
            for (int i = 0; i < colors.length; i++) tints.set(i, ARGB.scaleRGB(colors[i], brightness));
        }
    }

    private static final Identifier STAFF_MODEL = Identifier.fromNamespaceAndPath("sceptre", "item/sceptre");

    @Override
    public MapCodec<SocketModel> type() {
        return CODEC;
    }

    @Override
    public void resolveDependencies(ResolvableModel.Resolver resolver) {
        resolver.markDependency(STAFF_MODEL);
    }

    @Override
    public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
        var displays = context.blockModelBaker().getModel(STAFF_MODEL).getTopTransforms();
        // Fit the unit block into [5,16,5] to [11,22,11] in the staff's 1/16-block model units.
        var socket = new Matrix4f(transformation).translate(5/16f, 1, 5/16f).scale(6/16f);
        var meshes = new HashMap<Block, Mesh>();
        return (state, stack, resolver, display, level, owner, seed) -> {
            var stored = stack.get(SceptreMod.SOCKET);
            if (stored == null || !(stored.item().value() instanceof BlockItem item)) return;

            var mesh = meshes.computeIfAbsent(item.getBlock(), Mesh::from);
            var layer = state.newLayer();
            state.appendModelIdentityElement(mesh);
            var itemTransform = displays.getTransform(display);
            state.setData(SOCKET_LAYER, new SocketLayer(itemTransform, layer, mesh));
            layer.setItemTransform(itemTransform);
            layer.setLocalTransform(socket);
            layer.setUsesBlockLight(true);
            layer.setParticleMaterial(mesh.particle());
            layer.setQuads(mesh.quads());
            layer.setExtents(mesh::extents);
            for (int tint : mesh.tints()) layer.tintLayers().add(tint);
            if (stack.hasFoil()) {
                layer.setFoilType(FoilType.STANDARD);
                state.appendModelIdentityElement(FoilType.STANDARD);
            }
            if (mesh.animated() || stack.hasFoil()) state.setAnimated();
        };
    }

    private static BakedQuad withMaterial(BakedQuad quad, int plain, boolean lit) {
        var material = quad.materialInfo();
        int index = material.isTinted() && material.tintIndex() < plain ? material.tintIndex() : plain;
        if (!lit && index == material.tintIndex()) return quad;
        var tinted = new BakedQuad.MaterialInfo(material.sprite(), material.layer(), material.itemRenderType(),
                material.itemGlintRenderType(), material.itemGlintSpecialRenderType(), index,
                material.shadeDirectionOverride(), lit ? 15 : material.lightEmission());
        return new BakedQuad(quad.position0(), quad.position1(), quad.position2(), quad.position3(),
                quad.packedUV0(), quad.packedUV1(), quad.packedUV2(), quad.packedUV3(), quad.direction(), tinted);
    }

    private record Mesh(ItemQuads quads, ItemQuads lit, Vector3fc[] extents, int[] tints, Material.Baked particle, boolean animated) {
        static Mesh from(Block block) {
            var client = Minecraft.getInstance();
            var state = block.defaultBlockState();
            var model = client.getModelManager().getBlockStateModelSet().get(state);
            var parts = new ArrayList<BlockStateModelPart>();
            model.collectParts(RandomSource.create(42), parts);
            var quads = new ArrayList<BakedQuad>();
            for (var part : parts) {
                quads.addAll(part.getQuads(null));
                for (var face : Direction.values()) quads.addAll(part.getQuads(face));
            }
            var tints = client.getBlockColors().getTintSources(state).stream()
                    .mapToInt(source -> source.color(state)).toArray();
            int plain = tints.length;
            tints = Arrays.copyOf(tints, plain + 1);
            tints[plain] = 0xFFFFFFFF;
            quads.replaceAll(quad -> withMaterial(quad, plain, false));
            var lit = ItemQuads.split(quads.stream().map(quad -> withMaterial(quad, plain, true)).toList());
            return new Mesh(ItemQuads.split(quads), lit, CuboidItemModelWrapper.computeExtents(quads), tints, model.particleMaterial(),
                    model.hasMaterialFlag(BakedQuad.FLAG_ANIMATED));
        }
    }
}
