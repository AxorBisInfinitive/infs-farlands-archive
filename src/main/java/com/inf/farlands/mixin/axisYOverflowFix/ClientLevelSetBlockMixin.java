package com.inf.farlands.mixin.axisYOverflowFix;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;

@Mixin(net.minecraft.client.multiplayer.ClientLevel.class)
public class ClientLevelSetBlockMixin {

    private static final Logger LOGGER = LoggerFactory.getLogger("inf_farlands.SetBlockDebug");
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
            LOGGER.info("expandWindow for Y={} oldWin=[{},{}] newWin=[{},{}]",
                    pos.getY(), chunk.getMinSection(), chunk.getMaxSection(), winMin, winMax);
            try {
                M_BUILD_WINDOW.invoke(chunk, winMin, winMax);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    @Inject(method = "setBlock", at = @At("RETURN"))
    private void forceBlockStateAndNukeRender(BlockPos pos, BlockState state, int flags, int recursionLeft,
            CallbackInfoReturnable<Boolean> cir) {
        boolean returned = cir.getReturnValue();
        LOGGER.info("setBlock RETURN: pos=({},{},{}) newState={} flags={} returned={}",
                pos.getX(), pos.getY(), pos.getZ(), state, flags, returned);
        if (Boolean.FALSE.equals(returned)) {
            net.minecraft.client.multiplayer.ClientLevel self = (net.minecraft.client.multiplayer.ClientLevel) (Object) this;
            LevelChunk chunk = self.getChunkAt(pos);
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(pos.getY()));
            BlockState before = section.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
            section.setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, state, false);
            BlockState after = section.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
            LOGGER.info("setBlock FORCE: sectionY={} before={} after={} hasOnlyAir={}",
                    pos.getY() >> 4, before, after, section.hasOnlyAir());
            Minecraft.getInstance().levelRenderer.allChanged();
        }
    }
}
