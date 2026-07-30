package com.inf.farlands.mixin.render;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import com.inf.farlands.Config;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.lang.reflect.Method;

@Mixin(ViewArea.class)
public abstract class ViewAreaMixin {

    private static final Method M_BUILD_WINDOW;

    static {
        try {
            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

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

        if (span > spanY && this.level instanceof ClientLevel cl) {
            int sectionY = iy / 16;
            for (SectionRenderDispatcher.RenderSection s : this.sections) {
                s.setDirty(false);
            }
            int r = this.viewDistance;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    LevelChunk chunk = cl.getChunkSource().getChunk(
                            SectionPos.blockToSectionCoord(ix) + dx,
                            SectionPos.blockToSectionCoord(iz) + dz,
                            ChunkStatus.FULL, false);
                    if (chunk != null) {
                        try {
                            M_BUILD_WINDOW.invoke(chunk, sectionY - 8, sectionY + 8);
                        } catch (Exception ignored) {}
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
}
