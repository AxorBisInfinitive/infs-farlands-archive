package com.inf.farlands.mixin.render;

import javax.annotation.Nullable;

import java.util.Iterator;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.EmptyLevelChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.lighting.LevelLightEngine;

import com.inf.farlands.Config;
import com.inf.farlands.InfFarlands;
import com.inf.farlands.WindowedChunk;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ViewArea.class)
public abstract class ViewAreaMixin {

    @Shadow
    protected int sectionGridSizeX;
    @Shadow
    protected int sectionGridSizeY;
    @Shadow
    protected int sectionGridSizeZ;
    @Shadow
    private int viewDistance;
    @Shadow
    protected Level level;
    @Shadow
    public SectionRenderDispatcher.RenderSection[] sections;

    @Overwrite
    protected void setViewDistance(int renderDistanceChunks) {
        int i = renderDistanceChunks * 2 + 1;
        this.sectionGridSizeX = i;
        this.sectionGridSizeY = Config.verticalRenderDistance * 2 + 1;
        this.sectionGridSizeZ = i;
        this.viewDistance = renderDistanceChunks;
    }

    @Overwrite
    public void repositionCamera(double viewEntityX, double viewEntityZ) {
        Entity camera = Minecraft.getInstance().getCameraEntity();
        double viewEntityY = camera != null ? camera.getY() : 0.0;

        int ix = Mth.ceil(viewEntityX);
        int iy = Mth.ceil(viewEntityY);
        int iz = Mth.ceil(viewEntityZ);

        int spanX = this.sectionGridSizeX * 16;
        int spanY = this.sectionGridSizeY * 16;
        int spanZ = this.sectionGridSizeZ * 16;

        int baseX = ix - 8 - spanX / 2;
        int baseY = iy - 8 - spanY / 2;
        int baseZ = iz - 8 - spanZ / 2;

        for (int kx = 0; kx < this.sectionGridSizeX; kx++) {
            int originX = baseX + Math.floorMod(kx * 16 - baseX, spanX);

            for (int kz = 0; kz < this.sectionGridSizeZ; kz++) {
                int originZ = baseZ + Math.floorMod(kz * 16 - baseZ, spanZ);

                for (int ky = 0; ky < this.sectionGridSizeY; ky++) {
                    int originY = baseY + Math.floorMod(ky * 16 - baseY, spanY);

                    SectionRenderDispatcher.RenderSection section = this.sections[gridIndex(kx, ky, kz)];
                    BlockPos origin = section.getOrigin();
                    if (originX != origin.getX() || originY != origin.getY() || originZ != origin.getZ()) {
                        section.setOrigin(originX, originY, originZ);
                    }
                }
            }
        }

        // Z: 客户端窗口跟随相机 Y（区块线/视图始终在玩家周围）。
        // 覆盖全部已加载 chunk：RenderChunk 编译快照取 windowSections，
        // 非玩家 chunk 的窗口无人维护会塌缩到构造默认（1 section）→ 不渲染。
        // 每帧调用，buildWindow 早退保证窗口未变时零开销。
        if (camera != null) {
            int camSecY = Mth.floorDiv(Mth.floor(camera.getY()), 16);
            ChunkPos cpos = camera.chunkPosition();
            int radius = this.sectionGridSizeX / 2;
            for (int cx = cpos.x - radius; cx <= cpos.x + radius; cx++) {
                for (int cz = cpos.z - radius; cz <= cpos.z + radius; cz++) {
                    LevelChunk chunk = (LevelChunk) this.level.getChunk(cx, cz, ChunkStatus.FULL, false);
                    if (chunk != null && !(chunk instanceof EmptyLevelChunk)) {
                        ((WindowedChunk) chunk).moveWindowTo(camSecY);
                        discardOutsideHoldBoundary(chunk); // §7.3 滑出丢弃
                    }
                }
            }
        }
    }

    @Overwrite
    public void setDirty(int sectionX, int sectionY, int sectionZ, boolean reRenderOnMainThread) {
        int ix = Math.floorMod(sectionX, this.sectionGridSizeX);
        int iy = Math.floorMod(sectionY, this.sectionGridSizeY);
        int iz = Math.floorMod(sectionZ, this.sectionGridSizeZ);
        this.sections[gridIndex(ix, iy, iz)].setDirty(reRenderOnMainThread);
    }

    @Nullable
    @Overwrite
    protected SectionRenderDispatcher.RenderSection getRenderSectionAt(BlockPos pos) {
        int ix = Mth.positiveModulo(Mth.floorDiv(pos.getX(), 16), this.sectionGridSizeX);
        int iy = Math.floorMod(SectionPos.blockToSectionCoord(pos.getY()), this.sectionGridSizeY);
        int iz = Mth.positiveModulo(Mth.floorDiv(pos.getZ(), 16), this.sectionGridSizeZ);
        return this.sections[gridIndex(ix, iy, iz)];
    }

    private int gridIndex(int x, int y, int z) {
        return (z * this.sectionGridSizeY + y) * this.sectionGridSizeX + x;
    }

    /**
     * §7.3 滑出丢弃：持有边界（服务端承诺发送范围）±2 外的 section 从
     * allSections 移除并清光照（queueSectionData null + updateSectionStatus）。
     * 守卫：lastPacketMinY == MIN_VALUE（未收到 §5 包）时跳过——否则 MIN_VALUE
     * 下丢弃条件恒真，会丢光未收包 chunk 的数据（window.md §7.2）。
     * 滑回由服务端 difference 重发（数据源 = 服务端内存，§8 闭环）。
     */
    private void discardOutsideHoldBoundary(LevelChunk chunk) {
        WindowedChunk wc = (WindowedChunk) chunk;
        int minY = wc.lastPacketMinY();
        if (minY == Integer.MIN_VALUE) {
            return;
        }
        int maxY = wc.lastPacketMaxY();
        int dropBelow = minY - 2;
        int dropAbove = maxY + 2;
        ChunkPos cpos = chunk.getPos();
        LevelLightEngine le = this.level.getLightEngine();
        Iterator<Map.Entry<Integer, LevelChunkSection>> it = wc.windowedAllSections().entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, LevelChunkSection> e = it.next();
            int sy = e.getKey();
            if (sy < dropBelow || sy > dropAbove) {
                it.remove();
                InfFarlands.LOGGER.info("[C4] drop chunk=({},{}) sy={} hold=[{},{}] view=[{},{}]",
                        cpos.x, cpos.z, sy, minY, maxY,
                        wc.getWindowMinY(), wc.getWindowMaxY());
                SectionPos spos = SectionPos.of(cpos, sy);
                le.queueSectionData(LightLayer.BLOCK, spos, null);
                le.queueSectionData(LightLayer.SKY, spos, null);
                le.updateSectionStatus(spos, true);
            }
        }
    }
}
