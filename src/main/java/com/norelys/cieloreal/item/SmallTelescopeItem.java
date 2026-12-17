package com.norelys.cieloreal.item;

import com.norelys.cieloreal.CieloRealMod;
import com.norelys.cieloreal.block.TelescopePartBlock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Places the 2-block-tall Telescope Tripod on the ground so mounts, tube, diagonal and eyepieces can be assembled manually. */
public class SmallTelescopeItem extends Item {
    public SmallTelescopeItem(Properties props) { super(props); }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Level level = ctx.getLevel();
        BlockPos basePos = ctx.getClickedPos().relative(ctx.getClickedFace());
        BlockPos topPos = basePos.above();
        if (!level.getBlockState(basePos).canBeReplaced() || !level.getBlockState(topPos).canBeReplaced()) {
            return InteractionResult.FAIL;
        }
        Direction facing = ctx.getHorizontalDirection();
        if (!level.isClientSide) {
            BlockState base = CieloRealMod.TELESCOPE_BASE.defaultBlockState().setValue(TelescopePartBlock.FACING, facing);
            BlockState top = CieloRealMod.TELESCOPE_TRIPOD.defaultBlockState().setValue(TelescopePartBlock.FACING, facing);
            level.setBlock(basePos, base, Block.UPDATE_ALL);
            level.setBlock(topPos, top, Block.UPDATE_ALL);
            if (ctx.getPlayer() != null && !ctx.getPlayer().isCreative()) {
                ctx.getItemInHand().shrink(1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.cieloreal.telescope_tripod.tooltip").withStyle(ChatFormatting.GRAY));
    }
}
