package com.inf.farlands.mixin.threeInt;

import java.util.Map;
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
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.blending.BlendingData;

import com.inf.farlands.HashUtil;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkAccess.class)
public abstract class ChunkAccessMixin {

    @Unique
    private final Map<Integer, LevelChunkSection> allSections = new ConcurrentHashMap<>();

    @Unique
    private volatile LevelChunkSection[] windowSections = new LevelChunkSection[0];

    @Unique
    private static net.minecraft.core.Registry<Biome> cachedBiomeRegistry;

    @Unique
    public static net.minecraft.core.Registry<Biome> _getBiomeRegistry() {
        return cachedBiomeRegistry;
    }

    @Shadow
    public abstract int getSectionYFromSectionIndex(int index);

    @Shadow
    public abstract int getSectionIndexFromSectionY(int y);

    @Shadow
    public abstract int getMinSection();

    @Shadow
    public abstract int getMaxSection();

    @Shadow
    public abstract int getMinBuildHeight();

    @Shadow
    public abstract int getHeight();

    @Shadow
    public abstract int getMaxBuildHeight();

    @Shadow
    public abstract int getSectionIndex(int y);

    // ---------------- disable replaceMissingSections ----------------

    @Overwrite
    private static void replaceMissingSections(net.minecraft.core.Registry<Biome> biomeRegistry, LevelChunkSection[] sections) {
        // NO-OP: null sections stay null
    }

    // ---------------- redirect sections array size ----------------

    @Redirect(
        method = "<init>",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelHeightAccessor;getSectionsCount()I")
    )
    private int redirectSectionsCount(LevelHeightAccessor lha) {
        return Math.min(lha.getSectionsCount(), 48);
    }

    // ---------------- move sections to allSections after construction ----------------

    @Inject(
        method = "<init>(Lnet/minecraft/world/level/ChunkPos;Lnet/minecraft/world/level/chunk/UpgradeData;Lnet/minecraft/world/level/LevelHeightAccessor;Lnet/minecraft/core/Registry;J[Lnet/minecraft/world/level/chunk/LevelChunkSection;Lnet/minecraft/world/level/levelgen/blending/BlendingData;)V",
        at = @At("RETURN")
    )
    private void initAllSections(
        ChunkPos chunkPos,
        UpgradeData upgradeData,
        LevelHeightAccessor lha,
        net.minecraft.core.Registry<Biome> biomes,
        long inhabitedTime,
        LevelChunkSection[] sectionsParam,
        BlendingData blendingData,
        CallbackInfo ci
    ) {
        if (sectionsParam != null) {
            cachedBiomeRegistry = biomes;
            int fullCount = lha.getSectionsCount();
            for (int i = 0; i < sectionsParam.length && i < fullCount; i++) {
                if (sectionsParam[i] != null) {
                    int sectionY = getSectionYFromSectionIndex(i);
                    this.allSections.put(sectionY, sectionsParam[i]);
                }
            }
        }
        buildDefaultWindow();
    }

    private void buildDefaultWindow() {
        ChunkAccess self = (ChunkAccess) (Object) this;
        long key = self.getPos().toLong();
        int[] range = HashUtil.chunkRanges.get(key);
        if (range != null) {
            buildWindow(range[0], range[1]);
        } else {
            buildWindow(getMinSection(), getMaxSection() - 1);
        }
    }

    public void buildWindow(int sectionYMin, int sectionYMax) {
        if (sectionYMin > sectionYMax) return;
        int count = sectionYMax - sectionYMin + 1;
        LevelChunkSection[] win = new LevelChunkSection[count];
        for (int sy = sectionYMin; sy <= sectionYMax; sy++) {
            win[sy - sectionYMin] = this.allSections.get(sy);
        }
        this.windowSections = win;
    }

    // ---------------- getSections: return window ----------------

    @Overwrite
    public LevelChunkSection[] getSections() {
        return this.windowSections;
    }

    @Overwrite
    public LevelChunkSection getSection(int index) {
        return this.allSections.get(getSectionYFromSectionIndex(index));
    }

    // ---------------- getHighestFilledSectionIndex ----------------

