package com.inf.farlands.mixin.worldOverflowFix;

import com.inf.farlands.Constants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.debug.ChunkBorderRenderer;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ChunkBorderRenderer.class)
public class ChunkBorderRendererMixin {

    @Shadow @Final private Minecraft minecraft;

    @SuppressWarnings("null")
    @Overwrite
    public void render(PoseStack poseStack, MultiBufferSource bufferSource, double camX, double camY, double camZ) {
        Entity entity = this.minecraft.gameRenderer.getMainCamera().getEntity();
        ChunkPos chunkpos = entity.chunkPosition();
        int minY, maxY;
        ChunkAccess chunk = this.minecraft.level.getChunk(chunkpos.x, chunkpos.z, ChunkStatus.FULL, false);
        if (chunk != null) {
            // Window-aware vertical range. Section boundaries need long math
            // (extreme-Y window sections exceed the int block range). The
            // clamp keeps loop increments (+=2 / +=16) from overflowing int:
            // an upper bound of MAX_BLOCK would make j1/l1 wrap negative and
            // loop forever.
            minY = (int) Math.max((long) chunk.getMinSection() * 16, -Constants.MAX_BLOCK);
            maxY = (int) Math.min((long) chunk.getMaxSection() * 16 - 1, Constants.MAX_BLOCK - 1);
        } else {
            minY = Math.max(this.minecraft.level.getMinBuildHeight(), -256);
            maxY = Math.min(this.minecraft.level.getMaxBuildHeight(), 512);
        }
        float f = (float)((double)minY - camY);
        float f1 = (float)((double)maxY - camY);
        float f2 = (float)((double)chunkpos.getMinBlockX() - camX);
        float f3 = (float)((double)chunkpos.getMinBlockZ() - camZ);
        VertexConsumer vertexconsumer = bufferSource.getBuffer(RenderType.debugLineStrip(1.0));
        Matrix4f matrix4f = poseStack.last().pose();

        for (int i = -16; i <= 32; i += 16) {
            for (int j = -16; j <= 32; j += 16) {
                vertexconsumer.addVertex(matrix4f, f2 + (float)i, f, f3 + (float)j).setColor(1.0F, 0.0F, 0.0F, 0.0F);
                vertexconsumer.addVertex(matrix4f, f2 + (float)i, f, f3 + (float)j).setColor(1.0F, 0.0F, 0.0F, 0.5F);
                vertexconsumer.addVertex(matrix4f, f2 + (float)i, f1, f3 + (float)j).setColor(1.0F, 0.0F, 0.0F, 0.5F);
                vertexconsumer.addVertex(matrix4f, f2 + (float)i, f1, f3 + (float)j).setColor(1.0F, 0.0F, 0.0F, 0.0F);
            }
        }

        for (int l = 2; l < 16; l += 2) {
            int i2 = l % 4 == 0 ? CELL_BORDER : YELLOW;
            vertexconsumer.addVertex(matrix4f, f2 + (float)l, f, f3).setColor(1.0F, 1.0F, 0.0F, 0.0F);
            vertexconsumer.addVertex(matrix4f, f2 + (float)l, f, f3).setColor(i2);
            vertexconsumer.addVertex(matrix4f, f2 + (float)l, f1, f3).setColor(i2);
            vertexconsumer.addVertex(matrix4f, f2 + (float)l, f1, f3).setColor(1.0F, 1.0F, 0.0F, 0.0F);
            vertexconsumer.addVertex(matrix4f, f2 + (float)l, f, f3 + 16.0F).setColor(1.0F, 1.0F, 0.0F, 0.0F);
            vertexconsumer.addVertex(matrix4f, f2 + (float)l, f, f3 + 16.0F).setColor(i2);
            vertexconsumer.addVertex(matrix4f, f2 + (float)l, f1, f3 + 16.0F).setColor(i2);
            vertexconsumer.addVertex(matrix4f, f2 + (float)l, f1, f3 + 16.0F).setColor(1.0F, 1.0F, 0.0F, 0.0F);
        }

        for (int i1 = 2; i1 < 16; i1 += 2) {
            int j2 = i1 % 4 == 0 ? CELL_BORDER : YELLOW;
            vertexconsumer.addVertex(matrix4f, f2, f, f3 + (float)i1).setColor(1.0F, 1.0F, 0.0F, 0.0F);
            vertexconsumer.addVertex(matrix4f, f2, f, f3 + (float)i1).setColor(j2);
            vertexconsumer.addVertex(matrix4f, f2, f1, f3 + (float)i1).setColor(j2);
            vertexconsumer.addVertex(matrix4f, f2, f1, f3 + (float)i1).setColor(1.0F, 1.0F, 0.0F, 0.0F);
            vertexconsumer.addVertex(matrix4f, f2 + 16.0F, f, f3 + (float)i1).setColor(1.0F, 1.0F, 0.0F, 0.0F);
            vertexconsumer.addVertex(matrix4f, f2 + 16.0F, f, f3 + (float)i1).setColor(j2);
            vertexconsumer.addVertex(matrix4f, f2 + 16.0F, f1, f3 + (float)i1).setColor(j2);
            vertexconsumer.addVertex(matrix4f, f2 + 16.0F, f1, f3 + (float)i1).setColor(1.0F, 1.0F, 0.0F, 0.0F);
        }

        for (int j1 = minY; j1 <= maxY; j1 += 2) {
            float f4 = (float)((double)j1 - camY);
            int k = j1 % 8 == 0 ? CELL_BORDER : YELLOW;
            vertexconsumer.addVertex(matrix4f, f2, f4, f3).setColor(1.0F, 1.0F, 0.0F, 0.0F);
            vertexconsumer.addVertex(matrix4f, f2, f4, f3).setColor(k);
            vertexconsumer.addVertex(matrix4f, f2, f4, f3 + 16.0F).setColor(k);
            vertexconsumer.addVertex(matrix4f, f2 + 16.0F, f4, f3 + 16.0F).setColor(k);
            vertexconsumer.addVertex(matrix4f, f2 + 16.0F, f4, f3).setColor(k);
            vertexconsumer.addVertex(matrix4f, f2, f4, f3).setColor(k);
            vertexconsumer.addVertex(matrix4f, f2, f4, f3).setColor(1.0F, 1.0F, 0.0F, 0.0F);
        }

        vertexconsumer = bufferSource.getBuffer(RenderType.debugLineStrip(2.0));

        for (int k1 = 0; k1 <= 16; k1 += 16) {
            for (int k2 = 0; k2 <= 16; k2 += 16) {
                vertexconsumer.addVertex(matrix4f, f2 + (float)k1, f, f3 + (float)k2).setColor(0.25F, 0.25F, 1.0F, 0.0F);
                vertexconsumer.addVertex(matrix4f, f2 + (float)k1, f, f3 + (float)k2).setColor(0.25F, 0.25F, 1.0F, 1.0F);
                vertexconsumer.addVertex(matrix4f, f2 + (float)k1, f1, f3 + (float)k2).setColor(0.25F, 0.25F, 1.0F, 1.0F);
                vertexconsumer.addVertex(matrix4f, f2 + (float)k1, f1, f3 + (float)k2).setColor(0.25F, 0.25F, 1.0F, 0.0F);
            }
        }

        // 每 16 格高度画 3x3 网格水平线（与红色竖线网格同范围 -16..32）：
        // 每个 16x16x16 section 的顶/底边闭合 → 12 条边线框完整。
        // 每条线 4 顶点（首尾重合 = GL_LINE_STRIP 退化线段断线，必须）。
        for (int l1 = minY; l1 <= maxY; l1 += 16) {
            float f5 = (float)((double)l1 - camY);
            // X 向 4 条（Z = -16, 0, 16, 32），从 X=-16 到 X=+32
            for (int dz = -16; dz <= 32; dz += 16) {
                vertexconsumer.addVertex(matrix4f, f2 - 16.0F, f5, f3 + (float)dz).setColor(0.25F, 0.25F, 1.0F, 0.0F);
                vertexconsumer.addVertex(matrix4f, f2 - 16.0F, f5, f3 + (float)dz).setColor(0.25F, 0.25F, 1.0F, 1.0F);
                vertexconsumer.addVertex(matrix4f, f2 + 32.0F, f5, f3 + (float)dz).setColor(0.25F, 0.25F, 1.0F, 1.0F);
                vertexconsumer.addVertex(matrix4f, f2 + 32.0F, f5, f3 + (float)dz).setColor(0.25F, 0.25F, 1.0F, 0.0F);
            }
            // Z 向 4 条（X = -16, 0, 16, 32），从 Z=-16 到 Z=+32
            for (int dx = -16; dx <= 32; dx += 16) {
                vertexconsumer.addVertex(matrix4f, f2 + (float)dx, f5, f3 - 16.0F).setColor(0.25F, 0.25F, 1.0F, 0.0F);
                vertexconsumer.addVertex(matrix4f, f2 + (float)dx, f5, f3 - 16.0F).setColor(0.25F, 0.25F, 1.0F, 1.0F);
                vertexconsumer.addVertex(matrix4f, f2 + (float)dx, f5, f3 + 32.0F).setColor(0.25F, 0.25F, 1.0F, 1.0F);
                vertexconsumer.addVertex(matrix4f, f2 + (float)dx, f5, f3 + 32.0F).setColor(0.25F, 0.25F, 1.0F, 0.0F);
            }
        }
    }

    private static final int CELL_BORDER = FastColor.ARGB32.color(255, 0, 155, 155);
    private static final int YELLOW = FastColor.ARGB32.color(255, 255, 255, 0);
}
