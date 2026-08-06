package com.inf.farlands;

import com.mojang.brigadier.CommandDispatcher;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LevelLightEngine;

import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * 诊断命令：/farlands section light dump —— 服务端 dump 玩家当前 section 的
 * sky/block 光照层全量矩阵；/farlands client section light dump —— 客户端
 * （渲染端）同格式 dump，用于与服务端值对比定位同步断链。op 权限（客户端命令
 * 单机可用）。
 */
public class FarLandsCommands {

    public static void register(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(
                Commands.literal("farlands")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.literal("section")
                                .then(Commands.literal("light")
                                        .then(Commands.literal("dump")
                                                .executes(ctx -> dump(ctx.getSource()))))));
    }

    public static void registerClient(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(
                Commands.literal("farlands")
                        .then(Commands.literal("client")
                                .then(Commands.literal("section")
                                        .then(Commands.literal("light")
                                                .then(Commands.literal("dump")
                                                        .executes(ctx -> dumpClient(ctx.getSource())))))));
    }

    private static int dump(CommandSourceStack source) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            ServerLevel level = player.serverLevel();
            BlockPos pos = player.blockPosition();
            SectionPos sec = SectionPos.of(pos);
            LevelLightEngine le = level.getChunkSource().getLightEngine();

            InfFarlands.LOGGER.info("FLDUMP server pos={},{},{} sec={},{},{}",
                    pos.getX(), pos.getY(), pos.getZ(), sec.x(), sec.y(), sec.z());
            dumpLayer(le, LightLayer.SKY, sec);
            dumpLayer(le, LightLayer.BLOCK, sec);
            dumpBlocks(level, sec);
            source.sendSuccess(() -> Component.literal("farlands section light dump -> 见服务端日志"), false);
        } catch (Exception e) {
            InfFarlands.LOGGER.error("FLDUMP server err", e);
        }
        return 1;
    }

    private static int dumpClient(CommandSourceStack source) {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null || mc.player == null) {
                return 1;
            }
            BlockPos pos = mc.player.blockPosition();
            SectionPos sec = SectionPos.of(pos);
            LevelLightEngine le = mc.level.getLightEngine();

            InfFarlands.LOGGER.info("FLDUMP client pos={},{},{} sec={},{},{}",
                    pos.getX(), pos.getY(), pos.getZ(), sec.x(), sec.y(), sec.z());
            dumpLayer(le, LightLayer.SKY, sec);
            dumpLayer(le, LightLayer.BLOCK, sec);
            dumpBlocks(mc.level, sec);
        } catch (Exception e) {
            InfFarlands.LOGGER.error("FLDUMP client err", e);
        }
        return 1;
    }

    private static void dumpLayer(LevelLightEngine le, LightLayer layer, SectionPos sec) {
        DataLayer dl = le.getLayerListener(layer).getDataLayerData(sec);
        String tag = layer == LightLayer.SKY ? "SKY" : "BLK";
        if (dl == null) {
            InfFarlands.LOGGER.info("FLDUMP {} secY={} null", tag, sec.y());
            return;
        }
        if (dl.isEmpty()) {
            InfFarlands.LOGGER.info("FLDUMP {} secY={} empty", tag, sec.y());
            return;
        }
        for (int y = 0; y < 16; y++) {
            StringBuilder sb = new StringBuilder();
            sb.append("FLDUMP ").append(tag).append(" secY=").append(sec.y()).append(" y=").append(y);
            for (int z = 0; z < 16; z++) {
                sb.append("\nFLDUMP   z=").append(z).append(' ');
                for (int x = 0; x < 16; x++) {
                    sb.append(Character.forDigit(dl.get(x, y, z) & 0xFF, 16));
                }
            }
            InfFarlands.LOGGER.info("{}", sb);
        }
    }

    /** 方块矩阵（. = 空气，# = 非空气）——与光照矩阵对照，区分方块格 0（正常）与空气格 0（异常） */
    private static void dumpBlocks(Level level, SectionPos sec) {
        try {
            net.minecraft.world.level.chunk.ChunkAccess ca = level.getChunk(sec.x(), sec.z(), ChunkStatus.FULL, false);
            if (!(ca instanceof LevelChunk lc)) {
                InfFarlands.LOGGER.info("FLDUMP BLOCKS secY={} null", sec.y());
                return;
            }
            LevelChunkSection s = ((com.inf.farlands.WindowedChunk) lc).windowedAllSections().get(sec.y());
            if (s == null) {
                InfFarlands.LOGGER.info("FLDUMP BLOCKS secY={} empty", sec.y());
                return;
            }
            for (int y = 0; y < 16; y++) {
                StringBuilder sb = new StringBuilder();
                sb.append("FLDUMP BLOCKS secY=").append(sec.y()).append(" y=").append(y);
                for (int z = 0; z < 16; z++) {
                    sb.append("\nFLDUMP   z=").append(z).append(' ');
                    for (int x = 0; x < 16; x++) {
                        sb.append(s.getBlockState(x, y, z).isAir() ? '.' : '#');
                    }
                }
                InfFarlands.LOGGER.info("{}", sb);
            }
        } catch (Exception e) {
            InfFarlands.LOGGER.error("FLDUMP BLOCKS err", e);
        }
    }
}
