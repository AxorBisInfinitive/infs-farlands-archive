package com.inf.farlands.mixin.axisYOverflowFix;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;

@Mixin(net.minecraft.client.multiplayer.ClientLevel.class)
public class ClientLevelSetBlockMixin {

    private static final Method M_BUILD_WINDOW;

    static {
        try {
            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);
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
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    @Inject(method = "setBlock", at = @At("RETURN"))
    private void nukeRenderOnClientBreak(BlockPos pos, BlockState state, int flags, int recursionLeft,
            CallbackInfoReturnable<Boolean> cir) {
        // flags=11 means client-side prediction break (destroyBlock path).
        // When the section becomes all air after removal of its last block,
        // the normal markAndNotifyBlock path may not trigger a visible recompile.
        if (flags == 11 && state.isAir() && Boolean.TRUE.equals(cir.getReturnValue())) {
            Minecraft.getInstance().levelRenderer.allChanged();
        }
    }
}
