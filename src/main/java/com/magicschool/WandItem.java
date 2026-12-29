package com.magicschool;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.level.Level;

public class WandItem extends Item {
    public WandItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer p) {
            if (p.isShiftKeyDown()) {
                Spells.nextSpell(p);
            } else {
                Spells.cast(p);
                p.getCooldowns().addCooldown(this, 10);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    // голубой кончик палочки, пока горит свет
    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!(entity instanceof ServerPlayer p)) return;
        boolean lit = Spells.isLit(p);
        if (lit && !stack.has(DataComponents.CUSTOM_MODEL_DATA)) {
            stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(1));
        } else if (!lit && stack.has(DataComponents.CUSTOM_MODEL_DATA)) {
            stack.remove(DataComponents.CUSTOM_MODEL_DATA);
        }
    }
}
