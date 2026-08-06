package com.inf.farlands;

public class IntChunkPos {
    public final int x, y, z;
    public volatile long lastAccess;

    public IntChunkPos(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static IntChunkPos getChunkPos(long key) {
        IntChunkPos cp = HashUtil.getChunk(key);
        if (cp != null) {
            cp.lastAccess = InfFarlands.getServerTickCount();
            // CPHITDIFF 诊断（#26 CTD 追踪）：条目坐标与 28-8-28 位解码不一致 = 碰撞命中
            int fx = (int) (key >> 36);
            int fz = (int) (key << 36 >> 36);
            if (cp.x != fx || cp.z != fz) {
                InfFarlands.LOGGER.info("CPHITDIFF key=0x{} entry={},{} fallback={},{} caller={}",
                        Long.toHexString(key), cp.x, cp.z, fx, fz, callerTag());
            }
            return cp;
        }
        // 28-8-28 fallback
        int x = (int) (key >> 36);
        int y = (byte) (key >> 28);
        int z = (int) (key << 36 >> 36);
        return new IntChunkPos(x, y, z);
    }

    /** CPHITDIFF 调用链采样（仅碰撞命中时取栈，低频） */
    private static String callerTag() {
        StackTraceElement[] st = Thread.currentThread().getStackTrace();
        StringBuilder sb = new StringBuilder();
        int end = Math.min(st.length, 8);
        for (int i = 3; i < end; i++) {
            sb.append(st[i].getClassName()).append('.').append(st[i].getMethodName()).append('|');
        }
        return sb.toString();
    }

    public static long asLong(int x, int y, int z) {
        long key = ((long) x << 36) | (((long) y & 0xFF) << 28) | ((long) z & 0xFFFFFFFL);
        if (HashUtil.getChunk(key) == null) {
            HashUtil.putChunk(key, new IntChunkPos(x, y, z));
        }
        return key;
    }

    public static int getY(long key) {
        return getChunkPos(key).y;
    }
}
