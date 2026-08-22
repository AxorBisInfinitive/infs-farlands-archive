package com.inf.farlands.mixin.axisY;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkSkyLightSources.class)
public class ChunkSkyLightSourcesMixin {

    /**
     * 侧信道存储（index → 绝对 sourceY）：替代 vanilla BitStorage（其 int value 上限
     * 2^31-1 无法覆盖 ±2.14B——stored = sourceY - minY 在负 Y 为负、极端正 Y 超界）。
     * 未设置 = minY（无光源），与 BitStorage 默认语义等价。heightmap 字段保留但不再
     * 使用（fixBits/@ModifyArg 改的是构造创建的 BitStorage 位数，无害）。
     */
    @Unique
    private final Int2IntOpenHashMap sourceMap = new Int2IntOpenHashMap();

    @Shadow @Final @Mutable
    private BitStorage heightmap;

    @Shadow
    private int minY;

    private static LevelHeightAccessor capturedLevel;

    @Redirect(method = "findLowestSourceY", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;hasOnlyAir()Z"))
    private boolean redirectHasOnlyAir(LevelChunkSection section) {
        return section == null || section.hasOnlyAir();
    }

    @Inject(method = "<init>(Lnet/minecraft/world/level/LevelHeightAccessor;)V", at = @At("HEAD"))
    private static void captureLevel(LevelHeightAccessor level, CallbackInfo ci) {
        capturedLevel = level;
    }

    @ModifyArg(method = "<init>(Lnet/minecraft/world/level/LevelHeightAccessor;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/SimpleBitStorage;<init>(II)V"), index = 0)
    private int fixBits(int overflowedBits) {
        long span = (long)capturedLevel.getMaxBuildHeight() - (long)capturedLevel.getMinBuildHeight() + 2L;
        return 64 - Long.numberOfLeadingZeros(span - 1L);
    }

    @Overwrite
    private void set(int index, int value) {
        sourceMap.put(index, value);
    }

    @Overwrite
    private int get(int index) {
        return sourceMap.containsKey(index) ? sourceMap.get(index) : this.minY;
    }

    @Overwrite
    public int getHighestLowestSourceY() {
        int i = this.minY;
        for (int v : sourceMap.values()) {
            if (v > i) {
                i = v;
            }
        }
        return i == this.minY ? Integer.MIN_VALUE : i;
    }

    @Overwrite
    private void fill(int value) {
        if (value == this.minY) {
            sourceMap.clear(); // fillFrom 只调 fill(minY)（L36）——未设置 = minY，清空等价
        } else {
            sourceMap.replaceAll((k, v) -> value);
        }
    }
}
