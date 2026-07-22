package com.inf.farlands.mixin;

import com.inf.farlands.HashUtil;
import com.inf.farlands.IntBlockPos;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Aquifer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Aquifer.NoiseBasedAquifer.class)
public abstract class AquiferMixin {

    @Shadow protected abstract int gridX(int x);
    @Shadow protected abstract int gridY(int y);
    @Shadow protected abstract int gridZ(int z);
    @Shadow private int minGridX;
    @Shadow private int minGridY;
    @Shadow private int minGridZ;
    @Shadow private int gridSizeX;
    @Shadow private int gridSizeZ;
    @Shadow private Aquifer.FluidStatus[] aquiferCache;
    @Shadow protected abstract Aquifer.FluidStatus computeFluid(int x, int y, int z);

    @Overwrite
    protected int getIndex(int gridX, int gridY, int gridZ) {
        long i = (long) gridX - this.minGridX;
        long j = (long) gridY - this.minGridY;
        long k = (long) gridZ - this.minGridZ;
        long index = (j * this.gridSizeZ + k) * this.gridSizeX + i;
        if (index < 0 || index >= this.aquiferCache.length) {
            return 0;
        }
        return (int) index;
    }

    // === getAquiferStatus ===
    // method1 = getAquiferStatus(long)
    // method2 = BlockPos.getX/Y/Z(long)
    // method3 = getAquiferStatus(int x, int y, int z)

    @Overwrite
    private Aquifer.FluidStatus getAquiferStatus(long packedPos) {
        IntBlockPos bp = HashUtil.blockLookup.get(packedPos);
        if (bp != null) {
            return getAquiferStatus(bp.x, bp.y, bp.z);
        }
        return getAquiferStatus(
            BlockPos.getX(packedPos), BlockPos.getY(packedPos), BlockPos.getZ(packedPos));
    }

    private Aquifer.FluidStatus getAquiferStatus(int x, int y, int z) {
        int l = gridX(x);
        int i1 = gridY(y);
        int j1 = gridZ(z);
        int k1 = getIndex(l, i1, j1);
        Aquifer.FluidStatus status = aquiferCache[k1];
        if (status != null) return status;
        Aquifer.FluidStatus computed = computeFluid(x, y, z);
        aquiferCache[k1] = computed;
        return computed;
    }
}
