package com.inf.farlands.mixin.threeInt;

import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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

    // 28-8-28 bit encoding: preserves x/z locality for Long2ByteOpenHashMap
    // X=bits 63..36, Y=bits 35..28, Z=bits 27..0

    @Overwrite
    public long toLong() {
        return asLong(this.x, this.z);
    }

    @Overwrite
    public static long asLong(int x, int z) {
        long key = ((long)x << 36) | ((long)z & 0xFFFFFFFL);
        if (HashUtil.getChunk(key) == null) {
            HashUtil.putChunk(key, new IntChunkPos(x, 0, z));
        }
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

    @Inject(method = "<init>(J)V", at = @At("TAIL"))
    private void fixConstructor(long packedPos, CallbackInfo ci) {
        IntChunkPos ip = IntChunkPos.getChunkPos(packedPos);
        try {
            java.lang.reflect.Field uf = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            uf.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) uf.get(null);
            long xo = unsafe.objectFieldOffset(ChunkPos.class.getDeclaredField("x"));
            long zo = unsafe.objectFieldOffset(ChunkPos.class.getDeclaredField("z"));
            unsafe.putInt(this, xo, ip.x);
            unsafe.putInt(this, zo, ip.z);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
