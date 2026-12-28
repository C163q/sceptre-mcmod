package sceptre;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.item.v1.ItemComponentTooltipProviderRegistry;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;

public final class SceptreMod implements ModInitializer {
    public static final DataComponentType<ItemStackTemplate> SOCKET = registerItemReference("socket", "item.sceptre.sceptre.contents");
    static final DataComponentType<ItemStackTemplate> APPEARANCE = registerItemReference("appearance", "item.sceptre.magic_projectile.appearance");
    static final DataComponentType<ProjectileTraits> TRAITS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            Identifier.fromNamespaceAndPath("sceptre", "traits"),
            DataComponentType.<ProjectileTraits>builder().persistent(ProjectileTraits.CODEC).build());
    private static final Identifier PROJECTILE_ID = Identifier.fromNamespaceAndPath("sceptre", "magic_projectile");
    private static final ResourceKey<EntityType<?>> PROJECTILE_KEY = ResourceKey.create(Registries.ENTITY_TYPE, PROJECTILE_ID);
    public static final EntityType<MagicProjectile> MAGIC_PROJECTILE_TYPE = Registry.register(
            BuiltInRegistries.ENTITY_TYPE, PROJECTILE_KEY, EntityType.Builder.<MagicProjectile>of(MagicProjectile::new, MobCategory.MISC)
                    .noLootTable().sized(0.25F, 0.25F).clientTrackingRange(4).updateInterval(10).build(PROJECTILE_KEY));

    public static final EntityType<FallingBlockGroup> OBSIDIAN_GROUP = registerGroup("obsidian_group", FallingBlockGroup.OBSIDIAN);

    public static final EntityType<FallingBlockGroup> BEDROCK_GROUP = registerGroup("bedrock_group", FallingBlockGroup.BEDROCK);

    private static EntityType<FallingBlockGroup> registerGroup(String name, FallingBlockGroup.Profile profile) {
        var key = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("sceptre", name));
        var type = EntityType.Builder.<FallingBlockGroup>of(
                (entityType, level) -> new FallingBlockGroup(entityType, level, profile), MobCategory.MISC)
                .noLootTable().sized(profile.shape().side, profile.shape().side).clientTrackingRange(8).updateInterval(1).build(key);
        return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, type);
    }

    private static DataComponentType<ItemStackTemplate> registerItemReference(String path, String tooltipKey) {
        var type = DataComponentType.<ItemStackTemplate>builder()
                .persistent(ItemStackTemplate.CODEC)
                .networkSynchronized(ItemStackTemplate.STREAM_CODEC)
                .build();
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Identifier.fromNamespaceAndPath("sceptre", path), type);
        ItemComponentTooltipProviderRegistry.addAfter(DataComponents.CHARGED_PROJECTILES, type,
                template -> (context, lines, flags, components) ->
                        lines.accept(Component.translatable(tooltipKey, template.create().getDisplayName())));
        return type;
    }

    static void sendToViewers(ServerPlayer caster, CustomPacketPayload payload) {
        if (ServerPlayNetworking.canSend(caster, payload.type())) ServerPlayNetworking.send(caster, payload);
        for (var viewer : PlayerLookup.tracking(caster)) {
            if (viewer != caster && ServerPlayNetworking.canSend(viewer, payload.type())) {
                ServerPlayNetworking.send(viewer, payload);
            }
        }
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(LaserBeamPayload.TYPE, LaserBeamPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ProjectileShotPayload.TYPE, ProjectileShotPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(GrassUsePayload.TYPE, GrassUsePayload.STREAM_CODEC);
        LaserRedstone.register();
        ItemComponentTooltipProviderRegistry.addAfter(APPEARANCE, TRAITS);
        var id = Identifier.fromNamespaceAndPath("sceptre", "sceptre");
        var key = ResourceKey.create(Registries.ITEM, id);
        var properties = new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE);
        var projectileKey = ResourceKey.create(Registries.ITEM, PROJECTILE_ID);
        var projectile = Registry.register(BuiltInRegistries.ITEM, projectileKey,
                new MagicProjectileItem(new Item.Properties().setId(projectileKey)));
        var sceptre = Registry.register(BuiltInRegistries.ITEM, key, new SceptreItem(properties, projectile));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT)
                .register(output -> {
                    output.insertAfter(Items.MACE, sceptre);
                    output.insertAfter(Items.WIND_CHARGE, projectile);
                });
    }
}
