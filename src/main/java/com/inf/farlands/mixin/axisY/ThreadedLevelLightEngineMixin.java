package com.inf.farlands.mixin.axisY;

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
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.lighting.LightEngine;
import java.util.Map.Entry;
import java.util.Map;
import java.lang.reflect.Field;
import net.minecraft.Util;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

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
    private static final Field F_CHUNK_SOURCE;
    private static final Field F_ALL_SECTIONS;
    private static final Field F_LEVEL_HEIGHT_ACCESSOR;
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
            F_CHUNK_SOURCE = LightEngine.class.getDeclaredField("chunkSource");
            F_CHUNK_SOURCE.setAccessible(true);
            F_ALL_SECTIONS = ChunkAccess.class.getDeclaredField("allSections");
            F_ALL_SECTIONS.setAccessible(true);
            F_LEVEL_HEIGHT_ACCESSOR = LevelLightEngine.class.getDeclaredField("levelHeightAccessor");
            F_LEVEL_HEIGHT_ACCESSOR.setAccessible(true);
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
                            Map<Integer, LevelChunkSection> all = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS
                                    .get(chunk);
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

    @SuppressWarnings("unchecked")
    @Overwrite
    protected void updateChunkStatus(ChunkPos chunkPos) {
        ThreadedLevelLightEngine self = (ThreadedLevelLightEngine) (Object) this;
        try {
            M_ADD_TASK.invoke(self, chunkPos.x, chunkPos.z, PRE_UPDATE,
                    Util.name(() -> {
                        try {
                            M_SUPER_RETAIN_DATA.invoke(self, chunkPos, false);
                            M_SUPER_SET_LIGHT_ENABLED.invoke(self, chunkPos, false);

                            LightChunkGetter cs = (LightChunkGetter) F_CHUNK_SOURCE.get(self);
                            LightChunk lc = cs.getChunkForLighting(chunkPos.x, chunkPos.z);
                            if (lc instanceof ChunkAccess chunk) {
                                LevelChunkSection[] secs = chunk.getSections();
                                for (int i = 0; i < secs.length; i++) {
                                    int sectionY = chunk.getSectionYFromSectionIndex(i);
                                    M_SUPER_QUEUE_SECTION_DATA.invoke(self,
                                            LightLayer.BLOCK,
                                            SectionPos.of(chunkPos, sectionY),
                                            null);
                                    M_SUPER_QUEUE_SECTION_DATA.invoke(self,
                                            LightLayer.SKY,
                                            SectionPos.of(chunkPos, sectionY),
                                            null);
                                }
                                for (int i = 0; i < secs.length; i++) {
                                    int sectionY = chunk.getSectionYFromSectionIndex(i);
                                    M_SUPER_UPDATE_SECTION_STATUS.invoke(self,
                                            SectionPos.of(chunkPos, sectionY),
                                            true);
                                }
                            } else {
                                LevelLightEngine lle = (LevelLightEngine) (Object) this;
                                for (int i = lle.getMinLightSection(); i < lle.getMaxLightSection(); i++) {
                                    M_SUPER_QUEUE_SECTION_DATA.invoke(self,
                                            LightLayer.BLOCK,
                                            SectionPos.of(chunkPos, i),
                                            null);
                                    M_SUPER_QUEUE_SECTION_DATA.invoke(self,
                                            LightLayer.SKY,
                                            SectionPos.of(chunkPos, i),
                                            null);
                                }
                                LevelHeightAccessor lhaFallback = (LevelHeightAccessor) F_LEVEL_HEIGHT_ACCESSOR.get(self);
                                for (int j = lhaFallback.getMinSection();
                                        j < lhaFallback.getMaxSection(); j++) {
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
