package com.inf.farlands.mixin.axisY;

import com.inf.farlands.InfFarlands;
import com.inf.farlands.light.FarLandsLightEngine;
import com.inf.farlands.light.FarLandsLightPacketData;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Appends {@link FarLandsLightPacketData} to the chunk-with-light packet
 * so all sections (not just 26) carry light data in one atomic write.
 */
@Mixin(ClientboundLevelChunkWithLightPacket.class)
public class ClientboundLevelChunkWithLightPacketMixin {

    @Unique
    private FarLandsLightPacketData farlandsLightData;

    /**
     * ★ 日志点B：构造器是否被调（<init> 无描述符匹配所有构造器——绕开可能的运行时
     * 描述符不匹配）。线程区分：Server thread = 服务端发包构造；Netty/Render = 客户端反序列化。
     * 注意：构造器 HEAD（super() 前）的 handler 必须是 static（Mixin 规则）。
     */
    @Inject(method = "<init>", at = @At("HEAD"))
    private static void onCtorHead(CallbackInfo ci) {
        InfFarlands.LOGGER.info("FLPKT ctor HEAD");
    }

    /** Server: capture our light data after vanilla construction. */
    @Inject(method = "<init>(Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/lighting/LevelLightEngine;Ljava/util/BitSet;Ljava/util/BitSet;)V",
            at = @At("RETURN"))
    private void onServerConstruct(LevelChunk chunk, LevelLightEngine lightEngine, java.util.BitSet skyLight,
                                   java.util.BitSet blockLight, CallbackInfo ci) {
        if (lightEngine instanceof FarLandsLightEngine fle) {
            farlandsLightData = fle.buildLightPacket(chunk.getPos());
            // ★ 日志点1：服务端打包了几层（极端 Y 追踪）
            InfFarlands.LOGGER.info("FLPKT server chunk={},{} sky={} block={}",
                    chunk.getPos().x, chunk.getPos().z,
                    farlandsLightData == null ? -1 : farlandsLightData.skyLayerCount(),
                    farlandsLightData == null ? -1 : farlandsLightData.blockLayerCount());
        } else {
            InfFarlands.LOGGER.info("FLPKT server chunk={},{} NOT_FARLANDS_ENGINE",
                    chunk.getPos().x, chunk.getPos().z);
        }
    }

    /** Append our light data after the vanilla write. */
    @Inject(method = "write", at = @At("RETURN"))
    private void onWrite(RegistryFriendlyByteBuf buf, CallbackInfo ci) {
        if (farlandsLightData != null) farlandsLightData.write(buf);
    }

    /** Client: read our light data after vanilla decode. */
    @Inject(method = "<init>(Lnet/minecraft/network/RegistryFriendlyByteBuf;)V", at = @At("RETURN"))
    private void onClientConstruct(RegistryFriendlyByteBuf buf, CallbackInfo ci) {
        if (buf.readableBytes() > 0) {
            farlandsLightData = FarLandsLightPacketData.read(buf, 0, 0);
            // ★ 日志点2：客户端读到几层
            InfFarlands.LOGGER.info("FLPKT client read sky={} block={}",
                    farlandsLightData.skyLayerCount(), farlandsLightData.blockLayerCount());
        } else {
            // ★ 日志点2：farlandsLightData 为空（readableBytes=0）
            InfFarlands.LOGGER.info("FLPKT client read EMPTY (readableBytes=0)");
        }
    }

    /** Accessor for client handler. */
    public FarLandsLightPacketData farlands$getLightData() {
        return farlandsLightData;
    }
}
