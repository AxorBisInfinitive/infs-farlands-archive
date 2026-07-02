package com.inf.farlands.mixin;

import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(OreFeature.class)
public class OreFeatureMixin {

    @Redirect(
        method = "place",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/WorldGenLevel;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"
        )
    )
    private int skipGetHeightInFarlands(
        WorldGenLevel level,
        Heightmap.Types type,
        int x,
        int z
    ) {
        if (level instanceof WorldGenRegion reg) {
            if (
                Math.abs((long) reg.getCenter().x) > 33_554_432 ||
                Math.abs((long) reg.getCenter().z) > 33_554_432
            ) {
                return 0;
            }
        }
        return level.getHeight(type, x, z);
    }
}
