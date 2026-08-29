package com.inf.farlands.terrain.decorated;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.annotation.Nullable;

import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.ReportedException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelTickAccess;
import net.minecraft.world.ticks.WorldGenTickAccess;

/**
 * DECORATED 阶段的地物放置区域：WorldGenLevel 实现，替代 vanilla WorldGenRegion。
 *
 * <p>mod 短路后 chunk 全是 FULL LevelChunk（无 StaticCache2D/ChunkStatus 依赖树），
 * 邻域依赖由 DecorationFiller.neighborsReady 保证（目标 chunk ±1 邻域全 CARVERS）——
 * 因此本区域固定以目标 chunk 为中心、写入半径 1（对齐 vanilla FEATURES step 的
 * blockStateWriteRadius(1)，ChunkPyramid L39）。
 *
 * <p>关键方法对照 vanilla WorldGenRegion：
 * - getChunk：±1 范围限制（越界抛 IllegalStateException，vanilla 抛 CrashReport 语义）——
 *   neighborsReady 已保证 ±1 已加载，feature 正常读写不越界
 * - ensureCanWrite：writeRadius=1（vanilla 的升级 Y 检查跳过——mod 无升级）
 * - setBlock：LevelChunk.setBlockState 无锁 3 参 + onBlockStateChange + BE（mod chunk 是
 *   LEVELCHUNK → 直接 newBlockEntity+setBlockEntity）+ postProcess（mod @Overwrite 空）；
 *   fsa 标脏由 LevelChunkSetBlockStateMixin 自动
 * - getHeight：FINAL_HEIGHTMAPS（CARVERS 后自研 prime 已就绪）
 * - getCarvingMask：经 CarvingMaskStorage 接口（CarvingMaskPlacement 洞穴内放矿）
 *
 * <p>线程：GenTask（genPool）内执行，同 chunk 串行（CHUNK_IN_FLIGHT 保证）；纯本地读写。
 */
public class FarLandsGenRegion implements WorldGenLevel {

    /** 写入半径，对齐 vanilla FEATURES step 的 blockStateWriteRadius(1)。 */
    private static final int WRITE_RADIUS = 1;

    private static final ResourceLocation WORLDGEN_REGION_RANDOM =
            ResourceLocation.withDefaultNamespace("worldgen_region_random");

    private final ServerLevel level;
    private final ChunkAccess center;
    private final long seed;
    private final LevelData levelData;
    private final RandomSource random;
    private final DimensionType dimensionType;
    private final WorldGenTickAccess<Block> blockTicks = new WorldGenTickAccess<>(p -> this.getChunk(p).getBlockTicks());
    private final WorldGenTickAccess<Fluid> fluidTicks = new WorldGenTickAccess<>(p -> this.getChunk(p).getFluidTicks());
    private final BiomeManager biomeManager;
    private final AtomicLong subTickCount = new AtomicLong();
    @Nullable
    private java.util.function.Supplier<String> currentlyGenerating;

    public FarLandsGenRegion(ServerLevel level, ChunkAccess center) {
        this.level = level;
        this.center = center;
        this.seed = level.getSeed();
        this.levelData = level.getLevelData();
        this.random = level.getChunkSource().randomState()
                .getOrCreateRandomFactory(WORLDGEN_REGION_RANDOM).at(center.getPos().getWorldPosition());
        this.dimensionType = level.dimensionType();
        this.biomeManager = new BiomeManager(this, BiomeManager.obfuscateSeed(this.seed));
    }

    public ChunkPos getCenter() {
        return this.center.getPos();
    }

    // ---- chunk 访问：±writeRadius 范围限制 ----

    @Override
    public ChunkAccess getChunk(int chunkX, int chunkZ) {
        return this.getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
    }

    @Nullable
    @Override
    public ChunkAccess getChunk(int x, int z, ChunkStatus chunkStatus, boolean requireChunk) {
        ChunkPos centerPos = this.center.getPos();
        if (Math.max(Math.abs(x - centerPos.x), Math.abs(z - centerPos.z)) > WRITE_RADIUS) {
            // feature 越界读：vanilla 抛 CrashReport（L129-143），这里同语义拒绝
            CrashReport crashreport = CrashReport.forThrowable(
                    new IllegalStateException("Requested chunk outside decoration radius during feature placement"),
                    "Exception decorating chunk");
            CrashReportCategory category = crashreport.addCategory("Chunk request details");
            category.setDetail("Requested chunk", () -> x + ", " + z);
            category.setDetail("Generating chunk", () -> centerPos.x + ", " + centerPos.z);
            throw new ReportedException(crashreport);
        }
        return this.level.getChunk(x, z, ChunkStatus.FULL, false);
    }

