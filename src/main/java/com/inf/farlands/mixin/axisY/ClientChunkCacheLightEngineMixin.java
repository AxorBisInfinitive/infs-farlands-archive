package com.inf.farlands.mixin.axisY;

import com.inf.farlands.light.FarLandsLightEngine;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Replace {@code new LevelLightEngine} in ClientChunkCache constructor
 * with {@link FarLandsLightEngine}.
 */
@OnlyIn(Dist.CLIENT)
@Mixin(ClientChunkCache.class)
public class ClientChunkCacheLightEngineMixin {

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "net/minecraft/world/level/lighting/LevelLightEngine"))
    private LevelLightEngine redirectNewLightEngine(LightChunkGetter chunkSource, boolean blockLight, boolean skyLight) {
        return new FarLandsLightEngine(chunkSource, skyLight);
    }
}
