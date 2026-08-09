package com.inf.farlands.mixin.axisY;

import com.inf.farlands.HashUtil;
import com.inf.farlands.InfFarlands;

import java.lang.reflect.Field;
import java.util.BitSet;
import java.util.List;

import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.lighting.LayerLightEventListener;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.lighting.LightEngine;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * #37 诊断（服务端主点）：记录 lightData mask 每 section 的三态
 * （null / empty / data）+ null 时 updating 存在性——区分 A（层缺失）
 * 与 C（swap 时序）与 B（全 0 层）。
 *
 * prepareSectionData 只在服务端发包构造时调用（客户端读包用另一个
 * 构造器），故日志只在服务端产生；双端共享类，代码纯读取无状态改动。
 * 临时诊断代码，结案后删除（另开 commit）。
 */
@Mixin(ClientboundLightUpdatePacketData.class)
public abstract class ClientboundLightUpdatePacketDataMixin {

    private static final Field F_STORAGE;
    static {
        try {
            F_STORAGE = LightEngine.class.getDeclaredField("storage");
            F_STORAGE.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("null")
    @Inject(method = "prepareSectionData", at = @At("HEAD"))
    private static void logLightMaskState(
            ChunkPos chunkPos,
            LevelLightEngine lightEngine,
            LightLayer lightLayer,
            int index,
            BitSet skyLight,
            BitSet blockLight,
            List<byte[]> updates,
            CallbackInfo ci) {
        try {
            int minLight = lightEngine.getMinLightSection();
            SectionPos sec = SectionPos.of(chunkPos, minLight + index);
            LayerLightEventListener listener = lightEngine.getLayerListener(lightLayer);
            DataLayer dl = listener.getDataLayerData(sec);
            String state;
            String updating = "-";
            int v000 = -1;
            if (dl == null) {
                state = "null";
                // 区分 A（updating 也无层）与 C（层在 updating 未 swap 到 visible）
                try {
                    Object storage = F_STORAGE.get(listener);
                    DataLayer up = HashUtil.callGetDataLayer(storage, sec.asLong(), true);
                    updating = up != null ? "HAS" : "NONE";
                } catch (Exception e) {
                    updating = "ERR";
                }
            } else if (dl.isEmpty()) {
                state = "empty";
            } else {
                state = "data";
                v000 = dl.get(0, 0, 0);
            }
            InfFarlands.LOGGER.debug(
                    "FLLOG S chunk={},{} min={} idx={} y={} layer={} state={} updating={} v000={}",
                    chunkPos.x, chunkPos.z, minLight, index, sec.y(), lightLayer, state, updating, v000);
        } catch (Exception e) {
            InfFarlands.LOGGER.error("FLLOG S err", e);
        }
    }
}
