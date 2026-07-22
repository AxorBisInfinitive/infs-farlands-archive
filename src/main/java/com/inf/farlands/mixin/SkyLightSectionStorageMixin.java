package com.inf.farlands.mixin;

import com.inf.farlands.HashUtil;
import com.inf.farlands.IntBlockPos;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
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

    // --- Reflection bridges for protected SkyDataLayerStorageMap members ---
    private static final Field F_TOP_SECTIONS;
    private static final Field F_CURRENT_LOWEST_Y;
    private static final Method M_GET_DATA_LAYER;
    private static final Method M_LIGHT_ON_IN_SECTION;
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
    private DataLayer callGetDataLayer(Object map, long sec) {
        try { return (DataLayer) M_GET_DATA_LAYER.invoke(this, map, sec); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    private boolean callLightOnInSection(long sec) {
        try { return (boolean) M_LIGHT_ON_IN_SECTION.invoke(this, sec); }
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
                return dl.get(
                    SectionPos.sectionRelative(bp.x),
                    SectionPos.sectionRelative(bp.y),
                    SectionPos.sectionRelative(bp.z));
            }
            return dl.get(
                SectionPos.sectionRelative(BlockPos.getX(packedPos)),
                SectionPos.sectionRelative(BlockPos.getY(packedPos)),
                SectionPos.sectionRelative(BlockPos.getZ(packedPos)));
        }
        return updateAll && !callLightOnInSection(sec) ? 0 : 15;
    }
}
