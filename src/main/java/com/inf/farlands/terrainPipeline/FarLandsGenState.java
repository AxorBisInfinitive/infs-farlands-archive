package com.inf.farlands.terrainPipeline;

import com.inf.farlands.InfFarlands;

import java.util.concurrent.ConcurrentHashMap;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;

import net.minecraft.world.level.chunk.ChunkAccess;

import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * per-section 生成状态机（XYZ 同结构：状态挂在 section 立方体上）。
 *
 * 顺序单值：UNPROCESSED → GEN → LIGHTED（未来扩展 SURFACE/DECORATED 为更大的 int 值）。
 * 存储：NeoForge attachment（ChunkAccess 已实现 IAttachmentHolder），
 * ConcurrentHashMap<sectionY, stage>。无 key = UNPROCESSED（getOrDefault）。
 * 持久化：带 Codec serializer → ChunkSerializer 自动写/读（ATTACHMENTS_NBT_KEY），
 * 零额外代码。LevelChunk 构造自动从 ProtoChunk 复制（copyChunkAttachmentsOnPromotion）。
 *
 * 并发约束（重要）：AttachmentHolder 的 attachments 容器是 IdentityHashMap（非线程安全）。
 * getData 首次调用会 put 默认值进该容器——因此【首次初始化只允许在主线程】：
 * 短路完成（主线程）调 initialize()；genPool 线程此后 getData 只读容器 + 操作 CHM 值。
 */
public final class FarLandsGenState {

    // ---- per-section 状态（顺序单值）----

    public static final int UNPROCESSED = 0;
    public static final int GEN = 1;
    public static final int LIGHTED = 2;

    private static final Codec<ConcurrentHashMap<Integer, Integer>> MAP_CODEC =
            Codec.pair(Codec.INT, Codec.INT)
                    .listOf()
                    .xmap(
                            pairs -> {
                                ConcurrentHashMap<Integer, Integer> m = new ConcurrentHashMap<>();
                                for (Pair<Integer, Integer> p : pairs) {
                                    m.put(p.getFirst(), p.getSecond());
                                }
                                return m;
                            },
                            map -> {
                                java.util.List<Pair<Integer, Integer>> list = new java.util.ArrayList<>(map.size());
                                for (var e : map.entrySet()) {
                                    list.add(Pair.of(e.getKey(), e.getValue()));
                                }
                                return list;
                            });

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, InfFarlands.MODID);

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<ConcurrentHashMap<Integer, Integer>>> SECTION_STATE =
            ATTACHMENTS.register("section_state",
                    () -> AttachmentType.<ConcurrentHashMap<Integer, Integer>>builder(() -> new ConcurrentHashMap<>())
                            .serialize(MAP_CODEC)
                            .build());

    private FarLandsGenState() {
    }

    // ---- helper ----

    /** 主线程初始化（attachments 容器写入只在主线程——IdentityHashMap 非线程安全）。 */
    public static void initialize(ChunkAccess chunk) {
        chunk.getData(SECTION_STATE);
    }

    /** 推进状态（getData 初始化后只读容器 + CHM.put，genPool 多线程安全）。 */
    public static void setStage(ChunkAccess chunk, int sectionY, int stage) {
        chunk.getData(SECTION_STATE).put(sectionY, stage);
    }

    /** 某阶段是否已做（无 key = UNPROCESSED）。 */
    public static boolean isOrAfter(ChunkAccess chunk, int sectionY, int stage) {
        return chunk.getData(SECTION_STATE).getOrDefault(sectionY, UNPROCESSED) >= stage;
    }

    /** 遍历该 chunk 的 section 状态（诊断命令用）。 */
    public static void forEachStage(ChunkAccess chunk, java.util.function.BiConsumer<Integer, Integer> consumer) {
        chunk.getData(SECTION_STATE).forEach(consumer);
    }
}