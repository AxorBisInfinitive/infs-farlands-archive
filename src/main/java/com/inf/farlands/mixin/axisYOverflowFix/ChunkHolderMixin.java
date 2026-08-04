package com.inf.farlands.mixin.axisYOverflowFix;

import com.inf.farlands.InfFarlands;
import com.inf.farlands.WindowedChunk;
import com.inf.farlands.network.FarLandsSectionBlocksUpdatePacket;

import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import it.unimi.dsi.fastutil.shorts.ShortSet;

import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacket;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LevelLightEngine;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ChunkHolder.class)
public class ChunkHolderMixin {

    /**
     * 方块变化按「绝对 sectionY」记录（Map），广播时用绝对坐标 + 3int 编码。
     * 这取代了 vanilla 的 changedBlocksPerSection 数组（其索引是 Level 的
     * section 索引，极端 Y 越界；若改用窗口索引则与 broadcastChanges 的
     * vanilla 解码错位，导致 sectionY 系统性偏移 -(windowMinY+4)——
     * 表现为真树叶上方 112 格出现无法破坏的假树叶投影）。
     *
     * 批量路径发送 mod 自定义包 FarLandsSectionBlocksUpdatePacket（3int 编码），
     * 因为 vanilla ClientboundSectionBlocksUpdatePacket 用 SectionPos.asLong()
     * 哈希编码，side-channel 是进程内的：客户端解码时 miss → 回退位解码 →
     * 极端 Y 截断。
     */
    @Unique
    private final Map<Integer, ShortSet> changedSectionsMap = new HashMap<>();

    @Shadow
    private boolean hasChangedSections;

    @Shadow
    private ChunkHolder.PlayerProvider playerProvider;

    @Shadow @Final
    private BitSet blockChangedLightSectionFilter;

    @Shadow @Final
    private BitSet skyChangedLightSectionFilter;

    @Shadow @Final
    private LevelLightEngine lightEngine;

    @Shadow
    private LevelChunk getTickingChunk() { return null; }

    @Shadow
    private void broadcast(List<ServerPlayer> players, Packet<?> packet) {}

    @Shadow
    private void broadcastBlockEntityIfNeeded(List<ServerPlayer> players, Level level, BlockPos pos, BlockState state) {}

    @Overwrite
    public void blockChanged(BlockPos pos) {
        LevelChunk levelchunk = this.getTickingChunk();
        if (levelchunk != null) {
            if (Math.abs(pos.getY()) > 100_000_000) {
                InfFarlands.LOGGER.info("[S1] blockChanged x={} y={} z={} sy={} chunk=({},{})",
                        pos.getX(), pos.getY(), pos.getZ(),
                        SectionPos.blockToSectionCoord(pos.getY()),
                        levelchunk.getPos().x, levelchunk.getPos().z);
            }
            int sy = SectionPos.blockToSectionCoord(pos.getY());
            ShortSet set = this.changedSectionsMap.computeIfAbsent(sy, s -> new ShortOpenHashSet());
            set.add(SectionPos.sectionRelativePos(pos));
            this.hasChangedSections = true;
        }
    }

    @Overwrite
    public void broadcastChanges(LevelChunk chunk) {
        if (this.hasChangedSections || !this.skyChangedLightSectionFilter.isEmpty() || !this.blockChangedLightSectionFilter.isEmpty()) {
            Level level = chunk.getLevel();
            if (!this.skyChangedLightSectionFilter.isEmpty() || !this.blockChangedLightSectionFilter.isEmpty()) {
                List<ServerPlayer> list = this.playerProvider.getPlayers(chunk.getPos(), true);
                if (!list.isEmpty()) {
                    this.broadcast(list, new ClientboundLightUpdatePacket(
                            chunk.getPos(), this.lightEngine,
                            this.skyChangedLightSectionFilter, this.blockChangedLightSectionFilter));
                }
                this.skyChangedLightSectionFilter.clear();
                this.blockChangedLightSectionFilter.clear();
            }

            if (this.hasChangedSections) {
                List<ServerPlayer> list1 = this.playerProvider.getPlayers(chunk.getPos(), false);
                for (Map.Entry<Integer, ShortSet> entry : this.changedSectionsMap.entrySet()) {
                    ShortSet shortset = entry.getValue();
                    if (shortset.isEmpty()) {
                        continue;
                    }
                    if (!list1.isEmpty()) {
                        int sy = entry.getKey();
                        SectionPos sectionpos = SectionPos.of(chunk.getPos(), sy);
                        if (shortset.size() == 1) {
                            BlockPos blockpos = sectionpos.relativeToBlockPos(shortset.iterator().nextShort());
                            BlockState blockstate = level.getBlockState(blockpos);
                            this.broadcast(list1, new ClientboundBlockUpdatePacket(blockpos, blockstate));
                            this.broadcastBlockEntityIfNeeded(list1, level, blockpos, blockstate);
                        } else {
                            LevelChunkSection section = ((WindowedChunk) chunk).windowedAllSections().get(sy);
                            if (section != null) {
                                int size = shortset.size();
                                short[] positions = new short[size];
                                BlockState[] states = new BlockState[size];
                                int idx = 0;
                                for (short s : shortset) {
                                    positions[idx] = s;
                                    states[idx] = section.getBlockState(
                                            SectionPos.sectionRelativeX(s), SectionPos.sectionRelativeY(s), SectionPos.sectionRelativeZ(s));
                                    idx++;
                                }
                                FarLandsSectionBlocksUpdatePacket pkt =
                                        new FarLandsSectionBlocksUpdatePacket(sectionpos, positions, states);
                                this.broadcast(list1, new ClientboundCustomPayloadPacket(pkt));
                                pkt.runUpdates((p, st) -> this.broadcastBlockEntityIfNeeded(list1, level, p, st));
                            }
                        }
                    }
                }
                this.changedSectionsMap.clear();
                this.hasChangedSections = false;
            }
        }
    }
}
