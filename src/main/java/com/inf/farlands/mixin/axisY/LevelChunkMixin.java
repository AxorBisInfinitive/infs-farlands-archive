package com.inf.farlands.mixin.axisY;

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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.function.Consumer;

@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {

    private static final Field ALL_SECTIONS_FIELD;
    private static final Field CACHED_BIOME_REGISTRY_FIELD;
    private static final Field LHA_FIELD;
    static {
        try {
            ALL_SECTIONS_FIELD = ChunkAccess.class.getDeclaredField("allSections");
            ALL_SECTIONS_FIELD.setAccessible(true);
            CACHED_BIOME_REGISTRY_FIELD = ChunkAccess.class.getDeclaredField("cachedBiomeRegistry");
            CACHED_BIOME_REGISTRY_FIELD.setAccessible(true);
            LHA_FIELD = ChunkAccess.class.getDeclaredField("levelHeightAccessor");
            LHA_FIELD.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static LevelHeightAccessor getLHA(ChunkAccess ca) {
        try { return (LevelHeightAccessor) LHA_FIELD.get(ca); } catch (Exception e) { throw new RuntimeException(e); }
    }

    @SuppressWarnings("unchecked")
    private static net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome> getBiomeRegistry() {
        try { return (net.minecraft.core.Registry<net.minecraft.world.level.biome.Biome>) CACHED_BIOME_REGISTRY_FIELD.get(null); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    @Inject(method = "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ProtoChunk;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;)V", at = @At("TAIL"))
    private void transferAllSections(net.minecraft.server.level.ServerLevel level, ProtoChunk protoChunk,
                                      LevelChunk.PostLoadProcessor postLoad, CallbackInfo ci) {
        try {
            Map<Integer, LevelChunkSection> protoAll = (Map<Integer, LevelChunkSection>) ALL_SECTIONS_FIELD.get(protoChunk);
            Map<Integer, LevelChunkSection> selfAll = (Map<Integer, LevelChunkSection>) ALL_SECTIONS_FIELD.get(this);
            selfAll.putAll(protoAll);
        } catch (Exception e) {
            throw new RuntimeException("Failed to transfer allSections from ProtoChunk", e);
        }
    }

    @Overwrite
    public BlockState getBlockState(BlockPos pos) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        try {
            ChunkAccess ca = (ChunkAccess) (Object) this;
            LevelChunkSection s = ca.getSection(getLHA(ca).getSectionIndex(y));
            if (s != null && !s.hasOnlyAir()) return s.getBlockState(x & 15, y & 15, z & 15);
            return Blocks.AIR.defaultBlockState();
        } catch (Throwable t) {
            CrashReport cr = CrashReport.forThrowable(t, "Getting block state");
            cr.addCategory("Block being got").setDetail("Location", () -> CrashReportCategory.formatLocation(((LevelChunk)(Object)this), x, y, z));
            throw new ReportedException(cr);
        }
    }

    @Overwrite
    public net.minecraft.world.level.material.FluidState getFluidState(int x, int y, int z) {
        try {
            ChunkAccess ca = (ChunkAccess) (Object) this;
            LevelChunkSection s = ca.getSection(getLHA(ca).getSectionIndex(y));
            if (s != null && !s.hasOnlyAir()) return s.getFluidState(x & 15, y & 15, z & 15);
            return net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState();
        } catch (Throwable t) {
            CrashReport cr = CrashReport.forThrowable(t, "Getting fluid state");
            cr.addCategory("Block being got").setDetail("Location", () -> CrashReportCategory.formatLocation(((LevelChunk)(Object)this), x, y, z));
            throw new ReportedException(cr);
        }
    }

    @Overwrite
    public void replaceWithPacketData(FriendlyByteBuf buffer, CompoundTag tag,
                                       Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> outputTagConsumer) {
        LevelChunk self = (LevelChunk) (Object) this;
        self.clearAllBlockEntities();
        LevelChunkSection dummy = null;
        for (LevelChunkSection s : ((ChunkAccess)(Object)this).getSections()) {
            if (s == null) { if (dummy == null) dummy = new LevelChunkSection(getBiomeRegistry()); s = dummy; }
            s.read(buffer);
        }
        for (Heightmap.Types type : Heightmap.Types.values()) {
            String key = type.getSerializationKey();
            if (tag.contains(key, 12)) ((ChunkAccess)(Object)this).setHeightmap(type, tag.getLongArray(key));
        }
        ((ChunkAccess)(Object)this).initializeLightSources();
        outputTagConsumer.accept((pos, beType, updateTag) -> {
            net.minecraft.world.level.block.entity.BlockEntity be = self.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE);
            if (be != null && updateTag != null && be.getType() == beType)
                be.handleUpdateTag(updateTag, self.getLevel().registryAccess());
        });
    }

    @Overwrite
    public void replaceBiomes(FriendlyByteBuf buffer) {
        LevelChunkSection dummy = null;
        for (LevelChunkSection s : ((ChunkAccess)(Object)this).getSections()) {
            if (s == null) { if (dummy == null) dummy = new LevelChunkSection(getBiomeRegistry()); s = dummy; }
            s.readBiomes(buffer);
        }
    }
}
