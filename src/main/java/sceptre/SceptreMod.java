package sceptre;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;

public final class SceptreMod implements ModInitializer {
    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Identifier.fromNamespaceAndPath("sceptre", "socket"), SceptreItem.SOCKET);
        var id = Identifier.fromNamespaceAndPath("sceptre", "sceptre");
        var key = ResourceKey.create(Registries.ITEM, id);
        var properties = new Item.Properties().setId(key).stacksTo(1).rarity(Rarity.RARE);
        var sceptre = Registry.register(BuiltInRegistries.ITEM, key, new SceptreItem(properties));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT)
                .register(output -> output.insertAfter(Items.MACE, sceptre));
    }
}
