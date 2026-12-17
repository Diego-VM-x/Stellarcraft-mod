package com.norelys.cieloreal;

import com.mojang.logging.LogUtils;
import com.norelys.cieloreal.block.TelescopeBlockEntity;
import com.norelys.cieloreal.block.TelescopePartBlock;
import com.norelys.cieloreal.item.AstronomicalCatalogItem;
import com.norelys.cieloreal.item.CelestialChartItem;
import com.norelys.cieloreal.item.GotoTabletItem;
import com.norelys.cieloreal.item.SmallTelescopeItem;
import com.norelys.cieloreal.item.TelescopePieceItem;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.slf4j.Logger;

public class CieloRealMod implements ModInitializer {
    public static final String MODID = "cieloreal";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final Block TELESCOPE_BASE = new TelescopePartBlock(
            TelescopePartBlock.Part.BASE,
            BlockBehaviour.Properties.of().strength(2.0f).sound(SoundType.METAL).noOcclusion()
    );
    public static final Block TELESCOPE_TRIPOD = new TelescopePartBlock(
            TelescopePartBlock.Part.TRIPOD,
            BlockBehaviour.Properties.of().strength(1.8f).sound(SoundType.WOOD).noOcclusion()
    );
    public static final Block TELESCOPE_TUBE_RENDER = new TelescopePartBlock(
            TelescopePartBlock.Part.TUBE,
            BlockBehaviour.Properties.of().noCollission().noOcclusion()
    );

    public static final BlockEntityType<TelescopeBlockEntity> TELESCOPE_BE =
            FabricBlockEntityTypeBuilder.create(TelescopeBlockEntity::new, TELESCOPE_TRIPOD).build();

    public static final Item CELESTIAL_CHART = new CelestialChartItem(new Item.Properties().stacksTo(1));
    public static final Item ASTRONOMICAL_CATALOG = new AstronomicalCatalogItem(new Item.Properties().stacksTo(1));
    public static final Item TELESCOPE_TRIPOD_ITEM = new SmallTelescopeItem(new Item.Properties().stacksTo(1));
    public static final Item MOUNT_ALTAZ = new TelescopePieceItem(TelescopePieceItem.Kind.MOUNT_ALTAZ, new Item.Properties().stacksTo(1));
    public static final Item MOUNT_EQ = new TelescopePieceItem(TelescopePieceItem.Kind.MOUNT_EQ, new Item.Properties().stacksTo(1));
    public static final Item MOUNT_EQ_GOTO = new TelescopePieceItem(TelescopePieceItem.Kind.MOUNT_EQ_GOTO, new Item.Properties().stacksTo(1));
    public static final Item TELESCOPE_TUBE_ITEM = new TelescopePieceItem(TelescopePieceItem.Kind.TUBE_70_600, new Item.Properties().stacksTo(1));
    public static final Item TELESCOPE_TUBE_110_900_REFLECTOR_ITEM = new TelescopePieceItem(TelescopePieceItem.Kind.TUBE_110_900_REFLECTOR, new Item.Properties().stacksTo(1));
    public static final Item STAR_DIAGONAL = new TelescopePieceItem(TelescopePieceItem.Kind.DIAGONAL, new Item.Properties().stacksTo(1));
    public static final Item EYEPIECE_20MM = new TelescopePieceItem(TelescopePieceItem.Kind.EYEPIECE_20, new Item.Properties().stacksTo(1));
    public static final Item EYEPIECE_8MM = new TelescopePieceItem(TelescopePieceItem.Kind.EYEPIECE_8, new Item.Properties().stacksTo(1));
    public static final Item COUNTERWEIGHT_ITEM = new TelescopePieceItem(TelescopePieceItem.Kind.COUNTERWEIGHT, new Item.Properties().stacksTo(16));
    public static final Item GOTO_TABLET = new GotoTabletItem(new Item.Properties().stacksTo(1));

    public static final CreativeModeTab STELLARCRAFT_TAB = FabricItemGroup.builder()
            .icon(() -> new ItemStack(CELESTIAL_CHART))
            .title(Component.translatable("itemGroup.cieloreal.stellarcraft"))
            .displayItems((params, entries) -> {
                entries.accept(CELESTIAL_CHART);
                entries.accept(ASTRONOMICAL_CATALOG);
                entries.accept(TELESCOPE_TRIPOD_ITEM);
                entries.accept(MOUNT_ALTAZ);
                entries.accept(MOUNT_EQ);
                entries.accept(MOUNT_EQ_GOTO);
                entries.accept(TELESCOPE_TUBE_ITEM);
                entries.accept(TELESCOPE_TUBE_110_900_REFLECTOR_ITEM);
                entries.accept(STAR_DIAGONAL);
                entries.accept(EYEPIECE_20MM);
                entries.accept(EYEPIECE_8MM);
                entries.accept(COUNTERWEIGHT_ITEM);
                entries.accept(GOTO_TABLET);
            })
            .build();

    @Override
    public void onInitialize() {
        Registry.register(BuiltInRegistries.BLOCK, id("telescope_base"), TELESCOPE_BASE);
        Registry.register(BuiltInRegistries.BLOCK, id("telescope_tripod"), TELESCOPE_TRIPOD);
        Registry.register(BuiltInRegistries.BLOCK, id("telescope_tube_render"), TELESCOPE_TUBE_RENDER);
        Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("telescope"), TELESCOPE_BE);

        Registry.register(BuiltInRegistries.ITEM, id("celestial_chart"), CELESTIAL_CHART);
        Registry.register(BuiltInRegistries.ITEM, id("astronomical_catalog"), ASTRONOMICAL_CATALOG);
        Registry.register(BuiltInRegistries.ITEM, id("telescope_tripod"), TELESCOPE_TRIPOD_ITEM);
        Registry.register(BuiltInRegistries.ITEM, id("mount_altaz"), MOUNT_ALTAZ);
        Registry.register(BuiltInRegistries.ITEM, id("mount_eq"), MOUNT_EQ);
        Registry.register(BuiltInRegistries.ITEM, id("mount_eq_goto"), MOUNT_EQ_GOTO);
        Registry.register(BuiltInRegistries.ITEM, id("telescope_tube_70_600"), TELESCOPE_TUBE_ITEM);
        Registry.register(BuiltInRegistries.ITEM, id("telescope_tube_110_900"), TELESCOPE_TUBE_110_900_REFLECTOR_ITEM);
        Registry.register(BuiltInRegistries.ITEM, id("star_diagonal"), STAR_DIAGONAL);
        Registry.register(BuiltInRegistries.ITEM, id("eyepiece_20mm"), EYEPIECE_20MM);
        Registry.register(BuiltInRegistries.ITEM, id("eyepiece_8mm"), EYEPIECE_8MM);
        Registry.register(BuiltInRegistries.ITEM, id("counterweight"), COUNTERWEIGHT_ITEM);
        Registry.register(BuiltInRegistries.ITEM, id("goto_tablet"), GOTO_TABLET);

        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, id("stellarcraft"), STELLARCRAFT_TAB);
        LOGGER.info("Stellarcraft (Fabric): bóveda celeste lista (telescopio dinámico, montura Ecuatorial GoTo Celestron, DSS2 real, JPL DE440s)");
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }
}
