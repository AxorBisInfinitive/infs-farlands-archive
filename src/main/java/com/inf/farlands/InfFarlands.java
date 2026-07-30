package com.inf.farlands;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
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

import java.lang.reflect.Method;
import java.util.Map;
import java.util.WeakHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod("inf_farlands")
public class InfFarlands {
    public static final String MODID = "inf_farlands";

    public static final Logger LOGGER = LoggerFactory.getLogger(InfFarlands.class);

    // --------------------------------

    private static volatile int tickCounter = 0;
    private static final int TRIM_INTERVAL = 200;
    private static final int WINDOW_CHECK_INTERVAL = 20;
    private static final int HALF_BELOW = 17;
    private static final int HALF_ABOVE = 16;

    private final Map<ServerPlayer, Integer> lastPlayerSectionY = new WeakHashMap<>();

    private static final Method M_BUILD_WINDOW;
    private static final Method M_FILL_WINDOW;

    static {
        try {
            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);
            M_FILL_WINDOW = NoiseBasedChunkGenerator.class.getDeclaredMethod(
                    "fillWindowSections", ServerLevel.class, ChunkAccess.class, int.class, int.class);
            M_FILL_WINDOW.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    public static long getServerTickCount() {
        return tickCounter;
    }

    public InfFarlands(IEventBus modBus, ModContainer container) {
        modBus.addListener(this::registerPayloads);
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        NeoForge.EVENT_BUS.addListener(this::onServerTick);
        NeoForge.EVENT_BUS.addListener(this::onOverworldLoad);
    }

    private void onServerTick(ServerTickEvent.Post event) {
        if (++tickCounter % TRIM_INTERVAL == 0)
            HashUtil.trimLookups(tickCounter);

        if (tickCounter % WINDOW_CHECK_INTERVAL == 0) {
            for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
                int newSec = player.getBlockY() / 16;
                Integer old = lastPlayerSectionY.put(player, newSec);
                if (old != null && Math.abs(newSec - old) >= 8) {
                    rebuildTrackedChunkWindows(player);
                }
            }
        }
    }

    private void rebuildTrackedChunkWindows(ServerPlayer player) {
        int sectionY = player.getBlockY() / 16;
        ServerLevel level = player.serverLevel();
        NoiseBasedChunkGenerator gen =
                (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();
        int minY = sectionY - HALF_BELOW;
        int maxY = sectionY + HALF_ABOVE;
        int viewDist = level.getServer().getPlayerList().getViewDistance();
        ChunkPos center = player.chunkPosition();
        for (int dx = -viewDist; dx <= viewDist; dx++) {
            for (int dz = -viewDist; dz <= viewDist; dz++) {
                ChunkAccess ca = level.getChunkSource().getChunk(
                        center.x + dx, center.z + dz,
                        ChunkStatus.FULL, false);
                if (ca instanceof LevelChunk chunk) {
                    try {
                        M_BUILD_WINDOW.invoke(chunk, minY, maxY);
                        M_FILL_WINDOW.invoke(gen, level, chunk, minY, maxY);
                        M_BUILD_WINDOW.invoke(chunk, minY, maxY);
                    } catch (Exception ignored) {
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
