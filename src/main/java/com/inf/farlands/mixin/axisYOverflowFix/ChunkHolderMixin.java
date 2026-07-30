package com.inf.farlands.mixin.axisYOverflowFix;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import it.unimi.dsi.fastutil.shorts.ShortOpenHashSet;
import it.unimi.dsi.fastutil.shorts.ShortSet;

import java.util.List;

@Mixin(ChunkHolder.class)
public class ChunkHolderMixin {

    private static final int MAX_SECTION_INDEX = 128;

    @Shadow @Final @Mutable
    private ShortSet[] changedBlocksPerSection;

    @Shadow
    private boolean hasChangedSections;

    @Shadow
    private ChunkHolder.PlayerProvider playerProvider;

    @Shadow
    private LevelChunk getTickingChunk() { return null; }

    @Shadow
    private void broadcast(List<ServerPlayer> players, Packet<?> packet) {}

    @Overwrite
    public void blockChanged(BlockPos pos) {
        LevelChunk levelchunk = this.getTickingChunk();
        if (levelchunk != null) {
            int i = levelchunk.getSectionIndex(pos.getY());
            if (i < 0) return;
            if (i < MAX_SECTION_INDEX) {
                if (i >= this.changedBlocksPerSection.length) {
                    ShortSet[] expanded = new ShortSet[Math.min(i + 1, MAX_SECTION_INDEX)];
                    System.arraycopy(this.changedBlocksPerSection, 0, expanded, 0, this.changedBlocksPerSection.length);
                    this.changedBlocksPerSection = expanded;
                }
                if (this.changedBlocksPerSection[i] == null) {
                    this.hasChangedSections = true;
                    this.changedBlocksPerSection[i] = new ShortOpenHashSet();
                }
                this.changedBlocksPerSection[i].add(SectionPos.sectionRelativePos(pos));
            }
            BlockState state = levelchunk.getBlockState(pos);
            List<ServerPlayer> players = this.playerProvider.getPlayers(levelchunk.getPos(), false);
            if (!players.isEmpty()) {
                this.broadcast(players, new ClientboundBlockUpdatePacket(pos, state));
            }
        }
    }
}
