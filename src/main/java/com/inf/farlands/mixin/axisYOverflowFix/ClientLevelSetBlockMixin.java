package com.inf.farlands.mixin.axisYOverflowFix;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

@Mixin(net.minecraft.client.multiplayer.ClientLevel.class)
public class ClientLevelSetBlockMixin {

    private static final Method M_BUILD_WINDOW;
    private static final Field F_DISPATCHER;
    private static final Field F_REGION_CACHE;
    private static final Field F_CHUNK_CACHE;

    static {
        try {
            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);
            F_DISPATCHER = LevelRenderer.class.getDeclaredField("sectionRenderDispatcher");
            F_DISPATCHER.setAccessible(true);
            Class<?> srd = Class.forName("net.minecraft.client.renderer.chunk.SectionRenderDispatcher");
            F_REGION_CACHE = srd.getDeclaredField("regionCache");
            F_REGION_CACHE.setAccessible(true);
            Class<?> rrc = Class.forName("net.minecraft.client.renderer.chunk.RenderRegionCache");
            F_CHUNK_CACHE = rrc.getDeclaredField("chunkInfoCache");
            F_CHUNK_CACHE.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Inject(method = "setBlock", at = @At("HEAD"))
    private void expandWindow(BlockPos pos, BlockState state, int flags, int recursionLeft,
            CallbackInfoReturnable<Boolean> cir) {
        net.minecraft.client.multiplayer.ClientLevel self = (net.minecraft.client.multiplayer.ClientLevel) (Object) this;
        LevelChunk chunk = self.getChunkSource().getChunk(pos.getX() >> 4, pos.getZ() >> 4, ChunkStatus.FULL, false);
        if (chunk == null) return;
        int sectionY = pos.getY() >> 4;
        if (sectionY < chunk.getMinSection() || sectionY >= chunk.getMaxSection()) {
            int winMin = Math.min(sectionY, chunk.getMinSection());
            int winMax = Math.max(sectionY, chunk.getMaxSection() - 1);
            int range = winMax - winMin;
            if (range > 128) {
                winMin = sectionY - 8;
                winMax = sectionY + 8;
            }
            try {
                M_BUILD_WINDOW.invoke(chunk, winMin, winMax);
                clearRegionCache();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    private void clearRegionCache() {
        try {
            Object dispatcher = F_DISPATCHER.get(Minecraft.getInstance().levelRenderer);
            if (dispatcher != null) {
                Object regionCache = F_REGION_CACHE.get(dispatcher);
                if (regionCache != null) {
                    Object chunkCache = F_CHUNK_CACHE.get(regionCache);
                    if (chunkCache instanceof java.util.Map<?,?>) {
                        ((java.util.Map<?,?>) chunkCache).clear();
                    }
                }
            }
        } catch (Exception ignored) {}
    }
}
