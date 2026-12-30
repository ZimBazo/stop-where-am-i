package swai.backrooms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import swai.Lobby;
import swai.VentPlan;

/** Один участок плана занимает ровно 3 × 3 чанка. Соседние чанки загружать не нужно. */
final class LevelZeroGenerator extends ChunkGenerator {
    static final MapCodec<LevelZeroGenerator> CODEC = RecordCodecBuilder.mapCodec(builder ->
            builder.group(Biome.CODEC.fieldOf("biome").forGetter(g -> g.biome),
                    Codec.BOOL.optionalFieldOf("red_rooms", false).forGetter(g -> g.red))
                    .apply(builder, LevelZeroGenerator::new));
    static final int WALK_Y = 64;
    static final int DUCT_Y = WALK_Y - 4;
    private static final int BOTTOM = DUCT_Y - 2;
    private static final int ROOF = WALK_Y + 5;
    private final Holder<Biome> biome;
    private final boolean red;
    private volatile long seed;

    private LevelZeroGenerator(Holder<Biome> biome, boolean red) {
        super(new FixedBiomeSource(biome));
        this.biome = biome;
        this.red = red;
    }

    @Override
    protected MapCodec<LevelZeroGenerator> codec() {
        return CODEC;
    }

    @Override
    public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> sets, RandomState random, long seed) {
        // ChunkMap передаёт исходный сид мира до запуска задач генерации.
        this.seed = seed;
        return ChunkGeneratorStructureState.createForFlat(random, seed, biomeSource, Stream.empty());
    }

    private record Plan(char[][] cells, int highX, int highZ, boolean wide, VentPlan vent) {
        // Вытянутая высокая секция с двумя низкими перемычками даёт ориентир в коридорах.
        boolean raised(int x, int z) {
            int along = Math.abs(wide ? x - highX : z - highZ);
            int across = Math.abs(wide ? z - highZ : x - highX);
            return across <= 6 && along <= 14 && along != 7;
        }
    }

    private Plan plan(int x, int z) {
        int rx = Math.floorDiv(x, Lobby.SIZE), rz = Math.floorDiv(z, Lobby.SIZE);
        long profile = Lobby.finish(seed, rx, rz);
        char[][] cells = Lobby.region(seed, rx, rz);
        return new Plan(cells, 16 + (int) (profile & 15),
                16 + (int) ((profile >>> 4) & 15), (profile & 256) != 0,
                red ? null : VentPlan.choose(seed, rx, rz, cells));
    }

    private BlockState[] column(Plan plan, int x, int z) {
        int lx = Math.floorMod(x, Lobby.SIZE), lz = Math.floorMod(z, Lobby.SIZE);
        char cell = plan.cells[lz][lx];
        boolean solid = cell == '#' || cell == 'p';
        boolean raised = plan.raised(lx, lz);
        // Вариации отделки зависят только от столбца, независимо от порядка загрузки чанков.
        long detail = Lobby.finish(seed, x, z);
        Block wall = red ? LobbyBlocks.RED_WALLPAPER.get() : LobbyBlocks.WALLPAPER.get();
        Block base = red ? LobbyBlocks.RED_BASEBOARD.get() : LobbyBlocks.BASEBOARD.get();
        Block panel = !red && detail % 17 == 0 ? LobbyBlocks.WORN_WALLPAPER.get() : wall;
        Block tile = red ? LobbyBlocks.RED_CEILING.get() : LobbyBlocks.CEILING_TILE.get();
        Block lamp = red ? LobbyBlocks.RED_LIGHT.get() : LobbyBlocks.FLUORESCENT_LIGHT.get();
        Block ceiling = cell == 'l' ? lamp : !solid && detail % 251 == 0 ? LobbyBlocks.VENT.get() : tile;
        Block carpet = red ? LobbyBlocks.RED_CARPET.get()
                : cell == 'w' ? LobbyBlocks.DAMP_CARPET.get() : LobbyBlocks.CARPET.get();
        Block upper = solid ? wall : Blocks.AIR;
        // Вокруг воздуховода остаётся основание даже при разборе его металлической обшивки.
        var foundation = (red ? Blocks.AIR : Blocks.BEDROCK).defaultBlockState();
        BlockState[] blocks = {
            foundation, foundation, foundation, foundation,
            Blocks.BEDROCK.defaultBlockState(),
            carpet.defaultBlockState(),
            (solid ? base : Blocks.AIR).defaultBlockState(),
            (solid ? panel : Blocks.AIR).defaultBlockState(),
            upper.defaultBlockState(),
            (raised ? upper : ceiling).defaultBlockState(),
            (raised ? ceiling : tile).defaultBlockState(),
            Blocks.BEDROCK.defaultBlockState()
        };
        if (plan.vent != null) addDuct(blocks, plan.vent, lx, lz, solid);
        return blocks;
    }

    private static void addDuct(BlockState[] blocks, VentPlan vent, int x, int z, boolean solid) {
        int dx = x - vent.x(), dz = z - vent.z();
        int distance = Math.abs(dx) + Math.abs(dz);
        if (distance == 0) blocks[WALK_Y - 1 - BOTTOM] = LobbyBlocks.VENT_HATCH.get().defaultBlockState();
        if (distance == 1 && !solid) {
            blocks[WALK_Y - 1 - BOTTOM] = LobbyBlocks.SCORCHED_CARPET.get().defaultBlockState()
                    .setValue(ScorchedCarpetBlock.FACING, Direction.fromDelta(-dx, 0, -dz));
        }

        int along = dx * vent.dx() + dz * vent.dz();
        int across = Math.abs(dx * vent.dz() - dz * vent.dx());
        if (across > 1 || along < -1 || along > vent.length() + 1) return;
        // Стальной короб под сплошным перекрытием. Боковые стенки и оба торца замкнуты.
        var metal = LobbyBlocks.DUCT.get().defaultBlockState();
        boolean end = along == vent.length();
        boolean inside = across == 0 && along >= 0 && along <= vent.length();
        blocks[1] = inside && end ? LobbyBlocks.RED_CARPET.get().defaultBlockState() : metal;
        blocks[2] = inside ? Blocks.AIR.defaultBlockState()
                : along >= vent.length() - 1 ? LobbyBlocks.RED_WALLPAPER.get().defaultBlockState() : metal;
        blocks[3] = inside && (end || along == 0) ? LobbyBlocks.RED_LIGHT.get().defaultBlockState() : metal;
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random,
                                                        StructureManager structures, ChunkAccess chunk) {
        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        Plan plan = plan(startX, startZ);
        var pos = new BlockPos.MutableBlockPos();
        var floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        var surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int x = startX + dx, z = startZ + dz;
                var blocks = column(plan, x, z);
                for (int i = 0; i < blocks.length; i++) {
                    if (!blocks[i].isAir()) chunk.setBlockState(pos.set(x, BOTTOM + i, z), blocks[i], false);
                }
                // Во всех столбцах над потолком сплошное перекрытие.
                floor.update(dx, ROOF, dz, blocks[ROOF - BOTTOM]);
                surface.update(dx, ROOF, dz, blocks[ROOF - BOTTOM]);
            }
        }
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
        return new NoiseColumn(BOTTOM, column(plan(x, z), x, z));
    }

    @Override
    public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
        return ROOF + 1;
    }

    @Override public int getSpawnHeight(LevelHeightAccessor level) { return WALK_Y; }
    @Override public int getMinY() { return 0; }
    @Override public int getGenDepth() { return 128; }
    @Override public int getSeaLevel() { return 0; }

    // Внутри офиса не должно быть пещер, растительности и обычных обитателей биома.
    @Override public void applyCarvers(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes,
            StructureManager structures, ChunkAccess chunk, GenerationStep.Carving step) {}
    @Override public void buildSurface(WorldGenRegion region, StructureManager structures,
            RandomState random, ChunkAccess chunk) {}
    @Override public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structures) {}
    @Override public void spawnOriginalMobs(WorldGenRegion region) {}
    @Override public void addDebugScreenInfo(List<String> lines, RandomState random, BlockPos pos) {}
}
