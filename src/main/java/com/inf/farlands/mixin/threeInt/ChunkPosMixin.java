package com.inf.farlands.mixin.threeInt;

import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import com.inf.farlands.HashUtil;
import com.inf.farlands.IntChunkPos;

@Mixin(ChunkPos.class)
public abstract class ChunkPosMixin {

    @Shadow
    public int x;
    @Shadow
    public int z;

    @Unique
    private int shiftToBlockCoord(int coord) {
        long val = (long) coord << 4;
        if (val > Integer.MAX_VALUE - 15)
            return Integer.MAX_VALUE - 15;
        if (val < Integer.MIN_VALUE + 15)
            return Integer.MIN_VALUE + 15;
        return (int) val;
    }

    @Overwrite
    public int getMinBlockX() {
        return shiftToBlockCoord(this.x);
    }

    @Overwrite
    public int getMinBlockZ() {
        return shiftToBlockCoord(this.z);
    }

    // -------------------- ChunkPos 3int --------------------

    @Overwrite
    public long toLong() {
        return asLong(this.x, this.z);
    }

    @Overwrite
    public static long asLong(int x, int z) {
        long key = HashUtil.hashChunk((long) x, (long) 0, (long) z);
        HashUtil.putChunk(key, new IntChunkPos(x, 0, z));
        return key;
    }

    public static long asLong(int x, int y, int z) {
        long key = HashUtil.hashChunk((long) x, (long) y, (long) z);
        HashUtil.putChunk(key, new IntChunkPos(x, y, z));
        return key;
    }

    @Overwrite
    public static int getX(long chunkAsLong) {
        return IntChunkPos.getChunkPos(chunkAsLong).x;
    }

    @Overwrite
    public static int getZ(long chunkAsLong) {
        return IntChunkPos.getChunkPos(chunkAsLong).z;
    }

    public static int getY(long chunkAsLong) {
        return IntChunkPos.getChunkPos(chunkAsLong).y;
    }
}
