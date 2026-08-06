package com.inf.farlands;

import com.mojang.brigadier.CommandDispatcher;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LevelLightEngine;

import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * 诊断命令：/farlands section light dump —— 服务端 dump 玩家当前 section 的
 * sky/block 光照层（摘要 + 0 格与中间值格列表）。op 权限。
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

    private static int dump(CommandSourceStack source) {
        try {
            ServerPlayer player = source.getPlayerOrException();
            ServerLevel level = player.serverLevel();
            BlockPos pos = player.blockPosition();
            SectionPos sec = SectionPos.of(pos);
            LevelLightEngine le = level.getChunkSource().getLightEngine();

            InfFarlands.LOGGER.info("FLDUMP pos={},{},{} sec={},{},{}",
                    pos.getX(), pos.getY(), pos.getZ(), sec.x(), sec.y(), sec.z());
            dumpLayer(le, LightLayer.SKY, sec);
            dumpLayer(le, LightLayer.BLOCK, sec);
            source.sendSuccess(() -> Component.literal("farlands section light dump -> 见服务端日志"), false);
        } catch (Exception e) {
            InfFarlands.LOGGER.error("FLDUMP err", e);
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
        int zero = 0;
        int full = 0;
        int mid = 0;
        StringBuilder zeros = new StringBuilder();
        StringBuilder mids = new StringBuilder();
        int zeroShown = 0;
        int midShown = 0;
        int baseX = SectionPos.sectionToBlockCoord(sec.x());
        int baseY = SectionPos.sectionToBlockCoord(sec.y());
        int baseZ = SectionPos.sectionToBlockCoord(sec.z());
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    int v = dl.get(x, y, z) & 0xFF;
                    if (v == 0) {
                        zero++;
                        if (zeroShown < 32) {
                            zeros.append('(').append(baseX + x).append(',').append(baseY + y).append(',')
                                    .append(baseZ + z).append(')');
                            zeroShown++;
                        }
                    } else if (v == 15) {
                        full++;
                    } else {
                        mid++;
                        if (midShown < 16) {
                            mids.append('(').append(baseX + x).append(',').append(baseY + y).append(',')
                                    .append(baseZ + z).append(")=").append(v);
                            midShown++;
                        }
                    }
                }
            }
        }
        InfFarlands.LOGGER.info("FLDUMP {} secY={} zero={} full={} mid={} zeros[{}] mid[{}]",
                tag, sec.y(), zero, full, mid, zeros, mids);
    }
}
