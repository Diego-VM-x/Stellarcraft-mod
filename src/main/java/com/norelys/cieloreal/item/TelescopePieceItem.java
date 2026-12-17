package com.norelys.cieloreal.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Individual telescope assembly pieces attached manually onto a placed Tripod in the world. */
public class TelescopePieceItem extends Item {
    public enum Kind { MOUNT_ALTAZ, MOUNT_EQ, MOUNT_EQ_GOTO, TUBE_70_600, TUBE_110_900_REFLECTOR, DIAGONAL, EYEPIECE_20, EYEPIECE_8, COUNTERWEIGHT }
    private final Kind kind;

    public TelescopePieceItem(Kind kind, Properties props) {
        super(props);
        this.kind = kind;
    }

    public Kind kind() { return kind; }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        String key = switch (kind) {
            case MOUNT_ALTAZ -> "item.cieloreal.mount_altaz.tooltip";
            case MOUNT_EQ -> "item.cieloreal.mount_eq.tooltip";
            case MOUNT_EQ_GOTO -> "item.cieloreal.mount_eq_goto.tooltip";
            case TUBE_70_600 -> "item.cieloreal.telescope_tube_70_600.tooltip";
            case TUBE_110_900_REFLECTOR -> "item.cieloreal.telescope_tube_110_900.tooltip";
            case DIAGONAL -> "item.cieloreal.star_diagonal.tooltip";
            case EYEPIECE_20 -> "item.cieloreal.eyepiece_20mm.tooltip";
            case EYEPIECE_8 -> "item.cieloreal.eyepiece_8mm.tooltip";
            case COUNTERWEIGHT -> "item.cieloreal.counterweight.tooltip";
        };
        tooltip.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
    }
}
