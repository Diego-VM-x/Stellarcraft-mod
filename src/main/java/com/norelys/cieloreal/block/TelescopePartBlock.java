package com.norelys.cieloreal.block;

import com.norelys.cieloreal.CieloRealMod;
import com.norelys.cieloreal.SkyState;
import com.norelys.cieloreal.client.GotoTabletScreen;
import com.norelys.cieloreal.item.GotoTabletItem;
import com.norelys.cieloreal.item.TelescopePieceItem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * Manual step-by-step 2-block-tall refractor telescope assembly (70 mm / 600 mm fixed):
 *  1. Place Tripod (y+0 wide legs + y+1 mount column)
 *  2. Attach Mount (Altazimuth, Equatorial, or Equatorial GoTo)
 *  3. Attach 70/600mm Tube (animated in real time by TelescopeBlockEntityRenderer)
 *  4. Attach 90° Star Diagonal
 *  5. Insert 20mm or 8mm Eyepiece
 * Right-click with GoTo Tablet on an Equatorial GoTo mount to open the Celestron GoTo UI;
 * right-click with empty hand to look through the eyepiece; Shift+right-click to detach.
 */
public class TelescopePartBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public enum Part { BASE, TRIPOD, TUBE, TUBE_110_900_REFLECTOR }
    public enum MountType implements StringRepresentable {
        NONE("none"), ALTAZ("altaz"), EQ("eq"), EQ_GOTO("eq_goto");
        private final String name;
        MountType(String n) { this.name = n; }
        @Override public String getSerializedName() { return name; }
    }
    public enum EyepieceType implements StringRepresentable {
        NONE("none"), MM20("mm20"), MM8("mm8");
        private final String name;
        EyepieceType(String n) { this.name = n; }
        @Override public String getSerializedName() { return name; }
    }

    public enum TubeType implements StringRepresentable {
        NONE("none"), REFRACTOR_70_600("refractor_70_600"), REFLECTOR_110_900("reflector_110_900");
        private final String name;
        TubeType(String n) { this.name = n; }
        @Override public String getSerializedName() { return name; }
    }

    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
    public static final EnumProperty<MountType> MOUNT = EnumProperty.create("mount", MountType.class);
    public static final BooleanProperty HAS_TUBE = BooleanProperty.create("tube");
    public static final BooleanProperty HAS_DIAGONAL = BooleanProperty.create("diagonal");
    public static final EnumProperty<EyepieceType> EYEPIECE = EnumProperty.create("eyepiece", EyepieceType.class);
    public static final EnumProperty<TubeType> TUBE_TYPE = EnumProperty.create("tube_type", TubeType.class);

    private static final VoxelShape SHAPE_BASE = Shapes.or(Block.box(1, 0, 1, 15, 16, 15));
    private static final VoxelShape SHAPE_TOP = Shapes.or(Block.box(2, 0, 2, 14, 15, 14));

    private final Part part;

    public TelescopePartBlock(Part part, Properties props) {
        super(props);
        this.part = part;
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(MOUNT, MountType.NONE)
                .setValue(HAS_TUBE, false)
                .setValue(TUBE_TYPE, TubeType.NONE)
                .setValue(HAS_DIAGONAL, false)
                .setValue(EYEPIECE, EyepieceType.NONE));
    }

    public Part part() { return part; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, MOUNT, HAS_TUBE, TUBE_TYPE, HAS_DIAGONAL, EYEPIECE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return this.defaultBlockState().setValue(FACING, ctx.getHorizontalDirection());
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return part == Part.BASE ? SHAPE_BASE : SHAPE_TOP;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return part == Part.TRIPOD ? new TelescopeBlockEntity(pos, state) : null;
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        if (part != Part.TRIPOD || type != CieloRealMod.TELESCOPE_BE) return null;
        return (lvl, p, bs, be) -> TelescopeBlockEntity.tick(lvl, p, bs, (TelescopeBlockEntity) be);
    }

    private BlockPos topPos(BlockPos pos) {
        return part == Part.BASE ? pos.above() : pos;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos top = topPos(pos);
        BlockState topState = level.getBlockState(top);
        if (!(topState.getBlock() instanceof TelescopePartBlock)) topState = state;
        ItemStack held = player.getItemInHand(hand);

        // 0. GoTo Tablet interaction
        if (held.getItem() instanceof GotoTabletItem) {
            if (topState.getValue(MOUNT) != MountType.EQ_GOTO) {
                if (level.isClientSide) {
                    player.displayClientMessage(Component.literal("La Tableta GoTo requiere una Montura Ecuatorial GoTo instalada."), true);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (level.isClientSide) {
                SkyState.get().activeTelescopePos = top;
                Minecraft.getInstance().setScreen(new GotoTabletScreen(top));
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        // 1. Assembly with a telescope piece in hand
        if (held.getItem() instanceof TelescopePieceItem piece) {
            if (!level.isClientSide) {
                TelescopePieceItem.Kind kind = piece.kind();
                MountType curMount = topState.getValue(MOUNT);
                boolean hasTube = topState.getValue(HAS_TUBE);
                boolean hasDiag = topState.getValue(HAS_DIAGONAL);
                EyepieceType curEye = topState.getValue(EYEPIECE);

                switch (kind) {
                    case MOUNT_ALTAZ, MOUNT_EQ, MOUNT_EQ_GOTO -> {
                        if (curMount != MountType.NONE) {
                            player.displayClientMessage(Component.literal("Ya tiene una montura instalada (Shift+clic para retirar)."), true);
                            return InteractionResult.CONSUME;
                        }
                        MountType next = switch (kind) {
                            case MOUNT_EQ -> MountType.EQ;
                            case MOUNT_EQ_GOTO -> MountType.EQ_GOTO;
                            default -> MountType.ALTAZ;
                        };
                        level.setBlock(top, topState.setValue(MOUNT, next), Block.UPDATE_ALL);
                        level.playSound(null, top, SoundEvents.ANVIL_PLACE, SoundSource.BLOCKS, 0.45f, 1.4f);
                        if (!player.isCreative()) held.shrink(1);
                        String mName = next == MountType.EQ_GOTO ? "Ecuatorial GoTo" : (next == MountType.EQ ? "Ecuatorial" : "Altazimutal");
                        player.displayClientMessage(Component.literal("Montura " + mName + " instalada. Ahora coloca el Tubo 70/600 mm."), true);
                    }
                    case TUBE_70_600 -> {
                        if (curMount == MountType.NONE) {
                            player.displayClientMessage(Component.literal("Primero instala una montura en el trípode."), true);
                            return InteractionResult.CONSUME;
                        }
                        if (hasTube) {
                            player.displayClientMessage(Component.literal("El tubo refractor 70/600 mm ya está montado."), true);
                            return InteractionResult.CONSUME;
                        }
                        level.setBlock(top, topState.setValue(HAS_TUBE, true), Block.UPDATE_ALL);
                        level.playSound(null, top, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.7f, 1.2f);
                        if (!player.isCreative()) held.shrink(1);
                        player.displayClientMessage(Component.literal("Tubo 70/600 mm acoplado. Coloca la Diagonal 90°."), true);
                    }
                    case TUBE_110_900_REFLECTOR -> {
                        if (curMount == MountType.NONE) {
                            player.displayClientMessage(Component.literal("Primero instala una montura en el trípode."), true);
                            return InteractionResult.CONSUME;
                        }
                        if (hasTube) {
                            player.displayClientMessage(Component.literal("Ya hay un tubo instalado (Shift+clic para retirar)."), true);
                            return InteractionResult.CONSUME;
                        }
                        level.setBlock(top, topState.setValue(HAS_TUBE, true).setValue(TUBE_TYPE, TubeType.REFLECTOR_110_900), Block.UPDATE_ALL);
                        level.playSound(null, top, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.7f, 1.2f);
                        if (!player.isCreative()) held.shrink(1);
                        player.displayClientMessage(Component.literal("Tubo Reflector 110/900 mm acoplado. Apertura 110 mm, focal 900 mm."), true);
                    }
                    case DIAGONAL -> {
                        if (!hasTube) {
                            player.displayClientMessage(Component.literal("Primero acopla el Tubo Refractor 70/600 mm."), true);
                            return InteractionResult.CONSUME;
                        }
                        if (hasDiag) {
                            player.displayClientMessage(Component.literal("La Diagonal 90° ya está instalada."), true);
                            return InteractionResult.CONSUME;
                        }
                        level.setBlock(top, topState.setValue(HAS_DIAGONAL, true), Block.UPDATE_ALL);
                        level.playSound(null, top, SoundEvents.SPYGLASS_USE, SoundSource.BLOCKS, 0.8f, 1.1f);
                        if (!player.isCreative()) held.shrink(1);
                        player.displayClientMessage(Component.literal("Diagonal Estelar 90° instalada. Ahora inserta un Ocular (20 mm u 8 mm)."), true);
                    }
                    case EYEPIECE_20, EYEPIECE_8 -> {
                        if (!hasTube || !hasDiag) {
                            player.displayClientMessage(Component.literal("Coloca primero el Tubo 70/600 mm y la Diagonal 90°."), true);
                            return InteractionResult.CONSUME;
                        }
                        EyepieceType nextEye = kind == TelescopePieceItem.Kind.EYEPIECE_8 ? EyepieceType.MM8 : EyepieceType.MM20;
                        if (curEye == nextEye) {
                            player.displayClientMessage(Component.literal("Ese ocular ya está colocado."), true);
                            return InteractionResult.CONSUME;
                        }
                        if (curEye != EyepieceType.NONE && !player.isCreative()) {
                            ItemStack prev = curEye == EyepieceType.MM8
                                    ? CieloRealMod.EYEPIECE_8MM.getDefaultInstance()
                                    : CieloRealMod.EYEPIECE_20MM.getDefaultInstance();
                            if (!player.getInventory().add(prev)) player.drop(prev, false);
                        }
                        level.setBlock(top, topState.setValue(EYEPIECE, nextEye), Block.UPDATE_ALL);
                        level.playSound(null, top, SoundEvents.SPYGLASS_USE, SoundSource.BLOCKS, 0.9f, 1.3f);
                        if (!player.isCreative()) held.shrink(1);
                        String zoomTxt = nextEye == EyepieceType.MM8 ? "8 mm (75×)" : "20 mm (30×)";
                        player.displayClientMessage(Component.literal("Ocular " + zoomTxt + " insertado. Clic derecho para observar."), true);
                    }
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        // 2. Shift + right-click with empty hand: detach last accessory cleanly
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                EyepieceType curEye = topState.getValue(EYEPIECE);
                if (curEye != EyepieceType.NONE) {
                    level.setBlock(top, topState.setValue(EYEPIECE, EyepieceType.NONE), Block.UPDATE_ALL);
                    giveBack(player, curEye == EyepieceType.MM8 ? CieloRealMod.EYEPIECE_8MM.getDefaultInstance() : CieloRealMod.EYEPIECE_20MM.getDefaultInstance());
                    player.displayClientMessage(Component.literal("Ocular retirado."), true);
                } else if (topState.getValue(HAS_DIAGONAL)) {
                    level.setBlock(top, topState.setValue(HAS_DIAGONAL, false), Block.UPDATE_ALL);
                    giveBack(player, CieloRealMod.STAR_DIAGONAL.getDefaultInstance());
                    player.displayClientMessage(Component.literal("Diagonal 90° retirada."), true);
                } else if (topState.getValue(HAS_TUBE)) {
                    level.setBlock(top, topState.setValue(HAS_TUBE, false).setValue(TUBE_TYPE, TubeType.NONE), Block.UPDATE_ALL);
                    ItemStack tubeBack = topState.getValue(TUBE_TYPE) == TubeType.REFLECTOR_110_900
                            ? CieloRealMod.TELESCOPE_TUBE_110_900_REFLECTOR_ITEM.getDefaultInstance()
                            : CieloRealMod.TELESCOPE_TUBE_ITEM.getDefaultInstance();
                    giveBack(player, tubeBack);
                    player.displayClientMessage(Component.literal("Tubo retirado."), true);
                } else if (topState.getValue(MOUNT) != MountType.NONE) {
                    MountType m = topState.getValue(MOUNT);
                    level.setBlock(top, topState.setValue(MOUNT, MountType.NONE), Block.UPDATE_ALL);
                    ItemStack back = switch (m) {
                        case EQ -> CieloRealMod.MOUNT_EQ.getDefaultInstance();
                        case EQ_GOTO -> CieloRealMod.MOUNT_EQ_GOTO.getDefaultInstance();
                        default -> CieloRealMod.MOUNT_ALTAZ.getDefaultInstance();
                    };
                    giveBack(player, back);
                    player.displayClientMessage(Component.literal("Montura retirada."), true);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        // 3. Empty/other hand right-click: look through the telescope!
        if (!topState.getValue(HAS_TUBE)) {
            if (level.isClientSide) {
                String msg = topState.getValue(MOUNT) == MountType.NONE
                        ? "Trípode colocado. Instala una montura (Altazimutal, Ecuatorial o Ecuatorial GoTo)."
                        : "Montura lista. Coloca el Tubo Refractor 70/600 mm.";
                player.displayClientMessage(Component.literal(msg), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (topState.getValue(EYEPIECE) == EyepieceType.NONE) {
            if (level.isClientSide) {
                String msg = !topState.getValue(HAS_DIAGONAL)
                        ? "Falta colocar la Diagonal Estelar 90° y un Ocular (20 mm u 8 mm)."
                        : "Falta insertar un Ocular (20 mm u 8 mm) en la diagonal.";
                player.displayClientMessage(Component.literal(msg), true);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        if (level.isClientSide) {
            SkyState st = SkyState.get();
            if (!st.telescopeActive) {
                st.telescopeApertureMm = 70.0;
                st.telescopeFocalMm = 600.0;
                st.eyepieceMm = topState.getValue(EYEPIECE) == EyepieceType.MM8 ? 8.0 : 20.0;
                st.hasDiagonal = topState.getValue(HAS_DIAGONAL);
                st.telescopeMountName = switch (topState.getValue(MOUNT)) {
                    case EQ -> "Ecuatorial";
                    case EQ_GOTO -> "Ecuatorial GoTo";
                    default -> "Altazimutal";
                };
                st.activeTelescopePos = top;
                if (level.getBlockEntity(top) instanceof TelescopeBlockEntity tb && (tb.tracking || tb.slewing || !tb.targetName.isEmpty())) {
                    player.setYRot(TelescopeBlockEntity.wrapDeg180(tb.yawDeg - 180.0f));
                    player.setXRot(-tb.pitchDeg);
                }
                st.telescopeLimitHit = false;
                st.telescopeActive = true;
            } else {
                st.telescopeActive = false;
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void giveBack(Player p, ItemStack stack) {
        if (!p.isCreative() && !p.getInventory().add(stack)) p.drop(stack, false);
    }

    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockPos basePos = part == Part.BASE ? pos : pos.below();
            BlockPos top = basePos.above();
            BlockState topState = level.getBlockState(top);
            if (!player.isCreative()) {
                popResource(level, basePos, CieloRealMod.TELESCOPE_TRIPOD_ITEM.getDefaultInstance());
                if (topState.getBlock() instanceof TelescopePartBlock) {
                    MountType m = topState.getValue(MOUNT);
                    if (m == MountType.EQ) popResource(level, top, CieloRealMod.MOUNT_EQ.getDefaultInstance());
                    else if (m == MountType.EQ_GOTO) popResource(level, top, CieloRealMod.MOUNT_EQ_GOTO.getDefaultInstance());
                    else if (m == MountType.ALTAZ) popResource(level, top, CieloRealMod.MOUNT_ALTAZ.getDefaultInstance());
                    if (topState.getValue(HAS_TUBE)) {
                        ItemStack tubeBack = topState.getValue(TUBE_TYPE) == TubeType.REFLECTOR_110_900
                                ? CieloRealMod.TELESCOPE_TUBE_110_900_REFLECTOR_ITEM.getDefaultInstance()
                                : CieloRealMod.TELESCOPE_TUBE_ITEM.getDefaultInstance();
                        popResource(level, top, tubeBack);
                    }
                    if (topState.getValue(HAS_DIAGONAL)) popResource(level, top, CieloRealMod.STAR_DIAGONAL.getDefaultInstance());
                    EyepieceType e = topState.getValue(EYEPIECE);
                    if (e == EyepieceType.MM8) popResource(level, top, CieloRealMod.EYEPIECE_8MM.getDefaultInstance());
                    else if (e == EyepieceType.MM20) popResource(level, top, CieloRealMod.EYEPIECE_20MM.getDefaultInstance());
                }
            }
            if (level.getBlockState(basePos).getBlock() instanceof TelescopePartBlock) level.setBlock(basePos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            if (level.getBlockState(top).getBlock() instanceof TelescopePartBlock) level.setBlock(top, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        } else {
            SkyState.get().telescopeActive = false;
        }
        super.playerWillDestroy(level, pos, state, player);
    }
}
