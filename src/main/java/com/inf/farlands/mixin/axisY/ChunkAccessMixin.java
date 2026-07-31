package com.inf.farlands.mixin.axisY;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.ReportedException;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.blending.BlendingData;
import net.minecraft.core.Registry;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import org.slf4j.Logger;

@Mixin(ChunkAccess.class)
public abstract class ChunkAccessMixin {

    @Unique
    private final Map<Integer, LevelChunkSection> allSections = new ConcurrentHashMap<>();

    @Unique
    private volatile LevelChunkSection[] windowSections = new LevelChunkSection[0];

    @Shadow
    private Map<Heightmap.Types, Heightmap> heightmaps;

    @Redirect(method = "<init>(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/UpgradeData;Lnet/minecraft/world/level/LevelHeightAccessor;Lnet/minecraft/core/Registry;J[Lnet/minecraft/world/level/chunk/LevelChunkSection;Lnet/minecraft/world/level/levelgen/blending/BlendingData;)V", at = @At(value = "INVOKE", target = "Lorg/slf4j/Logger;warn(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)V"), require = 0)
    private void suppressSectionMismatchWarn(Logger logger, String msg, Object a, Object b) {
        // suppress "Could not set level chunk sections, array length is X instead of Y"
    }

    @Unique
    private int windowMinY = 4;

    /** Last minSection for which SURFACE+ABD+LIGHT completed. {@link Integer#MIN_VALUE} = never. */
    @Unique
    private int pipelineWindowMinY = Integer.MIN_VALUE;

    /** Section Ys that have completed NOISE fill. Prevents re-fill after ABD cross-chunk spill. */
    @Unique
    private final Set<Integer> noiseFilledSections = new HashSet<>();

    @Unique
    private Registry<Biome> biomeRegistry;

