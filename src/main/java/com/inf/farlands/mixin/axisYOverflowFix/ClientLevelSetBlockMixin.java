package com.inf.farlands.mixin.axisYOverflowFix;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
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

    @Unique
    private BlockState farlands$oldStateBeforeSetBlock;

    @Inject(method = "setBlock", at = @At("HEAD"))
    private void expandWindowAndCaptureOldState(BlockPos pos, BlockState state, int flags, int recursionLeft,
            CallbackInfoReturnable<Boolean> cir) {
        net.minecraft.client.multiplayer.ClientLevel self = (net.minecraft.client.multiplayer.ClientLevel) (Object) this;
        this.farlands$oldStateBeforeSetBlock = self.getBlockState(pos);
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
    private void forceBlockStateAndDirty(BlockPos pos, BlockState state, int flags, int recursionLeft,
            CallbackInfoReturnable<Boolean> cir) {
        if (Boolean.FALSE.equals(cir.getReturnValue())) {
            // LevelChunk.setBlockState returned null (section all-air optimization),
            // which means the block state was NOT actually changed. Force it.
            net.minecraft.client.multiplayer.ClientLevel self = (net.minecraft.client.multiplayer.ClientLevel) (Object) this;
            LevelChunk chunk = self.getChunkAt(pos);
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(pos.getY()));
            section.setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, state, false);
            BlockState oldState = this.farlands$oldStateBeforeSetBlock;
            if (oldState != null && oldState != state) {
                self.setBlocksDirty(pos, oldState, state);
            }
        }
    }
}
