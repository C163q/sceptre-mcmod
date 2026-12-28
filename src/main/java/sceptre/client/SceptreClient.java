package sceptre.client;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.resources.Identifier;
import sceptre.SceptreMod;

public final class SceptreClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        new LaserRenderer().register();
        ProjectileCasting.register();
        HealingParticles.register();
        ProjectileRenderer.register();
        EntityRenderers.register(SceptreMod.MAGIC_PROJECTILE_TYPE, ProjectileRenderer::new);
        EntityRenderers.register(SceptreMod.OBSIDIAN_GROUP, GroupRenderer::new);
        EntityRenderers.register(SceptreMod.BEDROCK_GROUP, GroupRenderer::new);
        ItemModels.ID_MAPPER.put(Identifier.fromNamespaceAndPath("sceptre", "socket"), SocketModel.CODEC);
        ItemModels.ID_MAPPER.put(Identifier.fromNamespaceAndPath("sceptre", "appearance"), AppearanceModel.CODEC);
    }
}
