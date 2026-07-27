package com.inf.farlands.mixin.axisY;

import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import sun.misc.Unsafe;

import com.inf.farlands.HashUtil;
import com.inf.farlands.IntChunkPos;

@Mixin(ChunkPos.class)
public abstract class ChunkPosMixin {

    // 28-8-28: X=bits 63..36, Z=bits 27..0

    @Overwrite
    public long toLong() {
        return asLong(((ChunkPos) (Object) this).x, ((ChunkPos) (Object) this).z);
    }

    @Overwrite
    public static long asLong(int x, int z) {
        long key = ((long) x << 36) | ((long) z & 0xFFFFFFFL);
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

    @SuppressWarnings("deprecation")
    @Inject(method = "<init>(J)V", at = @At("TAIL"))
    private void fixConstructor(long packedPos, CallbackInfo ci) {
        IntChunkPos ip = IntChunkPos.getChunkPos(packedPos);
        try {
            Field xf = ChunkPos.class.getDeclaredField("x");
            Field zf = ChunkPos.class.getDeclaredField("z");
            long xo = UNSAFE.objectFieldOffset(xf);
            long zo = UNSAFE.objectFieldOffset(zf);
            UNSAFE.putInt(this, xo, ip.x);
            UNSAFE.putInt(this, zo, ip.z);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static final Unsafe UNSAFE;
    static {
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            UNSAFE = (Unsafe) f.get(null);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
