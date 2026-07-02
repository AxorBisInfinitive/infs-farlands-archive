package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlacedFeature.class)
public class PlacedFeatureMixin {

    private static final Logger LOG = LogUtils.getLogger();
    private static final AtomicLong FEATURE_COUNT = new AtomicLong();
    private static final AtomicLong RAW_COUNT = new AtomicLong();

    @Inject(method = "placeWithContext", at = @At("HEAD"))
    private void countPlacedFeatureCalls(
        PlacementContext context,
        RandomSource source,
        BlockPos pos,
        CallbackInfoReturnable<Boolean> cir
    ) {
        long raw = RAW_COUNT.incrementAndGet();
        if (raw <= 3) {
            LOG.warn(
                "[InfFarlands] raw placeWithContext #{}: level={}, pos=({}, {}, {})",
                raw,
                context.getLevel().getClass().getSimpleName(),
                pos.getX(),
                pos.getY(),
                pos.getZ()
            );
        }
        if (context.getLevel() instanceof WorldGenRegion reg) {
            if (
                Math.abs((long) reg.getCenter().x) > 33_554_432 ||
                Math.abs((long) reg.getCenter().z) > 33_554_432
            ) {
                long n = FEATURE_COUNT.incrementAndGet();
                if (n % 10_000 == 1) {
                    var f = ((PlacedFeature) (Object) this)
                        .feature()
                        .value()
                        .feature();
                    LOG.warn(
                        "[InfFarlands] placed feature #{}: {} at pos ({}, {}, {})",
                        n,
                        f.getClass().getSimpleName(),
                        pos.getX(),
                        pos.getY(),
                        pos.getZ()
                    );
                }
            }
        }
    }
}
