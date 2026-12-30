package swai.backrooms;

import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

final class LobbyBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Backrooms.ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Backrooms.ID);

    static final DeferredBlock<Block> WALLPAPER = block("wallpaper", wall());
    static final DeferredBlock<Block> WORN_WALLPAPER = block("worn_wallpaper", wall());
    static final DeferredBlock<Block> BASEBOARD = block("baseboard", wall());
    static final DeferredBlock<Block> CARPET = block("carpet", carpet(MapColor.SAND));
    static final DeferredBlock<Block> DAMP_CARPET = block("damp_carpet", carpet(MapColor.TERRACOTTA_YELLOW));
    static final DeferredBlock<Block> CEILING_TILE = block("ceiling_tile",
            Properties.of().mapColor(MapColor.WOOL).strength(0.5F).sound(SoundType.CALCITE));
    static final DeferredBlock<Block> FLUORESCENT_LIGHT = block("fluorescent_light",
            Properties.of().mapColor(MapColor.SAND).strength(0.4F).sound(SoundType.GLASS).lightLevel(state -> 15));
    static final DeferredBlock<Block> VENT = block("vent",
            Properties.of().mapColor(MapColor.METAL).strength(2.0F).sound(SoundType.METAL));
    static final DeferredBlock<Block> RED_WALLPAPER = block("red_wallpaper", wall().mapColor(MapColor.COLOR_RED));
    static final DeferredBlock<Block> RED_BASEBOARD = block("red_baseboard", wall().mapColor(MapColor.COLOR_RED));
    static final DeferredBlock<Block> RED_CARPET = block("red_carpet", carpet(MapColor.TERRACOTTA_RED));
    static final DeferredBlock<Block> RED_CEILING = block("red_ceiling",
            Properties.of().mapColor(MapColor.TERRACOTTA_RED).strength(0.5F).sound(SoundType.CALCITE));
    static final DeferredBlock<Block> RED_LIGHT = block("red_light",
            Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(0.4F).sound(SoundType.GLASS).lightLevel(state -> 14));
    static final DeferredBlock<Block> DUCT = block("duct",
            Properties.of().mapColor(MapColor.METAL).strength(2.0F).sound(SoundType.METAL));
    static final DeferredBlock<ScorchedCarpetBlock> SCORCHED_CARPET = BLOCKS.registerBlock("scorched_carpet",
            ScorchedCarpetBlock::new, carpet(MapColor.COLOR_BROWN));
    static final DeferredBlock<VentHatchBlock> VENT_HATCH = BLOCKS.registerBlock("vent_hatch", VentHatchBlock::new,
            Properties.of().mapColor(MapColor.METAL).strength(2.0F).sound(SoundType.METAL).noOcclusion()
                    .lightLevel(state -> state.getValue(VentHatchBlock.OPEN) ? 10 : 6));

    private static Properties wall() {
        return Properties.of().mapColor(MapColor.COLOR_YELLOW).strength(1.5F).sound(SoundType.WOOD);
    }

    private static Properties carpet(MapColor color) {
        return Properties.of().mapColor(color).strength(0.8F).sound(SoundType.WOOL);
    }

    private static DeferredBlock<Block> block(String name, Properties properties) {
        var block = BLOCKS.registerSimpleBlock(name, properties);
        ITEMS.registerSimpleBlockItem(block);
        return block;
    }

    static void register(IEventBus bus) {
        ITEMS.registerSimpleBlockItem(VENT_HATCH);
        ITEMS.registerSimpleBlockItem(SCORCHED_CARPET);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener(LobbyBlocks::addToTab);
    }

    private static void addToTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) {
            ITEMS.getEntries().forEach(item -> event.accept(item.get()));
        }
    }
}
