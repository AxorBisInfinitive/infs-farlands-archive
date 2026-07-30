package com.inf.farlands.mixin.axisY;

import java.util.concurrent.CompletableFuture;

import net.minecraft.server.level.GenerationChunkHolder;
import net.minecraft.world.level.chunk.status.WorldGenContext;
import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skip all vanilla chunk generation steps.  Terrain, surface, carvers,
 * features, light, and spawn are handled on-demand in
 * {@code fillWindowSections} triggered by {@code markChunkPendingToSend}.
 * Only the FULL step (ProtoChunk → LevelChunk) is left intact.
 */
@Mixin(ChunkStatusTasks.class)
public class ChunkStatusTasksMixin {

    @Inject(method = "generateStructureStarts", at = @At("HEAD"), cancellable = true)
    private static void skipStructureStarts(WorldGenContext ctx, ChunkStep step,
            StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateStructureReferences", at = @At("HEAD"), cancellable = true)
    private static void skipStructureReferences(WorldGenContext ctx, ChunkStep step,
            StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateBiomes", at = @At("HEAD"), cancellable = true)
    private static void skipBiomes(WorldGenContext ctx, ChunkStep step,
            StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateNoise", at = @At("HEAD"), cancellable = true)
    private static void skipNoise(WorldGenContext ctx, ChunkStep step,
            StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateSurface", at = @At("HEAD"), cancellable = true)
    private static void skipSurface(WorldGenContext ctx, ChunkStep step,
            StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateCarvers", at = @At("HEAD"), cancellable = true)
    private static void skipCarvers(WorldGenContext ctx, ChunkStep step,
            StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateFeatures", at = @At("HEAD"), cancellable = true)
    private static void skipFeatures(WorldGenContext ctx, ChunkStep step,
            StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "initializeLight", at = @At("HEAD"), cancellable = true)
    private static void skipInitLight(WorldGenContext ctx, ChunkStep step,
            StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "light", at = @At("HEAD"), cancellable = true)
    private static void skipLight(WorldGenContext ctx, ChunkStep step,
            StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateSpawn", at = @At("HEAD"), cancellable = true)
    private static void skipSpawn(WorldGenContext ctx, ChunkStep step,
            StaticCache2D<GenerationChunkHolder> cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }
}
