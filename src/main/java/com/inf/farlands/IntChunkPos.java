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
            return cp;
        }
        int x = (int) (key >> 36);
        int y = (byte) (key >> 28);
        int z = (int) (key << 36 >> 36);
        return new IntChunkPos(x, y, z);
    }
}
