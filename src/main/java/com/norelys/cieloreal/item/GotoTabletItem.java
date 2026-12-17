package com.norelys.cieloreal.item;

import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.block.TelescopeBlockEntity;
import com.norelys.cieloreal.client.GotoTabletScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Celestron-style GoTo Tablet: right-click on an Equatorial GoTo mount (or in hand once linked) to slew automatically. */
public class GotoTabletItem extends Item {
    public GotoTabletItem(Properties props) { super(props); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) {
            SkyState st = SkyState.get();
            if (st.activeTelescopePos != null && level.getBlockEntity(st.activeTelescopePos) instanceof TelescopeBlockEntity) {
                Minecraft.getInstance().setScreen(new GotoTabletScreen(st.activeTelescopePos));
            } else {
                player.displayClientMessage(Component.literal("Haz clic derecho con la Tableta sobre un telescopio con Montura Ecuatorial GoTo."), true);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.cieloreal.goto_tablet.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
