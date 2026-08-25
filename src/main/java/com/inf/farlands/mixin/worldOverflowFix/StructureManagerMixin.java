package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.InfFarlands;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 诊断：Beardifier.forStructuresInChunk → startsForStructure 请求的 chunk（定位远处
 * chunk 洪水级联的源头——fill 里 Beardifier 强制加载远处 chunk）。
 */
@Mixin(StructureManager.class)
public class StructureManagerMixin {

    @Inject(method = "startsForStructure(Lnet/minecraft/world/level/ChunkPos;Ljava/util/function/Predicate;)Ljava/util/List;",
            at = @At("HEAD"))
    private void genLoopLog(ChunkPos chunkPos, Predicate<Structure> predicate,
            CallbackInfoReturnable<List<StructureStart>> cir) {
        if (InfFarlands.genLoopThrottle()) {
            InfFarlands.LOGGER.info("GENLOOP startsForStructure chunk={}", chunkPos);
        }
    }
}