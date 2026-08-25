package com.inf.farlands.serialize;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.LevelStorageSource;

/**
 * fsa 异步 IO 层。
 *
 * 线程模型：所有 SectionStorage 文件操作（读/写/offset 更新/刷盘）在**单线程 IO
 * executor** 串行执行——文件状态（offsets/usedSectors）只在 IO 线程访问，无锁。
 * 主线程提交操作；读回回调经 ChunkMap.mainThreadExecutor 调度回主线程。
 *
 * 队列顺序保证"读回在写之后"：清理写提交后，滑回读回提交排在同一队列 → 必然读到
 * 新 offset（数据已落盘）。主线程无需等待，崩溃语义由"磁盘表滞后"兜底。
 *
 * 文件缓存：LRU（CACHE_LIMIT 个打开文件），内存 offset 表 128KB/文件。
 * 读回在途集合（主线程访问）：per-chunk sectionY 集合，防读回与生成竞态。
 */
public final class SectionIO {

    private static final int CACHE_LIMIT = 128;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "farlands-fsa-io");
        t.setDaemon(true);
        return t;
    });

    /** IO 线程独占：打开的 fsa 文件缓存（LRU）。 */
    private static final Map<Path, SectionStorage> cache = new LinkedHashMap<>(CACHE_LIMIT, 0.75f, true);

    /** 主线程访问：chunkKey → 读回在途 sectionY 集合。 */
    private static final ConcurrentHashMap<Long, IntSet> readingInFlight = new ConcurrentHashMap<>();

    private static final Field F_STORAGE_SOURCE;

    static {
        try {
            F_STORAGE_SOURCE = MinecraftServer.class.getDeclaredField("storageSource");
            F_STORAGE_SOURCE.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static final Field F_MAIN_EXECUTOR;
    static {
        try {
            F_MAIN_EXECUTOR = Class.forName("net.minecraft.server.level.ChunkMap")
                    .getDeclaredField("mainThreadExecutor");
            F_MAIN_EXECUTOR.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private SectionIO() {
    }

    // ---- 路径 ----

    private static Path dimensionDir(ServerLevel level) {
        try {
            LevelStorageSource.LevelStorageAccess access =
                    (LevelStorageSource.LevelStorageAccess) F_STORAGE_SOURCE.get(level.getServer());
            return access.getDimensionPath(level.dimension()).resolve("fsa");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    /** fsa 文件路径：s.{regionX}.{regionZ}.{yBlock}.fsa（yb = 绝对 sectionY >> 5）。 */
    public static Path filePath(ServerLevel level, int cx, int cz, int sy) {
        return dimensionDir(level).resolve("s." + (cx >> 5) + "." + (cz >> 5) + "." + (sy >> 5) + ".fsa");
    }

    // ---- IO 线程：文件缓存 ----

    private static SectionStorage getOrOpen(Path path) {
        SectionStorage storage = cache.get(path);
        if (storage != null) {
            return storage;
        }
        try {
            java.nio.file.Files.createDirectories(path.getParent());
            storage = SectionStorage.open(path, false);
            cache.put(path, storage);
            if (cache.size() > CACHE_LIMIT) {
                java.util.Iterator<Map.Entry<Path, SectionStorage>> it = cache.entrySet().iterator();
                Map.Entry<Path, SectionStorage> oldest = null;
                while (it.hasNext()) {
                    oldest = it.next(); // LinkedHashMap 迭代序 = 插入序（LRU 由 get 提升）
                }
                if (oldest != null) {
                    it.remove();
                    try {
                        oldest.getValue().close();
                    } catch (Exception ignored) {
                    }
                }
            }
            return storage;
        } catch (Exception e) {
            throw new RuntimeException("fsa open " + path, e);
        }
    }

    // ---- 提交 ----

    /** 提交任务到 IO 队列（串行执行）。 */
    public static void submit(Runnable task) {
        try {
            IO.submit(task);
        } catch (RejectedExecutionException e) {
            // 池关闭（关服）：丢弃
        }
    }

    /** IO 线程内直接写 section 条目（调用方必须在 IO 队列任务内）。 */
    public static void writeSectionNow(ServerLevel level, int cx, int cz, int sy, byte[] entry) {
        Path path = filePath(level, cx, cz, sy);
        int idx = SectionStorage.slotIndex(cx & 31, cz & 31, sy & 31);
        try {
            getOrOpen(path).writeSection(idx, entry);
        } catch (Exception e) {
            com.inf.farlands.InfFarlands.LOGGER.error("fsa write failed {}", path, e);
        }
    }
    public static void write(ServerLevel level, int cx, int cz, int sy, byte[] entry, Runnable onDone) {
        Path path = filePath(level, cx, cz, sy);
        int idx = SectionStorage.slotIndex(cx & 31, cz & 31, sy & 31);
        submit(() -> {
            try {
                getOrOpen(path).writeSection(idx, entry);
            } catch (Exception e) {
                com.inf.farlands.InfFarlands.LOGGER.error("fsa write failed {}", path, e);
            }
            if (onDone != null) {
                onDone.run(); // IO 线程（轻量回调；主线程操作由调用方调度）
            }
        });
    }

    /** 异步读回：IO 线程读 + decode → 主线程回调（onFound/onMissing）。 */
    public static void readSection(ServerLevel level, int cx, int cz, int sy,
            Consumer<SectionSerializer.DecodedSection> onFound, Runnable onMissing) {
        Path path = filePath(level, cx, cz, sy);
        int idx = SectionStorage.slotIndex(cx & 31, cz & 31, sy & 31);
        submit(() -> {
            byte[] entry;
            try {
                entry = getOrOpen(path).readSection(idx);
            } catch (Exception e) {
                entry = null; // 读失败视为不存在（防御）
            }
            if (entry == null) {
                runOnMainThread(onMissing);
            } else {
                Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
                SectionSerializer.DecodedSection decoded;
                try {
                    decoded = SectionSerializer.decode(entry, biomes, sy);
                } catch (Exception e) {
                    decoded = null; // 数据损坏视为不存在
                }
                final SectionSerializer.DecodedSection result = decoded;
                if (result == null) {
                    runOnMainThread(onMissing);
                } else {
                    runOnMainThread(() -> onFound.accept(result));
                }
            }
        });
    }

    /** 是否存在（异步）。 */
    public static void hasSection(ServerLevel level, int cx, int cz, int sy, Consumer<Boolean> onResult) {
        Path path = filePath(level, cx, cz, sy);
        int idx = SectionStorage.slotIndex(cx & 31, cz & 31, sy & 31);
        submit(() -> {
            boolean has = false;
            try {
                has = getOrOpen(path).hasSection(idx);
            } catch (Exception ignored) {
            }
            final boolean f = has;
            runOnMainThread(() -> onResult.accept(f));
        });
    }

    /** 全量刷盘（异步；关服/autosave）。 */
    public static void flushAll() {
        submit(SectionIO::flushAllNow);
    }

    /** IO 线程内执行全量刷盘。 */
    private static void flushAllNow() {
        for (SectionStorage storage : cache.values()) {
            try {
                storage.flush();
            } catch (Exception e) {
                com.inf.farlands.InfFarlands.LOGGER.error("fsa flush failed {}", storage.path(), e);
            }
        }
    }

    /** 全量刷盘并等待完成（关服用；队列顺序保证此前提交的写任务先执行）。 */
    public static void flushAllAndWait() {
        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(1);
        submit(() -> {
            try {
                flushAllNow();
            } finally {
                latch.countDown();
            }
        });
        try {
            latch.await(10, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** 关服关闭全部文件。 */
    public static void closeAll() {
        submit(() -> {
            for (SectionStorage storage : cache.values()) {
                try {
                    storage.close();
                } catch (Exception ignored) {
                }
            }
            cache.clear();
        });
    }

    // ---- 读回在途（主线程） ----

    /** 该 chunk 的读回在途 section 集合（无则空集）。 */
    public static IntSet readingSet(long chunkKey) {
        return readingInFlight.get(chunkKey);
    }

    public static boolean isReading(long chunkKey, int sectionY) {
        IntSet set = readingInFlight.get(chunkKey);
        return set != null && set.contains(sectionY);
    }

    public static void markReading(LevelChunk chunk, int sectionY) {
        readingInFlight.computeIfAbsent(chunk.getPos().toLong(), k -> new IntOpenHashSet()).add(sectionY);
    }

    public static void unmarkReading(LevelChunk chunk, int sectionY) {
        long key = chunk.getPos().toLong();
        IntSet set = readingInFlight.get(key);
        if (set != null) {
            set.remove(sectionY);
            if (set.isEmpty()) {
                readingInFlight.remove(key, set);
            }
        }
    }

    // ---- 调度 ----

    /** 调度任务到主线程（ChunkMap.mainThreadExecutor）。 */
    @SuppressWarnings("unchecked")
    public static void runOnMainThread(Runnable task) {
        try {
            Object main = F_MAIN_EXECUTOR.get(null); // static 字段
            if (main instanceof net.minecraft.util.thread.BlockableEventLoop<?> loop) {
                ((net.minecraft.util.thread.BlockableEventLoop<Runnable>) loop).execute(task);
            } else {
                task.run();
            }
        } catch (Exception e) {
            task.run(); // 反射失败：当前线程执行（防御）
        }
    }
}
