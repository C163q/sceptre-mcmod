package sceptre.client;

import com.mojang.serialization.MapCodec;
import java.util.Objects;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Items;
import org.joml.Matrix4fc;
import sceptre.MagicProjectileItem;

record AppearanceModel() implements ItemModel.Unbaked {
    static final MapCodec<AppearanceModel> CODEC = MapCodec.unit(new AppearanceModel());

    @Override
    public MapCodec<AppearanceModel> type() {
        return CODEC;
    }

    @Override
    public ItemModel bake(ItemModel.BakingContext context, Matrix4fc transformation) {
        return (state, stack, resolver, display, level, owner, seed) -> {
            var appearance = MagicProjectileItem.appearanceOf(stack);
            // A model that delegates to itself has no independent appearance.
            if (Objects.equals(appearance.get(DataComponents.ITEM_MODEL), stack.get(DataComponents.ITEM_MODEL))) {
                if (stack.getItem() == Items.STONE) return;
                appearance = Items.STONE.getDefaultInstance();
            }
            appearance.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            resolver.appendItemLayers(state, appearance, display, level, owner, seed);
        };
    }

    @Override
    public void resolveDependencies(ResolvableModel.Resolver resolver) {
        // The appearance is chosen at render time from the registered item models.
    }
}
