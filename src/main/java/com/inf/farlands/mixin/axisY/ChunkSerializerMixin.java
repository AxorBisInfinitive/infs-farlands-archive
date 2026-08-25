package com.inf.farlands.mixin.axisY;

import net.minecraft.core.SectionPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.lighting.LayerLightEventListener;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * fsa 退役：ChunkSerializer.write 的 sections 空转——chunk NBT 不再含方块/光照数据
 * （fsa 全权接管）。read 侧无 sections → vanilla 循环 0 次，天然无读。
 *
 * write 的 sections 循环条件 (flag1 || datalayer != null || datalayer1 != null)：
 *   1. redirectGetSections → 空数组：flag1 = false（方块不写）
 *   2. getDataLayerData → null：光照查询恒 null（光照不写——FarLands 引擎 storage
 *      有层，不拦截会双写光照到 chunk NBT）
 * 条件恒 false → sections 列表空 → chunk NBT 只剩元数据（高度图/BE/实体/结构/tick）。
 *
 * 方块/光照持久化由 fsa 负责：清理（滑出）/ 卸载 flushChunk / 定期 flushAllDirty。
 */
@Mixin(ChunkSerializer.class)
public class ChunkSerializerMixin {

    @Redirect(method = "write",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    private static LevelChunkSection[] emptySections(ChunkAccess chunk) {
        return new LevelChunkSection[0];
    }

    @Redirect(method = "write",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/lighting/LayerLightEventListener;getDataLayerData(Lnet/minecraft/core/SectionPos;)Lnet/minecraft/world/level/chunk/DataLayer;"))
    private static DataLayer noLight(LayerLightEventListener listener, SectionPos pos) {
        return null;
    }
}
