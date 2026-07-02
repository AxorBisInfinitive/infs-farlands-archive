package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import java.util.Collection;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkGenerator.class)
public class ChunkGeneratorMixin {

    private static final Logger LOG = LogUtils.getLogger();
    private static boolean waitingForLog = true;
    private static int highChunkCx;

    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"))
    private void logChunkPos(
        WorldGenLevel level,
        ChunkAccess chunk,
        StructureManager structureManager,
        CallbackInfo ci
    ) {
        int cx = chunk.getPos().x;
        int cz = chunk.getPos().z;
        if (
            Math.abs((long) cx) > 33_554_432 || Math.abs((long) cz) > 33_554_432
        ) {
            LOG.warn(
                "[InfFarlands] applyBiomeDecoration at chunk ({}, {})",
                cx,
                cz
            );
            waitingForLog = true;
            highChunkCx = cx;
        } else {
            waitingForLog = false;
            highChunkCx = 0;
        }
    }

    @org.spongepowered.asm.mixin.injection.Redirect(
        method = "applyBiomeDecoration",
        at = @At(
            value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/ints/IntSet;toIntArray()[I"
        )
    )
    private int[] logIntSetSize(it.unimi.dsi.fastutil.ints.IntSet intset) {
        int[] arr = intset.toIntArray();
        if (highChunkCx != 0) {
            LOG.warn(
                "[InfFarlands] chunk {} step feature count = {}",
                highChunkCx,
                arr.length
            );
        }
        return arr;
    }

    @org.spongepowered.asm.mixin.injection.Redirect(
        method = "applyBiomeDecoration",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/Set;retainAll(Ljava/util/Collection;)Z"
        )
    )
    private boolean captureBiomeSetSize(Set<?> set, Collection<?> c) {
        boolean result = set.retainAll(c);
        if (waitingForLog) {
            waitingForLog = false;
            LOG.warn(
                "[InfFarlands] applyBiomeDecoration biome set size = {}",
                set.size()
            );
        }
        return result;
    }
}
