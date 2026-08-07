package com.inf.farlands.mixin.threeInt;

import com.inf.farlands.InfFarlands;
import com.inf.farlands.IntBlockPos;
import com.inf.farlands.IntSectionPos;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import net.minecraft.core.SectionPos;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.SkyLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(SkyLightSectionStorage.class)
public abstract class SkyLightSectionStorageMixin {
    private static final Field F_TOP_SECTIONS;
    private static final Field F_CURRENT_LOWEST_Y;
    private static final Field F_UPDATING;
    private static final Field F_VISIBLE;
    private static final Field F_QUEUED;
    private static final Field F_COLUMNS_WITH_SOURCES;
    private static final Field F_CHUNK_SOURCE;
    private static final Method M_GET_DATA_LAYER;
    private static final Method M_LIGHT_ON_IN_SECTION;
    private static final Method M_STORING;
    private static final Method M_GET_DL_BOOL;
    private static final Method M_HAS_BELOW;

    static {
        try {
            Class<?> skyMapCls = Class
                    .forName("net.minecraft.world.level.lighting.SkyLightSectionStorage$SkyDataLayerStorageMap");
            F_TOP_SECTIONS = skyMapCls.getDeclaredField("topSections");
            F_TOP_SECTIONS.setAccessible(true);
            F_CURRENT_LOWEST_Y = skyMapCls.getDeclaredField("currentLowestY");
            F_CURRENT_LOWEST_Y.setAccessible(true);
            Class<?> lls = LayerLightSectionStorage.class;
            F_UPDATING = lls.getDeclaredField("updatingSectionData");
            F_UPDATING.setAccessible(true);
            F_VISIBLE = lls.getDeclaredField("visibleSectionData");
            F_VISIBLE.setAccessible(true);
            F_QUEUED = lls.getDeclaredField("queuedSections");
            F_QUEUED.setAccessible(true);
            F_COLUMNS_WITH_SOURCES = LayerLightSectionStorage.class.getDeclaredField("columnsWithSources");
            F_COLUMNS_WITH_SOURCES.setAccessible(true);
            F_CHUNK_SOURCE = LayerLightSectionStorage.class.getDeclaredField("chunkSource");
            F_CHUNK_SOURCE.setAccessible(true);
            M_GET_DATA_LAYER = lls.getDeclaredMethod("getDataLayer", DataLayerStorageMap.class, Long.TYPE);
            M_GET_DATA_LAYER.setAccessible(true);
            M_LIGHT_ON_IN_SECTION = lls.getDeclaredMethod("lightOnInSection", Long.TYPE);
            M_LIGHT_ON_IN_SECTION.setAccessible(true);
            M_STORING = lls.getDeclaredMethod("storingLightForSection", Long.TYPE);
            M_STORING.setAccessible(true);
            M_GET_DL_BOOL = lls.getDeclaredMethod("getDataLayer", Long.TYPE, Boolean.TYPE);
            M_GET_DL_BOOL.setAccessible(true);
            M_HAS_BELOW = SkyLightSectionStorage.class.getDeclaredMethod("hasLightDataAtOrBelow", Integer.TYPE);
            M_HAS_BELOW.setAccessible(true);
        } catch (Exception error) {
            throw new RuntimeException(error);
        }
    }

