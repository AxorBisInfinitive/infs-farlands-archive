package com.inf.farlands.mixin;

import com.inf.farlands.HashUtil;
import com.inf.farlands.IntBlockPos;
import com.inf.farlands.IntSectionPos;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import net.minecraft.world.level.lighting.SkyLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(SkyLightSectionStorage.class)
public abstract class SkyLightSectionStorageMixin {

    @Shadow private Object visibleSectionData;
    @Shadow private Object updatingSectionData;
    @Shadow private Map<Long, DataLayer> queuedSections;

    private static final Field F_TOP_SECTIONS;
    private static final Field F_CURRENT_LOWEST_Y;
    private static final Method M_GET_DATA_LAYER;
    private static final Method M_LIGHT_ON_IN_SECTION;
    private static final Method M_STORING;
    private static final Method M_HAS_BELOW;
    private static final Method M_GET_DL_BOOL;
    static {
        try {
            Class<?> skyMapCls = Class.forName(
                "net.minecraft.world.level.lighting.SkyLightSectionStorage$SkyDataLayerStorageMap");
            F_TOP_SECTIONS = skyMapCls.getDeclaredField("topSections");
            F_TOP_SECTIONS.setAccessible(true);
            F_CURRENT_LOWEST_Y = skyMapCls.getDeclaredField("currentLowestY");
            F_CURRENT_LOWEST_Y.setAccessible(true);
            M_GET_DATA_LAYER = LayerLightSectionStorage.class
                .getDeclaredMethod("getDataLayer", DataLayerStorageMap.class, Long.TYPE);
            M_GET_DATA_LAYER.setAccessible(true);
            M_LIGHT_ON_IN_SECTION = LayerLightSectionStorage.class
                .getDeclaredMethod("lightOnInSection", Long.TYPE);
            M_LIGHT_ON_IN_SECTION.setAccessible(true);
            M_STORING = LayerLightSectionStorage.class
                .getDeclaredMethod("storingLightForSection", Long.TYPE);
            M_STORING.setAccessible(true);
            M_HAS_BELOW = SkyLightSectionStorage.class
                .getDeclaredMethod("hasLightDataAtOrBelow", Integer.TYPE);
            M_HAS_BELOW.setAccessible(true);
            M_GET_DL_BOOL = LayerLightSectionStorage.class
                .getDeclaredMethod("getDataLayer", Long.TYPE, Boolean.TYPE);
            M_GET_DL_BOOL.setAccessible(true);
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private Long2IntOpenHashMap topSections(Object map) {
        try { return (Long2IntOpenHashMap) F_TOP_SECTIONS.get(map); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private int currentLowestY(Object map) {
        try { return F_CURRENT_LOWEST_Y.getInt(map); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private void setCurrentLowestY(Object map, int v) {
        try { F_CURRENT_LOWEST_Y.setInt(map, v); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private DataLayer callGetDataLayer(Object map, long sec) {
        try { return (DataLayer) M_GET_DATA_LAYER.invoke(this, map, sec); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private boolean callLightOnInSection(long sec) {
        try { return (boolean) M_LIGHT_ON_IN_SECTION.invoke(this, sec); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private boolean callStoring(long sec) {
        try { return (boolean) M_STORING.invoke(this, sec); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private boolean callHasBelow(int y) {
        try { return (boolean) M_HAS_BELOW.invoke(this, y); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private DataLayer callGetDLBool(long sec, boolean b) {
        try { return (DataLayer) M_GET_DL_BOOL.invoke(this, sec, b); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    @Overwrite
    protected int getLightValue(long packedPos, boolean updateAll) {
        long sec = SectionPos.blockToSection(packedPos);
        int sy = SectionPos.y(sec);
        Object map = updateAll ? updatingSectionData : visibleSectionData;
        Long2IntOpenHashMap ts = topSections(map);
        int k = ts.get(SectionPos.getZeroNode(sec));
        if (k != currentLowestY(map) && sy < k) {
            DataLayer dl = callGetDataLayer(map, sec);
            if (dl == null) {
                for (long flatIdx = BlockPos.getFlatIndex(packedPos);
                     dl == null;
                     dl = callGetDataLayer(map, sec)) {
                    if (++sy >= k) return 15;
                    sec = SectionPos.offset(sec, Direction.UP);
                }
            }
            IntBlockPos bp = HashUtil.blockLookup.get(packedPos);
            if (bp != null) {
                return dl.get(SectionPos.sectionRelative(bp.x), SectionPos.sectionRelative(bp.y), SectionPos.sectionRelative(bp.z));
            }
            return dl.get(
                SectionPos.sectionRelative(BlockPos.getX(packedPos)),
                SectionPos.sectionRelative(BlockPos.getY(packedPos)),
                SectionPos.sectionRelative(BlockPos.getZ(packedPos)));
        }
        return updateAll && !callLightOnInSection(sec) ? 0 : 15;
    }

    @Overwrite
    protected void onNodeAdded(long sectionPos) {
        IntSectionPos sp = HashUtil.sectionLookup.get(sectionPos);
        int y = sp != null ? sp.y : SectionPos.y(sectionPos);
        if (currentLowestY(updatingSectionData) > y) {
            setCurrentLowestY(updatingSectionData, y);
            topSections(updatingSectionData).defaultReturnValue(y);
        }
        long zk = SectionPos.getZeroNode(sectionPos);
        int k = topSections(updatingSectionData).get(zk);
        if (k < y + 1) topSections(updatingSectionData).put(zk, y + 1);
    }

    @Overwrite
    protected void onNodeRemoved(long sectionPos) {
        IntSectionPos sp = HashUtil.sectionLookup.get(sectionPos);
        int y = sp != null ? sp.y : SectionPos.y(sectionPos);
        long zk = SectionPos.getZeroNode(sectionPos);
        if (topSections(updatingSectionData).get(zk) == y + 1) {
            long k;
            int j = y;
            for (k = sectionPos; !callStoring(k) && callHasBelow(j); k = SectionPos.offset(k, Direction.DOWN)) j--;
            if (callStoring(k)) topSections(updatingSectionData).put(zk, j + 1);
            else topSections(updatingSectionData).remove(zk);
        }
    }

    @Overwrite
    protected DataLayer createDataLayer(long sectionPos) {
        DataLayer dl = queuedSections.get(sectionPos);
        if (dl != null) return dl;
        IntSectionPos sp = HashUtil.sectionLookup.get(sectionPos);
        int y = sp != null ? sp.y : SectionPos.y(sectionPos);
        long zk = SectionPos.getZeroNode(sectionPos);
        int i = topSections(updatingSectionData).get(zk);
        if (i != currentLowestY(updatingSectionData) && y < i) {
            long j = SectionPos.offset(sectionPos, Direction.UP);
            DataLayer dl1;
            while ((dl1 = callGetDLBool(j, true)) == null) j = SectionPos.offset(j, Direction.UP);
            return repeatFirstLayer(dl1);
        }
        return callLightOnInSection(sectionPos) ? new DataLayer(15) : new DataLayer();
    }

    private static DataLayer repeatFirstLayer(DataLayer dl) {
        if (dl.isDefinitelyHomogenous()) return dl.copy();
        byte[] src = dl.getData();
        byte[] dst = new byte[2048];
        for (int i = 0; i < 16; i++) System.arraycopy(src, 0, dst, i * 128, 128);
        return new DataLayer(dst);
    }

    @Overwrite
    protected boolean isAboveData(long sectionPos) {
        IntSectionPos sp = HashUtil.sectionLookup.get(sectionPos);
        int y = sp != null ? sp.y : SectionPos.y(sectionPos);
        long zk = SectionPos.getZeroNode(sectionPos);
        int j = topSections(updatingSectionData).get(zk);
        return j == currentLowestY(updatingSectionData) || y >= j;
    }
}
