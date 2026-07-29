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
import org.spongepowered.asm.mixin.Unique;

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

    @Unique
    private volatile int gridBaseSectionY = -4;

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
        Entity player = Minecraft.getInstance().player;
        // Use player feet Y, not camera eye Y, to match server-side
        // player.getBlockY() / 16 used in ChunkMapMixin / onServerTick
        double viewEntityY = player != null ? (double) player.getBlockY() : camera != null ? camera.getY() : 0.0;

        int ix = Mth.ceil(viewEntityX);
        int iy = Mth.ceil(viewEntityY);
        int iz = Mth.ceil(viewEntityZ);

        int spanX = this.sectionGridSizeX * 16;
        int spanZ = this.sectionGridSizeZ * 16;

        int baseX = ix - 8 - spanX / 2;
        int baseZ = iz - 8 - spanZ / 2;

        int playerSectionY = Mth.floorDiv(iy, 16);
        int halfGrid = this.sectionGridSizeY / 2;
        int newBase = clampGridBase(playerSectionY - halfGrid);

        if (this.gridBaseSectionY != newBase) {
            int oldBase = this.gridBaseSectionY;
            this.gridBaseSectionY = newBase;

            // Like XZ: repositionCamera only changes origins, does not mark
            // dirty. But unlike XZ, Y slot→sectionY mapping shifts linearly,
            // so the chunk-packet setDirty (which reads gridBaseSectionY)
            // may miss sections at both edges:
            //   - entering row: OOB if packet ran before repositionCamera
            //   - leaving row: packet marked old slot, new slot unmarked
            // Overlapping rows are correctly handled by the chunk packet.
            int delta = oldBase - newBase;
            int absDelta = Math.abs(delta);
            for (int d = 0; d < absDelta; d++) {
                int kyEnter = delta > 0 ? this.sectionGridSizeY - 1 - d : d;
                int kyLeave = delta > 0 ? d : this.sectionGridSizeY - 1 - d;
                for (int kx = 0; kx < this.sectionGridSizeX; kx++) {
                    for (int kz = 0; kz < this.sectionGridSizeZ; kz++) {
                        this.sections[gridIndex(kx, kyEnter, kz)].setDirty(false);
                        this.sections[gridIndex(kx, kyLeave, kz)].setDirty(false);
                    }
                }
            }
        }

        for (int kx = 0; kx < this.sectionGridSizeX; kx++) {
            int originX = baseX + Math.floorMod(kx * 16 - baseX, spanX);

            for (int kz = 0; kz < this.sectionGridSizeZ; kz++) {
                int originZ = baseZ + Math.floorMod(kz * 16 - baseZ, spanZ);

                for (int ky = 0; ky < this.sectionGridSizeY; ky++) {
                    int originY = (this.gridBaseSectionY + ky) * 16;

                    SectionRenderDispatcher.RenderSection section = this.sections[gridIndex(kx, ky, kz)];
                    BlockPos origin = section.getOrigin();
                    if (originX != origin.getX() || originY != origin.getY() || originZ != origin.getZ()) {
                        section.setOrigin(originX, originY, originZ);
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

        int j = sectionY - this.gridBaseSectionY;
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

        int j = SectionPos.blockToSectionCoord(pos.getY()) - this.gridBaseSectionY;
        if (j < 0 || j >= this.sectionGridSizeY) {
            return null;
        }

        return this.sections[gridIndex(ix, j, iz)];
    }

    // -- helpers ---------------------------------------------------------

    private static int clampGridBase(int val) {
        int maxBase = Integer.MAX_VALUE / 16 - 17 + 1;   // 134_217_711
        int minBase = Integer.MIN_VALUE / 16;            // -134_217_728
        return Math.clamp(val, minBase, maxBase);
    }

    private int gridIndex(int x, int y, int z) {
        return (z * this.sectionGridSizeY + y) * this.sectionGridSizeX + x;
    }
}
