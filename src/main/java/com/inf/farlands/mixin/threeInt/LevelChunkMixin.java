package com.inf.farlands.mixin.threeInt;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.util.function.Consumer;

@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {

    @Shadow
    public abstract int getSectionIndex(int y);

    @Shadow
    public abstract LevelChunkSection getSection(int index);

    @Shadow
    public abstract void clearAllBlockEntities();

    @Shadow
    public abstract void initializeLightSources();

    @Shadow
    public abstract void setHeightmap(Heightmap.Types type, long[] data);

    @Shadow
    public abstract net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(
        BlockPos pos, LevelChunk.EntityCreationType creationType
    );

    @Shadow
    public abstract void setBlockEntity(net.minecraft.world.level.block.entity.BlockEntity be);

    @Shadow
    public abstract void removeBlockEntity(BlockPos pos);

    // ---------------- getBlockState: null-safe getSection ----------------

    @Overwrite
    public BlockState getBlockState(int x, int y, int z) {
        LevelChunkSection s = this.getSection(this.getSectionIndex(y));
        if (s != null && !s.hasOnlyAir()) {
            return s.getBlockState(x & 15, y & 15, z & 15);
        }
        return Blocks.AIR.defaultBlockState();
    }

    // ---------------- getFluidState: null-safe getSection ----------------

    @Overwrite
    public net.minecraft.world.level.material.FluidState getFluidState(int x, int y, int z) {
        LevelChunkSection s = this.getSection(this.getSectionIndex(y));
        if (s != null && !s.hasOnlyAir()) {
            return s.getFluidState(x & 15, y & 15, z & 15);
        }
        return net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState();
    }

    // ---------------- replaceWithPacketData: null skip ----------------

    @Overwrite
    public void replaceWithPacketData(
        FriendlyByteBuf buffer, CompoundTag tag,
        Consumer<ClientboundLevelChunkPacketData.BlockEntityTagOutput> outputTagConsumer
    ) {
        this.clearAllBlockEntities();
        LevelChunk self = (LevelChunk) (Object) this;
        for (LevelChunkSection s : self.getSections()) {
            if (s == null) continue;
            s.read(buffer);
        }
        for (Heightmap.Types type : Heightmap.Types.values()) {
            String key = type.getSerializationKey();
            if (tag.contains(key, 12)) {
                this.setHeightmap(type, tag.getLongArray(key));
            }
        }
        this.initializeLightSources();
        outputTagConsumer.accept((pos, beType, updateTag) -> {
            net.minecraft.world.level.block.entity.BlockEntity be = this.getBlockEntity(pos, LevelChunk.EntityCreationType.IMMEDIATE);
            if (be != null && updateTag != null && be.getType() == beType) {
                be.handleUpdateTag(updateTag, self.getLevel().registryAccess());
            }
        });
    }

    // ---------------- replaceBiomes: null skip ----------------

    @Overwrite
    public void replaceBiomes(FriendlyByteBuf buffer) {
        LevelChunk self = (LevelChunk) (Object) this;
        for (LevelChunkSection s : self.getSections()) {
            if (s == null) continue;
            s.readBiomes(buffer);
        }
    }
}
