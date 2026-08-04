package com.inf.farlands.mixin.axisYOverflowFix;

import com.inf.farlands.InfFarlands;
import com.inf.farlands.WindowedChunk;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public class ClientLevelMixin {

    // S2: same sliding-window semantics as ClientLevelSetBlockMixin — a
    // server-confirmed block update outside the window slides the window.
    @Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"))
    private void ensureWindowExpanded(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
        ClientLevel self = (ClientLevel)(Object)this;
        int cx = SectionPos.blockToSectionCoord(pos.getX());
        int cz = SectionPos.blockToSectionCoord(pos.getZ());
        LevelChunk chunk = self.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
        if (chunk == null) return;
        int sectionY = pos.getY() >> 4;
        ((WindowedChunk) chunk).expandWindowTo(sectionY);
    }

    // [C2] 服务端确认包到达时的边界快照（区分：tp 前持有边界状态）
    @Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"))
    private void logVerifiedHead(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
        if (Math.abs(pos.getY()) <= 100_000_000) {
            return;
        }
        ClientLevel self = (ClientLevel)(Object)this;
        LevelChunk chunk = self.getChunkSource().getChunk(
                SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()), ChunkStatus.FULL, false);
        if (chunk != null) {
            WindowedChunk wc = (WindowedChunk) chunk;
            InfFarlands.LOGGER.info("[C2] verifiedHead y={} hold=[{},{}] view=[{},{}]",
                    pos.getY(), wc.lastPacketMinY(), wc.lastPacketMaxY(),
                    wc.getWindowMinY(), wc.getWindowMaxY());
        }
    }

    // [C3] 写入后：逻辑层查询 vs allSections 状态（区分写入失败/丢弃/查询错位）
    @Inject(method = "setServerVerifiedBlockState", at = @At("RETURN"))
    private void logVerifiedReturn(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
        if (Math.abs(pos.getY()) <= 100_000_000) {
            return;
        }
        ClientLevel self = (ClientLevel)(Object)this;
        boolean hasData = false;
        LevelChunk chunk = self.getChunkSource().getChunk(
                SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getZ()), ChunkStatus.FULL, false);
        if (chunk != null) {
            LevelChunkSection s = ((WindowedChunk) chunk).windowedAllSections().get(pos.getY() >> 4);
            hasData = s != null && !s.hasOnlyAir();
        }
        InfFarlands.LOGGER.info("[C3] verifiedReturn y={} state={} logical={} allSectionsHas={}",
                pos.getY(), state, self.getBlockState(pos), hasData);
    }
}
