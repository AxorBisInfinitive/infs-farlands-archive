package com.inf.farlands;

import net.minecraft.world.level.Level;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod("inf_farlands")
public class InfFarlands {
    public static final String MODID = "inf_farlands";

    public static final Logger LOGGER = LoggerFactory.getLogger(InfFarlands.class);

    // --------------------------------

    private static volatile int tickCounter = 0;
    private static final int TRIM_INTERVAL = 200;

    private final Map<UUID, Integer> lastSectionY = new HashMap<>();
    private static final int WINDOW_BELOW = 17;
    private static final int WINDOW_ABOVE = 16;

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

        ServerLevel overworld = event.getServer().overworld();
        if (overworld == null) return;

        for (ServerPlayer player : overworld.players()) {
            int sy = player.getBlockY() / 16;
            Integer old = lastSectionY.put(player.getUUID(), sy);
            if (old == null || Math.abs(sy - old) < 2) continue;

            resendChunksY(player, overworld, old, sy);
        }
    }

    private void resendChunksY(ServerPlayer player, ServerLevel level, int oldSy, int newSy) {
        int newMin = newSy - WINDOW_BELOW;
        int newMax = newSy + WINDOW_ABOVE;
        int oldMin = oldSy - WINDOW_BELOW;
        int oldMax = oldSy + WINDOW_ABOVE;

        NoiseBasedChunkGenerator gen =
                (NoiseBasedChunkGenerator) level.getChunkSource().getGenerator();

        Method buildWindow = null;
        Method fillSection = null;
        try {
            buildWindow = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            buildWindow.setAccessible(true);
            fillSection = NoiseBasedChunkGenerator.class
                    .getDeclaredMethod("fillSection", ServerLevel.class, ChunkAccess.class, int.class);
            fillSection.setAccessible(true);
        } catch (Exception e) {
            LOGGER.error("Y resend: reflection setup failed", e);
            return;
        }
        final Method bw = buildWindow;
        final Method fs = fillSection;

        player.getChunkTrackingView().forEach(cp -> {
            LevelChunk chunk = level.getChunk(cp.x, cp.z);
            if (chunk == null) return;
            try {
                bw.invoke(chunk, newMin, newMax);
                for (int s = newMin; s < oldMin; s++)
                    fs.invoke(gen, level, chunk, s);
                for (int s = oldMax + 1; s <= newMax; s++)
                    fs.invoke(gen, level, chunk, s);
                player.connection.chunkSender.markChunkPendingToSend(chunk);
            } catch (Exception e) {
                LOGGER.error("Y resend: chunk {} failed", cp, e);
            }
        });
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