    private Object refUpdating() {
        try { return F_UPDATING.get(this); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private Object refVisible() {
        try { return F_VISIBLE.get(this); } catch (Exception e) { throw new RuntimeException(e); }
    }

    @SuppressWarnings("unchecked")
    private Map<Long, DataLayer> refQueued() {
        try { return (Map<Long, DataLayer>) F_QUEUED.get(this); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private Long2IntOpenHashMap topSections(Object m) {
        try { return (Long2IntOpenHashMap) F_TOP_SECTIONS.get(m); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private int currentLowestY(Object m) {
        try { return F_CURRENT_LOWEST_Y.getInt(m); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private void setCurrentLowestY(Object m, int v) {
        try { F_CURRENT_LOWEST_Y.setInt(m, v); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private DataLayer callGetDataLayer(Object m, long s) {
        try { return (DataLayer) M_GET_DATA_LAYER.invoke(this, m, s); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private boolean callLightOnInSection(long s) {
        try { return (boolean) M_LIGHT_ON_IN_SECTION.invoke(this, s); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private boolean callStoring(long s) {
        try { return (boolean) M_STORING.invoke(this, s); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private boolean callHasBelow(int y) {
        try { return (boolean) M_HAS_BELOW.invoke(this, y); } catch (Exception e) { throw new RuntimeException(e); }
    }

    private DataLayer callGetDLBool(long s, boolean b) {
        try { return (DataLayer) M_GET_DL_BOOL.invoke(this, s, b); } catch (Exception e) { throw new RuntimeException(e); }
    }

    /** getDataLayerData 语义（queued 优先 + visible）——父类方法无法 @Shadow（note.md #11），用已有反射组合 */
    private int dldOf(long sec, IntBlockPos pos) {
        try {
            DataLayer dl2 = refQueued().get(sec);
            if (dl2 == null) {
                dl2 = callGetDLBool(sec, false);
            }
            if (dl2 == null) {
                return -1;
            }
            return dl2.get(SectionPos.sectionRelative(pos.x), SectionPos.sectionRelative(pos.y),
                    SectionPos.sectionRelative(pos.z)) & 0xFF;
        } catch (Exception e) {
            return -1;
        }
    }

    /** 列启用集合（vanilla 语义，LayerLightSectionStorage L196-199 lightOnInSection 的直接数据源） */
    private LongSet columnsWithSources() {
        try { return (LongSet) F_COLUMNS_WITH_SOURCES.get(this); } catch (Exception e) { throw new RuntimeException(e); }
    }

    /** 诊断（SLV2）：该格方块状态——null = 无法查询（chunk 未加载/异常） */
    private Boolean airAt(IntBlockPos bp) {
        try {
            LightChunkGetter cs = (LightChunkGetter) F_CHUNK_SOURCE.get(this);
            if (cs == null) {
                return null;
            }
            LightChunk lc = cs.getChunkForLighting(bp.x >> 4, bp.z >> 4);
            if (lc instanceof ChunkAccess ca) {
                return ca.getBlockState(new BlockPos(bp.x, bp.y, bp.z)).isAir();
            }
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /** 诊断（SLV）：客户端 sky 渲染读值——所有渲染读都打（限频 100ms），dld = getDataLayerData（queued 优先）同格值 */
    @Unique
    private static volatile long lastSkyRead = 0;

    @Unique
    private void logSkyRead(IntBlockPos bp, int value, int topY, int readSecY, int skip, Boolean air, int dld) {
        long now = System.currentTimeMillis();
        long last = lastSkyRead;
        if (now - last < 1) {
            return;
        }
        lastSkyRead = now;
        String airS = air == null ? "?" : (air ? "true" : "false");
        InfFarlands.LOGGER.info("SLV pos={},{},{} value={} topY={} readSecY={} skip={} air={} dld={}",
                bp.x, bp.y, bp.z, value, topY, readSecY, skip, airS, dld);
    }

    // ---------------- 诊断（CRDL）：createDataLayer 分支聚合计数，限频 1s ----------------

    /** GLVPROBE 无条件打印限频（100ms） */
    @Unique
    private static volatile long lastGlvLog = 0;

    @Unique
    private static volatile long crdlZero = 0;
    @Unique
    private static volatile long crdlFifteen = 0;
    @Unique
    private static volatile long crdlRepeat = 0;
    @Unique
    private static volatile long crdlQueued = 0;
    @Unique
    private static volatile long lastCrdlLog = 0;
    @Unique
    private static volatile int crdlLastZeroSecY = 0;
    @Unique
    private static volatile boolean crdlLastZeroColOn = false;

    @Unique
    private void logCrdl() {
        long now = System.currentTimeMillis();
        long last = lastCrdlLog;
        if (now - last < 1000) {
            return;
        }
        lastCrdlLog = now;
        InfFarlands.LOGGER.info("CRDL zero={} fifteen={} repeat={} queued={} lastZeroSecY={} lastZeroColOn={}",
                crdlZero, crdlFifteen, crdlRepeat, crdlQueued, crdlLastZeroSecY, crdlLastZeroColOn);
    }

    @Overwrite
    protected int getLightValue(long packedPos, boolean updateAll) {
        // GLVPROBE：玩家格（LightDiag.probe）无条件打印，其他格限频 1ms——
        // 判定覆写是否应用（玩家格调用若进覆写必落日志）
        IntBlockPos probe = IntBlockPos.getBlockPos(packedPos);
        long nowMs = System.currentTimeMillis();
        boolean isProbe = probe.x == com.inf.farlands.LightDiag.probeX
                && probe.y == com.inf.farlands.LightDiag.probeY
                && probe.z == com.inf.farlands.LightDiag.probeZ;
        if (isProbe) {
            com.inf.farlands.LightDiag.enterCountProbe++;
        }
        if (isProbe || nowMs - lastGlvLog > 1) {
            lastGlvLog = nowMs;
            long psec = SectionPos.blockToSection(packedPos);
            InfFarlands.LOGGER.info("GLVPROBE probe={},{},{} updateAll={} secY={} k={} curLow={} storing={}",
                    probe.x, probe.y, probe.z, updateAll, SectionPos.y(psec),
                    topSections(updateAll ? refUpdating() : refVisible())
                            .get(SectionPos.getZeroNode(psec)),
                    currentLowestY(updateAll ? refUpdating() : refVisible()),
                    callStoring(psec));
        }
        long sec = SectionPos.blockToSection(packedPos);
        int y = SectionPos.y(sec);
        int startY = y;
        Object map = updateAll ? refUpdating() : refVisible();
        Long2IntOpenHashMap topSec = topSections(map);
        int k = topSec.get(SectionPos.getZeroNode(sec));
        if (k != currentLowestY(map) && y < k) {
            DataLayer dataLayer = callGetDataLayer(map, sec);
            int skip = 0;
            while (dataLayer == null) {
                if (++y >= k || y - startY > 512) {
                    if (!updateAll) {
                        IntBlockPos p = IntBlockPos.getBlockPos(packedPos);
                        this.logSkyRead(p, 15, k, SectionPos.y(sec), skip, this.airAt(p), -1);
                    }
                    return 15;
                }
                sec = SectionPos.offset(sec, Direction.UP);
                dataLayer = callGetDataLayer(map, sec);
                skip++;
            }

            IntBlockPos pos = IntBlockPos.getBlockPos(packedPos);
            int value = dataLayer.get(SectionPos.sectionRelative(pos.x), SectionPos.sectionRelative(pos.y),
                    SectionPos.sectionRelative(pos.z));
            if (probe.x == com.inf.farlands.LightDiag.probeX
                    && probe.y == com.inf.farlands.LightDiag.probeY
                    && probe.z == com.inf.farlands.LightDiag.probeZ) {
                InfFarlands.LOGGER.info("GLVPROBE2 pos={},{},{} value={} rx={} ry={} rz={} secY={} skip={}",
                        probe.x, probe.y, probe.z, value, SectionPos.sectionRelative(pos.x),
                        SectionPos.sectionRelative(pos.y), SectionPos.sectionRelative(pos.z),
                        SectionPos.y(sec), skip);
            }
            if (!updateAll) {
                // SLV 全量：所有渲染读都记录——dld = getDataLayerData（queued 优先）同格值，
                // 与 value（visible）对照——分歧 = queued 未换入 visible
                int dld = this.dldOf(sec, pos);
                this.logSkyRead(pos, value, k, SectionPos.y(sec), skip, this.airAt(pos), dld);
            }
            return value;
        }
        // L160 分支：非读层路径（含 updateAll=true 的 0）——渲染读（updateAll=false）也记录
        if (!updateAll) {
            IntBlockPos p = IntBlockPos.getBlockPos(packedPos);
            boolean lightOn = callLightOnInSection(sec);
            this.logSkyRead(p, 15, k, SectionPos.y(sec), 0, this.airAt(p), lightOn ? 1 : 0);
        }
        return updateAll && !callLightOnInSection(sec) ? 0 : 15;
    }

    @Overwrite
    protected void onNodeAdded(long sectionPos) {
        IntSectionPos pos = IntSectionPos.getSectionPos(sectionPos);
        Object up = refUpdating();
        if (currentLowestY(up) > pos.y) {
            setCurrentLowestY(up, pos.y);
            topSections(up).defaultReturnValue(pos.y);
        }
        long zeroNode = SectionPos.getZeroNode(sectionPos);
        int k = topSections(up).get(zeroNode);
        if (k < pos.y + 1) {
            topSections(up).put(zeroNode, pos.y + 1);
        }
    }

    @Overwrite
    protected void onNodeRemoved(long sectionPos) {
        IntSectionPos pos = IntSectionPos.getSectionPos(sectionPos);
        Object map = refUpdating();
        long columnKey = SectionPos.getZeroNode(sectionPos);

        if (topSections(map).get(columnKey) != pos.y + 1)
            return;

        long sec = sectionPos;
        int y = pos.y;
        int limit = 512;
        while (!callStoring(sec) && callHasBelow(y) && --limit > 0) {
            sec = SectionPos.offset(sec, Direction.DOWN);
            y--;
        }
        if (callStoring(sec)) {
            topSections(map).put(columnKey, y + 1);
        } else {
            topSections(map).remove(columnKey);
        }
    }

    @Overwrite
    protected DataLayer createDataLayer(long sectionPos) {
        DataLayer dataLayer = refQueued().get(sectionPos);
        if (dataLayer != null) {
            crdlQueued++;
            this.logCrdl();
            return dataLayer;
        }

        IntSectionPos secPos = IntSectionPos.getSectionPos(sectionPos);
        Object up = refUpdating();
        long zeroNode = SectionPos.getZeroNode(sectionPos);
        int topZeroNode = topSections(up).get(zeroNode);

        if (topZeroNode != currentLowestY(up) && secPos.y < topZeroNode) {
            long pos = SectionPos.offset(sectionPos, Direction.UP);
            DataLayer resDataLayer;
            int maxUp = 512;
            while ((resDataLayer = callGetDLBool(pos, true)) == null) {
                pos = SectionPos.offset(pos, Direction.UP);
                if (--maxUp <= 0) return new DataLayer(15);
            }
            crdlRepeat++;
            this.logCrdl();
            return repeatFirstLayer(resDataLayer);
        }
        // 列未启用（vanilla 语义）：0 层——服务端 PRE_UPDATE 建层后由 setLightEnabled
        // 的 fill 循环填顶部 15，propagateLightSources 写遮挡面上 15，传播从 0 起梯度展开；
        // 若沿用两分支 15，传播判断 lightLevel <= data+1 全部跳过 → 天空光全 15。
        boolean colOn = this.columnsWithSources().contains(SectionPos.getZeroNode(sectionPos));
        if (colOn) {
            crdlFifteen++;
        } else {
            crdlZero++;
            crdlLastZeroSecY = secPos.y;
            crdlLastZeroColOn = false;
        }
        this.logCrdl();
        return colOn ? new DataLayer(15) : new DataLayer();
    }

    private static DataLayer repeatFirstLayer(DataLayer DataLayer) {
        if (DataLayer.isDefinitelyHomogenous())
            return DataLayer.copy();

        byte[] data = DataLayer.getData();
        byte[] newData = new byte[2048];
        for (int i = 0; i < 16; i++)
            System.arraycopy(data, 0, newData, i * 128, 128);

        return new DataLayer(newData);
    }

    @Overwrite
    protected boolean isAboveData(long sectionPos) {
        IntSectionPos pos = IntSectionPos.getSectionPos(sectionPos);
        Object up = refUpdating();
        long zeroNode = SectionPos.getZeroNode(sectionPos);
        int topSecZeroNode = topSections(up).get(zeroNode);
        return topSecZeroNode == currentLowestY(up) || pos.y >= topSecZeroNode;
    }
}
