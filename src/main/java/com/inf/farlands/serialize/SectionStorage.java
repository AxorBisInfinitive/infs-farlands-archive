package com.inf.farlands.serialize;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.BitSet;

/**
 * fsa 文件格式层（单文件）。
 *
 * 布局：
 *   扇区 0-31：偏移表 131072B（32768 × 4B，槽位 idx = (yLocal<<10)|(zLocal<<5)|xLocal）
 *   扇区 32：元数据（magic 4B + formatVersion 4B + 保留）
 *   扇区 33 起：数据区（4KB 扇区，变长 section 条目）
 *
 * 一致性：内存 offset 表为权威，主线程入队即更；磁盘表滞后（脏页批量刷盘）。
 *   提交点 = 偏移表更新（先写数据扇区后更新 offset）；4KB 页粒度刷盘（页原子）。
 *   崩溃丢"最近未刷盘的 offset 更新"→ 对应 section 当不存在；孤儿数据扇区未被位图
 *   引用 → 下次 allocate 复用（文件自洽）。
 */
public final class SectionStorage implements AutoCloseable {

    public static final int SECTOR_BYTES = 4096;
    public static final int SLOTS = 32768;
    public static final int HEADER_SECTORS = 33;
    /** 槽位位数：yLocal<<10 | zLocal<<5 | xLocal。 */
    public static final int SLOTS_PER_PAGE = 1024; // 一个 4KB 页的槽位数
    private static final int OFFSET_TABLE_BYTES = SLOTS * 4;
    private static final int OFFSET_TABLE_PAGES = OFFSET_TABLE_BYTES / SECTOR_BYTES; // 32
    private static final int MAGIC = 0x46534141; // "FSAA"
    private static final int FORMAT_VERSION = 1;
    private static final int MAX_SECTORS_PER_SECTION = 255; // offset 低 8 位

    private final Path path;
    private final FileChannel file;
    private final boolean sync;
    /** 内存权威 offset 表：高 24 位起始扇区号，低 8 位扇区数；0 = 不存在。 */
    private final int[] offsets = new int[SLOTS];
    /** 扇区占用位图（含头部 0..HEADER_SECTORS-1）。 */
    private final BitSet usedSectors = new BitSet();
    /** 偏移表脏页标记（32 页）。 */
    private final boolean[] dirtyPages = new boolean[OFFSET_TABLE_PAGES];

    private SectionStorage(Path path, FileChannel file, boolean sync) {
        this.path = path;
        this.file = file;
        this.sync = sync;
    }