    private static final Field F_SECTIONS;
    static {
        try {
            F_SECTIONS = ChunkAccess.class.getDeclaredField("sections");
            F_SECTIONS.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Shadow
    protected LevelHeightAccessor levelHeightAccessor;

    public LevelHeightAccessor _getLevelHeightAccessor() {
        return this.levelHeightAccessor;
    }

    // helpers: LevelChunk uses windowMinY, ProtoChunk uses ServerLevel
    private int _yFromIndex(int idx) {
        if ((Object) this instanceof net.minecraft.world.level.chunk.LevelChunk) {
            return this.windowMinY + idx;
        }
        return this.levelHeightAccessor.getSectionYFromSectionIndex(idx);
    }

    private int _indexFromY(int y) {
        if ((Object) this instanceof net.minecraft.world.level.chunk.LevelChunk) {
            return y - this.windowMinY;
        }
        return this.levelHeightAccessor.getSectionIndexFromSectionY(y);
    }

    private int _minSection() {
        return this.levelHeightAccessor.getMinSection();
    }

    private int _maxSection() {
        return this.levelHeightAccessor.getMaxSection();
    }

    private int _maxBuild() {
        return this.levelHeightAccessor.getMaxBuildHeight();
    }

    private int _sectIdx(int y) {
        return this.levelHeightAccessor.getSectionIndex(y);
    }

    // ---------------- disable replaceMissingSections ----------------

    @SuppressWarnings("null")
    @Overwrite
    private static void replaceMissingSections(Registry<Biome> biomeRegistry,
            LevelChunkSection[] sections) {
        for (int i = 0; i < sections.length; i++) {
            if (sections[i] == null) {
                sections[i] = new LevelChunkSection(biomeRegistry);
            }
        }
    }

    // ---------------- redirect sections array size ----------------

    // Replaced by LevelHeightAccessorMixin — getSectionsCount returns window size
    // globally

    // ---------------- move sections to allSections ----------------

    @Inject(method = "<init>(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/UpgradeData;Lnet/minecraft/world/level/LevelHeightAccessor;Lnet/minecraft/core/Registry;J[Lnet/minecraft/world/level/chunk/LevelChunkSection;Lnet/minecraft/world/level/levelgen/blending/BlendingData;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelHeightAccessor;getSectionsCount()I"))
    private void initWindowEarly(ChunkPos chunkPos, UpgradeData upgradeData, LevelHeightAccessor lha, Registry<Biome> biomes, long inhabitedTime, LevelChunkSection[] sectionsParam, BlendingData blendingData, CallbackInfo ci) {
        if (!((Object) this instanceof net.minecraft.world.level.chunk.ProtoChunk)) {
            this.biomeRegistry = biomes;
            this.windowMinY = -4;
            buildWindow(-4, -4);
        }
    }

    @Inject(method = "<init>(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/UpgradeData;Lnet/minecraft/world/level/LevelHeightAccessor;Lnet/minecraft/core/Registry;J[Lnet/minecraft/world/level/chunk/LevelChunkSection;Lnet/minecraft/world/level/levelgen/blending/BlendingData;)V", at = @At("RETURN"))
    private void initAllSections(
            ChunkPos chunkPos,
            UpgradeData upgradeData,
            LevelHeightAccessor lha,
            Registry<Biome> biomes,
            long inhabitedTime,
            LevelChunkSection[] sectionsParam,
            BlendingData blendingData,
            CallbackInfo ci) {
        this.biomeRegistry = biomes;
        if (sectionsParam != null) {
            int fullCount = lha.getSectionsCount();
            for (int i = 0; i < sectionsParam.length && i < fullCount; i++) {
                if (sectionsParam[i] != null) {
                    this.allSections.put(lha.getSectionYFromSectionIndex(i), sectionsParam[i]);
                }
            }
        }
        buildDefaultWindow();
    }

    private void buildDefaultWindow() {
        if ((Object) this instanceof net.minecraft.world.level.chunk.ProtoChunk) {
            buildWindow(4, 4);
        } else {
            buildWindow(_minSection(), _minSection());
        }
    }

    public void buildWindow(int sectionYMin, int sectionYMax) {
        if (sectionYMin > sectionYMax) {
            return;
        }
        int count = sectionYMax - sectionYMin + 1;
        this.windowMinY = sectionYMin;
        LevelChunkSection[] win = new LevelChunkSection[count];
        for (int sy = sectionYMin; sy <= sectionYMax; sy++) {
            int idx = _indexFromY(sy);
            LevelChunkSection s = this.getSection(idx);
            win[sy - sectionYMin] = s;
            try {
                LevelChunkSection[] arr = (LevelChunkSection[]) F_SECTIONS.get(this);
                if (idx >= 0 && idx < arr.length && arr[idx] != s) {
                    arr[idx] = s;
                }
            } catch (Exception ignored) {
            }
        }
        this.windowSections = win;
    }

    // ---------------- getSections / getSection ----------------

    @Overwrite
    public LevelChunkSection[] getSections() {
        return this.windowSections;
    }

    @SuppressWarnings("null")
    @Overwrite
    public LevelChunkSection getSection(int index) {
        int sy = _yFromIndex(index);
        LevelChunkSection s = this.allSections.get(sy);
        if (s == null) {
            s = new LevelChunkSection(this.biomeRegistry);
            this.allSections.put(sy, s);
        }
        try {
            LevelChunkSection[] arr = (LevelChunkSection[]) F_SECTIONS.get(this);
            if (index >= 0 && index < arr.length) {
                arr[index] = s;
            }
        } catch (Exception ignored) {
        }
        return s;
    }

    // ---------------- getHighestFilledSectionIndex ----------------

    @Overwrite
    public int getHighestFilledSectionIndex() {
        int max = -1;
        if ((Object) this instanceof net.minecraft.world.level.chunk.ProtoChunk) {
            // ProtoChunk: getSections() returns 1-section window.
            // Use allSections keys directly to find the highest filled section Y.
            for (Integer sy : this.allSections.keySet()) {
                if (sy > max) max = sy;
            }
            return max == -1 ? -1 : _indexFromY(max);
        }
        int sectionsCount = this.getSections().length;
        for (Integer sy : this.allSections.keySet()) {
            int idx = _indexFromY(sy);
            if (idx >= 0 && idx < sectionsCount && idx > max) {
                max = idx;
            }
        }
        return max;
    }

    // ---------------- getNoiseBiome ----------------

    @SuppressWarnings("null")
    @Overwrite
    public Holder<Biome> getNoiseBiome(int x, int y, int z) {
        try {
            int j = _sectIdx(QuartPos.toBlock(Mth.clamp(y,
                    QuartPos.fromBlock(this.levelHeightAccessor.getMinBuildHeight()),
                    QuartPos.fromBlock(this.levelHeightAccessor.getMinBuildHeight())
                            + QuartPos.fromBlock(this.levelHeightAccessor.getHeight()) - 1)));
            LevelChunkSection s = this.getSection(j);
            if (s != null) {
                return s.getNoiseBiome(x & 3, y & 3, z & 3);
            }

            return this.biomeRegistry != null
                    ? this.biomeRegistry.getHolderOrThrow(Biomes.PLAINS)
                    : ((ChunkAccess) (Object) this)
                            .getLevel()
                            .registryAccess()
                            .registryOrThrow(Registries.BIOME)
                            .getHolderOrThrow(Biomes.PLAINS);

        } catch (Throwable throwable) {
            CrashReport crashreport = CrashReport.forThrowable(throwable, "Getting biome");
            CrashReportCategory crashreportcategory = crashreport.addCategory("Biome being got");
            crashreportcategory.setDetail("Location",
                    () -> CrashReportCategory.formatLocation(((ChunkAccess) (Object) this), x, y, z));
            throw new ReportedException(crashreport);
        }
    }

    // ---------------- isYSpaceEmpty ----------------

    @Overwrite
    public boolean isYSpaceEmpty(int startY, int endY) {
        if (startY < this.levelHeightAccessor.getMinBuildHeight()) {
            startY = this.levelHeightAccessor.getMinBuildHeight();
        }
        if (endY >= _maxBuild()) {
            endY = _maxBuild() - 1;
        }
        for (int i = startY; i <= endY; i += 16) {
            LevelChunkSection s = this.getSection(_sectIdx(i));
            if (s != null && !s.hasOnlyAir()) {
                return false;
            }
        }
        return true;
    }

    // ---------------- isSectionEmpty ----------------

    @Overwrite
    public boolean isSectionEmpty(int y) {
        LevelChunkSection s = this.getSection(_indexFromY(y));
        return s == null || s.hasOnlyAir();
    }

    // ---------------- getHeight ----------------

    @SuppressWarnings("null")
    @Overwrite
    public int getHeight(Heightmap.Types type, int x, int z) {
        ChunkAccess self = (ChunkAccess) (Object) this;
        Heightmap heightmap = this.heightmaps.get(type);
        if (heightmap == null) {
            Heightmap.primeHeightmaps(self, EnumSet.of(type));
            heightmap = this.heightmaps.get(type);
        }
        return heightmap.getFirstAvailable(x & 15, z & 15) - 1;
    }

    // ---------------- findBlocks ----------------

    @SuppressWarnings("null")
    @Overwrite
    public void findBlocks(
            Predicate<BlockState> quickFilter,
            BiPredicate<BlockState, BlockPos> fineFilter,
            BiConsumer<BlockPos, BlockState> output) {
        ChunkAccess self = (ChunkAccess) (Object) this;
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
        for (int i = _minSection(); i < _maxSection(); i++) {
            LevelChunkSection s = this.getSection(_indexFromY(i));
            if (s == null) {
                continue;
            }
            if (s.maybeHas(quickFilter)) {
                BlockPos origin = SectionPos.of(self.getPos(), i).origin();
                for (int x = 0; x < 16; x++)
                    for (int y = 0; y < 16; y++)
                        for (int z = 0; z < 16; z++) {
                            BlockState state = s.getBlockState(x, y, z);
                            mpos.setWithOffset(origin, x, y, z);
                            if (fineFilter.test(state, mpos)) {
                                output.accept(mpos, state);
                            }
                        }
            }
        }
    }

    // ---------------- suppress post-processing on LevelChunk ----------------

    @Overwrite
    public void markPosForPostprocessing(BlockPos pos) {
        // LevelChunk doesn't support post-processing; silently ignore.
    }

    // ---------------- fillBiomesFromNoise ----------------

    @SuppressWarnings("null")
    @Overwrite
    public void fillBiomesFromNoise(BiomeResolver resolver, Climate.Sampler sampler) {
        ChunkAccess self = (ChunkAccess) (Object) this;
        ChunkPos cpos = self.getPos();
        int i = QuartPos.fromBlock(cpos.getMinBlockX());
        int j = QuartPos.fromBlock(cpos.getMinBlockZ());
        LevelHeightAccessor lha = self.getHeightAccessorForGeneration();
        for (int k = lha.getMinSection(); k < lha.getMaxSection(); k++) {
            LevelChunkSection s = this.getSection(_indexFromY(k));
            if (s == null) {
                continue;
            }
            int l = QuartPos.fromSection(k);
            s.fillBiomesFromNoise(resolver, sampler, i, l, j);
        }
    }
}
