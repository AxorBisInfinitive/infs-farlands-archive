package com.inf.farlands.mixin.axisY;

import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;
import sun.misc.Unsafe;

import com.inf.farlands.Constants;
import com.inf.farlands.HashUtil;
import com.inf.farlands.InfFarlands;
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
        IntChunkPos existing = HashUtil.getChunk(key);
        if (existing == null) {
            HashUtil.putChunk(key, new IntChunkPos(x, 0, z));
            // CPPUT 诊断（#26 CTD 追踪）：越界坐标的 put（28 位截断碰撞源头）
            if (x > Constants.MAX_CHUNK || x < -Constants.MAX_CHUNK
                    || z > Constants.MAX_CHUNK || z < -Constants.MAX_CHUNK) {
                InfFarlands.LOGGER.info("CPPUT key=0x{} x={} z={} oob=true",
                        Long.toHexString(key), x, z);
            }
        } else if (existing.x != x || existing.z != z) {
            // CPCOLL 诊断（#26 CTD 追踪）：28 位截断碰撞——不同坐标共享同一 key
            InfFarlands.LOGGER.info("CPCOLL key=0x{} x={} z={} existing={},{}",
                    Long.toHexString(key), x, z, existing.x, existing.z);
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
        // CPCTOR 诊断（#26 CTD 追踪）：new ChunkPos(long) 解码出越界坐标 = 污染落点
        if (ip.x > Constants.MAX_CHUNK || ip.x < -Constants.MAX_CHUNK
                || ip.z > Constants.MAX_CHUNK || ip.z < -Constants.MAX_CHUNK) {
            InfFarlands.LOGGER.info("CPCTOR key=0x{} x={} z={}",
                    Long.toHexString(packedPos), ip.x, ip.z);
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
