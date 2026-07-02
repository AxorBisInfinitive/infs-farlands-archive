package com.inf.farlands.mixin;

import com.mojang.logging.LogUtils;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlacedFeature.class)
public class PlacedFeatureMixin {

    private static final Logger LOG = LogUtils.getLogger();
    private static final AtomicLong FEATURE_COUNT = new AtomicLong();
    private static final AtomicLong STREAM_COUNT = new AtomicLong();
    private static final AtomicLong BIOME_CHECK_COUNT = new AtomicLong();
    private static boolean highCoordinate;

    @Inject(method = "placeWithBiomeCheck", at = @At("HEAD"))
    private void onPlaceWithBiomeCheck(
        net.minecraft.world.level.WorldGenLevel level,
        net.minecraft.world.level.chunk.ChunkGenerator generator,
        RandomSource random,
        BlockPos pos,
        CallbackInfoReturnable<Boolean> cir
    ) {
        if (level instanceof WorldGenRegion reg) {
            if (
                Math.abs((long) reg.getCenter().x) > 33_554_432 ||
                Math.abs((long) reg.getCenter().z) > 33_554_432
            ) {
                long n = BIOME_CHECK_COUNT.incrementAndGet();
                if (n % 1_000 == 1) {
                    LOG.warn(
                        "[InfFarlands] placeWithBiomeCheck #{}: {}",
                        n,
                        ((PlacedFeature) (Object) this)
                            .feature()
                            .value()
                            .feature()
                            .getClass()
                            .getSimpleName()
                    );
                }
            }
        }
    }

    @Inject(method = "placeWithContext", at = @At("HEAD"))
    private void onPlaceWithContext(
        PlacementContext context,
        RandomSource source,
        BlockPos pos,
        CallbackInfoReturnable<Boolean> cir
    ) {
        if (context.getLevel() instanceof WorldGenRegion reg) {
            highCoordinate =
                Math.abs((long) reg.getCenter().x) > 33_554_432 ||
                Math.abs((long) reg.getCenter().z) > 33_554_432;
        } else {
            highCoordinate = false;
        }
    }

    @Redirect(
        method = "placeWithContext",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/stream/Stream;forEach(Ljava/util/function/Consumer;)V"
        )
    )
    private void countStreamForEach(
        Stream<BlockPos> stream,
        Consumer<BlockPos> consumer
    ) {
        AtomicLong size = new AtomicLong();
        stream.forEach(p -> {
            size.incrementAndGet();
            consumer.accept(p);
        });
        if (highCoordinate) {
            long total = STREAM_COUNT.incrementAndGet();
            long s = size.get();
            if (s > 256) {
                LOG.warn(
                    "[InfFarlands] stream #{} size = {} (feature={})",
                    total,
                    s,
                    ((PlacedFeature) (Object) this)
                        .feature()
                        .value()
                        .feature()
                        .getClass()
                        .getSimpleName()
                );
            }
        }
    }
}
