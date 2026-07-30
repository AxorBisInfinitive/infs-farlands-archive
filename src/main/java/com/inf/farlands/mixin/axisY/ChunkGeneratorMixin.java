package com.inf.farlands.mixin.axisY;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import net.minecraft.CrashReport;
import net.minecraft.ReportedException;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeGenerationSettings;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.core.Registry;

import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.objects.ObjectArraySet;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorMixin {

    @Shadow
    private Supplier<List<FeatureSorter.StepFeatureData>> featuresPerStep;

    @Shadow
    private BiomeSource biomeSource;

    @Shadow
    private Function<Holder<Biome>, BiomeGenerationSettings> generationSettingsGetter;

    @SuppressWarnings("null")
    @Overwrite
    public void applyBiomeDecoration(WorldGenLevel level, ChunkAccess chunk, StructureManager structureManager) {
        ChunkPos chunkpos = chunk.getPos();
        if (!SharedConstants.debugVoidTerrain(chunkpos)) {
            // When called on a LevelChunk (fillWindowSections), wrap level
            // so feature setBlock doesn't trigger client sync packets.
            if (chunk instanceof net.minecraft.world.level.chunk.LevelChunk) {
                level = wrapNoSync(level);
            }
            final WorldGenLevel genLevel = level;
            int genSection = chunk.getMinSection();
            if (chunk instanceof net.minecraft.world.level.chunk.LevelChunk lc) {
                net.minecraft.world.level.Level lvl = lc.getLevel();
                if (lvl != null) genSection = lvl.getMinSection();
            }
            SectionPos sectionpos = SectionPos.of(chunkpos, genSection);
            BlockPos blockpos = sectionpos.origin();
            Registry<Structure> registry = level.registryAccess()
                    .registryOrThrow(Registries.STRUCTURE);
            Map<Integer, List<Structure>> map = registry.stream()
                    .collect(Collectors.groupingBy(s -> s.step().ordinal()));
            List<FeatureSorter.StepFeatureData> list = this.featuresPerStep.get();
            WorldgenRandom worldgenrandom = new WorldgenRandom(
                    new XoroshiroRandomSource(RandomSupport.generateUniqueSeed()));
            long i = worldgenrandom.setDecorationSeed(level.getSeed(), blockpos.getX(), blockpos.getZ());
            ObjectArraySet<Holder<Biome>> set = new ObjectArraySet<>();
            ChunkPos.rangeClosed(sectionpos.chunk(), 1).forEach(p -> {
                ChunkAccess ca = genLevel.getChunk(p.x, p.z);
                for (LevelChunkSection s : getAllSectionsOrWindow(ca)) {
                    if (s == null) {
                        continue;
                    }
                    s.getBiomes().getAll(set::add);
                }
            });
            set.retainAll(this.biomeSource.possibleBiomes());
            int j = list.size();

            try {
                Registry<PlacedFeature> registry1 = level.registryAccess()
                        .registryOrThrow(Registries.PLACED_FEATURE);
                int i1 = Math.max(GenerationStep.Decoration.values().length, j);

                for (int k = 0; k < i1; k++) {
                    if (!structureManager.shouldGenerateStructures()) {
                        continue;
                    }
                    int l = 0;
                    for (Structure structure : map.getOrDefault(k, Collections.emptyList())) {
                        worldgenrandom.setFeatureSeed(i, l, k);
                        Supplier<String> supplier = () -> registry.getResourceKey(structure).map(Object::toString)
                                .orElseGet(structure::toString);
                        try {
                            level.setCurrentlyGenerating(supplier);
                            structureManager
                                    .startsForStructure(sectionpos, structure)
                                    .forEach(s1 -> s1.placeInChunk(
                                            genLevel,
                                            structureManager,
                                            (ChunkGenerator) (Object) this,
                                            worldgenrandom,
                                            getWritableArea(chunk),
                                            chunkpos));
                        } catch (Exception exception) {
                            CrashReport crashreport1 = CrashReport.forThrowable(exception, "Feature placement");
                            crashreport1.addCategory("Feature").setDetail("Description", supplier::get);
                            throw new ReportedException(crashreport1);
                        }
                        l++;
                    }

                    if (k >= j) {
                        continue;
                    }

                    IntSet intset = new IntArraySet();
                    for (Holder<Biome> holder : set) {
                        List<HolderSet<PlacedFeature>> list1 = this.generationSettingsGetter.apply(holder)
                                .features();
                        if (k < list1.size()) {
                            HolderSet<PlacedFeature> holderset = list1.get(k);
                            FeatureSorter.StepFeatureData d = list.get(k);
                            holderset.stream().map(Holder::value)
                                    .forEach(f -> intset.add(d.indexMapping().applyAsInt(f)));
                        }
                    }

                    int j1 = intset.size();
                    int[] aint = intset.toIntArray();
                    Arrays.sort(aint);
                    FeatureSorter.StepFeatureData featuresorter$stepfeaturedata = list.get(k);
                    for (int k1 = 0; k1 < j1; k1++) {
                        int l1 = aint[k1];
                        PlacedFeature placedfeature = featuresorter$stepfeaturedata.features().get(l1);
                        Supplier<String> supplier1 = () -> registry1.getResourceKey(placedfeature)
                                .map(Object::toString).orElseGet(placedfeature::toString);
                        worldgenrandom.setFeatureSeed(i, l1, k);
                        try {
                            level.setCurrentlyGenerating(supplier1);
                            placedfeature.placeWithBiomeCheck(level, (ChunkGenerator) (Object) this, worldgenrandom,
                                    blockpos);
                        } catch (Exception exception1) {
                            CrashReport crashreport2 = CrashReport.forThrowable(exception1, "Feature placement");
                            crashreport2.addCategory("Feature").setDetail("Description", supplier1::get);
                            throw new ReportedException(crashreport2);
                        }
                    }
                }
                level.setCurrentlyGenerating(null);
            } catch (Exception exception2) {
                CrashReport crashreport = CrashReport.forThrowable(exception2, "Biome decoration");
                crashreport.addCategory("Generation").setDetail("CenterX", chunkpos.x).setDetail("CenterZ", chunkpos.z)
                        .setDetail("Decoration Seed", i);
                throw new ReportedException(crashreport);
            }
        }
    }

    @Shadow
    private static BoundingBox getWritableArea(ChunkAccess chunk) {
        throw new AbstractMethodError();
    }

    /**
     * Wrap a ServerLevel-backed WorldGenLevel so feature block placements
     * don't trigger client sync packets.  ProtoChunk features use
     * WorldGenRegion (no client sync); fillWindowSections passes ServerLevel
     * which syncs every setBlock, causing the allChanged loop at extreme Y.
     */
    private static WorldGenLevel wrapNoSync(WorldGenLevel delegate) {
        return new WorldGenLevel() {
            final net.minecraft.server.level.ServerLevel sl =
                    (net.minecraft.server.level.ServerLevel) delegate;

            public boolean setBlock(BlockPos p, net.minecraft.world.level.block.state.BlockState s, int f, int r) {
                return sl.setBlock(p, s, 0, r);
            }
            public boolean removeBlock(BlockPos p, boolean moving) { return sl.removeBlock(p, moving); }
            public boolean destroyBlock(BlockPos p, boolean drop, @javax.annotation.Nullable net.minecraft.world.entity.Entity e, int r) { return sl.destroyBlock(p, drop, e, r); }

            public long getSeed() { return sl.getSeed(); }
            public net.minecraft.server.level.ServerLevel getLevel() { return sl; }
            public long nextSubTickCount() { return sl.nextSubTickCount(); }
            public net.minecraft.world.ticks.LevelTickAccess<net.minecraft.world.level.block.Block> getBlockTicks() { return sl.getBlockTicks(); }
            public net.minecraft.world.ticks.LevelTickAccess<net.minecraft.world.level.material.Fluid> getFluidTicks() { return sl.getFluidTicks(); }
            public net.minecraft.world.level.storage.LevelData getLevelData() { return sl.getLevelData(); }
            public net.minecraft.world.DifficultyInstance getCurrentDifficultyAt(BlockPos p) { return sl.getCurrentDifficultyAt(p); }
            public net.minecraft.server.MinecraftServer getServer() { return sl.getServer(); }
            public net.minecraft.world.level.chunk.ChunkSource getChunkSource() { return sl.getChunkSource(); }
            public net.minecraft.util.RandomSource getRandom() { return sl.getRandom(); }
            public void playSound(net.minecraft.world.entity.player.Player pl, BlockPos p, net.minecraft.sounds.SoundEvent e, net.minecraft.sounds.SoundSource s, float v, float pt) { sl.playSound(pl, p, e, s, v, pt); }
            public void addParticle(net.minecraft.core.particles.ParticleOptions o, double x, double y, double z, double xs, double ys, double zs) { sl.addParticle(o, x, y, z, xs, ys, zs); }
            public void levelEvent(net.minecraft.world.entity.player.Player pl, int t, BlockPos p, int d) { sl.levelEvent(pl, t, p, d); }
            public void gameEvent(net.minecraft.core.Holder<net.minecraft.world.level.gameevent.GameEvent> e, net.minecraft.world.phys.Vec3 v, net.minecraft.world.level.gameevent.GameEvent.Context c) { sl.gameEvent(e, v, c); }

            public net.minecraft.world.level.block.state.BlockState getBlockState(BlockPos p) { return sl.getBlockState(p); }
            public net.minecraft.world.level.material.FluidState getFluidState(BlockPos p) { return sl.getFluidState(p); }
            @javax.annotation.Nullable public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos p) { return sl.getBlockEntity(p); }
            public int getLightEmission(BlockPos p) { return sl.getLightEmission(p); }
            public int getMaxLightLevel() { return sl.getMaxLightLevel(); }
            public int getMaxBuildHeight() { return sl.getMaxBuildHeight(); }
            public int getMinBuildHeight() { return sl.getMinBuildHeight(); }
            public int getHeight() { return sl.getHeight(); }
            public java.util.List<net.minecraft.world.entity.Entity> getEntities(@javax.annotation.Nullable net.minecraft.world.entity.Entity e, net.minecraft.world.phys.AABB a, java.util.function.Predicate<? super net.minecraft.world.entity.Entity> pr) { return sl.getEntities(e, a, pr); }
            public <T extends net.minecraft.world.entity.Entity> java.util.List<T> getEntities(net.minecraft.world.level.entity.EntityTypeTest<net.minecraft.world.entity.Entity, T> t, net.minecraft.world.phys.AABB a, java.util.function.Predicate<? super T> pr) { return sl.getEntities(t, a, pr); }
            public java.util.List<net.minecraft.world.phys.shapes.VoxelShape> getEntityCollisions(@javax.annotation.Nullable net.minecraft.world.entity.Entity e, net.minecraft.world.phys.AABB a) { return sl.getEntityCollisions(e, a); }
            public boolean isUnobstructed(@javax.annotation.Nullable net.minecraft.world.entity.Entity e, net.minecraft.world.phys.shapes.VoxelShape s) { return sl.isUnobstructed(e, s); }
            public net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> getBiome(BlockPos p) { return sl.getBiome(p); }
            public net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> getNoiseBiome(int x, int y, int z) { return sl.getNoiseBiome(x, y, z); }
            public net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> getUncachedNoiseBiome(int x, int y, int z) { return sl.getUncachedNoiseBiome(x, y, z); }
            public int getSeaLevel() { return sl.getSeaLevel(); }
            public boolean hasChunk(int x, int z) { return sl.hasChunk(x, z); }
            public ChunkAccess getChunk(int x, int z) { return sl.getChunk(x, z); }
            @javax.annotation.Nullable public ChunkAccess getChunk(int x, int z, net.minecraft.world.level.chunk.status.ChunkStatus s, boolean b) { return sl.getChunk(x, z, s, b); }
            public net.minecraft.world.level.lighting.LevelLightEngine getLightEngine() { return sl.getLightEngine(); }
            public BlockPos getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types t, BlockPos p) { return sl.getHeightmapPos(t, p); }
            public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types t, int x, int z) { return sl.getHeight(t, x, z); }
            public net.minecraft.world.level.dimension.DimensionType dimensionType() { return sl.dimensionType(); }
            public boolean isClientSide() { return sl.isClientSide(); }
            public int getSkyDarken() { return sl.getSkyDarken(); }
            public boolean isEmptyBlock(BlockPos p) { return sl.isEmptyBlock(p); }
            public boolean canSeeSky(BlockPos p) { return sl.canSeeSky(p); }
            public float getShade(net.minecraft.core.Direction d, boolean b) { return sl.getShade(d, b); }
            public int getBlockTint(BlockPos p, net.minecraft.world.level.ColorResolver r) { return sl.getBlockTint(p, r); }
            public boolean isFluidAtPosition(BlockPos p, java.util.function.Predicate<net.minecraft.world.level.material.FluidState> pr) { return sl.isFluidAtPosition(p, pr); }
            public boolean isStateAtPosition(BlockPos p, java.util.function.Predicate<net.minecraft.world.level.block.state.BlockState> pr) { return sl.isStateAtPosition(p, pr); }
            @javax.annotation.Nullable public net.minecraft.world.level.BlockGetter getChunkForCollisions(int x, int z) { return sl.getChunkForCollisions(x, z); }
            public java.util.List<? extends net.minecraft.world.entity.player.Player> players() { return sl.players(); }
            public boolean isAreaLoaded(BlockPos center, int radius) { return sl.isAreaLoaded(center, radius); }
            public net.minecraft.world.flag.FeatureFlagSet enabledFeatures() { return sl.enabledFeatures(); }
            public net.minecraft.core.RegistryAccess registryAccess() { return sl.registryAccess(); }
            public net.minecraft.world.level.border.WorldBorder getWorldBorder() { return sl.getWorldBorder(); }
            public net.minecraft.world.level.biome.BiomeManager getBiomeManager() { return sl.getBiomeManager(); }
        };
    }

    /**
     * Collect biomes from allSections (full data) when available,
     * falling back to getSections() (window) for chunks without
     * the axisY allSections field (e.g. ProtoChunk during doFill).
     * This ensures surface biomes are included even when the
     * chunk's window is at extreme Y.
     */
    @SuppressWarnings("unchecked")
    private static Iterable<LevelChunkSection> getAllSectionsOrWindow(ChunkAccess ca) {
        try {
            java.lang.reflect.Field f = ChunkAccess.class.getDeclaredField("allSections");
            f.setAccessible(true);
            java.util.Map<Integer, LevelChunkSection> all =
                    (java.util.Map<Integer, LevelChunkSection>) f.get(ca);
            if (all != null) return all.values();
        } catch (Exception ignored) {
        }
        return java.util.Arrays.asList(ca.getSections());
    }
}
