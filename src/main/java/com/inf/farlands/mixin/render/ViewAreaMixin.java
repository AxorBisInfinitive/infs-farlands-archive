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

    // -- setViewDistance --------------------------------------------------

    @Overwrite
    protected void setViewDistance(int renderDistanceChunks) {
        int i = renderDistanceChunks * 2 + 1;
        this.sectionGridSizeX = i;
        this.sectionGridSizeY = Config.verticalRenderDistance * 2 + 1;
        this.sectionGridSizeZ = i;
        this.viewDistance = renderDistanceChunks;
    }

    // -- repositionCamera ------------------------------------------------

    @Overwrite
    public void repositionCamera(double viewEntityX, double viewEntityZ) {
        Entity camera = Minecraft.getInstance().getCameraEntity();
        double viewEntityY = camera != null ? camera.getY() : 0.0;

        int ix = Mth.ceil(viewEntityX);
        int iy = Mth.ceil(viewEntityY);
        int iz = Mth.ceil(viewEntityZ);

        int spanX = this.sectionGridSizeX * 16;
        int spanZ = this.sectionGridSizeZ * 16;

        int baseX = ix - 8 - spanX / 2;
        int baseZ = iz - 8 - spanZ / 2;

        int playerSectionY = Mth.floorDiv(iy, 16);
        int halfGrid = this.sectionGridSizeY / 2;
        int gridBaseY = clampGridBase(playerSectionY - halfGrid);

        for (int kx = 0; kx < this.sectionGridSizeX; kx++) {
            int originX = baseX + Math.floorMod(kx * 16 - baseX, spanX);

            for (int kz = 0; kz < this.sectionGridSizeZ; kz++) {
                int originZ = baseZ + Math.floorMod(kz * 16 - baseZ, spanZ);

                for (int ky = 0; ky < this.sectionGridSizeY; ky++) {
                    int originY = (gridBaseY + ky) * 16;

                    SectionRenderDispatcher.RenderSection section = this.sections[gridIndex(kx, ky, kz)];
                    BlockPos origin = section.getOrigin();
                    if (originX != origin.getX() || originY != origin.getY() || originZ != origin.getZ()) {
                        section.setOrigin(originX, originY, originZ);
                        section.setDirty(false);
                    }
                }
            }
        }
    }

    // -- setDirty --------------------------------------------------------

    @Overwrite
    public void setDirty(int sectionX, int sectionY, int sectionZ, boolean reRenderOnMainThread) {
        int ix = Math.floorMod(sectionX, this.sectionGridSizeX);
        int iz = Math.floorMod(sectionZ, this.sectionGridSizeZ);

        int j = sectionY - getGridBaseSectionY();
        if (j < 0 || j >= this.sectionGridSizeY) {
            return;
        }

        this.sections[gridIndex(ix, j, iz)].setDirty(reRenderOnMainThread);
    }

    // -- getRenderSectionAt ----------------------------------------------

    @Nullable
    @Overwrite
    protected SectionRenderDispatcher.RenderSection getRenderSectionAt(BlockPos pos) {
        int ix = Mth.positiveModulo(Mth.floorDiv(pos.getX(), 16), this.sectionGridSizeX);
        int iz = Mth.positiveModulo(Mth.floorDiv(pos.getZ(), 16), this.sectionGridSizeZ);

        int j = SectionPos.blockToSectionCoord(pos.getY()) - getGridBaseSectionY();
        if (j < 0 || j >= this.sectionGridSizeY) {
            return null;
        }

        return this.sections[gridIndex(ix, j, iz)];
    }

    // -- helpers ---------------------------------------------------------

    private int getGridBaseSectionY() {
        Entity camera = Minecraft.getInstance().getCameraEntity();
        if (camera == null) {
            return -4;
        }
        int playerSectionY = Mth.floorDiv(Mth.ceil(camera.getY()), 16);
        int half = this.sectionGridSizeY / 2;
        return clampGridBase(playerSectionY - half);
    }

    private static int clampGridBase(int val) {
        int maxBase = Integer.MAX_VALUE / 16 - 17 + 1;   // 134_217_711
        int minBase = Integer.MIN_VALUE / 16;            // -134_217_728
        return Math.clamp(val, minBase, maxBase);
    }

    private int gridIndex(int x, int y, int z) {
        return (z * this.sectionGridSizeY + y) * this.sectionGridSizeX + x;
    }
}
