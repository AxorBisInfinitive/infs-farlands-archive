package com.inf.farlands;

import net.minecraft.world.level.Level;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.inf.farlands.network.FarLandsChunkDataPacket;
import com.inf.farlands.network.FarLandsSectionBlocksUpdatePacket;
import com.inf.farlands.terrain.BetaTerrain;

import io.netty.buffer.Unpooled;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.lighting.LevelLightEngine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod("inf_farlands")
public class InfFarlands {
    public static final String MODID = "inf_farlands";

    public static final Logger LOGGER = LoggerFactory.getLogger(InfFarlands.class);

    // --------------------------------

    private static volatile int tickCounter = 0;
    private static final int TRIM_INTERVAL = 200;

    public static long getServerTickCount() {
        return tickCounter;
    }

    public InfFarlands(IEventBus modBus, ModContainer container) {
        modBus.addListener(this::registerPayloads);
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
        NeoForge.EVENT_BUS.addListener(this::onOverworldLoad);
        if (FMLEnvironment.dist.isClient()) {
            com.inf.farlands.client.compat.sodium.SodiumWindowSync.register();
        }
    }

    private void onServerTick(ServerTickEvent.Post event) {
        if (++tickCounter % TRIM_INTERVAL == 0)
            HashUtil.trimLookups(tickCounter);
    }

    private void onOverworldLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD) {
            BetaTerrain.initialize(sl.getSeed());
        }
    }

    @SuppressWarnings("null")
    private void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(
                FarLandsSectionBlocksUpdatePacket.TYPE,
                FarLandsSectionBlocksUpdatePacket.STREAM_CODEC,
                (payload, context) -> {
                    ClientLevel level = Minecraft.getInstance().level;
                    if (level != null) {
                        payload.runUpdates((pos, state) -> level.setServerVerifiedBlockState(pos, state, 19));
                    }
                });

        // §5 section 包（window.md）：写入 allSections + 光照 X2 分支 + 持有边界更新 + 标记重建。
        // section 数据 byte[] 中转：解码需 biomeRegistry，在 handler 里 new LevelChunkSection + read。
        registrar.playToClient(
                FarLandsChunkDataPacket.TYPE,
                FarLandsChunkDataPacket.STREAM_CODEC,
                (payload, context) -> {
                    ClientLevel level = Minecraft.getInstance().level;
                    if (level == null) {
                        return;
                    }
                    int minY = payload.windowMinY();
                    LevelLightEngine le = level.getLightEngine();
                    for (FarLandsChunkDataPacket.SectionEntry e : payload.sections()) {
                        ChunkAccess chunk = level.getChunkSource()
                                .getChunk(e.chunkX(), e.chunkZ(), ChunkStatus.FULL, false);
                        if (!(chunk instanceof LevelChunk lc)) {
                            continue;
                        }
                        ((WindowedChunk) lc).setLastPacketWindow(minY, minY + 33);
                        LevelChunkSection s = lc.getSection(lc.getSectionIndexFromSectionY(e.sectionY()));
                        s.read(new FriendlyByteBuf(Unpooled.wrappedBuffer(e.sectionData())));
                        DataLayer bl = FarLandsChunkDataPacket.decodeLight(e.blockLight());
                        if (bl != null) {
                            le.queueSectionData(LightLayer.BLOCK, SectionPos.of(lc.getPos(), e.sectionY()), bl);
                        }
                        DataLayer sl = FarLandsChunkDataPacket.decodeLight(e.skyLight());
                        if (sl != null) {
                            le.queueSectionData(LightLayer.SKY, SectionPos.of(lc.getPos(), e.sectionY()), sl);
                        }
                        level.setSectionDirtyWithNeighbors(e.chunkX(), e.sectionY(), e.chunkZ());
                    }
                });
    }

}