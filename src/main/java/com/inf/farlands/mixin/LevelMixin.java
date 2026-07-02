package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Level.class)
public abstract class LevelMixin {

    private static final Logger LOG = LogUtils.getLogger();
    private static final AtomicLong REMAP_COUNT = new AtomicLong();

    @ModifyVariable(
        method = "getChunk",
        at = @At("HEAD"),
        argsOnly = true,
        index = 1
    )
    private int remapChunkX(int cx) {
        if (cx < -33_554_432) {
            long n = REMAP_COUNT.incrementAndGet();
            if (n <= 10) {
                LOG.warn("[InfFarlands] remap chunk X: {} -> {}", cx, -cx - 1);
            }
            return -cx - 1;
        }
        return cx;
    }

    @ModifyVariable(
        method = "getChunk",
        at = @At("HEAD"),
        argsOnly = true,
        index = 2
    )
    private int remapChunkZ(int cz) {
        if (cz < -33_554_432) {
            long n = REMAP_COUNT.get();
            if (n <= 10) {
                LOG.warn("[InfFarlands] remap chunk Z: {} -> {}", cz, -cz - 1);
            }
            return -cz - 1;
        }
        return cz;
    }
}
