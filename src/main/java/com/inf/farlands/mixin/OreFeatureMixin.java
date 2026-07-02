package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OreFeature.class)
public class OreFeatureMixin {

    private static final Logger LOG = LogUtils.getLogger();
    private static final AtomicLong CALL_COUNT = new AtomicLong();
    private static final AtomicLong SKIP_COUNT = new AtomicLong();
    private static final AtomicLong PLACE_COUNT = new AtomicLong();

    @Inject(method = "place", at = @At("HEAD"))
    private void countPlaceCalls(
        FeaturePlaceContext<OreConfiguration> context,
        CallbackInfoReturnable<Boolean> cir
    ) {
        if (context.level() instanceof WorldGenRegion reg) {
            if (
                Math.abs((long) reg.getCenter().x) > 33_554_432 ||
                Math.abs((long) reg.getCenter().z) > 33_554_432
            ) {
                long n = PLACE_COUNT.incrementAndGet();
                if (n % 10_000_000 == 1) {
                    LOG.warn(
                        "[InfFarlands] OreFeature.place #{} at origin ({}, {}, {})",
                        n,
                        context.origin().getX(),
                        context.origin().getY(),
                        context.origin().getZ()
                    );
                }
            }
        }
    }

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
        long total = CALL_COUNT.incrementAndGet();
        if (level instanceof WorldGenRegion reg) {
            if (
                Math.abs((long) reg.getCenter().x) > 33_554_432 ||
                Math.abs((long) reg.getCenter().z) > 33_554_432
            ) {
                long skipped = SKIP_COUNT.incrementAndGet();
                if (skipped % 500_000_000 == 1) {
                    LOG.warn(
                        "[InfFarlands] OreFeature skip #{} / total #{} calls",
                        skipped,
                        total
                    );
                }
                return 0;
            }
        }
        return level.getHeight(type, x, z);
    }
}
