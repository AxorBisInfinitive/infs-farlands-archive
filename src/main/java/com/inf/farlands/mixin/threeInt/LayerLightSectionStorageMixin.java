package com.inf.farlands.mixin.threeInt;

import com.inf.farlands.InfFarlands;
import com.inf.farlands.IntBlockPos;
import com.inf.farlands.IntSectionPos;

import it.unimi.dsi.fastutil.longs.Long2ByteMap;
import it.unimi.dsi.fastutil.longs.LongSet;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LayerLightSectionStorage.class)
public abstract class LayerLightSectionStorageMixin {

    /**
     * #37 诊断：建层点记录（Block 侧——BlockLightSectionStorage 未重写
     * createDataLayer，调用走基类 → 本 @Inject 生效；Sky 侧已由
     * SkyLightSectionStorageMixin @Overwrite 覆盖，不触发此注入）。
     * 过滤 |y|>1000。临时诊断代码，结案后删除（另开 commit）。
     */
    @Inject(method = "createDataLayer", at = @At("RETURN"))
    private void logCreateDataLayer(long sectionPos, CallbackInfoReturnable<DataLayer> cir) {
        int y = IntSectionPos.getSectionPos(sectionPos).y;
        if (y > 1000 || y < -1000) {
            DataLayer dl = cir.getReturnValue();
            String val = dl == null ? "null" : (dl.isDefinitelyHomogenous() ? "h" + dl.get(0, 0, 0) : "data");
            InfFarlands.LOGGER.debug("FLLOG CDL BLK y={} ret={}", y, val);
        }
    }

    @Shadow
    protected DataLayer getDataLayer(long sectionPos, boolean cached) {
        return null;
    }

    @Shadow
    protected DataLayer getDataLayerToWrite(long sectionPos) {
        return null;
    }

    @Overwrite
    protected int getStoredLevel(long levelPos) {
        IntBlockPos pos = IntBlockPos.getBlockPos(levelPos);
        long secKey = SectionPos.blockToSection(levelPos);
        // cached=true → updatingSectionData（vanilla 语义，LayerLightSectionStorage.java
        // L87-95）：
        // 传播期间读本轮已写入的工作副本——否则 propagateIncreases 的 l==i1 判断
        // 基于上轮 visible 旧值 → 非 emission 节点全部 SKIP → 传播断链（方块光全 0）
        DataLayer dl = this.getDataLayer(secKey, true);
        if (dl != null) {
            return dl.get(
                    SectionPos.sectionRelative(pos.x),
                    SectionPos.sectionRelative(pos.y),
                    SectionPos.sectionRelative(pos.z));
        }
        int sectionY = SectionPos.y(secKey);
        if ((Object) this instanceof net.minecraft.world.level.lighting.SkyLightSectionStorage && sectionY > 1000) {
            return 15;
        }
        return 0;
    }

    @Overwrite
    protected void setStoredLevel(long levelPos, int lightLevel) {
        IntBlockPos pos = IntBlockPos.getBlockPos(levelPos);
        long secKey = SectionPos.blockToSection(levelPos);
        DataLayer dl = this.getDataLayerToWrite(secKey);
        if (dl == null) {
            // #1 修复：updating 无条目 = side-channel miss 的垃圾 secKey（位解码无法还原哈希坐标）
            // → 跳过写入，不创建条目（无 state 的条目永不被清理链清除 → 无限泄漏 → swap copy OOM）
            return;
        }
        dl.set(SectionPos.sectionRelative(pos.x), SectionPos.sectionRelative(pos.y), SectionPos.sectionRelative(pos.z),
                lightLevel);
        SectionPos.aroundAndAtBlockPos(levelPos, this.sectionsAffectedByLightUpdates::add);
    }

    @Shadow
    protected LightChunkGetter chunkSource;

    /**
     * Check whether light data exists for a section.
     * Fallback: if no DataLayer exists, permission to compile is granted by
     * chunk presence alone—independent of section contents. This mirrors the
     * vanilla column-enabled semantics (a loaded chunk column is compilable)
     * and lets an emptied section compile once to CompiledSection.EMPTY so
     * stale geometry is hidden. It also covers the axisY window / light-engine
     * coordinate mismatch after large Y teleports, where DataLayers were only
     * created for the chunk window range.
     */
    @Overwrite
    protected boolean lightOnInSection(long sectionPos) {
        if (this.getDataLayer(sectionPos, true) != null) {
            return true;
        }
        IntSectionPos sp = IntSectionPos.getSectionPos(sectionPos);
        LightChunk lc = this.chunkSource.getChunkForLighting(sp.x, sp.z);
        return lc != null;
    }

    @Shadow
    private LongSet sectionsAffectedByLightUpdates;

    @Overwrite
    protected void markSectionAndNeighborsAsAffected(long sectionPos) {
        IntSectionPos sp = IntSectionPos.getSectionPos(sectionPos);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    this.sectionsAffectedByLightUpdates.add(
                            SectionPos.asLong(sp.x + dx, sp.y + dy, sp.z + dz));
                }
            }
        }
    }

    @Shadow
    private Long2ByteMap sectionStates;

    @Shadow
    protected abstract void putSectionState(long sectionPos, byte sectionState);

    /**
     * Replace SectionPos.offset in neighbor loop with local-coordinate arithmetic.
     * SectionPos.offset reads CHM for coordinates; CHM miss at extreme coords
     * produces garbage that cascades into infinite loops in createDataLayer.
     */
    @Overwrite
    protected void updateSectionStatus(long sectionPos, boolean isEmpty) {
        byte b0 = this.sectionStates.get(sectionPos);
        byte b1 = (byte) (!isEmpty ? b0 | 32 : b0 & -33);
        if (b0 == b1) {
            return;
        }
        this.putSectionState(sectionPos, b1);
        int i = isEmpty ? -1 : 1;
        IntSectionPos sp = IntSectionPos.getSectionPos(sectionPos);
        int sx = sp.x, sy = sp.y, sz = sp.z;

        for (int j = -1; j <= 1; j++) {
            for (int k = -1; k <= 1; k++) {
                for (int l = -1; l <= 1; l++) {
                    if (j != 0 || k != 0 || l != 0) {
                        long i1 = SectionPos.asLong(sx + j, sy + k, sz + l);
                        byte b2 = this.sectionStates.get(i1);
                        int nc = (b2 & 31) + i;
                        this.putSectionState(i1, (byte) (b2 & -32 | nc & 31));
                    }
                }
            }
        }
    }
}
