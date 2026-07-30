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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import net.minecraft.core.Registry;
import net.minecraft.world.level.biome.Biome;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.function.Consumer;

@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {

    private static final Logger LOGGER = LoggerFactory.getLogger("inf_farlands.persist");

    private static final Field F_ALL_SECTIONS;
    private static final Field F_BIOME_REGISTRY;
    private static final Field F_LHA;
    private static final java.lang.reflect.Method M_BUILD_WINDOW;
    static {
        try {
            F_ALL_SECTIONS = ChunkAccess.class.getDeclaredField("allSections");
            F_ALL_SECTIONS.setAccessible(true);
            F_BIOME_REGISTRY = ChunkAccess.class.getDeclaredField("biomeRegistry");
            F_BIOME_REGISTRY.setAccessible(true);
            F_LHA = ChunkAccess.class.getDeclaredField("levelHeightAccessor");
            F_LHA.setAccessible(true);
            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Inject(method = "<init>(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ProtoChunk;Lnet/minecraft/world/level/chunk/LevelChunk$PostLoadProcessor;)V", at = @At("TAIL"))
    @SuppressWarnings("unchecked")
    private void transferAllSections(
            net.minecraft.server.level.ServerLevel level,
            ProtoChunk protoChunk,
            LevelChunk.PostLoadProcessor postLoad,
            CallbackInfo ci) {
        try {
            Map<Integer, LevelChunkSection> protoAll = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(protoChunk);
            Map<Integer, LevelChunkSection> selfAll = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(this);
            boolean protoHad134M = protoAll.containsKey(134_217_728);
            selfAll.putAll(protoAll);
            LOGGER.warn("[PERSIST] transferAllSections: protoHad134M={} selfHas134M={} selfSize={}",
                    protoHad134M, selfAll.containsKey(134_217_728), selfAll.size());
        } catch (Exception e) {
            throw new RuntimeException("Failed to transfer allSections from ProtoChunk", e);
        }
    }

    @Overwrite
    public BlockState getBlockState(BlockPos pos) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        try {
            ChunkAccess ca = (ChunkAccess) (Object) this;
            LevelChunkSection s = ca.getSection(((LevelHeightAccessor) (Object) this).getSectionIndex(y));
            if (s != null && !s.hasOnlyAir()) {
                return s.getBlockState(x & 15, y & 15, z & 15);
            }
            return Blocks.AIR.defaultBlockState();
        } catch (Throwable t) {
            CrashReport cr = CrashReport.forThrowable(t, "Getting block state");
            CrashReportCategory cat = cr.addCategory("Block being got");
            cat.setDetail("Location", () -> CrashReportCategory.formatLocation(((LevelChunk) (Object) this), x, y, z));
            throw new ReportedException(cr);
        }
    }

    @Overwrite
    public FluidState getFluidState(int x, int y, int z) {
        try {
            ChunkAccess ca = (ChunkAccess) (Object) this;
            LevelChunkSection s = ca.getSection(((LevelHeightAccessor) (Object) this).getSectionIndex(y));
            if (s != null && !s.hasOnlyAir()) {
                return s.getFluidState(x & 15, y & 15, z & 15);
            }
            return Fluids.EMPTY.defaultFluidState();
        } catch (Throwable t) {
            CrashReport cr = CrashReport.forThrowable(t, "Getting fluid state");
            CrashReportCategory cat = cr.addCategory("Block being got");
            cat.setDetail("Location", () -> CrashReportCategory.formatLocation(((LevelChunk) (Object) this), x, y, z));
            throw new ReportedException(cr);
        }
    }

    @SuppressWarnings({ "null", "unchecked" })
    @Overwrite
    public void replaceWithPacketData(
            FriendlyByteBuf buffer, CompoundTag tag,
            Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> outputTagConsumer) {
        LevelChunk self = (LevelChunk) (Object) this;
        self.clearAllBlockEntities();
        ChunkAccess ca = (ChunkAccess) (Object) this;
        try {
            Map<Integer, LevelChunkSection> all = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(this);
            int sectionCount = buffer.readVarInt();
            int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
            for (int i = 0; i < sectionCount; i++) {
                int sectionY = buffer.readVarInt();
                LevelChunkSection s = all.get(sectionY);
                if (s == null) {
                    s = new LevelChunkSection(getBiomeRegistry(ca));
                    all.put(sectionY, s);
                }
                s.read(buffer);
                if (sectionY < minY) {
                    minY = sectionY;
                }
                if (sectionY > maxY) {
                    maxY = sectionY;
                }
            }
            M_BUILD_WINDOW.invoke(ca, minY, maxY);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        for (Heightmap.Types type : Heightmap.Types.values()) {
            String key = type.getSerializationKey();
            if (tag.contains(key, 12)) {
                ((ChunkAccess) (Object) this).setHeightmap(type, tag.getLongArray(key));
            }
        }
        ((ChunkAccess) (Object) this).initializeLightSources();
        outputTagConsumer.accept((pos, beType, updateTag) -> {
            BlockEntity be = self.getBlockEntity(pos,
                    LevelChunk.EntityCreationType.IMMEDIATE);
            if (be != null && updateTag != null && be.getType() == beType) {
                be.handleUpdateTag(updateTag, self.getLevel().registryAccess());
            }
        });
    }

    @Overwrite
    public void replaceBiomes(FriendlyByteBuf buffer) {
        ChunkAccess ca = (ChunkAccess) (Object) this;
        LevelHeightAccessor lha = getLevelHeightAccessor(ca);
        int sectionCount = buffer.readVarInt();
        for (int i = 0; i < sectionCount; i++) {
            int sectionY = buffer.readVarInt();
            LevelChunkSection s = ca.getSection(lha.getSectionIndexFromSectionY(sectionY));
            if (s != null) {
                s.readBiomes(buffer);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static Registry<Biome> getBiomeRegistry(ChunkAccess ca) {
        try {
            return (Registry<Biome>) F_BIOME_REGISTRY.get(ca);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static LevelHeightAccessor getLevelHeightAccessor(ChunkAccess ca) {
        try {
            return (LevelHeightAccessor) F_LHA.get(ca);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Redirect(method = "setBlockEntity", at = @At(value = "INVOKE", target = "Lorg/slf4j/Logger;warn(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V"), require = 0)
    private void swallowSetBlockEntityWarn(Logger logger, String msg, Object a, Object b, Object c) {
    }
}
