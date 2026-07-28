package com.inf.farlands.mixin.axisY;

import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ThreadedLevelLightEngine;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;

import java.lang.Enum;

@Mixin(ThreadedLevelLightEngine.class)
public abstract class ThreadedLevelLightEngineMixin {

    private static final Method M_ADD_TASK;
    private static final Object PRE_UPDATE;
    private static final Object POST_UPDATE;
    private static final Method M_SUPER_UPDATE_SECTION_STATUS;
    private static final Method M_SUPER_SET_LIGHT_ENABLED;
    private static final Method M_SUPER_RETAIN_DATA;
    static {
        try {
            Class<?> taskTypeClass = Class.forName("net.minecraft.server.level.ThreadedLevelLightEngine$TaskType");
            PRE_UPDATE = Enum.valueOf((Class) taskTypeClass, "PRE_UPDATE");
            POST_UPDATE = Enum.valueOf((Class) taskTypeClass, "POST_UPDATE");
            M_ADD_TASK = ThreadedLevelLightEngine.class.getDeclaredMethod("addTask", int.class, int.class,
                taskTypeClass, Runnable.class);
            M_ADD_TASK.setAccessible(true);
            M_SUPER_UPDATE_SECTION_STATUS = net.minecraft.world.level.lighting.LevelLightEngine.class
                .getDeclaredMethod("updateSectionStatus", SectionPos.class, boolean.class);
            M_SUPER_UPDATE_SECTION_STATUS.setAccessible(true);
            M_SUPER_SET_LIGHT_ENABLED = net.minecraft.world.level.lighting.LevelLightEngine.class
                .getDeclaredMethod("setLightEnabled", ChunkPos.class, boolean.class);
            M_SUPER_SET_LIGHT_ENABLED.setAccessible(true);
            M_SUPER_RETAIN_DATA = net.minecraft.world.level.lighting.LevelLightEngine.class
                .getDeclaredMethod("retainData", ChunkPos.class, boolean.class);
            M_SUPER_RETAIN_DATA.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("null")
    @Overwrite
    public CompletableFuture<ChunkAccess> initializeLight(ChunkAccess chunk, boolean lightEnabled) {
        ChunkPos chunkpos = chunk.getPos();
        ThreadedLevelLightEngine self = (ThreadedLevelLightEngine) (Object) this;
        java.lang.reflect.Field lhaField;
        try {
            lhaField = net.minecraft.world.level.lighting.LevelLightEngine.class.getDeclaredField("levelHeightAccessor");
            lhaField.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        try {
            M_ADD_TASK.invoke(self, chunkpos.x, chunkpos.z, PRE_UPDATE,
                net.minecraft.Util.name(() -> {
                    try {
                        net.minecraft.world.level.LevelHeightAccessor lha =
                            (net.minecraft.world.level.LevelHeightAccessor) lhaField.get(self);
                        int min = chunk.getMinSection();
                        int max = chunk.getMaxSection();
                        for (int i = min; i < max; i++) {
                            int idx = chunk.getSectionIndexFromSectionY(i);
                            LevelChunkSection s = chunk.getSection(idx);
                            if (s != null && !s.hasOnlyAir()) {
                                M_SUPER_UPDATE_SECTION_STATUS.invoke(self, SectionPos.of(chunkpos, i), false);
                            }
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
}
