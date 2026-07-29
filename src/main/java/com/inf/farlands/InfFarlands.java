package com.inf.farlands;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.world.level.Level;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.inf.farlands.network.FarLandsSectionBlocksUpdatePacket;
import com.inf.farlands.terrain.BetaTerrain;

import net.neoforged.neoforge.event.level.ChunkEvent;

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

    private static final Method M_BUILD_WINDOW;
    static {
        try {
            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private final Map<ServerPlayer, Integer> lastSectionY = new ConcurrentHashMap<>();

    public InfFarlands(IEventBus modBus, ModContainer container) {
        modBus.addListener(this::registerPayloads);
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
        NeoForge.EVENT_BUS.addListener(this::onOverworldLoad);
        NeoForge.EVENT_BUS.addListener(this::onChunkLoad);
    }

    private void onServerTick(ServerTickEvent.Post event) {
        if (++tickCounter % TRIM_INTERVAL == 0)
            HashUtil.trimLookups(tickCounter);
        ServerLevel level = event.getServer().overworld();
        if (level == null)
            return;
        for (ServerPlayer player : level.players()) {
            int sectionY = player.getBlockY() / 16;
            Integer last = lastSectionY.put(player, sectionY);
            if (last != null && last.intValue() != sectionY) {
                int minY = sectionY - 8;
                int maxY = sectionY + 8;
                int viewDist = event.getServer().getPlayerList().getViewDistance();
                ChunkPos center = player.chunkPosition();
                for (int dx = -viewDist; dx <= viewDist; dx++) {
                    for (int dz = -viewDist; dz <= viewDist; dz++) {
                        LevelChunk chunk = level.getChunkSource().getChunkNow(center.x + dx, center.z + dz);
                        if (chunk != null) {
                            try {
                                M_BUILD_WINDOW.invoke(chunk, minY, maxY);
                            } catch (Exception e) {
                                LOGGER.error("Failed to rebuild window for chunk {}", chunk.getPos(), e);
                            }
                            player.connection.send(new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null));
                        }
                    }
                }
            }
        }
    }

    private void onOverworldLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel sl && sl.dimension() == Level.OVERWORLD) {
            BetaTerrain.initialize(sl.getSeed());
        }
    }

    private void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel sl && event.getChunk() instanceof LevelChunk chunk) {
            for (ServerPlayer player : sl.players()) {
                int dist = Math.max(Math.abs(player.chunkPosition().x - chunk.getPos().x),
                        Math.abs(player.chunkPosition().z - chunk.getPos().z));
                if (dist <= sl.getServer().getPlayerList().getViewDistance()) {
                    int sectionY = player.getBlockY() / 16;
                    int minY = sectionY - 8;
                    int maxY = sectionY + 8;
                    try {
                        M_BUILD_WINDOW.invoke(chunk, minY, maxY);
                    } catch (Exception e) {
                        LOGGER.error("Failed to build window for chunk {}", chunk.getPos(), e);
                    }
                    player.connection.send(new ClientboundLevelChunkWithLightPacket(chunk, sl.getLightEngine(), null, null));
                    break;
                }
            }
        }
    }
    // private void onClientTick(ClientTickEvent.Post event) {
    // if (++tickCounter % TRIM_INTERVAL == 0)
    // HashUtil.trimLookups(tickCounter);
    // }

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
    }

}