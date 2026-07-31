package com.inf.farlands.mixin.axisY;

import java.util.concurrent.CompletableFuture;

import net.minecraft.util.StaticCache2D;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatusTasks;
import net.minecraft.world.level.chunk.status.ChunkStep;
import net.minecraft.world.level.chunk.status.WorldGenContext;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skip all 11 vanilla generation steps. The empty ProtoChunk passes through
 * to FULL unchanged, where it becomes an empty LevelChunk.
 * fillWindowSections (called from markChunkPendingToSend) is now the sole
 * terrain generation entry point.
 * <p>
 * Vanilla mapping (GENERATION_PYRAMID):
 *   EMPTY → STRUCTURE_STARTS → STRUCTURE_REFERENCES → BIOMES → NOISE
 *        → SURFACE → CARVERS → FEATURES → INITIALIZE_LIGHT → LIGHT
 *        → SPAWN → FULL
 * <p>
 * LOADING_PYRAMID also uses loadStructureStarts for disk-loaded chunks.
 * <p>
 * FULL is intentionally NOT cancelled — it converts ProtoChunk → LevelChunk.
 */
@Mixin(ChunkStatusTasks.class)
public class ChunkStatusTasksMixin {

    // ---- GENERATION_PYRAMID -------------------------------------------------

    @Inject(method = "generateStructureStarts", at = @At("HEAD"), cancellable = true)
    private static void skipGenerateStructureStarts(
            WorldGenContext ctx, ChunkStep step,
            StaticCache2D cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateStructureReferences", at = @At("HEAD"), cancellable = true)
    private static void skipGenerateStructureReferences(
            WorldGenContext ctx, ChunkStep step,
            StaticCache2D cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateBiomes", at = @At("HEAD"), cancellable = true)
    private static void skipGenerateBiomes(
            WorldGenContext ctx, ChunkStep step,
            StaticCache2D cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateNoise", at = @At("HEAD"), cancellable = true)
    private static void skipGenerateNoise(
            WorldGenContext ctx, ChunkStep step,
            StaticCache2D cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateSurface", at = @At("HEAD"), cancellable = true)
    private static void skipGenerateSurface(
            WorldGenContext ctx, ChunkStep step,
            StaticCache2D cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateCarvers", at = @At("HEAD"), cancellable = true)
    private static void skipGenerateCarvers(
            WorldGenContext ctx, ChunkStep step,
            StaticCache2D cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateFeatures", at = @At("HEAD"), cancellable = true)
    private static void skipGenerateFeatures(
            WorldGenContext ctx, ChunkStep step,
            StaticCache2D cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "initializeLight", at = @At("HEAD"), cancellable = true)
    private static void skipInitializeLight(
            WorldGenContext ctx, ChunkStep step,
            StaticCache2D cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "light", at = @At("HEAD"), cancellable = true)
    private static void skipLight(
            WorldGenContext ctx, ChunkStep step,
            StaticCache2D cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    @Inject(method = "generateSpawn", at = @At("HEAD"), cancellable = true)
    private static void skipGenerateSpawn(
            WorldGenContext ctx, ChunkStep step,
            StaticCache2D cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }

    // ---- LOADING_PYRAMID ---------------------------------------------------

    @Inject(method = "loadStructureStarts", at = @At("HEAD"), cancellable = true)
    private static void skipLoadStructureStarts(
            WorldGenContext ctx, ChunkStep step,
            StaticCache2D cache, ChunkAccess chunk,
            CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        cir.setReturnValue(CompletableFuture.completedFuture(chunk));
    }
}
