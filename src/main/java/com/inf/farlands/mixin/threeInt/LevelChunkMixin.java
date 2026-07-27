package com.inf.farlands.mixin.threeInt;

import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.ReportedException;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;

import java.util.Map;
import java.util.function.Consumer;

import net.minecraft.server.level.ServerLevel;

import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {

    @Unique
    private static LevelHeightAccessor getLHA(ChunkAccess ca) {
        try {
            java.lang.reflect.Field f = ChunkAccess.class.getDeclaredField("levelHeightAccessor");
            f.setAccessible(true);
            return (LevelHeightAccessor) f.get(ca);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Unique
    private static net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome> getBiomeRegistry() {
        try {
            java.lang.reflect.Field f = ChunkAccess.class.getDeclaredField("cachedBiomeRegistry");
            f.setAccessible(true);
            @SuppressWarnings("unchecked")
            net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome> r =
                (net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome>) f.get(null);
            return r;
        } catch (Exception e) {
            throw new RuntimeException("Cannot access cachedBiomeRegistry", e);
        }
    }

    // ---------------- ProtoChunk → LevelChunk section transfer ----------------

    @SuppressWarnings("unchecked")
    @Inject(
        method = "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ProtoChunk;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;)V",
        at = @At("TAIL")
    )
    private void transferAllSections(ServerLevel level, ProtoChunk protoChunk,
                                      LevelChunk.PostLoadProcessor postLoad, CallbackInfo ci) {
        try {
            java.lang.reflect.Field f = ChunkAccess.class.getDeclaredField("allSections");
            f.setAccessible(true);
            Map<Integer, LevelChunkSection> protoAll = (Map<Integer, LevelChunkSection>) f.get(protoChunk);
            Map<Integer, LevelChunkSection> selfAll = (Map<Integer, LevelChunkSection>) f.get(this);
            selfAll.putAll(protoAll);
        } catch (Exception e) {
            throw new RuntimeException("Failed to transfer allSections from ProtoChunk", e);
        }
    }

    // ---------------- getBlockState: null-safe + CrashReport ----------------

    @Overwrite
    public BlockState getBlockState(BlockPos pos) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        try {
            ChunkAccess ca = (ChunkAccess) (Object) this;
            LevelChunkSection s = ca.getSection(getLHA(ca).getSectionIndex(y));
            if (s != null && !s.hasOnlyAir()) {
                return s.getBlockState(x & 15, y & 15, z & 15);
            }
            return Blocks.AIR.defaultBlockState();
        } catch (Throwable throwable) {
            CrashReport crashreport = CrashReport.forThrowable(throwable, "Getting block state");
            CrashReportCategory crashreportcategory = crashreport.addCategory("Block being got");
            crashreportcategory.setDetail("Location", () -> CrashReportCategory.formatLocation(((LevelChunk)(Object)this), x, y, z));
            throw new ReportedException(crashreport);
        }
    }

    // ---------------- getFluidState: null-safe + CrashReport ----------------

    @Overwrite
    public net.minecraft.world.level.material.FluidState getFluidState(int x, int y, int z) {
        try {
            ChunkAccess ca = (ChunkAccess) (Object) this;
            LevelChunkSection s = ca.getSection(getLHA(ca).getSectionIndex(y));
            if (s != null && !s.hasOnlyAir()) {
                return s.getFluidState(x & 15, y & 15, z & 15);
            }
            return net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState();
        } catch (Throwable throwable) {
            CrashReport crashreport = CrashReport.forThrowable(throwable, "Getting fluid state");
            CrashReportCategory crashreportcategory = crashreport.addCategory("Block being got");
            crashreportcategory.setDetail("Location", () -> CrashReportCategory.formatLocation(((LevelChunk)(Object)this), x, y, z));
            throw new ReportedException(crashreport);
        }
    }

    // ---------------- replaceWithPacketData: consume buffer on null section ----------------

    @Overwrite
    public void replaceWithPacketData(
        FriendlyByteBuf buffer, CompoundTag tag,
        Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> outputTagConsumer
    ) {
        LevelChunk self = (LevelChunk) (Object) this;
        ChunkAccess ca = (ChunkAccess) (Object) this;
        self.clearAllBlockEntities();
        LevelChunkSection dummy = null;
        for (LevelChunkSection s : ca.getSections()) {
            if (s == null) {
                if (dummy == null) dummy = new LevelChunkSection(getBiomeRegistry());
                s = dummy;
            }
            s.read(buffer);
        }
        for (Heightmap.Types type : Heightmap.Types.values()) {
            String key = type.getSerializationKey();
            if (tag.contains(key, 12)) {
                ca.setHeightmap(type, tag.getLongArray(key));
            }
        }
        ca.initializeLightSources();
        outputTagConsumer.accept((pos, beType, updateTag) -> {
            net.minecraft.world.level.block.entity.BlockEntity be = self.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE);
            if (be != null && updateTag != null && be.getType() == beType) {
                be.handleUpdateTag(updateTag, self.getLevel().registryAccess());
            }
        });
    }

    // ---------------- replaceBiomes: consume buffer on null section ----------------

    @Overwrite
    public void replaceBiomes(FriendlyByteBuf buffer) {
        ChunkAccess ca = (ChunkAccess) (Object) this;
        LevelChunkSection dummy = null;
        for (LevelChunkSection s : ca.getSections()) {
            if (s == null) {
                if (dummy == null) dummy = new LevelChunkSection(getBiomeRegistry());
                s = dummy;
            }
            s.readBiomes(buffer);
        }
    }
}