    @Overwrite
    public int getHighestFilledSectionIndex() {
        int max = -1;
        for (Integer sy : this.allSections.keySet()) {
            int idx = getSectionIndexFromSectionY(sy);
            if (idx > max) max = idx;
        }
        return max;
    }

    // ---------------- getNoiseBiome: use getSection + CrashReport ----------------

    @Overwrite
    public Holder<Biome> getNoiseBiome(int x, int y, int z) {
        try {
            int j = getSectionIndex(QuartPos.toBlock(Mth.clamp(y,
                QuartPos.fromBlock(this.getMinBuildHeight()),
                QuartPos.fromBlock(this.getMinBuildHeight()) + QuartPos.fromBlock(this.getHeight()) - 1)));
            LevelChunkSection s = this.getSection(j);
            if (s != null) return s.getNoiseBiome(x & 3, y & 3, z & 3);
            return ChunkAccessMixin._getBiomeRegistry() != null
                ? ChunkAccessMixin._getBiomeRegistry().getHolderOrThrow(Biomes.PLAINS)
                : ((ChunkAccess) (Object) this).getLevel().registryAccess()
                    .registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        } catch (Throwable throwable) {
            CrashReport crashreport = CrashReport.forThrowable(throwable, "Getting biome");
            CrashReportCategory crashreportcategory = crashreport.addCategory("Biome being got");
            crashreportcategory.setDetail("Location", () -> CrashReportCategory.formatLocation(((ChunkAccess)(Object)this), x, y, z));
            throw new ReportedException(crashreport);
        }
    }

    // ---------------- isYSpaceEmpty ----------------

    @Overwrite
    public boolean isYSpaceEmpty(int startY, int endY) {
        if (startY < this.getMinBuildHeight()) startY = this.getMinBuildHeight();
        if (endY >= this.getMaxBuildHeight()) endY = this.getMaxBuildHeight() - 1;
        for (int i = startY; i <= endY; i += 16) {
            LevelChunkSection s = this.getSection(this.getSectionIndex(i));
            if (s != null && !s.hasOnlyAir()) return false;
        }
        return true;
    }

    // ---------------- isSectionEmpty ----------------

    @Overwrite
    public boolean isSectionEmpty(int y) {
        LevelChunkSection s = this.getSection(this.getSectionIndexFromSectionY(y));
        return s == null || s.hasOnlyAir();
    }

    // ---------------- findBlocks ----------------

    @Overwrite
    public void findBlocks(
        Predicate<BlockState> quickFilter,
        BiPredicate<BlockState, BlockPos> fineFilter,
        BiConsumer<BlockPos, BlockState> output
    ) {
        ChunkAccess self = (ChunkAccess) (Object) this;
        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
        for (int i = this.getMinSection(); i < this.getMaxSection(); i++) {
            LevelChunkSection s = this.getSection(this.getSectionIndexFromSectionY(i));
            if (s == null) continue;
            if (s.maybeHas(quickFilter)) {
                BlockPos origin = SectionPos.of(self.getPos(), i).origin();
                for (int x = 0; x < 16; x++)
                    for (int y = 0; y < 16; y++)
                        for (int z = 0; z < 16; z++) {
                            BlockState state = s.getBlockState(x, y, z);
                            mpos.setWithOffset(origin, x, y, z);
                            if (fineFilter.test(state, mpos)) output.accept(mpos, state);
                        }
            }
        }
    }

    // ---------------- fillBiomesFromNoise ----------------

    @Overwrite
    public void fillBiomesFromNoise(BiomeResolver resolver, Climate.Sampler sampler) {
        ChunkAccess self = (ChunkAccess) (Object) this;
        ChunkPos cpos = self.getPos();
        int i = QuartPos.fromBlock(cpos.getMinBlockX());
        int j = QuartPos.fromBlock(cpos.getMinBlockZ());
        LevelHeightAccessor lha = self.getHeightAccessorForGeneration();
        for (int k = lha.getMinSection(); k < lha.getMaxSection(); k++) {
            LevelChunkSection s = this.getSection(this.getSectionIndexFromSectionY(k));
            if (s == null) continue;
            int l = QuartPos.fromSection(k);
            s.fillBiomesFromNoise(resolver, sampler, i, l, j);
        }
    }
}
