package com.inf.farlands.mixin;

import com.inf.farlands.Config;
import java.util.Optional;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.structures.MineshaftStructure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MineshaftStructure.class)
public class MineshaftStructureMixin {

    @Inject(
        method = "findGenerationPoint",
        at = @At("HEAD"),
        cancellable = true
    )
    private void skipIfOutOfBounds(
        Structure.GenerationContext context,
        CallbackInfoReturnable<Optional<Structure.GenerationStub>> cir
    ) {
        int x = context.chunkPos().getMiddleBlockX();
        int z = context.chunkPos().getMinBlockZ();
        int max = Config.borderAbsoluteMax;
        if (x < -max || x > max || z < -max || z > max) {
            cir.setReturnValue(Optional.empty());
        }
    }
}