    /** 打开（懒创建）fsa 文件。损坏（magic 不符）抛 IOException。 */
    public static SectionStorage open(Path path, boolean sync) throws IOException {
        FileChannel file = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.READ,
                StandardOpenOption.WRITE);
        SectionStorage storage = new SectionStorage(path, file, sync);
        storage.loadHeader();
        return storage;
    }

    private void loadHeader() throws IOException {
        long size = Files.size(path);
        if (size < (long) HEADER_SECTORS * SECTOR_BYTES) {
            // 新文件或崩溃残留（头部未完整）：初始化
            initHeader();
        } else {
            // 校验 meta
            ByteBuffer meta = ByteBuffer.allocate(SECTOR_BYTES);
            file.read(meta, (long) 32 * SECTOR_BYTES);
            meta.flip();
            if (meta.remaining() >= 8 && meta.getInt() != MAGIC) {
                throw new IOException("Not a fsa file: " + path);
            }
            // 读 offset 表，重建位图
            ByteBuffer offBuf = ByteBuffer.allocate(OFFSET_TABLE_BYTES);
            file.read(offBuf, 0L);
            offBuf.flip();
            for (int i = 0; i < SLOTS; i++) {
                int v = offBuf.getInt();
                offsets[i] = v;
                if (v != 0) {
                    int off = getSectorNumber(v);
                    int cnt = getNumSectors(v);
                    usedSectors.set(off, off + cnt);
                }
            }
        }
        usedSectors.set(0, HEADER_SECTORS); // 头部占用
    }

    private void initHeader() throws IOException {
        // 空 offset 表（全 0，文件按需扩展）——只写 meta 扇区
        ByteBuffer meta = ByteBuffer.allocate(SECTOR_BYTES);
        meta.putInt(MAGIC);
        meta.putInt(FORMAT_VERSION);
        meta.flip();
        file.write(meta, (long) 32 * SECTOR_BYTES);
        java.util.Arrays.fill(offsets, 0);
        java.util.Arrays.fill(dirtyPages, false);
    }

    // ---- 槽位 ---- 

    /** 文件内槽位索引（xLocal/zLocal 是 region 内 0..31，yLocal 0..31）。 */
    public static int slotIndex(int xLocal, int zLocal, int yLocal) {
        return (yLocal << 10) | (zLocal << 5) | xLocal;
    }

    // ---- 扇区打包 ----

    private static int pack(int sectorOffset, int sectorCount) {
        return (sectorOffset << 8) | sectorCount;
    }

    private static int getSectorNumber(int packed) {
        return packed >>> 8 & 16777215;
    }

    private static int getNumSectors(int packed) {
        return packed & 0xFF;
    }

    /** 分配连续空闲扇区（首个匹配区间），标记占用。 */
    private int allocate(int count) {
        int i = HEADER_SECTORS;
        while (true) {
            int j = usedSectors.nextClearBit(i);
            int k = usedSectors.nextSetBit(j);
            if (k == -1 || k - j >= count) {
                usedSectors.set(j, j + count);
                return j;
            }
            i = k;
        }
    }

    // ---- 读写 ----

    /** 写 section 条目（分配新扇区 → 写数据 → 更新内存 offset → 标脏页 → 释放旧扇区）。 */
    public void writeSection(int idx, byte[] entry) throws IOException {
        int need = (entry.length + SECTOR_BYTES - 1) / SECTOR_BYTES;
        if (need > MAX_SECTORS_PER_SECTION) {
            throw new IOException("fsa section too large: " + entry.length + " bytes");
        }
        int old = offsets[idx];
        int alloc = allocate(need);
        ByteBuffer data = ByteBuffer.wrap(entry);
        file.write(data, (long) alloc * SECTOR_BYTES);
        offsets[idx] = pack(alloc, need);
        dirtyPages[idx / SLOTS_PER_PAGE] = true;
        if (old != 0) {
            int oldOff = getSectorNumber(old);
            int oldCnt = getNumSectors(old);
            usedSectors.clear(oldOff, oldOff + oldCnt);
        }
    }

    /** 读 section 条目；不存在返回 null。 */
    public byte[] readSection(int idx) throws IOException {
        int v = offsets[idx];
        if (v == 0) {
            return null;
        }
        int off = getSectorNumber(v);
        int cnt = getNumSectors(v);
        ByteBuffer buf = ByteBuffer.allocate(cnt * SECTOR_BYTES);
        file.read(buf, (long) off * SECTOR_BYTES);
        buf.flip();
        if (buf.remaining() < 5) {
            return null; // 条目头不完整：视为不存在
        }
        byte[] entry = new byte[buf.remaining()];
        buf.get(entry);
        return entry;
    }

    /** 是否存在。 */
    public boolean hasSection(int idx) {
        return offsets[idx] != 0;
    }

    // ---- 刷盘 ----

    /** 刷盘全部脏页（4KB 页粒度）。sync 模式 force。 */
    public void flush() throws IOException {
        for (int p = 0; p < OFFSET_TABLE_PAGES; p++) {
            if (dirtyPages[p]) {
                ByteBuffer buf = ByteBuffer.allocate(SECTOR_BYTES);
                int base = p * SLOTS_PER_PAGE;
                for (int i = 0; i < SLOTS_PER_PAGE; i++) {
                    buf.putInt(offsets[base + i]);
                }
                buf.flip();
                file.write(buf, (long) p * SECTOR_BYTES);
                dirtyPages[p] = false;
            }
        }
        if (sync) {
            file.force(false);
        }
    }

    @Override
    public void close() throws IOException {
        try {
            flush();
        } finally {
            file.close();
        }
    }

    public Path path() {
        return path;
    }
}
