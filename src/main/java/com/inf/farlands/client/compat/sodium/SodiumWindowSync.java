package com.inf.farlands.client.compat.sodium;

import com.inf.farlands.InfFarlands;
import com.inf.farlands.WindowedChunk;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.lighting.LevelLightEngine;

import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * sodium 环境下的窗口跟随（Z 方案的 sodium 版）+ D 层集合同步。
 *
 * vanilla 下 ViewAreaMixin 每帧 moveWindowTo(相机Y)；sodium @Overwrite setupRender
 * 后 ViewArea.repositionCamera 不再被调用——客户端窗口只在包/setblock 滑窗时更新，
 * sodium 的 RenderSection 集合（ChunkTracker XZ 驱动）也不跟随垂直移动——纯 Y tp 后
 * 放置方块无法渲染。
 *
 * 每帧（RenderFrameEvent.Pre，主线程）：
 *   1. 玩家 chunk moveWindowTo(玩家 sectionY)——buildWindow 早退，窗口不变零开销
 *   2. (chunkX, chunkZ, windowMinY) 变化时反射调 renderSectionManager.onChunkAdded(x, z)
 *      ——用当前窗口重建该 chunk 的集合（onSectionAdded 的 containsKey 幂等）
 *
 * 已知限制：旧窗口 section 残留（仅内存，远处不渲染）；纯 Y tp 后旧数据缺失（空气）。
 * 反射链全字符串（sodium 不在编译 classpath）；失败禁用（WARN 一次），功能退化不崩。
 */
public final class SodiumWindowSync {

    private static boolean checkedSodium;
    private static boolean sodiumLoaded;

    private static Class<?> swrClass;
    private static Method mInstanceNullable;
    private static Field fRenderSectionManager;
    private static Method mOnChunkAdded;
    private static Method mOnSectionRemoved;

    private static ClientLevel lastLevel;
    private static long lastSyncX = Long.MIN_VALUE;
    private static long lastSyncZ = Long.MIN_VALUE;
    private static int lastSyncMinY = Integer.MIN_VALUE;

    private static boolean disabled;
    private static boolean warned;

    private SodiumWindowSync() {
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SodiumWindowSync::onRenderFrame);
    }

    private static boolean sodiumLoaded() {
        if (!checkedSodium) {
            checkedSodium = true;
            try {
                sodiumLoaded = ModList.get().isLoaded("sodium");
            } catch (Exception e) {
                sodiumLoaded = false;
            }
        }
        return sodiumLoaded;
    }

    private static void onRenderFrame(RenderFrameEvent.Pre event) {
        if (!sodiumLoaded() || disabled) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ClientLevel level = mc.level;
        if (player == null || level == null) {
            return;
        }

        // 世界切换时重置检测状态
        if (level != lastLevel) {
            lastLevel = level;
            lastSyncX = Long.MIN_VALUE;
            lastSyncZ = Long.MIN_VALUE;
            lastSyncMinY = Integer.MIN_VALUE;
        }

        int chunkX = SectionPos.blockToSectionCoord(player.getBlockX());
        int chunkZ = SectionPos.blockToSectionCoord(player.getBlockZ());
        int sectionY = Mth.floorDiv(player.getBlockY(), 16);

        LevelChunk chunk = level.getChunk(chunkX, chunkZ);
        // 未加载/数据未到：交给 ChunkTracker（chunk ready 时按包窗口创建集合），跳过
        if (chunk == null || chunk instanceof EmptyLevelChunk) {
            return;
        }

        ((WindowedChunk) chunk).moveWindowTo(sectionY);

        int minY = ((WindowedChunk) chunk).getWindowMinY();
        if (chunkX == lastSyncX && chunkZ == lastSyncZ && minY == lastSyncMinY) {
            return;
        }
        lastSyncX = chunkX;
        lastSyncZ = chunkZ;
        lastSyncMinY = minY;

        // §7.3 滑出丢弃：持有边界 ±2 外移除 allSections + 清光照 + sodium 集合移除
        discardOutsideHoldBoundary(chunk);

        try {
            Object rsm = renderSectionManager();
            if (rsm != null) {
                mOnChunkAdded.invoke(rsm, chunkX, chunkZ);
            }
        } catch (Exception e) {
            warnOnce();
            disabled = true;
        }
    }

    /**
     * §7.3 滑出丢弃（sodium 版，修订同 ViewArea：丢弃参考 = 持有边界 ∪ 视图窗口并集）。
     * 空 section 不丢（防懒创建循环）。onSectionRemoved 反射失败仅 WARN 不禁用——
     * 窗口跟随（onChunkAdded）独立可用，丢弃降级为保守持有（内存略增，无碍）。
     */
    private static void discardOutsideHoldBoundary(LevelChunk chunk) {
        WindowedChunk wc = (WindowedChunk) chunk;
        int viewMin = wc.getWindowMinY();
        int viewMax = wc.getWindowMaxY();
        int holdMin = wc.lastPacketMinY();
        int dropBelow;
        int dropAbove;
        if (holdMin == Integer.MIN_VALUE) {
            dropBelow = viewMin - 2;
            dropAbove = viewMax + 2;
        } else {
            dropBelow = Math.min(holdMin, viewMin) - 2;
            dropAbove = Math.max(wc.lastPacketMaxY(), viewMax) + 2;
        }
        ChunkPos cpos = chunk.getPos();
        ClientLevel level = Minecraft.getInstance().level;
        Iterator<Map.Entry<Integer, LevelChunkSection>> it = wc.windowedAllSections().entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, LevelChunkSection> e = it.next();
            int sy = e.getKey();
            LevelChunkSection s = e.getValue();
            if (s != null && !s.hasOnlyAir() && (sy < dropBelow || sy > dropAbove)) {
                it.remove();
                if (level != null) {
                    SectionPos spos = SectionPos.of(cpos, sy);
                    LevelLightEngine le = level.getLightEngine();
                    le.queueSectionData(LightLayer.BLOCK, spos, null);
                    le.queueSectionData(LightLayer.SKY, spos, null);
                    le.updateSectionStatus(spos, true);
                }
                sodiumOnSectionRemoved(chunk, sy);
            }
        }
    }

    private static void sodiumOnSectionRemoved(LevelChunk chunk, int sy) {
        try {
            if (mOnSectionRemoved == null) {
                mOnSectionRemoved = Class.forName("net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager")
                        .getMethod("onSectionRemoved", int.class, int.class, int.class);
            }
            Object rsm = renderSectionManager();
            if (rsm != null) {
                mOnSectionRemoved.invoke(rsm, chunk.getPos().x, sy, chunk.getPos().z);
            }
        } catch (Exception e) {
            warnOnce();
        }
    }

    private static Object renderSectionManager() throws Exception {
        if (swrClass == null) {
            swrClass = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
            mInstanceNullable = swrClass.getMethod("instanceNullable");
            fRenderSectionManager = swrClass.getDeclaredField("renderSectionManager");
            fRenderSectionManager.setAccessible(true);
            mOnChunkAdded = Class.forName("net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager")
                    .getMethod("onChunkAdded", int.class, int.class);
        }
        Object swr = mInstanceNullable.invoke(null);
        return swr == null ? null : fRenderSectionManager.get(swr);
    }

    private static void warnOnce() {
        if (!warned) {
            warned = true;
            InfFarlands.LOGGER.warn("SodiumWindowSync: sodium reflection failed, window sync disabled");
        }
    }
}
