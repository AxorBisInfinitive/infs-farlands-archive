package com.inf.farlands.mixin.axisY;

import com.inf.farlands.WindowedChunk;

import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.lighting.LightEngine;
import java.util.Map.Entry;
import java.util.Map;
import java.lang.reflect.Field;
import net.minecraft.Util;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;

import java.lang.Enum;

@SuppressWarnings({ "unchecked", "rawtypes" })
@Mixin(ThreadedLevelLightEngine.class)
public abstract class ThreadedLevelLightEngineMixin {

    private static final Method M_ADD_TASK;
    private static final Object PRE_UPDATE;
    private static final Object POST_UPDATE;
    private static final Method M_SUPER_UPDATE_SECTION_STATUS;
    private static final Method M_SUPER_SET_LIGHT_ENABLED;
    private static final Method M_SUPER_RETAIN_DATA;
    private static final Method M_SUPER_QUEUE_SECTION_DATA;
    static {
        try {
            Class<?> taskTypeClass = Class.forName("net.minecraft.server.level.ThreadedLevelLightEngine$TaskType");
            PRE_UPDATE = Enum.valueOf((Class) taskTypeClass, "PRE_UPDATE");
            POST_UPDATE = Enum.valueOf((Class) taskTypeClass, "POST_UPDATE");
            M_ADD_TASK = ThreadedLevelLightEngine.class.getDeclaredMethod(
                    "addTask",
                    int.class,
                    int.class,
                    taskTypeClass,
                    Runnable.class);
            M_ADD_TASK.setAccessible(true);
            M_SUPER_UPDATE_SECTION_STATUS = LevelLightEngine.class
                    .getDeclaredMethod("updateSectionStatus", SectionPos.class, boolean.class);
            M_SUPER_UPDATE_SECTION_STATUS.setAccessible(true);
            M_SUPER_SET_LIGHT_ENABLED = LevelLightEngine.class
                    .getDeclaredMethod("setLightEnabled", ChunkPos.class, boolean.class);
            M_SUPER_SET_LIGHT_ENABLED.setAccessible(true);
            M_SUPER_RETAIN_DATA = LevelLightEngine.class
                    .getDeclaredMethod("retainData", ChunkPos.class, boolean.class);
            M_SUPER_RETAIN_DATA.setAccessible(true);
            M_SUPER_QUEUE_SECTION_DATA = LevelLightEngine.class
                    .getDeclaredMethod("queueSectionData", LightLayer.class, SectionPos.class, DataLayer.class);
            M_SUPER_QUEUE_SECTION_DATA.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private LightChunkGetter getChunkSource() {
        try {
            Field field = LightEngine.class.getDeclaredField("chunkSource");
            field.setAccessible(true);
            return (LightChunkGetter) field.get(this);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private LevelHeightAccessor getLHA() {
        try {
            Field field = LevelLightEngine.class.getDeclaredField("levelHeightAccessor");
            field.setAccessible(true);
            return (LevelHeightAccessor) field.get(this);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Overwrite
    public CompletableFuture<ChunkAccess> initializeLight(ChunkAccess chunk, boolean lightEnabled) {
        ChunkPos chunkpos = chunk.getPos();
        ThreadedLevelLightEngine self = (ThreadedLevelLightEngine) (Object) this;

        try {
            M_ADD_TASK.invoke(self, chunkpos.x, chunkpos.z, PRE_UPDATE,
                    Util.name(() -> {
                        try {
                            Map<Integer, LevelChunkSection> all = ((WindowedChunk) chunk)
                                    .windowedAllSections();
                            for (Entry<Integer, LevelChunkSection> e : all.entrySet()) {
                                LevelChunkSection s = e.getValue();
                                if (s == null || s.hasOnlyAir()) {
                                    continue;
                                }

                                int sectionY = e.getKey();
                                M_SUPER_UPDATE_SECTION_STATUS.invoke(
                                        self,
                                        SectionPos.of(chunkpos, sectionY),
                                        false);
                            }
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    }, () -> "initializeLight: " + chunkpos));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }

        return CompletableFuture.supplyAsync(() -> {
            try {
                M_SUPER_SET_LIGHT_ENABLED.invoke(self, chunkpos, lightEnabled);
                M_SUPER_RETAIN_DATA.invoke(self, chunkpos, false);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            return chunk;
        }, p -> {
            try {
                M_ADD_TASK.invoke(self, chunkpos.x, chunkpos.z, POST_UPDATE, p);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    @Overwrite
    protected void updateChunkStatus(ChunkPos chunkPos) {
        ThreadedLevelLightEngine self = (ThreadedLevelLightEngine) (Object) this;

        // Capture section Ys on the calling thread, before addTask lambda.
        // This mirrors SkyLightEngineMixin.getChunkSource() pattern:
        // get Field fresh, setAccessible, get -> works on main thread.
        // 采集源 = allSections（window.md §4.4 连锁修正）：服务端窗口死状态后
        // getSections() 塌缩为构造默认 1 section，遍历它会漏掉其余 section 的
        // 光照清理；allSections 才是数据仓库（含极端 Y）。
        int[] sectionYs = null;
        try {
            LightChunkGetter cs = getChunkSource();
            LightChunk lc = cs.getChunkForLighting(chunkPos.x, chunkPos.z);
            if (lc instanceof ChunkAccess chunk) {
                Map<Integer, LevelChunkSection> all = ((WindowedChunk) chunk).windowedAllSections();
                sectionYs = new int[all.size()];
                int idx = 0;
                for (Integer sy : all.keySet()) {
                    sectionYs[idx++] = sy;
                }
            }
        } catch (Exception ignored) {
        }
        final int[] finalSectionYs = sectionYs;

        try {
            M_ADD_TASK.invoke(self, chunkPos.x, chunkPos.z, PRE_UPDATE,
                    Util.name(() -> {
                        try {
                            M_SUPER_RETAIN_DATA.invoke(self, chunkPos, false);
                            M_SUPER_SET_LIGHT_ENABLED.invoke(self, chunkPos, false);

                            if (finalSectionYs != null) {
                                for (int sectionY : finalSectionYs) {
                                    // 范围外 section 由 ExtremeLightHelper TTL 管理，
                                    // 不在 chunk 卸载时清——否则 ensure 建的层被误杀
                                    if (sectionY > 20 || sectionY < -5)
                                        continue;
                                    M_SUPER_QUEUE_SECTION_DATA.invoke(self,
                                            LightLayer.BLOCK,
                                            SectionPos.of(chunkPos, sectionY),
                                            null);
                                    M_SUPER_QUEUE_SECTION_DATA.invoke(self,
                                            LightLayer.SKY,
                                            SectionPos.of(chunkPos, sectionY),
                                            null);
                                }
                                for (int sectionY : finalSectionYs) {
                                    if (sectionY > 20 || sectionY < -5)
                                        continue;
                                    M_SUPER_UPDATE_SECTION_STATUS.invoke(self,
                                            SectionPos.of(chunkPos, sectionY),
                                            true);
                                }
                            } else {
                                LevelHeightAccessor lha = getLHA();
                                for (int i = lha.getMinSection() - 1; i < lha.getMaxSection(); i++) {
                                    M_SUPER_QUEUE_SECTION_DATA.invoke(self,
                                            LightLayer.BLOCK,
                                            SectionPos.of(chunkPos, i),
                                            null);
                                    M_SUPER_QUEUE_SECTION_DATA.invoke(self,
                                            LightLayer.SKY,
                                            SectionPos.of(chunkPos, i),
                                            null);
                                }
                                for (int j = lha.getMinSection(); j < lha.getMaxSection(); j++) {
                                    M_SUPER_UPDATE_SECTION_STATUS.invoke(self,
                                            SectionPos.of(chunkPos, j),
                                            true);
                                }
                            }
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                    }, () -> "updateChunkStatus " + chunkPos + " true"));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