    @Override
    public boolean hasChunk(int chunkX, int chunkZ) {
        ChunkPos centerPos = this.center.getPos();
        return Math.max(Math.abs(chunkX - centerPos.x), Math.abs(chunkZ - centerPos.z)) <= WRITE_RADIUS;
    }

    // ---- 方块访问 ----

    @Override
    public BlockState getBlockState(BlockPos pos) {
        return this.getChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()))
                .getBlockState(pos);
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        return this.getChunk(pos).getFluidState(pos);
    }

    @Override
    public int getHeight(Heightmap.Types heightmapType, int x, int z) {
        return this.getChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z))
                .getHeight(heightmapType, x & 15, z & 15) + 1;
    }

    @Override
    public boolean ensureCanWrite(BlockPos pos) {
        ChunkPos centerPos = this.center.getPos();
        int i = SectionPos.blockToSectionCoord(pos.getX());
        int j = SectionPos.blockToSectionCoord(pos.getZ());
        return Math.abs(centerPos.x - i) <= WRITE_RADIUS && Math.abs(centerPos.z - j) <= WRITE_RADIUS;
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursionLeft) {
        if (!this.ensureCanWrite(pos)) {
            return false;
        }
        ChunkAccess chunkaccess = this.getChunk(pos);
        // 直写 section 5 参无锁（useLocks=false → getAndSetUnchecked）：LevelChunk.setBlockState
        // 3 参内部走 4 参 useLocks=true（PalettedContainer.getAndSet acquire）——genPool 线程与
        // 主线程 §5 section.write 并发写同一 section → Accessing PalettedContainer from multiple
        // threads（#114c 同款）。对齐 fill 的无锁直写模式；标脏由 DecorationFiller 升 DECORATED
        // 时 markSectionDirty 覆盖（绕过 LevelChunkSetBlockStateMixin 的标脏点）。
        LevelChunkSection section = chunkaccess.getSection(
                chunkaccess.getSectionIndexFromSectionY(pos.getY() >> 4));
        int rx = pos.getX() & 15;
        int ry = pos.getY() & 15;
        int rz = pos.getZ() & 15;
        BlockState blockstate = section.getBlockState(rx, ry, rz);
        section.setBlockState(rx, ry, rz, state, false);
        if (blockstate != null) {
            this.level.onBlockStateChange(pos, blockstate, state);
        }
        if (state.hasBlockEntity()) {
            // mod 短路后 chunk 是 LEVELCHUNK——直接建 BE（vanilla LEVELCHUNK 分支 L287-301）；
            // 非 LEVELCHUNK（理论不发生）兜底 DUMMY NBT
            if (chunkaccess instanceof LevelChunk lc) {
                BlockEntity be = ((EntityBlock) state.getBlock()).newBlockEntity(pos, state);
                if (be != null) {
                    lc.setBlockEntity(be);
                } else {
                    lc.removeBlockEntity(pos);
                }
            } else {
                CompoundTag tag = new CompoundTag();
                tag.putInt("x", pos.getX());
                tag.putInt("y", pos.getY());
                tag.putInt("z", pos.getZ());
                tag.putString("id", "DUMMY");
                chunkaccess.setBlockEntityNbt(tag);
            }
        } else if (blockstate != null && blockstate.hasBlockEntity()) {
            chunkaccess.removeBlockEntity(pos);
        }
        if (state.hasPostProcess(this, pos)) {
            chunkaccess.markPosForPostprocessing(pos); // mod ChunkAccessMixin @Overwrite 空
        }
        return true;
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        ChunkAccess chunkaccess = this.getChunk(pos);
        BlockEntity be = chunkaccess.getBlockEntity(pos);
        if (be != null) {
            return be;
        }
        CompoundTag tag = chunkaccess.getBlockEntityNbt(pos);
        if (tag != null) {
            if ("DUMMY".equals(tag.getString("id"))) {
                BlockState state = chunkaccess.getBlockState(pos);
                if (!state.hasBlockEntity()) {
                    return null;
                }
                be = ((EntityBlock) state.getBlock()).newBlockEntity(pos, state);
            } else {
                be = BlockEntity.loadStatic(pos, chunkaccess.getBlockState(pos), tag, this.level.registryAccess());
            }
            if (be != null) {
                chunkaccess.setBlockEntity(be);
                return be;
            }
        }
        return null;
    }

    @Override
    public boolean destroyBlock(BlockPos pos, boolean dropBlock, @Nullable Entity entity, int recursionLeft) {
        BlockState blockstate = this.getBlockState(pos);
        if (blockstate.isAir()) {
            return false;
        }
        if (dropBlock) {
            BlockEntity be = blockstate.hasBlockEntity() ? this.getBlockEntity(pos) : null;
            Block.dropResources(blockstate, this.level, pos, be, entity, ItemStack.EMPTY);
        }
        return this.setBlock(pos, Blocks.AIR.defaultBlockState(), 3, recursionLeft);
    }

    @Override
    public boolean removeBlock(BlockPos pos, boolean isMoving) {
        return this.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }

    // ---- 委托 ServerLevel / 生成期空实现 ----

    @Override
    public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> state) {
        return state.test(this.getBlockState(pos));
    }

    @Override
    public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> predicate) {
        return predicate.test(this.getFluidState(pos));
    }

    @Override
    public boolean addFreshEntity(Entity entity) {
        this.getChunk(SectionPos.blockToSectionCoord(entity.getBlockX()),
                SectionPos.blockToSectionCoord(entity.getBlockZ())).addEntity(entity);
        return true;
    }

    @Nullable
    @Override
    public Player getNearestPlayer(double x, double y, double z, double distance, Predicate<Entity> predicate) {
        return null;
    }

    @Override
    public int getSkyDarken() {
        return 0;
    }

    @Override
    public BiomeManager getBiomeManager() {
        return this.biomeManager;
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        return this.level.getUncachedNoiseBiome(x, y, z);
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return 1.0F;
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return this.level.getLightEngine();
    }

    @Override
    public WorldBorder getWorldBorder() {
        return this.level.getWorldBorder();
    }

    @Override
    public boolean isClientSide() {
        return false;
    }

    @Override
    public ServerLevel getLevel() {
        return this.level;
    }

    @Override
    public RegistryAccess registryAccess() {
        return this.level.registryAccess();
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return this.level.enabledFeatures();
    }

    @Override
    public LevelData getLevelData() {
        return this.levelData;
    }

    @Override
    public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) {
        if (!this.hasChunk(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()))) {
            throw new RuntimeException("We are asking a region for a chunk out of bound");
        }
        return new DifficultyInstance(this.level.getDifficulty(), this.level.getDayTime(), 0L, this.level.getMoonBrightness());
    }

    @Nullable
    @Override
    public MinecraftServer getServer() {
        return this.level.getServer();
    }

    @Override
    public ChunkSource getChunkSource() {
        return this.level.getChunkSource();
    }

    @Override
    public long getSeed() {
        return this.seed;
    }

    @Override
    public long dayTime() {
        return this.level.dayTime();
    }

    @Override
    public LevelTickAccess<Block> getBlockTicks() {
        return this.blockTicks;
    }

    @Override
    public LevelTickAccess<Fluid> getFluidTicks() {
        return this.fluidTicks;
    }

    @Override
    public int getSeaLevel() {
        return this.level.getSeaLevel();
    }

    @Override
    public RandomSource getRandom() {
        return this.random;
    }

    @Override
    public void playSound(@Nullable Player player, BlockPos pos, SoundEvent sound, SoundSource category, float volume, float pitch) {
    }

    @Override
    public void addParticle(ParticleOptions particleData, double x, double y, double z, double xSpeed, double ySpeed, double zSpeed) {
    }

    @Override
    public void levelEvent(@Nullable Player player, int type, BlockPos pos, int data) {
    }

    @Override
    public void gameEvent(Holder<GameEvent> gameEvent, Vec3 pos, GameEvent.Context context) {
    }

    @Override
    public DimensionType dimensionType() {
        return this.dimensionType;
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> entityTypeTest, AABB bounds, Predicate<? super T> predicate) {
        return Collections.emptyList();
    }

    @Override
    public List<Entity> getEntities(@Nullable Entity entity, AABB boundingBox, @Nullable Predicate<? super Entity> predicate) {
        return Collections.emptyList();
    }

    @Override
    public List<Player> players() {
        return Collections.emptyList();
    }

    @Override
    public int getMinBuildHeight() {
        return this.level.getMinBuildHeight();
    }

    @Override
    public int getHeight() {
        return this.level.getHeight();
    }

    @Override
    public long nextSubTickCount() {
        return this.subTickCount.getAndIncrement();
    }

    @Override
    public void setCurrentlyGenerating(@Nullable java.util.function.Supplier<String> currentlyGenerating) {
        this.currentlyGenerating = currentlyGenerating;
    }
}
