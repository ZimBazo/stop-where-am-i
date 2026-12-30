package swai.backrooms;

import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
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

/** Один участок плана занимает ровно 3 × 3 чанка. Соседние чанки загружать не нужно. */
final class LevelZeroGenerator extends ChunkGenerator {
    static final MapCodec<LevelZeroGenerator> CODEC = Biome.CODEC.fieldOf("biome")
            .xmap(LevelZeroGenerator::new, generator -> generator.biome);
    static final int WALK_Y = 64;
    private static final int BOTTOM = WALK_Y - 2;
    private static final int ROOF = WALK_Y + 4;
    private final Holder<Biome> biome;
    private volatile long seed;

    private LevelZeroGenerator(Holder<Biome> biome) {
        super(new FixedBiomeSource(biome));
        this.biome = biome;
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

    private char[][] plan(int x, int z) {
        return Lobby.region(seed, Math.floorDiv(x, Lobby.SIZE), Math.floorDiv(z, Lobby.SIZE));
    }

    private BlockState[] column(char[][] cells, int x, int z) {
        char cell = cells[Math.floorMod(z, Lobby.SIZE)][Math.floorMod(x, Lobby.SIZE)];
        boolean solid = cell == '#' || cell == 'p';
        // Вариации отделки зависят только от столбца, независимо от порядка загрузки чанков.
        long detail = Lobby.finish(seed, x, z);
        Block panel = detail % 17 == 0 ? LobbyBlocks.WORN_WALLPAPER.get() : LobbyBlocks.WALLPAPER.get();
        Block ceiling = cell == 'l' ? LobbyBlocks.FLUORESCENT_LIGHT.get()
                : !solid && detail % 251 == 0 ? LobbyBlocks.VENT.get() : LobbyBlocks.CEILING_TILE.get();
        Block carpet = cell == 'w' ? LobbyBlocks.DAMP_CARPET.get() : LobbyBlocks.CARPET.get();
        return new BlockState[] {
            Blocks.BEDROCK.defaultBlockState(),
            carpet.defaultBlockState(),
            (solid ? LobbyBlocks.BASEBOARD.get() : Blocks.AIR).defaultBlockState(),
            (solid ? panel : Blocks.AIR).defaultBlockState(),
            (solid ? LobbyBlocks.WALLPAPER.get() : Blocks.AIR).defaultBlockState(),
            ceiling.defaultBlockState(),
            Blocks.BEDROCK.defaultBlockState()
        };
    }

    @Override
    public CompletableFuture<ChunkAccess> fillFromNoise(Blender blender, RandomState random,
                                                        StructureManager structures, ChunkAccess chunk) {
        int startX = chunk.getPos().getMinBlockX();
        int startZ = chunk.getPos().getMinBlockZ();
        char[][] cells = plan(startX, startZ);
        var pos = new BlockPos.MutableBlockPos();
        var floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
        var surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
        for (int dz = 0; dz < 16; dz++) {
            for (int dx = 0; dx < 16; dx++) {
                int x = startX + dx, z = startZ + dz;
                var blocks = column(cells, x, z);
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
