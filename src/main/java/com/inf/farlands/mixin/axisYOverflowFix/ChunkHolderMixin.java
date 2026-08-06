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
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LevelLightEngine;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
            int sy = SectionPos.blockToSectionCoord(pos.getY());
            ShortSet set = this.changedSectionsMap.computeIfAbsent(sy, s -> new ShortOpenHashSet());
            set.add(SectionPos.sectionRelativePos(pos));
            this.hasChangedSections = true;
        }
    }

    /**
     * 诊断（LIGHTPKT）：光照包发送内容采样——与 ClientboundLightUpdatePacketData.prepareSectionData
     * 同一表达式（getLayerListener(layer).getDataLayerData(SectionPos.of(chunkPos, minLightSection+i)）），
     * 采样值 = 包内实际数据。sample 编码：-1 = 无数据层，-2 = 空层，≥0 = (0,0,0) 格值。
     */
    @Unique
    private void logLightPkt(ChunkPos cpos, LevelLightEngine le, BitSet blockMask, BitSet skyMask) {
        StringBuilder blockSb = new StringBuilder();
        for (int i = blockMask.nextSetBit(0); i >= 0; i = blockMask.nextSetBit(i + 1)) {
            SectionPos spos = SectionPos.of(cpos, le.getMinLightSection() + i);
            DataLayer dl = le.getLayerListener(LightLayer.BLOCK).getDataLayerData(spos);
            int sample = dl == null ? -1 : (dl.isEmpty() ? -2 : (dl.get(0, 0, 0) & 0xFF));
            blockSb.append(i).append('=').append(sample).append(' ');
        }
        StringBuilder skySb = new StringBuilder();
        for (int i = skyMask.nextSetBit(0); i >= 0; i = skyMask.nextSetBit(i + 1)) {
            SectionPos spos = SectionPos.of(cpos, le.getMinLightSection() + i);
            DataLayer dl = le.getLayerListener(LightLayer.SKY).getDataLayerData(spos);
            int sample = dl == null ? -1 : (dl.isEmpty() ? -2 : (dl.get(0, 0, 0) & 0xFF));
            skySb.append(i).append('=').append(sample).append(' ');
        }
        InfFarlands.LOGGER.info("LIGHTPKT chunk={},{} blockSecs={} blockSamples[{}] skySecs={} skySamples[{}]",
                cpos.x, cpos.z, blockMask.cardinality(), blockSb, skyMask.cardinality(), skySb);
    }

    /**
     * 诊断（SLC）：filter 设置链 F3/F4——HEAD 打 secY 与 light 范围，
     * RETURN 打 filter 最终状态（getChunkIfPresent null 或 range 失败 → filter 不变）。
     */
    @Inject(method = "sectionLightChanged", at = @At("HEAD"))
    private void diagSectionLightChangedHead(LightLayer type, int sectionY, CallbackInfo ci) {
        InfFarlands.LOGGER.info("SLC head type={} secY={} range=[{},{}]",
                type.name(), sectionY, this.lightEngine.getMinLightSection(), this.lightEngine.getMaxLightSection());
    }

    @Inject(method = "sectionLightChanged", at = @At("RETURN"))
    private void diagSectionLightChangedTail(LightLayer type, int sectionY, CallbackInfo ci) {
        InfFarlands.LOGGER.info("SLC tail filterB={} filterS={}",
                this.blockChangedLightSectionFilter.cardinality(), this.skyChangedLightSectionFilter.cardinality());
    }

    @Overwrite
    public void broadcastChanges(LevelChunk chunk) {
        if (this.hasChangedSections || !this.skyChangedLightSectionFilter.isEmpty() || !this.blockChangedLightSectionFilter.isEmpty()) {
            Level level = chunk.getLevel();
            if (!this.skyChangedLightSectionFilter.isEmpty() || !this.blockChangedLightSectionFilter.isEmpty()) {
                List<ServerPlayer> list = this.playerProvider.getPlayers(chunk.getPos(), true);
                if (!list.isEmpty()) {
                    this.logLightPkt(chunk.getPos(), this.lightEngine,
                            this.blockChangedLightSectionFilter, this.skyChangedLightSectionFilter);
                    this.broadcast(list, new ClientboundLightUpdatePacket(
                            chunk.getPos(), this.lightEngine,
                            this.skyChangedLightSectionFilter, this.blockChangedLightSectionFilter));
                }
                this.skyChangedLightSectionFilter.clear();
                this.blockChangedLightSectionFilter.clear();
            }

            if (this.hasChangedSections) {
                List<ServerPlayer> list1 = this.playerProvider.getPlayers(chunk.getPos(), false);
                // S6 诊断（#22 追踪）：广播入口——chunk pos / 玩家列表 / 变更 section 集合
                if (Math.abs(chunk.getPos().x) > 100_000_000 || Math.abs(chunk.getPos().z) > 100_000_000) {
                    InfFarlands.LOGGER.info("S6 chunk={},{} players={} sections={}",
                            chunk.getPos().x, chunk.getPos().z, list1.size(), this.changedSectionsMap.keySet());
                }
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
                            // S7 诊断（#22 追踪）：单方块广播——pos 解码值 / 状态 / 玩家数量
                            if (Math.abs(blockpos.getX()) > 100_000_000 || Math.abs(blockpos.getZ()) > 100_000_000
                                    || Math.abs(blockpos.getY()) > 100_000_000) {
                                InfFarlands.LOGGER.info("S7 pos={},{},{} state={} players={}",
                                        blockpos.getX(), blockpos.getY(), blockpos.getZ(), blockstate, list1.size());
                            }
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
