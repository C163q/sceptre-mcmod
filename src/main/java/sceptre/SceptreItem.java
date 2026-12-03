package sceptre;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

public final class SceptreItem extends Item {
    static final DataComponentType<ItemStackTemplate> SOCKET = DataComponentType.<ItemStackTemplate>builder()
            .persistent(ItemStackTemplate.CODEC)
            .networkSynchronized(ItemStackTemplate.STREAM_CODEC)
            .build();

    public SceptreItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isSpectator()) return InteractionResult.PASS;
        ItemStack sceptre = player.getMainHandItem();
        if (sceptre.has(SOCKET)) return InteractionResult.CONSUME;

        ItemStack source = player.getOffhandItem();
        if (source.getItem() != Items.STONE) {
            // Finish this use silently so the offhand block isn't placed as a fallback.
            return source.getItem() instanceof BlockItem ? InteractionResult.CONSUME : InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            sceptre.set(SOCKET, ItemStackTemplate.fromNonEmptyStack(source, 1));
            source.shrink(1);
        }
        return InteractionResult.SUCCESS;
    }

    public static boolean unloadIntoEmptyHand(ServerPlayer player) {
        InteractionHand emptyHand;
        if (player.getOffhandItem().isEmpty()) emptyHand = InteractionHand.OFF_HAND;
        else if (player.getMainHandItem().isEmpty()) emptyHand = InteractionHand.MAIN_HAND;
        else return false;

        ItemStack sceptre = emptyHand == InteractionHand.OFF_HAND ? player.getMainHandItem() : player.getOffhandItem();
        if (!(sceptre.getItem() instanceof SceptreItem)) return false;
        var stored = sceptre.remove(SOCKET);
        if (stored == null) return false;

        player.setItemInHand(emptyHand, stored.create());
        player.stopUsingItem();
        return true;
    }
}
