package sceptre;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.item.v1.ItemComponentTooltipProviderRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;

public final class SceptreMod implements ModInitializer {
    static final DataComponentType<ItemStackTemplate> SOCKET = registerItemReference("socket", "item.sceptre.sceptre.contents");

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

    @Override
    public void onInitialize() {
        var id = Identifier.fromNamespaceAndPath("sceptre", "sceptre");
        var key = ResourceKey.create(Registries.ITEM, id);
        var properties = new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE);
        var sceptre = Registry.register(BuiltInRegistries.ITEM, key, new SceptreItem(properties));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT)
                .register(output -> output.insertAfter(Items.MACE, sceptre));
    }
}
