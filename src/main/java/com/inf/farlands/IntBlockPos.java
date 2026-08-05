package com.inf.farlands;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public class IntBlockPos {
    public final int x, y, z;

    public IntBlockPos(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public IntBlockPos(BlockPos pos) {
        this(pos.getX(), pos.getY(), pos.getZ());
    }

    public IntBlockPos offset(Direction d) {
        return new IntBlockPos(x + d.getStepX(), y + d.getStepY(), z + d.getStepZ());
    }

    public IntBlockPos offset(int dx, int dy, int dz) {
        return new IntBlockPos(x + dx, y + dy, z + dz);
    }

    public static IntBlockPos getBlockPos(long key) {
        IntBlockPos bp = HashUtil.getBlock(key);
        if (bp != null) {
            return bp;
        }
        // #1 诊断：side-channel miss 计数（位解码 fallback 产生垃圾坐标）
        HashUtil.diagBlockPosMiss++;
        sampleMiss();
        return new IntBlockPos(BlockPos.getX(key), BlockPos.getY(key), BlockPos.getZ(key));
    }

    /** #1 诊断：miss 调用栈采样（每 5 秒最多 1 次，12 帧）——定位 miss 来源 */
    private static volatile long lastMissSample = 0;

    private static void sampleMiss() {
        long now = System.currentTimeMillis();
        long last = lastMissSample;
        if (now - last < 5000) {
            return;
        }
        lastMissSample = now;
        StackTraceElement[] st = Thread.currentThread().getStackTrace();
        StringBuilder sb = new StringBuilder();
        int end = Math.min(st.length, 14);
        for (int i = 2; i < end; i++) {
            sb.append("\n  at ").append(st[i]);
        }
        InfFarlands.LOGGER.info("MISSSTACK{}", sb);
    }
}
