package com.inf.farlands.mixin.render;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;

import com.inf.farlands.Config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ViewArea.class)
public abstract class ViewAreaMixin {

    private static final Logger LOGGER = LoggerFactory.getLogger("inf_farlands.ViewArea");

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

    @Unique
    private int lastBaseY = Integer.MIN_VALUE;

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

        int oldBase = this.lastBaseY;
        this.lastBaseY = baseY;
        int span = oldBase != Integer.MIN_VALUE ? Math.abs(baseY - oldBase) : 0;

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

        if (span > spanY) {
            LOGGER.info("allChanged trigger: baseY {} -> {} span={}", oldBase, baseY, span);
            Minecraft.getInstance().levelRenderer.allChanged();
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
}
